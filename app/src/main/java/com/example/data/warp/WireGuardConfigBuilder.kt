package com.example.data.warp

import com.example.model.CountryServer
import com.example.model.ServerRegion
import com.example.model.WarpAccountCredentials
import com.example.model.WarpDnsMode
import com.example.model.WarpSettings
import com.example.model.WarpTunnelMode
import com.wireguard.config.Config
import com.wireguard.crypto.KeyPair
import java.io.BufferedReader
import java.io.StringReader
import java.util.UUID

object WireGuardConfigBuilder {

    fun generateKeyPair(): Pair<String, String> {
        val pair = KeyPair()
        return pair.privateKey.toBase64() to pair.publicKey.toBase64()
    }

    fun buildConfigText(
        credentials: WarpAccountCredentials,
        server: CountryServer,
        settings: WarpSettings
    ): String {
        val privateKey = server.customPrivateKey?.takeIf { it.isNotBlank() }
            ?: credentials.privateKey
        val addressV4 = server.customAddressV4?.takeIf { it.isNotBlank() }
            ?: credentials.addressV4.ifBlank { "172.16.0.2/32" }
        val addressV6 = server.customAddressV6?.takeIf { it.isNotBlank() }
            ?: credentials.addressV6
        val peerPublicKey = server.customPublicKey?.takeIf { it.isNotBlank() }
            ?: credentials.peerPublicKey.ifBlank { WarpAccountCredentials.CLOUDFLARE_WARP_PUBLIC_KEY }

        val effectivePort = if (server.isCustom) server.defaultPort else settings.selectedPort
        val endpoint = "${server.endpointIp}:$effectivePort"

        val dnsList = when {
            !server.customDns.isNullOrBlank() -> server.customDns
            settings.dnsMode == WarpDnsMode.CUSTOM -> {
                val custom = settings.customDnsIp.trim().ifBlank { "1.1.1.1" }
                "$custom, 1.0.0.1"
            }
            else -> settings.dnsMode.dnsServers.joinToString(", ")
        }

        val addresses = buildList {
            add(ensureCidr(addressV4, "/32"))
            if (addressV6.isNotBlank()) {
                add(ensureCidr(addressV6, "/128"))
            }
        }.joinToString(", ")

        val allowedIps = when (settings.tunnelMode) {
            WarpTunnelMode.DNS_ONLY -> {
                val dnsCidrs = dnsList.split(",")
                    .map { it.trim() }
                    .filter { it.isNotBlank() && !it.contains(":") }
                    .map { "${it.substringBefore("/")}/32" }
                if (dnsCidrs.isEmpty()) "1.1.1.1/32, 1.0.0.1/32" else dnsCidrs.joinToString(", ")
            }
            WarpTunnelMode.FULL_WARP -> {
                if (settings.bypassLan) {
                    NON_LAN_V4_CIDRS
                } else {
                    "0.0.0.0/0, ::/0"
                }
            }
        }

        return buildString {
            appendLine("[Interface]")
            appendLine("PrivateKey = $privateKey")
            appendLine("Address = $addresses")
            appendLine("DNS = $dnsList")
            appendLine("MTU = ${settings.mtu.coerceIn(1280, 1420)}")
            appendLine()
            appendLine("[Peer]")
            appendLine("PublicKey = $peerPublicKey")
            appendLine("AllowedIPs = $allowedIps")
            appendLine("Endpoint = $endpoint")
            appendLine("PersistentKeepalive = 25")
        }
    }

    fun parseToWireGuardConfig(configText: String): Config {
        return Config.parse(BufferedReader(StringReader(configText)))
    }

