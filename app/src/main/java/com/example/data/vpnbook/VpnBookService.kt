package com.example.data.vpnbook

import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
internal data class VpnBookRawServerDto(
    val id: String? = null,
    val name: String? = null,
    val hostname: String? = null,
    val countryCode: String? = null,
    val countryName: String? = null
)

class VpnBookService(
    private val moshi: Moshi,
    private val client: OkHttpClient = defaultHttpClient()
) {
    private val serverListType = Types.newParameterizedType(List::class.java, VpnBookRawServerDto::class.java)
    private val serverListAdapter = moshi.adapter<List<VpnBookRawServerDto>>(serverListType)

    suspend fun fetchCatalog(): Result<VpnBookCatalog> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(VpnBookUrlPolicy.WIREGUARD_PAGE_URL)
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                )
                .header("Accept", "text/html,application/xhtml+xml")
                .header("Accept-Language", "ru,en;q=0.9")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                val finalUrl = response.request.url.toString()
                if (!VpnBookUrlPolicy.isAllowedTopLevelUrl(finalUrl)) {
                    return@withContext Result.failure(
                        IllegalStateException("Перенаправление на недоверенный адрес заблокировано")
                    )
                }
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IOException("VPNBook вернул код HTTP ${response.code}")
                    )
                }
                val body = response.body ?: return@withContext Result.failure(
                    IOException("Пустой ответ от VPNBook")
                )
                val html = readBoundedUtf8(body.byteStream(), MAX_RESPONSE_BYTES)
                parseCatalogFromHtml(html)
            }
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException(
                    "Не удалось загрузить список серверов VPNBook: ${e.localizedMessage ?: "ошибка сети"}",
                    e
                )
            )
        }
    }

    internal fun parseCatalogFromHtml(html: String): Result<VpnBookCatalog> = runCatching {
        require(html.isNotBlank()) { "Пустая страница VPNBook" }

        // Next.js RSC payloads escape quotes as \" inside <script> strings; normalize only for extraction
        val rawArrayJson = extractServersJsonArray(html)
            ?: throw IllegalStateException("Не удалось найти список WireGuard-серверов на странице VPNBook")

        val dtos = serverListAdapter.fromJson(rawArrayJson).orEmpty()
        val servers = dtos.mapNotNull { dto ->
            val id = dto.id?.trim().orEmpty()
            val hostname = dto.hostname?.trim()?.lowercase().orEmpty()
            if (id.isBlank() || hostname.isBlank()) return@mapNotNull null
            if (!isSafeVpnBookHostname(hostname)) return@mapNotNull null
            val countryCode = dto.countryCode?.trim()?.uppercase().orEmpty().ifBlank { "WG" }.take(2)
            val countryEn = dto.countryName?.trim().orEmpty()
            VpnBookServerInfo(
                id = id.take(32),
                name = dto.name?.trim().orEmpty().ifBlank { id },
                hostname = hostname,
                countryCode = countryCode,
                countryNameEn = countryEn,
                countryNameRu = VpnBookUrlPolicy.countryNameRu(countryCode, countryEn),
                flagEmoji = VpnBookUrlPolicy.flagEmoji(countryCode)
            )
        }.distinctBy { it.id }

        if (servers.isEmpty()) {
            throw IllegalStateException("VPNBook не вернул ни одного активного WireGuard-сервера")
        }

        val siteKey = extractTurnstileSiteKey(html)
        VpnBookCatalog(
            servers = servers,
            supportedPorts = VpnBookUiState.DEFAULT_PORTS,
            turnstileSiteKey = siteKey,
            fetchedAtMillis = System.currentTimeMillis()
        )
    }

    private fun extractServersJsonArray(html: String): String? {
        val normalized = html.replace("\\\"", "\"")
        val marker = "\"servers\":["
        var searchFrom = 0
        while (searchFrom < normalized.length) {
            val idx = normalized.indexOf(marker, startIndex = searchFrom)
            if (idx < 0) return null
            val arrayStart = idx + marker.length - 1
            val extracted = readBalancedJsonArray(normalized, arrayStart)
            if (extracted != null && extracted.contains("\"hostname\"") && extracted.contains("vpnbook.com")) {
                return extracted
            }
            searchFrom = idx + marker.length
        }
        return null
    }

    private fun readBalancedJsonArray(text: String, startIndex: Int): String? {
        if (startIndex < 0 || startIndex >= text.length || text[startIndex] != '[') return null
        var depth = 0
        var inString = false
        var escaped = false
        val endLimit = minOf(text.length, startIndex + MAX_ARRAY_CHARS)
        for (i in startIndex until endLimit) {
            val ch = text[i]
            if (inString) {
                when {
                    escaped -> escaped = false
                    ch == '\\' -> escaped = true
                    ch == '"' -> inString = false
                }
            } else {
                when (ch) {
                    '"' -> inString = true
                    '[' -> depth++
                    ']' -> {
                        depth--
                        if (depth == 0) {
                            return text.substring(startIndex, i + 1)
                        }
                    }
                }
            }
        }
        return null
    }

    private fun extractTurnstileSiteKey(html: String): String? {
        val normalized = html.replace("\\\"", "\"")
        val match = TURNSTILE_KEY_REGEX.find(normalized)
        return match?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() && it.length <= 128 }
    }

    private fun isSafeVpnBookHostname(hostname: String): Boolean {
        if (hostname.length > 100) return false
        if (!hostname.endsWith(".vpnbook.com")) return false
        return SAFE_HOSTNAME_REGEX.matches(hostname)
    }

    private fun readBoundedUtf8(stream: java.io.InputStream, maxBytes: Int): String {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val read = stream.read(buffer)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                throw IOException("Ответ VPNBook превысил допустимый размер")
            }
            out.write(buffer, 0, read)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    companion object {
        private const val MAX_RESPONSE_BYTES = 1024 * 1024
        private const val MAX_ARRAY_CHARS = 32_768
        private val TURNSTILE_KEY_REGEX = Regex(""""turnstileSiteKey":"([A-Za-z0-9_\-]{10,128})"""")
        private val SAFE_HOSTNAME_REGEX = Regex("""^[a-z0-9][a-z0-9\-]*\.vpnbook\.com$""")

        private fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .followSslRedirects(false)
            .followRedirects(true)
            .addNetworkInterceptor { chain ->
                val req = chain.request()
                val url = req.url.toString()
                if (!VpnBookUrlPolicy.isAllowedTopLevelUrl(url)) {
                    throw IOException("Блокировка запроса к недоверенному хосту")
                }
                chain.proceed(req)
            }
            .build()
    }
}
