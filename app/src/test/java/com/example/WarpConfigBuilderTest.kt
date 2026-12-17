package com.example

import com.example.data.servers.ServerCatalog
import com.example.data.warp.WireGuardConfigBuilder
import com.example.model.WarpAccountCredentials
import com.example.model.WarpDnsMode
import com.example.model.WarpSettings
import com.example.model.WarpTunnelMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WarpConfigBuilderTest {

    @Test
    fun buildConfigText_generatesValidFullWarpConfig() {
        val (priv, pub) = WireGuardConfigBuilder.generateKeyPair()
        val creds = WarpAccountCredentials(
            privateKey = priv,
            publicKey = pub,
            addressV4 = "172.16.0.2/32",
            addressV6 = "2606:4700:110::2/128"
        )
        val server = ServerCatalog.builtInServers().first { it.countryCode == "DE" }
        val settings = WarpSettings(
            selectedPort = 2408,
            tunnelMode = WarpTunnelMode.FULL_WARP,
            dnsMode = WarpDnsMode.MALWARE_BLOCK,
            mtu = 1280,
            bypassLan = false
        )

        val conf = WireGuardConfigBuilder.buildConfigText(creds, server, settings)
        assertTrue(conf.contains("PrivateKey = $priv"))
        assertTrue(conf.contains("DNS = 1.1.1.2, 1.0.0.2"))
        assertTrue(conf.contains("Endpoint = ${server.endpointIp}:2408"))
        assertTrue(conf.contains("AllowedIPs = 0.0.0.0/0, ::/0"))

        val parsed = WireGuardConfigBuilder.parseToWireGuardConfig(conf)
        assertEquals(1280, parsed.`interface`.mtu.get())
    }

    @Test
    fun buildConfigText_dnsOnlyModeLimitsAllowedIps() {
        val (priv, pub) = WireGuardConfigBuilder.generateKeyPair()
        val creds = WarpAccountCredentials(privateKey = priv, publicKey = pub)
        val server = ServerCatalog.builtInServers().first { it.countryCode == "NL" }
        val settings = WarpSettings(
            selectedPort = 4500,
            tunnelMode = WarpTunnelMode.DNS_ONLY,
            dnsMode = WarpDnsMode.STANDARD
        )

        val conf = WireGuardConfigBuilder.buildConfigText(creds, server, settings)
        assertTrue(conf.contains("AllowedIPs = 1.1.1.1/32, 1.0.0.1/32"))
        assertTrue(conf.contains("Endpoint = ${server.endpointIp}:4500"))
    }

    @Test
    fun parseCustomConfToServer_extractsEndpointAndKeys() {
        val (priv, pub) = WireGuardConfigBuilder.generateKeyPair()
        val sampleConf = """
            [Interface]
            PrivateKey = $priv
            Address = 10.66.66.2/32
            DNS = 1.1.1.1

            [Peer]
            PublicKey = $pub
            Endpoint = 185.220.101.1:51820
            AllowedIPs = 0.0.0.0/0
        """.trimIndent()

        val result = WireGuardConfigBuilder.parseCustomConfToServer(
            confText = sampleConf,
            countryNameRu = "Финляндия",
            cityNameRu = "Хельсинки",
            flagEmoji = "🇫🇮",
            countryCode = "FI"
        )
        assertTrue(result.isSuccess)
        val server = result.getOrThrow()
        assertEquals("185.220.101.1", server.endpointIp)
        assertEquals(51820, server.defaultPort)
        assertEquals(pub, server.customPublicKey)
        assertEquals(priv, server.customPrivateKey)
        assertTrue(server.isCustom)
    }
}
