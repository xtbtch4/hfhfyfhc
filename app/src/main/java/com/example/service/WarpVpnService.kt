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
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.DatagramChannel
import java.nio.channels.SelectionKey
import java.nio.channels.Selector
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

class WarpVpnService : VpnService() {

    private class TunnelResources {
        val isStopping = AtomicBoolean(false)
        private val closed = AtomicBoolean(false)
        private val udpRef = AtomicReference<DatagramChannel?>(null)
        private val tunRef = AtomicReference<ParcelFileDescriptor?>(null)
        private val selectorRef = AtomicReference<Selector?>(null)
        private val writeLock = Any()

        fun setUdp(channel: DatagramChannel?) {
            val prev = udpRef.getAndSet(channel)
            if (prev != null && prev !== channel) {
                runCatching { prev.close() }
            }
            if (isStopping.get() && channel != null) {
                runCatching { channel.close() }
                udpRef.compareAndSet(channel, null)
            }
        }

        fun setSelector(selector: Selector?) {
            val prev = selectorRef.getAndSet(selector)
            if (prev != null && prev !== selector) {
                runCatching {
                    prev.wakeup()
                    prev.close()
                }
            }
            if (isStopping.get() && selector != null) {
                runCatching {
                    selector.wakeup()
                    selector.close()
                }
                selectorRef.compareAndSet(selector, null)
            }
        }

        fun setTun(tun: ParcelFileDescriptor?) {
            val prev = tunRef.getAndSet(tun)
            if (prev != null && prev !== tun) {
                runCatching { prev.close() }
            }
            if (isStopping.get() && tun != null) {
                runCatching { tun.close() }
                tunRef.compareAndSet(tun, null)
            }
        }

        fun writeUdp(channel: DatagramChannel, data: ByteArray): Int {
            if (isStopping.get() || !channel.isOpen) return 0
            return synchronized(writeLock) {
                if (isStopping.get() || !channel.isOpen) {
                    0
                } else {
                    channel.write(ByteBuffer.wrap(data))
                }
            }
        }

        fun markStoppingAndWake() {
            isStopping.set(true)
            runCatching { selectorRef.get()?.wakeup() }
        }

