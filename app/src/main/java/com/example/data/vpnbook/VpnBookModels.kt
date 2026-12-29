package com.example.data.vpnbook

import java.net.URI
import java.util.Locale

data class VpnBookServerInfo(
    val id: String,
    val name: String,
    val hostname: String,
    val countryCode: String,
    val countryNameEn: String,
    val countryNameRu: String,
    val flagEmoji: String
)

data class VpnBookCatalog(
    val servers: List<VpnBookServerInfo>,
    val supportedPorts: List<Int>,
    val turnstileSiteKey: String? = null,
    val fetchedAtMillis: Long = System.currentTimeMillis()
)

data class VpnBookUiState(
    val catalog: VpnBookCatalog? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val selectedPort: Int = DEFAULT_PORT
) {
    val supportedPorts: List<Int>
        get() = catalog?.supportedPorts?.takeIf { it.isNotEmpty() } ?: DEFAULT_PORTS

    companion object {
        const val DEFAULT_PORT = 443
        val DEFAULT_PORTS = listOf(443, 80, 123, 25018)
    }
}

object VpnBookUrlPolicy {
    const val WIREGUARD_PAGE_URL = "https://www.vpnbook.com/ru/freevpn/wireguard-vpn"

    private val PRIMARY_HOSTS = setOf("www.vpnbook.com", "vpnbook.com")
    private val CHALLENGE_HOST_SUFFIX = "challenges.cloudflare.com"

    fun isAllowedTopLevelUrl(rawUrl: String?): Boolean {
        val uri = parseSafeHttpsUri(rawUrl) ?: return false
        val host = uri.host?.lowercase(Locale.ROOT) ?: return false
        return host in PRIMARY_HOSTS
    }

    fun isAllowedSubresourceUrl(rawUrl: String?): Boolean {
        val uri = parseSafeHttpsUri(rawUrl) ?: return false
        val host = uri.host?.lowercase(Locale.ROOT) ?: return false
        return host in PRIMARY_HOSTS ||
            host == CHALLENGE_HOST_SUFFIX ||
            host.endsWith(".$CHALLENGE_HOST_SUFFIX")
    }

    private fun parseSafeHttpsUri(rawUrl: String?): URI? {
        if (rawUrl.isNullOrBlank()) return null
        val trimmed = rawUrl.trim()
        if (trimmed.length > 2048) return null
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        if (!uri.scheme.equals("https", ignoreCase = true)) return null
        if (!uri.rawUserInfo.isNullOrEmpty()) return null
        val host = uri.host ?: return null
        if (host.isBlank() || host.contains("..")) return null
        val port = uri.port
        if (port != -1 && port != 443) return null
        return uri
    }

    fun countryNameRu(code: String, fallbackEn: String): String = when (code.uppercase(Locale.ROOT)) {
        "US" -> "США"
        "CA" -> "Канада"
        "GB", "UK" -> "Великобритания"
        "DE" -> "Германия"
        "FR" -> "Франция"
        "PL" -> "Польша"
        "NL" -> "Нидерланды"
        "CH" -> "Швейцария"
        "SG" -> "Сингапур"
        "JP" -> "Япония"
        else -> fallbackEn.ifBlank { code }
    }

    fun flagEmoji(code: String): String = when (code.uppercase(Locale.ROOT)) {
        "US" -> "🇺🇸"
        "CA" -> "🇨🇦"
        "GB", "UK" -> "🇬🇧"
        "DE" -> "🇩🇪"
        "FR" -> "🇫🇷"
        "PL" -> "🇵🇱"
        "NL" -> "🇳🇱"
        "CH" -> "🇨🇭"
        "SG" -> "🇸🇬"
        "JP" -> "🇯🇵"
        else -> "🌐"
    }
}
