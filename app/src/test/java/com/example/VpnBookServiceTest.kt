package com.example

import com.example.data.vpnbook.VpnBookService
import com.example.data.vpnbook.VpnBookUrlPolicy
import com.example.data.warp.WireGuardConfigBuilder
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VpnBookServiceTest {

    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val service = VpnBookService(moshi)

    @Test
    fun parseCatalogFromHtml_extractsEscapedRscServersAndFiltersUnsafeHosts() {
        val sampleHtml = """
            <script>self.__next_f.push([1,"{\"servers\":[
              {\"id\":\"us16\",\"name\":\"US Server 1\",\"hostname\":\"us16.vpnbook.com\",\"countryCode\":\"US\",\"countryName\":\"United States\"},
              {\"id\":\"de20\",\"name\":\"Germany Server 1\",\"hostname\":\"de20.vpnbook.com\",\"countryCode\":\"DE\",\"countryName\":\"Germany\"},
              {\"id\":\"bad1\",\"name\":\"Bad\",\"hostname\":\"vpnbook.com.evil.example\",\"countryCode\":\"XX\",\"countryName\":\"Evil\"},
              {\"id\":\"fr200\",\"name\":\"France Server 1\",\"hostname\":\"fr200.vpnbook.com\",\"countryCode\":\"FR\",\"countryName\":\"France\"}
            ],\"turnstileSiteKey\":\"0x4AAAAAACQ2rPOmG8WoEc0q\"}"])</script>
        """.trimIndent().replace("\n", "")

        val result = service.parseCatalogFromHtml(sampleHtml)
        assertTrue(result.isSuccess)
        val catalog = result.getOrThrow()
        assertEquals(3, catalog.servers.size)
        assertEquals(listOf("us16", "de20", "fr200"), catalog.servers.map { it.id })
        assertEquals("Германия", catalog.servers[1].countryNameRu)
        assertEquals("🇩🇪", catalog.servers[1].flagEmoji)
        assertEquals("0x4AAAAAACQ2rPOmG8WoEc0q", catalog.turnstileSiteKey)
    }

    @Test
    fun urlPolicy_allowsOnlyStrictHttpsVpnBookAndTurnstileSubresources() {
        assertTrue(VpnBookUrlPolicy.isAllowedTopLevelUrl("https://www.vpnbook.com/ru/freevpn/wireguard-vpn"))
        assertTrue(VpnBookUrlPolicy.isAllowedTopLevelUrl("https://vpnbook.com/freevpn/wireguard-vpn"))

        assertFalse(VpnBookUrlPolicy.isAllowedTopLevelUrl("http://www.vpnbook.com/ru/freevpn/wireguard-vpn"))
        assertFalse(VpnBookUrlPolicy.isAllowedTopLevelUrl("https://vpnbook.com.evil.com/ru"))
        assertFalse(VpnBookUrlPolicy.isAllowedTopLevelUrl("https://user@www.vpnbook.com/ru"))
        assertFalse(VpnBookUrlPolicy.isAllowedTopLevelUrl("https://challenges.cloudflare.com/turnstile/v0/api.js"))
        assertFalse(VpnBookUrlPolicy.isAllowedTopLevelUrl("javascript:alert(1)"))
        assertFalse(VpnBookUrlPolicy.isAllowedTopLevelUrl("file:///etc/passwd"))
        assertFalse(VpnBookUrlPolicy.isAllowedTopLevelUrl("https://www.vpnbook.com:8443/ru"))

        assertTrue(VpnBookUrlPolicy.isAllowedSubresourceUrl("https://challenges.cloudflare.com/turnstile/v0/api.js"))
        assertFalse(VpnBookUrlPolicy.isAllowedSubresourceUrl("http://challenges.cloudflare.com/turnstile/v0/api.js"))
        assertFalse(VpnBookUrlPolicy.isAllowedSubresourceUrl("https://evil.example/a.js"))
    }

    @Test
    fun parseCustomConfToServer_vpnBookInfersCountryAndPreservesPresharedKey() {
        val (priv, pub) = WireGuardConfigBuilder.generateKeyPair()
        val (_, psk) = WireGuardConfigBuilder.generateKeyPair()
        val conf = """
            [Interface]
            PrivateKey = $priv
            Address = 10.7.0.5/32
            DNS = 1.1.1.1

            [Peer]
            PublicKey = $pub
            PresharedKey = $psk
            Endpoint = de20.vpnbook.com:443
            AllowedIPs = 0.0.0.0/0
        """.trimIndent()

        assertTrue(WireGuardConfigBuilder.looksLikeWireGuardConf(conf))

        val parsed = WireGuardConfigBuilder.parseCustomConfToServer(confText = conf)
        assertTrue(parsed.isSuccess)
        val server = parsed.getOrThrow()
        assertEquals("DE", server.countryCode)
        assertEquals("Германия", server.countryNameRu)
        assertEquals("🇩🇪", server.flagEmoji)
        assertEquals("de20.vpnbook.com", server.endpointIp)
        assertEquals(443, server.defaultPort)
        assertEquals(psk, server.customPresharedKey)
        assertEquals(WireGuardConfigBuilder.SOURCE_VPNBOOK, server.sourceTag)
        assertNotNull(server.expiresAtMillis)
        assertTrue((server.expiresAtMillis ?: 0L) > System.currentTimeMillis())
    }

    @Test
    fun parseCustomConfToServer_rejectsInvalidPortAndOversizedPayload() {
        val badPort = """
            [Interface]
            Address = 10.7.0.5/32
            [Peer]
            Endpoint = de20.vpnbook.com:99999
        """.trimIndent()
        assertTrue(WireGuardConfigBuilder.parseCustomConfToServer(badPort).isFailure)

        val oversized = "A".repeat(40_000)
        assertFalse(WireGuardConfigBuilder.looksLikeWireGuardConf(oversized))
        assertTrue(WireGuardConfigBuilder.parseCustomConfToServer(oversized).isFailure)
    }
}
