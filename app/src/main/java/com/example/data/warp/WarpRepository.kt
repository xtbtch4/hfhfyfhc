package com.example.data.warp

import com.example.data.prefs.WarpPreferencesStore
import com.example.data.servers.EndpointProber
import com.example.data.servers.ServerCatalog
import com.example.model.CloudflareTraceResult
import com.example.model.CountryServer
import com.example.model.WarpAccountCredentials
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.format.DateTimeFormatter

class WarpRepository(
    private val apiService: WarpApiService,
    private val prefsStore: WarpPreferencesStore,
    private val prober: EndpointProber
) {
    private val _pings = MutableStateFlow<Map<String, Int?>>(emptyMap())
    val pings: StateFlow<Map<String, Int?>> = _pings.asStateFlow()

    private val _probingIds = MutableStateFlow<Set<String>>(emptySet())
    val probingIds: StateFlow<Set<String>> = _probingIds.asStateFlow()

    private val _traceResult = MutableStateFlow(CloudflareTraceResult())
    val traceResult: StateFlow<CloudflareTraceResult> = _traceResult.asStateFlow()

    private val _isRegistering = MutableStateFlow(false)
    val isRegistering: StateFlow<Boolean> = _isRegistering.asStateFlow()

    private val _registrationError = MutableStateFlow<String?>(null)
    val registrationError: StateFlow<String?> = _registrationError.asStateFlow()

    fun getBuiltInServers(): List<CountryServer> = ServerCatalog.builtInServers()

    suspend fun ensureProvisioned(): Result<WarpAccountCredentials> = withContext(Dispatchers.IO) {
        val current = prefsStore.credentialsFlow.first()
        if (current.isProvisioned && current.accountId.isNotBlank()) {
            return@withContext Result.success(current)
        }
        registerNewWarpProfile()
    }

    suspend fun registerNewWarpProfile(): Result<WarpAccountCredentials> = withContext(Dispatchers.IO) {
        _isRegistering.value = true
        _registrationError.value = null
        try {
            val (privKey, pubKey) = WireGuardConfigBuilder.generateKeyPair()
            val tos = DateTimeFormatter.ISO_INSTANT.format(Instant.now())
            val response = apiService.registerDevice(
                WarpRegisterRequest(
                    key = pubKey,
                    tos = tos
                )
            )
            val peerPub = response.config?.peers?.firstOrNull()?.publicKey
                ?: WarpAccountCredentials.CLOUDFLARE_WARP_PUBLIC_KEY
            val addrV4 = response.config?.iface?.addresses?.v4 ?: "172.16.0.2"
            val addrV6 = response.config?.iface?.addresses?.v6.orEmpty()
            val creds = WarpAccountCredentials(
                accountId = response.id.orEmpty(),
                accessToken = response.token.orEmpty(),
                privateKey = privKey,
                publicKey = pubKey,
                peerPublicKey = peerPub,
                addressV4 = if (addrV4.contains("/")) addrV4 else "$addrV4/32",
                addressV6 = if (addrV6.isNotBlank() && !addrV6.contains("/")) "$addrV6/128" else addrV6,
                clientIdBase64 = response.config?.clientId.orEmpty(),
                accountType = response.account?.accountType ?: "free",
                isWarpPlus = response.account?.warpPlus ?: false,
                licenseKey = response.account?.license.orEmpty(),
                registeredAtMillis = System.currentTimeMillis()
            )
            prefsStore.saveCredentials(creds)
            Result.success(creds)
        } catch (e: Exception) {
            // Fallback: store locally generated WireGuard keypair with standard Cloudflare peer key
            // if Cloudflare API is temporarily unreachable, while reporting the status cleanly.
            val current = prefsStore.credentialsFlow.first()
            if (!current.isProvisioned) {
                val (privKey, pubKey) = WireGuardConfigBuilder.generateKeyPair()
                val localOnly = WarpAccountCredentials(
                    privateKey = privKey,
                    publicKey = pubKey,
                    peerPublicKey = WarpAccountCredentials.CLOUDFLARE_WARP_PUBLIC_KEY,
                    addressV4 = "172.16.0.2/32",
                    accountType = "offline_key",
                    registeredAtMillis = System.currentTimeMillis()
                )
                prefsStore.saveCredentials(localOnly)
            }
            val msg = "Не удалось зарегистрировать профиль WARP в Cloudflare API: ${e.localizedMessage ?: "ошибка сети"}"
            _registrationError.value = msg
            Result.failure(IllegalStateException(msg, e))
        } finally {
            _isRegistering.value = false
        }
    }

    suspend fun applyWarpPlusLicense(licenseKey: String): Result<WarpAccountCredentials> =
        withContext(Dispatchers.IO) {
            val cleanKey = licenseKey.trim()
            if (cleanKey.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Введите ключ WARP+"))
            }
            val current = prefsStore.credentialsFlow.first()
            if (current.accountId.isBlank() || current.accessToken.isBlank()) {
                val reg = registerNewWarpProfile()
                if (reg.isFailure) return@withContext reg
            }
            val creds = prefsStore.credentialsFlow.first()
            return@withContext try {
                val authHeader = "Bearer ${creds.accessToken}"
                val updatedAcc = apiService.applyLicense(
                    id = creds.accountId,
                    authorization = authHeader,
                    body = WarpLicenseRequest(cleanKey)
                )
                val refreshed = runCatching {
                    apiService.getDeviceInfo(creds.accountId, authHeader)
                }.getOrNull()

                val isPlus = refreshed?.account?.warpPlus
                    ?: updatedAcc.warpPlus
                    ?: (updatedAcc.accountType == "unlimited")

                val newCreds = creds.copy(
                    accountType = refreshed?.account?.accountType ?: updatedAcc.accountType ?: "unlimited",
                    isWarpPlus = isPlus,
                    licenseKey = cleanKey
                )
                prefsStore.saveCredentials(newCreds)
                Result.success(newCreds)
            } catch (e: Exception) {
                Result.failure(
                    IllegalStateException(
                        "Ошибка активации ключа: ${e.localizedMessage ?: "проверьте ключ и сеть"}",
                        e
                    )
                )
            }
        }

    suspend fun scanAllServers(servers: List<CountryServer>) = coroutineScope {
        _probingIds.value = servers.map { it.id }.toSet()
        servers.map { server ->
            async(Dispatchers.IO) {
                val ping = prober.measurePingMs(server)
                _pings.update { current -> current + (server.id to ping) }
                _probingIds.update { current -> current - server.id }
            }
        }.awaitAll()
    }

    suspend fun scanSingleServer(server: CountryServer): Int? {
        _probingIds.update { it + server.id }
        val ping = prober.measurePingMs(server)
        _pings.update { it + (server.id to ping) }
        _probingIds.update { it - server.id }
        return ping
    }

    suspend fun refreshCloudflareTrace(): CloudflareTraceResult = withContext(Dispatchers.IO) {
        _traceResult.update { it.copy(isLoading = true, errorMessage = null) }
        return@withContext try {
            val raw = apiService.fetchTrace().string()
            val map = raw.lines()
                .mapNotNull { line ->
                    val idx = line.indexOf('=')
                    if (idx > 0) line.substring(0, idx).trim() to line.substring(idx + 1).trim() else null
                }
                .toMap()

            val result = CloudflareTraceResult(
                ip = map["ip"] ?: "—",
                countryCode = map["loc"] ?: "—",
                colo = map["colo"] ?: "—",
                warpStatus = map["warp"] ?: "off",
                protocol = map["http"] ?: "—",
                tls = map["tls"] ?: "—",
                isLoading = false,
                errorMessage = null
            )
            _traceResult.value = result
            result
        } catch (e: Exception) {
            val err = CloudflareTraceResult(
                isLoading = false,
                errorMessage = e.localizedMessage ?: "Нет ответа от cloudflare.com/cdn-cgi/trace"
            )
            _traceResult.value = err
            err
        }
    }
}
