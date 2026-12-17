package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.system.OsConstants
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.MainActivity
import com.example.R
import com.example.WarpApplication
import com.example.data.wireguard.WireGuardSession
import com.example.model.CountryServer
import com.example.model.TunnelConnectionState
import com.example.model.WarpAccountCredentials
import com.example.model.WarpDnsMode
import com.example.model.WarpSettings
import com.example.model.WarpTunnelMode
import com.wireguard.crypto.Key
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.DatagramChannel
import java.util.concurrent.atomic.AtomicLong

class WarpVpnService : VpnService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var tunnelJob: Job? = null
    private var tunInterface: ParcelFileDescriptor? = null
    private var udpChannel: DatagramChannel? = null

    private val rxBytes = AtomicLong(0L)
    private val txBytes = AtomicLong(0L)
    @Volatile
    private var latestHandshakeMillis: Long = 0L
    @Volatile
    private var connectedAtMillis: Long = 0L
    @Volatile
    private var activeServer: CountryServer? = null
    @Volatile
    private var activePort: Int = 2408

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DISCONNECT -> {
                stopTunnelAndService()
                return START_NOT_STICKY
            }
            ACTION_CONNECT -> {
                val app = application as WarpApplication
                val params = app.tunnelManager.pendingStartParams ?: run {
                    stopTunnelAndService()
                    return START_NOT_STICKY
                }
                startTunnel(params.server, params.credentials, params.settings)
                return START_STICKY
            }
            else -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }
    }

    override fun onRevoke() {
        stopTunnelAndService()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopResources()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startTunnel(
        server: CountryServer,
        credentials: WarpAccountCredentials,
        settings: WarpSettings
    ) {
        val tunnelManager = (application as WarpApplication).tunnelManager
        val effectivePort = if (server.isCustom) server.defaultPort else settings.selectedPort
        activeServer = server
        activePort = effectivePort

        val serverTitle = "${server.flagEmoji} ${server.countryNameRu} (${server.cityNameRu})"
        val endpointLabel = "${server.endpointIp}:$effectivePort"
        promoteToForeground(buildNotification(serverTitle, endpointLabel))

        tunnelJob?.cancel()
        stopResources()

        tunnelJob = serviceScope.launch {
            try {
                val privKeyB64 = server.customPrivateKey?.takeIf { it.isNotBlank() }
                    ?: credentials.privateKey
                val pubKeyB64 = credentials.publicKey
                val peerPubKeyB64 = server.customPublicKey?.takeIf { it.isNotBlank() }
                    ?: credentials.peerPublicKey.ifBlank { WarpAccountCredentials.CLOUDFLARE_WARP_PUBLIC_KEY }

                val localPrivKey = Key.fromBase64(privKeyB64)
                val localPubKey = if (server.customPrivateKey.isNullOrBlank() && pubKeyB64.isNotBlank()) {
                    Key.fromBase64(pubKeyB64)
                } else {
                    com.wireguard.crypto.KeyPair(localPrivKey).publicKey
                }
                val peerPubKey = Key.fromBase64(peerPubKeyB64)
                val reserved = if (server.isCustom) {
                    ByteArray(3)
                } else {
                    WireGuardSession.decodeReservedClientId(credentials.clientIdBase64)
                }

                val session = WireGuardSession(
                    localPrivateKey = localPrivKey.bytes,
                    localPublicKey = localPubKey.bytes,
                    peerPublicKey = peerPubKey.bytes,
                    reservedBytes = reserved
                )

                val resolvedAddr = InetAddress.getByName(server.endpointIp)
                val channel = DatagramChannel.open()
                channel.configureBlocking(true)
                protect(channel.socket())
                channel.connect(InetSocketAddress(resolvedAddr, effectivePort))
                udpChannel = channel

                val tun = buildVpnInterface(server, credentials, settings)
                    ?: throw IllegalStateException("Система Android отклонила создание TUN-интерфейса")
                tunInterface = tun

                rxBytes.set(0L)
                txBytes.set(0L)
                latestHandshakeMillis = 0L
                connectedAtMillis = System.currentTimeMillis()

                tunnelManager.publishState(
                    TunnelConnectionState.Connected(
                        server = server,
                        connectedAtMillis = connectedAtMillis,
                        effectivePort = effectivePort
                    )
                )

                var lastSentMac1 = ByteArray(16)

                fun sendInitiation() {
                    val initPacket = session.createInitiationPacket()
                    lastSentMac1 = initPacket.copyOfRange(116, 132)
                    channel.write(ByteBuffer.wrap(initPacket))
                    txBytes.addAndGet(initPacket.size.toLong())
                }

                // 1. Send initial WireGuard handshake + periodic keepalive/rekey
                val keepaliveJob = launch {
                    sendInitiation()
                    var attempts = 0
                    while (isActive && !session.isEstablished && attempts < 4) {
                        delay(1500L)
                        if (!session.isEstablished) {
                            sendInitiation()
                            attempts++
                        }
                    }
                    while (isActive) {
                        delay(25_000L)
                        if (session.isEstablished) {
                            val keepalive = session.encryptDataPacket(ByteArray(0))
                            if (keepalive != null) {
                                runCatching {
                                    channel.write(ByteBuffer.wrap(keepalive))
                                    txBytes.addAndGet(keepalive.size.toLong())
                                }
                            }
                        } else {
                            sendInitiation()
                        }
                    }
                }

                // 2. UDP receive -> decrypt -> write to TUN
                val tunOut = FileOutputStream(tun.fileDescriptor)
                val udpReadJob = launch {
                    val recvBuf = ByteBuffer.allocate(65536)
                    while (isActive) {
                        recvBuf.clear()
                        val read = channel.read(recvBuf)
                        if (read <= 0) continue
                        rxBytes.addAndGet(read.toLong())
                        val packet = ByteArray(read)
                        recvBuf.flip()
                        recvBuf.get(packet)

                        when (packet[0].toInt() and 0xFF) {
                            WireGuardSession.TYPE_RESPONSE -> {
                                if (session.consumeHandshakeResponse(packet)) {
                                    latestHandshakeMillis = System.currentTimeMillis()
                                }
                            }
                            WireGuardSession.TYPE_COOKIE_REPLY -> {
                                if (session.consumeCookieReply(packet, lastSentMac1)) {
                                    sendInitiation()
                                }
                            }
                            WireGuardSession.TYPE_DATA -> {
                                val ipPacket = session.decryptDataPacket(packet)
                                if (ipPacket != null && ipPacket.isNotEmpty()) {
                                    tunOut.write(ipPacket)
                                }
                            }
                        }
                    }
                }

                // 3. TUN read -> encrypt -> send over UDP
                val tunIn = FileInputStream(tun.fileDescriptor)
                val tunReadJob = launch {
                    val buf = ByteArray(settings.mtu.coerceIn(1280, 1420) + 128)
                    while (isActive) {
                        val len = tunIn.read(buf)
                        if (len <= 0) continue
                        if (!session.isEstablished) continue
                        val rawIp = buf.copyOfRange(0, len)
                        val wgPacket = session.encryptDataPacket(rawIp) ?: continue
                        channel.write(ByteBuffer.wrap(wgPacket))
                        txBytes.addAndGet(wgPacket.size.toLong())
                    }
                }

                // 4. Stats telemetry loop
                val statsJob = launch {
                    var prevRx = 0L
                    var prevTx = 0L
                    while (isActive) {
                        delay(1000L)
                        val curRx = rxBytes.get()
                        val curTx = txBytes.get()
                        val rxSpeed = (curRx - prevRx).coerceAtLeast(0L)
                        val txSpeed = (curTx - prevTx).coerceAtLeast(0L)
                        prevRx = curRx
                        prevTx = curTx

                        tunnelManager.publishState(
                            TunnelConnectionState.Connected(
                                server = server,
                                connectedAtMillis = connectedAtMillis,
                                effectivePort = effectivePort,
                                rxBytes = curRx,
                                txBytes = curTx,
                                rxSpeedBps = rxSpeed,
                                txSpeedBps = txSpeed,
                                handshakeEpochMillis = latestHandshakeMillis
                            )
                        )
                    }
                }

                udpReadJob.join()
                keepaliveJob.cancel()
                tunReadJob.cancel()
                statsJob.cancel()
            } catch (_: kotlinx.coroutines.CancellationException) {
                // Normal shutdown
            } catch (e: Exception) {
                tunnelManager.publishState(
                    TunnelConnectionState.Error(
                        "Ошибка туннеля: ${e.localizedMessage ?: e.javaClass.simpleName}"
                    )
                )
                stopSelf()
            }
        }
    }

    private fun buildVpnInterface(
        server: CountryServer,
        credentials: WarpAccountCredentials,
        settings: WarpSettings
    ): ParcelFileDescriptor? {
        val builder = Builder()
            .setSession("WarpGate")
            .setMtu(settings.mtu.coerceIn(1280, 1420))
            .allowFamily(OsConstants.AF_INET)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setMetered(false)
        }

        val addrV4 = server.customAddressV4?.takeIf { it.isNotBlank() }
            ?: credentials.addressV4.ifBlank { "172.16.0.2/32" }
        val (ip4, prefix4) = parseCidr(addrV4, 32)
        builder.addAddress(ip4, prefix4)

        val dnsServers = when {
            !server.customDns.isNullOrBlank() -> server.customDns.split(",").map { it.trim() }
            settings.dnsMode == WarpDnsMode.CUSTOM -> listOf(
                settings.customDnsIp.trim().ifBlank { "1.1.1.1" },
                "1.0.0.1"
            )
            else -> settings.dnsMode.dnsServers
        }.filter { it.isNotBlank() && !it.contains(":") }

        if (dnsServers.isEmpty()) {
            builder.addDnsServer("1.1.1.1")
            builder.addDnsServer("1.0.0.1")
        } else {
            dnsServers.forEach { dns ->
                runCatching { builder.addDnsServer(dns) }
            }
        }

        when (settings.tunnelMode) {
            WarpTunnelMode.DNS_ONLY -> {
                val targetDns = if (dnsServers.isEmpty()) listOf("1.1.1.1", "1.0.0.1") else dnsServers
                targetDns.forEach { dnsIp ->
                    runCatching { builder.addRoute(dnsIp, 32) }
                }
            }
            WarpTunnelMode.FULL_WARP -> {
                if (settings.bypassLan) {
                    NON_LAN_V4_ROUTES.forEach { (net, mask) ->
                        builder.addRoute(net, mask)
                    }
                } else {
                    builder.addRoute("0.0.0.0", 0)
                }
            }
        }

        return builder.establish()
    }

    private fun parseCidr(cidr: String, defaultPrefix: Int): Pair<String, Int> {
        val clean = cidr.trim()
        val parts = clean.split("/")
        val ip = parts.first().trim()
        val prefix = parts.getOrNull(1)?.toIntOrNull() ?: defaultPrefix
        return ip to prefix
    }

    private fun stopTunnelAndService() {
        tunnelJob?.cancel()
        tunnelJob = null
        stopResources()
        (application as? WarpApplication)?.tunnelManager?.publishState(TunnelConnectionState.Disconnected)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun stopResources() {
        runCatching { udpChannel?.close() }
        udpChannel = null
        runCatching { tunInterface?.close() }
        tunInterface = null
    }

    private fun promoteToForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_desc)
                setShowBadge(false)
            }
            manager?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(serverTitle: String, endpoint: String): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val disconnectIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, WarpVpnService::class.java).apply {
                action = ACTION_DISCONNECT
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("WarpGate: $serverTitle")
            .setContentText("WireGuard WARP · $endpoint")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent)
            .addAction(0, getString(R.string.notif_action_disconnect), disconnectIntent)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "warpgate_vpn_channel"
        private const val NOTIFICATION_ID = 4092
        const val ACTION_CONNECT = "com.example.warpgate.ACTION_VPN_CONNECT"
        const val ACTION_DISCONNECT = "com.example.warpgate.ACTION_VPN_DISCONNECT"

        private val NON_LAN_V4_ROUTES = listOf(
            "1.0.0.0" to 8, "2.0.0.0" to 7, "4.0.0.0" to 6, "8.0.0.0" to 7,
            "11.0.0.0" to 8, "12.0.0.0" to 6, "16.0.0.0" to 4, "32.0.0.0" to 3,
            "64.0.0.0" to 2, "128.0.0.0" to 3, "160.0.0.0" to 5, "168.0.0.0" to 6,
            "172.0.0.0" to 12, "172.32.0.0" to 11, "172.64.0.0" to 10, "172.128.0.0" to 9,
            "173.0.0.0" to 8, "174.0.0.0" to 7, "176.0.0.0" to 4, "192.0.0.0" to 9,
            "192.128.0.0" to 11, "192.160.0.0" to 13, "192.169.0.0" to 16,
            "192.170.0.0" to 15, "192.172.0.0" to 14, "192.176.0.0" to 12,
            "192.192.0.0" to 10, "193.0.0.0" to 8, "194.0.0.0" to 7,
            "196.0.0.0" to 6, "200.0.0.0" to 5, "208.0.0.0" to 4
        )

        fun startTunnel(context: Context) {
            val intent = Intent(context, WarpVpnService::class.java).apply {
                action = ACTION_CONNECT
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopTunnel(context: Context) {
            val intent = Intent(context, WarpVpnService::class.java).apply {
                action = ACTION_DISCONNECT
            }
            context.startService(intent)
        }
    }
}