        fun closeSafely() {
            isStopping.set(true)
            if (!closed.compareAndSet(false, true)) return
            val sel = selectorRef.getAndSet(null)
            val ch = udpRef.getAndSet(null)
            val tun = tunRef.getAndSet(null)
            runCatching { sel?.wakeup() }
            runCatching { sel?.close() }
            runCatching { ch?.close() }
            runCatching { tun?.close() }
        }
    }

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        if (throwable !is CancellationException) {
            Log.w(TAG, "Suppressed background tunnel exception", throwable)
            if (activeResourcesRef.get()?.isStopping?.get() != true) {
                (application as? WarpApplication)?.tunnelManager?.publishState(
                    TunnelConnectionState.Error(
                        "Ошибка туннеля: ${throwable.localizedMessage ?: throwable.javaClass.simpleName}"
                    )
                )
            }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)
    private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)
    private val rng = SecureRandom()

    private val activeJobRef = AtomicReference<Job?>(null)
    private val activeResourcesRef = AtomicReference<TunnelResources?>(null)

    private val rxBytes = AtomicLong(0L)
    private val txBytes = AtomicLong(0L)
    @Volatile
    private var latestHandshakeMillis: Long = 0L
    @Volatile
    private var connectedAtMillis: Long = 0L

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
                stopTunnelAndService()
                return START_NOT_STICKY
            }
        }
    }

    override fun onRevoke() {
        stopTunnelAndService()
        super.onRevoke()
    }

    override fun onDestroy() {
        releaseActiveResourcesAsync()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startTunnel(
        server: CountryServer,
        credentials: WarpAccountCredentials,
        settings: WarpSettings
    ) {
        val tunnelManager = (application as WarpApplication).tunnelManager
        val initialPort = if (server.isCustom) server.defaultPort else settings.selectedPort
        val serverTitle = "${server.flagEmoji} ${server.countryNameRu} (${server.cityNameRu})"

        runCatching {
            promoteToForeground(
                buildNotification(
                    title = "WarpGate: $serverTitle",
                    text = "Подключение к ${server.endpointIp}:$initialPort..."
                )
            )
        }

        releaseActiveResourcesAsync()
        val resources = TunnelResources()
        activeResourcesRef.set(resources)

        val job = serviceScope.launch {
            var hasPublishedTerminalError = false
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
                val presharedKeyBytes = server.customPresharedKey
                    ?.takeIf { it.isNotBlank() }
                    ?.let { Key.fromBase64(it).bytes }
                    ?: ByteArray(32)

                val initialSession = WireGuardSession(
                    localPrivateKey = localPrivKey.bytes,
                    localPublicKey = localPubKey.bytes,
                    peerPublicKey = peerPubKey.bytes,
                    reservedBytes = ByteArray(3),
                    presharedKey = presharedKeyBytes
                )

                val candidateIps = if (server.isCustom) {
                    listOf(server.endpointIp)
                } else {
                    (listOf(server.endpointIp) + server.alternateIps).distinct()
                }
                val primaryPorts = if (server.isCustom) {
                    listOf(server.defaultPort)
                } else {
                    (listOf(settings.selectedPort) + listOf(2408, 4500, 500, 1701, 854, 908))
                        .distinct()
                        .take(5)
                }
                val alternatePorts = (listOf(settings.selectedPort) + listOf(2408, 4500, 500)).distinct()

                var connectedChannel: DatagramChannel? = null
                var effectivePort = initialPort
                var effectiveIp = server.endpointIp
                val lastSentMac1Ref = AtomicReference(ByteArray(16))

                val passes = if (settings.dpiBypass && !server.isCustom) {
                    listOf(false, true)
                } else {
                    listOf(false)
                }

                // Phase 1: Complete WireGuard Noise_IKpsk2 handshake BEFORE creating TUN
                outer@ for (useDpiPadding in passes) {
                    for ((ipIdx, ipHost) in candidateIps.withIndex()) {
                        if (!isActive || resources.isStopping.get()) break@outer
                        if (useDpiPadding && ipIdx > 1) break
                        val resolvedAddr = runCatching { InetAddress.getByName(ipHost) }.getOrNull() ?: continue
                        val portsForIp = if (ipIdx == 0) primaryPorts else alternatePorts
                        val perPortTimeout = when {
                            server.isCustom -> 3500L
                            ipIdx == 0 -> 1500L
                            else -> 1200L
                        }

                        for (port in portsForIp) {
                            if (!isActive || resources.isStopping.get()) break@outer
                            val ch = DatagramChannel.open()
                            ch.configureBlocking(false)
                            protect(ch.socket())
                            ch.connect(InetSocketAddress(resolvedAddr, port))
                            resources.setUdp(ch)

                            if (useDpiPadding) {
                                sendDpiPaddingPackets(ch)
                            }

                            val handshakeOk = performHandshakeWithTimeout(
                                channel = ch,
                                session = initialSession,
                                timeoutMs = perPortTimeout,
                                resources = resources,
                                onMac1 = { mac1 -> lastSentMac1Ref.set(mac1) }
                            )

                            if (handshakeOk && !resources.isStopping.get()) {
                                connectedChannel = ch
                                effectivePort = port
                                effectiveIp = ipHost
                                break@outer
                            } else {
                                resources.setUdp(null)
                            }
                        }
                    }
                }

                if (!isActive || resources.isStopping.get()) {
                    return@launch
                }

                if (connectedChannel == null || !initialSession.isEstablished) {
                    if (activeResourcesRef.get() === resources && !resources.isStopping.get()) {
                        hasPublishedTerminalError = true
                        tunnelManager.publishState(
                            TunnelConnectionState.Error(
                                "Сервер ${server.endpointIp} не ответил на рукопожатие WireGuard. Проверьте сеть, смените порт или добавьте свой WG-конфиг."
                            )
                        )
                        stopForegroundAndSelfIfActive(resources)
                    }
                    return@launch
                }

                // Keep UDP channel non-blocking and driven by Selector so disconnect always wakes cleanly
                connectedChannel.configureBlocking(false)
                protect(connectedChannel.socket())
                val readSelector = Selector.open()
                connectedChannel.register(readSelector, SelectionKey.OP_READ)
                resources.setSelector(readSelector)

                // Phase 2: Establish TUN interface ONLY after handshake succeeded
                val tun = buildVpnInterface(server, credentials, settings)
                    ?: throw IllegalStateException("Система Android отклонила создание TUN-интерфейса")
                if (!isActive || resources.isStopping.get()) {
                    runCatching { tun.close() }
                    return@launch
                }
                resources.setTun(tun)
                protect(connectedChannel.socket())

                rxBytes.set(0L)
                txBytes.set(0L)
                latestHandshakeMillis = System.currentTimeMillis()
                connectedAtMillis = latestHandshakeMillis

                val activeSessionRef = AtomicReference(initialSession)
                val previousSessionRef = AtomicReference<WireGuardSession?>(null)
                val pendingRekeyRef = AtomicReference<WireGuardSession?>(null)

                runCatching {
                    promoteToForeground(
                        buildNotification(
                            title = "WarpGate: $serverTitle",
                            text = "WireGuard WARP · $effectiveIp:$effectivePort"
                        )
                    )
                }

                tunnelManager.publishState(
                    TunnelConnectionState.Connected(
                        server = server,
                        connectedAtMillis = connectedAtMillis,
                        effectivePort = effectivePort,
                        handshakeEpochMillis = latestHandshakeMillis
                    )
                )

                val tunOut = FileOutputStream(tun.fileDescriptor)
                val tunIn = FileInputStream(tun.fileDescriptor)

                supervisorScope {
                    // Keepalive (25s) + Rekey (120s) loop
                    val keepaliveJob = launch {
                        try {
                            while (isActive && !resources.isStopping.get()) {
                                delay(25_000L)
                                if (!isActive || resources.isStopping.get()) break
                                val cur = activeSessionRef.get()
                                if (cur.isEstablished) {
                                    val keepalive = cur.encryptDataPacket(ByteArray(0))
                                    if (keepalive != null) {
                                        runCatching {
                                            val written = resources.writeUdp(connectedChannel, keepalive)
                                            if (written > 0) txBytes.addAndGet(written.toLong())
                                        }
                                    }
                                }
                                if (System.currentTimeMillis() - latestHandshakeMillis >= 120_000L && pendingRekeyRef.get() == null) {
                                    val rekey = WireGuardSession(
                                        localPrivateKey = localPrivKey.bytes,
                                        localPublicKey = localPubKey.bytes,
                                        peerPublicKey = peerPubKey.bytes,
                                        reservedBytes = ByteArray(3),
                                        presharedKey = presharedKeyBytes
                                    )
                                    if (pendingRekeyRef.compareAndSet(null, rekey)) {
                                        val initPacket = rekey.createInitiationPacket()
                                        lastSentMac1Ref.set(initPacket.copyOfRange(116, 132))
                                        runCatching {
                                            val written = resources.writeUdp(connectedChannel, initPacket)
                                            if (written > 0) txBytes.addAndGet(written.toLong())
                                        }
                                    }
                                }
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            if (!resources.isStopping.get()) {
                                Log.w(TAG, "Keepalive loop error", e)
                            }
                        }
                    }

                    // TUN read -> encrypt -> send over UDP
                    val tunReadJob = launch {
                        val buf = ByteArray(settings.mtu.coerceIn(1280, 1420) + 128)
                        try {
                            while (isActive && !resources.isStopping.get()) {
                                val len = tunIn.read(buf)
                                if (len <= 0) {
                                    if (resources.isStopping.get() || !isActive) break
                                    continue
                                }
                                val rawIp = buf.copyOfRange(0, len)
                                val wgPacket = activeSessionRef.get().encryptDataPacket(rawIp) ?: continue
                                val written = resources.writeUdp(connectedChannel, wgPacket)
                                if (written > 0) {
                                    txBytes.addAndGet(written.toLong())
                                }
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: IOException) {
                            if (!resources.isStopping.get() && isActive) {
                                Log.w(TAG, "TUN read loop stopped on IO error", e)
                            }
                        } catch (e: Exception) {
                            if (!resources.isStopping.get() && isActive) {
                                Log.w(TAG, "TUN read loop stopped", e)
                            }
                        }
                    }

                    // Telemetry stats loop
                    val statsJob = launch {
                        var prevRx = 0L
                        var prevTx = 0L
                        try {
                            while (isActive && !resources.isStopping.get()) {
                                delay(1000L)
                                if (!isActive || resources.isStopping.get()) break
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
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            if (!resources.isStopping.get()) {
                                Log.w(TAG, "Stats loop error", e)
                            }
                        }
                    }

                    // UDP receive (non-blocking Selector) -> decrypt -> write to TUN
                    val recvBuf = ByteBuffer.allocate(65536)
                    try {
                        while (isActive && !resources.isStopping.get() && readSelector.isOpen && connectedChannel.isOpen) {
                            val ready = readSelector.select(500L)
                            if (!isActive || resources.isStopping.get()) break
                            if (ready <= 0) continue
                            readSelector.selectedKeys().clear()

                            while (isActive && !resources.isStopping.get() && connectedChannel.isOpen) {
                                recvBuf.clear()
                                val read = connectedChannel.read(recvBuf)
                                if (read <= 0) break
                                rxBytes.addAndGet(read.toLong())
                                val packet = ByteArray(read)
                                recvBuf.flip()
                                recvBuf.get(packet)

                                when (packet[0].toInt() and 0xFF) {
                                    WireGuardSession.TYPE_RESPONSE -> {
                                        val rekey = pendingRekeyRef.get()
                                        val current = activeSessionRef.get()
                                        if (rekey != null && rekey.consumeHandshakeResponse(packet)) {
                                            previousSessionRef.set(current)
                                            activeSessionRef.set(rekey)
                                            pendingRekeyRef.set(null)
                                            latestHandshakeMillis = System.currentTimeMillis()
                                        } else if (current.consumeHandshakeResponse(packet)) {
                                            latestHandshakeMillis = System.currentTimeMillis()
                                        }
                                    }
                                    WireGuardSession.TYPE_COOKIE_REPLY -> {
                                        val target = pendingRekeyRef.get() ?: activeSessionRef.get()
                                        if (target.consumeCookieReply(packet, lastSentMac1Ref.get())) {
                                            val initPacket = target.createInitiationPacket()
                                            lastSentMac1Ref.set(initPacket.copyOfRange(116, 132))
                                            val written = resources.writeUdp(connectedChannel, initPacket)
                                            if (written > 0) txBytes.addAndGet(written.toLong())
                                        }
                                    }
                                    WireGuardSession.TYPE_DATA -> {
                                        val ipPacket = activeSessionRef.get().decryptDataPacket(packet)
                                            ?: previousSessionRef.get()?.decryptDataPacket(packet)
                                        if (ipPacket != null && ipPacket.isNotEmpty() && !resources.isStopping.get()) {
                                            tunOut.write(ipPacket)
                                        }
                                    }
                                }
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: IOException) {
                        if (!resources.isStopping.get() && isActive) {
                            Log.w(TAG, "UDP receive loop stopped on IO error", e)
                        }
                    } catch (e: Exception) {
                        if (!resources.isStopping.get() && isActive) {
                            Log.w(TAG, "UDP receive loop stopped", e)
                        }
                    } finally {
                        resources.closeSafely()
                        keepaliveJob.cancel()
                        tunReadJob.cancel()
                        statsJob.cancel()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!resources.isStopping.get() && activeResourcesRef.get() === resources) {
                    hasPublishedTerminalError = true
                    tunnelManager.publishState(
                        TunnelConnectionState.Error(
                            "Ошибка туннеля: ${e.localizedMessage ?: e.javaClass.simpleName}"
                        )
                    )
                    stopForegroundAndSelfIfActive(resources)
                }
            } finally {
                resources.closeSafely()
                if (activeResourcesRef.compareAndSet(resources, null)) {
                    activeJobRef.set(null)
                    if (!hasPublishedTerminalError) {
                        tunnelManager.publishState(TunnelConnectionState.Disconnected)
                    }
                    runCatching {
                        ServiceCompat.stopForeground(this@WarpVpnService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    }
                    runCatching { stopSelf() }
                }
            }
        }
        activeJobRef.set(job)
    }

    private fun sendDpiPaddingPackets(channel: DatagramChannel) {
        val sizes = intArrayOf(48, 67, 89)
        for (size in sizes) {
            runCatching {
                val junk = ByteArray(size)
                rng.nextBytes(junk)
                // Avoid WireGuard type bytes 1..4 in first byte
                junk[0] = ((rng.nextInt(200) + 16) and 0xFF).toByte()
                channel.write(ByteBuffer.wrap(junk))
            }
        }
    }

    private suspend fun performHandshakeWithTimeout(
        channel: DatagramChannel,
        session: WireGuardSession,
        timeoutMs: Long,
        resources: TunnelResources,
        onMac1: (ByteArray) -> Unit
    ): Boolean {
        val selector = runCatching { Selector.open() }.getOrNull() ?: return false
        resources.setSelector(selector)
        return try {
            channel.register(selector, SelectionKey.OP_READ)
            val initPacket = session.createInitiationPacket()
            onMac1(initPacket.copyOfRange(116, 132))
            resources.writeUdp(channel, initPacket)

            val deadline = System.currentTimeMillis() + timeoutMs
            var resent = false
            val recvBuf = ByteBuffer.allocate(2048)

            while (System.currentTimeMillis() < deadline && !resources.isStopping.get() && selector.isOpen) {
                val remaining = (deadline - System.currentTimeMillis()).coerceAtLeast(50L)
                if (!resent && remaining < timeoutMs / 2) {
                    resources.writeUdp(channel, initPacket)
                    resent = true
                }
                val ready = selector.select(minOf(remaining, 250L))
                if (resources.isStopping.get()) return false
                if (ready > 0) {
                    selector.selectedKeys().clear()
                    recvBuf.clear()
                    val n = channel.read(recvBuf)
                    if (n > 0) {
                        val resp = ByteArray(n)
                        recvBuf.flip()
                        recvBuf.get(resp)
                        when (resp[0].toInt() and 0xFF) {
                            WireGuardSession.TYPE_RESPONSE -> {
                                if (session.consumeHandshakeResponse(resp)) return true
                            }
                            WireGuardSession.TYPE_COOKIE_REPLY -> {
                                if (session.consumeCookieReply(resp, initPacket.copyOfRange(116, 132))) {
                                    val withMac2 = session.createInitiationPacket()
                                    onMac1(withMac2.copyOfRange(116, 132))
                                    resources.writeUdp(channel, withMac2)
                                }
                            }
                        }
                    }
                }
            }
            false
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        } finally {
            resources.setSelector(null)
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

        val hasV6Address = !server.isCustom && credentials.addressV6.isNotBlank()
        if (hasV6Address) {
            val (ip6, prefix6) = parseCidr(credentials.addressV6, 128)
            runCatching {
                builder.allowFamily(OsConstants.AF_INET6)
                builder.addAddress(ip6, prefix6)
            }
        }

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
                if (hasV6Address) {
                    runCatching { builder.addRoute("::", 0) }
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
        releaseActiveResourcesAsync()
        (application as? WarpApplication)?.tunnelManager?.publishState(TunnelConnectionState.Disconnected)
        runCatching {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
        runCatching { stopSelf() }
    }

    private fun stopForegroundAndSelfIfActive(resources: TunnelResources) {
        if (activeResourcesRef.get() === resources) {
            runCatching {
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            }
            runCatching { stopSelf() }
        }
    }

    private fun releaseActiveResourcesAsync() {
        val prevResources = activeResourcesRef.getAndSet(null)
        val prevJob = activeJobRef.getAndSet(null)
        prevResources?.markStoppingAndWake()
        prevJob?.cancel()
        if (prevResources != null) {
            cleanupScope.launch {
                prevResources.closeSafely()
            }
        }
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

    private fun buildNotification(title: String, text: String): Notification {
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
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent)
            .addAction(0, getString(R.string.notif_action_disconnect), disconnectIntent)
            .build()
    }

    companion object {
        private const val TAG = "WarpVpnService"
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