    fun parseCustomConfToServer(
        confText: String,
        countryNameRu: String,
        cityNameRu: String,
        flagEmoji: String,
        countryCode: String
    ): Result<CountryServer> = runCatching {
        val lines = confText.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        var privateKey = ""
        var addressV4 = ""
        var addressV6 = ""
        var dns = ""
        var publicKey = ""
        var endpoint = ""

        var section = ""
        for (line in lines) {
            when {
                line.equals("[Interface]", ignoreCase = true) -> section = "interface"
                line.equals("[Peer]", ignoreCase = true) -> section = "peer"
                line.contains("=") -> {
                    val key = line.substringBefore("=").trim().lowercase()
                    val value = line.substringAfter("=").trim()
                    if (section == "interface") {
                        when (key) {
                            "privatekey" -> privateKey = value
                            "address" -> {
                                val parts = value.split(",").map { it.trim() }
                                addressV4 = parts.firstOrNull { !it.contains(":") }.orEmpty()
                                addressV6 = parts.firstOrNull { it.contains(":") }.orEmpty()
                            }
                            "dns" -> dns = value
                        }
                    } else if (section == "peer") {
                        when (key) {
                            "publickey" -> publicKey = value
                            "endpoint" -> endpoint = value
                        }
                    }
                }
            }
        }

        require(endpoint.contains(":")) { "Не найден Endpoint формата IP:Порт" }
        val endpointIp = endpoint.substringBeforeLast(":").removeSurrounding("[", "]").trim()
        val port = endpoint.substringAfterLast(":").trim().toIntOrNull()
            ?: throw IllegalArgumentException("Некорректный порт в Endpoint")
        require(endpointIp.isNotBlank()) { "Пустой IP/хост Endpoint" }

        // Validate config syntax using WireGuard Config.parse if privateKey & publicKey are present
        if (privateKey.isNotBlank() && publicKey.isNotBlank()) {
            parseToWireGuardConfig(confText)
        }

        val normalizedCode = countryCode.trim().uppercase().ifBlank { "WG" }.take(2)
        CountryServer(
            id = "custom_${UUID.randomUUID().toString().take(8)}",
            countryCode = normalizedCode,
            flagEmoji = flagEmoji.ifBlank { "🌐" },
            countryNameRu = countryNameRu.trim().ifBlank { "Пользовательский" },
            cityNameRu = cityNameRu.trim().ifBlank { endpointIp },
            iataCode = normalizedCode.ifBlank { "WG" },
            region = ServerRegion.CUSTOM,
            endpointIp = endpointIp,
            defaultPort = port,
            isCustom = true,
            customPublicKey = publicKey.ifBlank { null },
            customPrivateKey = privateKey.ifBlank { null },
            customAddressV4 = addressV4.ifBlank { null },
            customAddressV6 = addressV6.ifBlank { null },
            customDns = dns.ifBlank { null },
            loadPercent = 15
        )
    }

    private fun ensureCidr(ip: String, defaultSuffix: String): String {
        val clean = ip.trim()
        return if (clean.contains("/")) clean else "$clean$defaultSuffix"
    }

    // Excludes RFC1918 (10/8, 172.16/12, 192.168/16), 127/8, 169.254/16, 224/4+ from IPv4 routing
    private const val NON_LAN_V4_CIDRS =
        "1.0.0.0/8, 2.0.0.0/7, 4.0.0.0/6, 8.0.0.0/7, 11.0.0.0/8, 12.0.0.0/6, " +
            "16.0.0.0/4, 32.0.0.0/3, 64.0.0.0/2, 128.0.0.0/3, 160.0.0.0/5, 168.0.0.0/6, " +
            "172.0.0.0/12, 172.32.0.0/11, 172.64.0.0/10, 172.128.0.0/9, 173.0.0.0/8, " +
            "174.0.0.0/7, 176.0.0.0/4, 192.0.0.0/9, 192.128.0.0/11, 192.160.0.0/13, " +
            "192.169.0.0/16, 192.170.0.0/15, 192.172.0.0/14, 192.176.0.0/12, 192.192.0.0/10, " +
            "193.0.0.0/8, 194.0.0.0/7, 196.0.0.0/6, 200.0.0.0/5, 208.0.0.0/4"
}
