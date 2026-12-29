package com.example.model

import com.squareup.moshi.JsonClass

enum class ServerRegion(val labelRu: String) {
    ALL("Все"),
    WARP_ANYCAST("WARP Anycast"),
    FAVORITES("Избранные"),
    CUSTOM("Мои страны (.conf)")
}

enum class WarpDnsMode(
    val id: String,
    val titleRu: String,
    val subtitleRu: String,
    val dnsServers: List<String>
) {
    STANDARD(
        id = "standard",
        titleRu = "1.1.1.1 Стандарт",
        subtitleRu = "Максимальная скорость резолвинга без фильтрации",
        dnsServers = listOf("1.1.1.1", "1.0.0.1")
    ),
    MALWARE_BLOCK(
        id = "malware",
        titleRu = "1.1.1.2 Защита от угроз",
        subtitleRu = "Блокировка вредоносных доменов и фишинга",
        dnsServers = listOf("1.1.1.2", "1.0.0.2")
    ),
    FAMILY(
        id = "family",
        titleRu = "1.1.1.3 Семейный фильтр",
        subtitleRu = "Защита от угроз + фильтр контента 18+",
        dnsServers = listOf("1.1.1.3", "1.0.0.3")
    ),
    CUSTOM(
        id = "custom",
        titleRu = "Свой DNS",
        subtitleRu = "Указанный вручную DNS-резолвер",
        dnsServers = listOf("9.9.9.9", "1.1.1.1")
    )
}

enum class WarpTunnelMode(
    val id: String,
    val titleRu: String,
    val descriptionRu: String
) {
    FULL_WARP(
        id = "full_warp",
        titleRu = "WARP Туннель",
        descriptionRu = "Весь трафик шифруется через WireGuard"
    ),
    DNS_ONLY(
        id = "dns_only",
        titleRu = "1.1.1.1 DNS",
        descriptionRu = "Шифрование только DNS-запросов (низкая задержка)"
    )
}

@JsonClass(generateAdapter = true)
data class CountryServer(
    val id: String,
    val countryCode: String,
    val flagEmoji: String,
    val countryNameRu: String,
    val cityNameRu: String,
    val iataCode: String,
    val region: ServerRegion,
    val endpointIp: String,
    val defaultPort: Int = 2408,
    val alternateIps: List<String> = emptyList(),
    val isCustom: Boolean = false,
    val customPublicKey: String? = null,
    val customPrivateKey: String? = null,
    val customAddressV4: String? = null,
    val customAddressV6: String? = null,
    val customDns: String? = null,
    val customPresharedKey: String? = null,
    val sourceTag: String? = null,
    val expiresAtMillis: Long? = null,
    val pingMs: Int? = null,
    val isProbing: Boolean = false,
    val loadPercent: Int = 35
)

@JsonClass(generateAdapter = true)
data class WarpAccountCredentials(
    val accountId: String = "",
    val accessToken: String = "",
    val privateKey: String = "",
    val publicKey: String = "",
    val peerPublicKey: String = CLOUDFLARE_WARP_PUBLIC_KEY,
    val addressV4: String = "172.16.0.2/32",
    val addressV6: String = "",
    val clientIdBase64: String = "",
    val accountType: String = "free",
    val isWarpPlus: Boolean = false,
    val licenseKey: String = "",
    val registeredAtMillis: Long = 0L
) {
    val isProvisioned: Boolean
        get() = privateKey.isNotBlank() && publicKey.isNotBlank() && peerPublicKey.isNotBlank()

    val isRegisteredWithCloudflare: Boolean
        get() = isProvisioned && accountId.isNotBlank() && accountType != "offline_key"

    companion object {
        const val CLOUDFLARE_WARP_PUBLIC_KEY = "bmXOC+F1FxEMF9dyiK2H5/1SUtzH0JuVo51h2wPfgyo="
    }
}

sealed interface TunnelConnectionState {
    data object Disconnected : TunnelConnectionState
    data class Connecting(val server: CountryServer) : TunnelConnectionState
    data class Connected(
        val server: CountryServer,
        val connectedAtMillis: Long,
        val effectivePort: Int,
        val rxBytes: Long = 0L,
        val txBytes: Long = 0L,
        val rxSpeedBps: Long = 0L,
        val txSpeedBps: Long = 0L,
        val handshakeEpochMillis: Long = 0L
    ) : TunnelConnectionState
    data class Error(val message: String) : TunnelConnectionState
}

data class CloudflareTraceResult(
    val ip: String = "—",
    val countryCode: String = "—",
    val colo: String = "—",
    val warpStatus: String = "off",
    val protocol: String = "—",
    val tls: String = "—",
    val isLoading: Boolean = false,
    val errorMessage: String? = null
)

data class WarpSettings(
    val selectedServerId: String = AUTO_SERVER_ID,
    val selectedPort: Int = 2408,
    val tunnelMode: WarpTunnelMode = WarpTunnelMode.FULL_WARP,
    val dnsMode: WarpDnsMode = WarpDnsMode.STANDARD,
    val customDnsIp: String = "9.9.9.9",
    val mtu: Int = 1280,
    val bypassLan: Boolean = true,
    val dpiBypass: Boolean = false,
    val autoRefreshVpnBook: Boolean = true,
    val favoriteServerIds: Set<String> = emptySet(),
    val customServers: List<CountryServer> = emptyList()
) {
    companion object {
        const val AUTO_SERVER_ID = "auto_smart_warp"
        val SUPPORTED_WARP_PORTS = listOf(2408, 500, 1701, 4500, 854, 908, 2371, 4198)
    }
}
