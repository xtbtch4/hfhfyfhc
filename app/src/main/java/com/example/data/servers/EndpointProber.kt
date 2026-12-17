package com.example.data.servers

import com.example.model.CountryServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

class EndpointProber {

    /**
     * Measures real TCP connect RTT to a WARP/WireGuard endpoint.
     * For built-in Cloudflare edge IPs, port 443 responds reliably to TCP SYN/ACK
     * without requiring root ICMP permissions. For custom nodes, tries the node's
     * configured port or falls back to 443/80/22 reachability.
     */
    suspend fun measurePingMs(server: CountryServer, timeoutMs: Int = 2000): Int? =
        withContext(Dispatchers.IO) {
            val portsToTry = if (server.isCustom) {
                listOf(server.defaultPort, 443, 80, 22).distinct()
            } else {
                listOf(443, 80)
            }

            for (port in portsToTry) {
                val rtt = probeTcpPort(server.endpointIp, port, timeoutMs)
                if (rtt != null) return@withContext rtt
            }
            null
        }

    private fun probeTcpPort(host: String, port: Int, timeoutMs: Int): Int? {
        return try {
            val startNs = System.nanoTime()
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), timeoutMs)
            }
            val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).toInt()
            elapsedMs.coerceAtLeast(1)
        } catch (_: Exception) {
            null
        }
    }
}
