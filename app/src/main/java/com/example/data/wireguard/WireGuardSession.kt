package com.example.data.wireguard

import android.util.Base64
import com.wireguard.crypto.Curve25519
import com.wireguard.crypto.KeyPair
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicLong

/**
 * Pure-Kotlin WireGuard Noise_IKpsk2 handshake and transport encryption engine.
 * Supports optional 3-byte Cloudflare WARP reserved client_id bytes in packet headers.
 */
class WireGuardSession(
    private val localPrivateKey: ByteArray,
    private val localPublicKey: ByteArray,
    private val peerPublicKey: ByteArray,
    private val reservedBytes: ByteArray = ByteArray(3),
    private val presharedKey: ByteArray = ByteArray(32)
) {
    private val rng = SecureRandom()

    private var chainingKey: ByteArray = ByteArray(32)
    private var hashState: ByteArray = ByteArray(32)
    private var ephemeralPrivateKey: ByteArray = ByteArray(32)
    var localSenderIndex: Int = 0
        private set

    var peerReceiverIndex: Int = 0
        private set
    private var sendKey: ByteArray? = null
    private var recvKey: ByteArray? = null
    private val sendCounter = AtomicLong(0L)
    private var lastCookie: ByteArray? = null

    private var maxRecvCounter: Long = -1L
    private var replayBitmap: Long = 0L

    val isEstablished: Boolean
        get() = sendKey != null && recvKey != null

    fun createInitiationPacket(): ByteArray {
        val c0 = Blake2s.hash(CONSTRUCTION)
        var h = Blake2s.hash(c0 + IDENTIFIER)
        h = Blake2s.hash(h + peerPublicKey)
        var c = c0

        val ephemeral = KeyPair()
        ephemeralPrivateKey = ephemeral.privateKey.bytes
        val ephPub = ephemeral.publicKey.bytes

        localSenderIndex = rng.nextInt()

        c = Blake2s.kdf1(c, ephPub)
        h = Blake2s.hash(h + ephPub)

        val dh1 = ByteArray(32)
        Curve25519.eval(dh1, 0, ephemeralPrivateKey, peerPublicKey)
        val (c1, k1) = Blake2s.kdf2(c, dh1)
        c = c1

        val encryptedStatic = ChaCha20Poly1305.seal(k1, ZERO_NONCE_12, localPublicKey, h)
        h = Blake2s.hash(h + encryptedStatic)

        val dh2 = ByteArray(32)
        Curve25519.eval(dh2, 0, localPrivateKey, peerPublicKey)
        val (c2, k2) = Blake2s.kdf2(c, dh2)
        c = c2

        val timestamp = currentTai64n()
        val encryptedTimestamp = ChaCha20Poly1305.seal(k2, ZERO_NONCE_12, timestamp, h)
        h = Blake2s.hash(h + encryptedTimestamp)

        chainingKey = c
        hashState = h

        val msg = ByteArray(148)
        msg[0] = TYPE_INITIATION.toByte()
        msg[1] = reservedBytes.getOrElse(0) { 0 }
        msg[2] = reservedBytes.getOrElse(1) { 0 }
        msg[3] = reservedBytes.getOrElse(2) { 0 }
        writeLe32(msg, 4, localSenderIndex)
        ephPub.copyInto(msg, 8)
        encryptedStatic.copyInto(msg, 40)
        encryptedTimestamp.copyInto(msg, 88)

        val mac1Key = Blake2s.hash(LABEL_MAC1 + peerPublicKey, 32)
        val mac1 = Blake2s.hash(msg.copyOfRange(0, 116), 16, key = mac1Key)
        mac1.copyInto(msg, 116)

        val cookie = lastCookie
        if (cookie != null) {
            val mac2 = Blake2s.hash(msg.copyOfRange(0, 132), 16, key = cookie)
            mac2.copyInto(msg, 132)
        }

        return msg
    }

    fun consumeHandshakeResponse(packet: ByteArray): Boolean {
        if (packet.size < 92 || packet[0].toInt() != TYPE_RESPONSE) return false

        val responderIndex = readLe32(packet, 4)
        val receiverIndex = readLe32(packet, 8)
        if (receiverIndex != localSenderIndex) return false

        val respEphPub = packet.copyOfRange(12, 44)
        val encryptedEmpty = packet.copyOfRange(44, 60)

        var c = Blake2s.kdf1(chainingKey, respEphPub)
        var h = Blake2s.hash(hashState + respEphPub)

        val dh1 = ByteArray(32)
        Curve25519.eval(dh1, 0, ephemeralPrivateKey, respEphPub)
        c = Blake2s.kdf1(c, dh1)

        val dh2 = ByteArray(32)
        Curve25519.eval(dh2, 0, localPrivateKey, respEphPub)
        c = Blake2s.kdf1(c, dh2)

        val (c3, tau, k3) = Blake2s.kdf3(c, presharedKey)
        c = c3
        h = Blake2s.hash(h + tau)

        val decrypted = ChaCha20Poly1305.open(k3, ZERO_NONCE_12, encryptedEmpty, h) ?: return false
        if (decrypted.isNotEmpty()) return false

        val (tSend, tRecv) = Blake2s.kdf2(c, ByteArray(0))
        sendKey = tSend
        recvKey = tRecv
        peerReceiverIndex = responderIndex
        sendCounter.set(0L)
        maxRecvCounter = -1L
        replayBitmap = 0L
        return true
    }

    fun consumeCookieReply(packet: ByteArray, lastSentMac1: ByteArray): Boolean {
        if (packet.size < 64 || packet[0].toInt() != TYPE_COOKIE_REPLY) return false
        val receiverIndex = readLe32(packet, 4)
        if (receiverIndex != localSenderIndex) return false

        val nonce24 = packet.copyOfRange(8, 32)
        val encryptedCookie = packet.copyOfRange(32, 64)
        val cookieKey = Blake2s.hash(LABEL_COOKIE + peerPublicKey, 32)
        val cookie = ChaCha20Poly1305.xOpen(cookieKey, nonce24, encryptedCookie, lastSentMac1)
            ?: return false
        lastCookie = cookie
        return true
    }

    fun encryptDataPacket(ipPacket: ByteArray): ByteArray? {
        val key = sendKey ?: return null
        val counter = sendCounter.getAndIncrement()
        val nonce = ByteArray(12)
        writeLe64(nonce, 4, counter)

        val sealed = ChaCha20Poly1305.seal(key, nonce, ipPacket)
        val out = ByteArray(16 + sealed.size)
        out[0] = TYPE_DATA.toByte()
        out[1] = reservedBytes.getOrElse(0) { 0 }
        out[2] = reservedBytes.getOrElse(1) { 0 }
        out[3] = reservedBytes.getOrElse(2) { 0 }
        writeLe32(out, 4, peerReceiverIndex)
        writeLe64(out, 8, counter)
        sealed.copyInto(out, 16)
        return out
    }

    fun decryptDataPacket(packet: ByteArray): ByteArray? {
        val key = recvKey ?: return null
        if (packet.size < 32 || packet[0].toInt() != TYPE_DATA) return null

        val receiverIndex = readLe32(packet, 4)
        if (receiverIndex != localSenderIndex) return null

        val counter = readLe64(packet, 8)
        if (!checkReplayWindow(counter, commit = false)) return null

        val nonce = ByteArray(12)
        writeLe64(nonce, 4, counter)

        val ciphertext = packet.copyOfRange(16, packet.size)
        val plaintext = ChaCha20Poly1305.open(key, nonce, ciphertext) ?: return null
        checkReplayWindow(counter, commit = true)
        return plaintext
    }

    private fun checkReplayWindow(counter: Long, commit: Boolean): Boolean {
        if (counter < 0L) return false
        if (counter > maxRecvCounter) {
            if (commit) {
                val shift = counter - maxRecvCounter
                replayBitmap = if (shift >= 64L) 1L else ((replayBitmap shl shift.toInt()) or 1L)
                maxRecvCounter = counter
            }
            return true
        }
        val diff = maxRecvCounter - counter
        if (diff >= 64L) return false
        val bit = 1L shl diff.toInt()
        if ((replayBitmap and bit) != 0L) return false
        if (commit) {
            replayBitmap = replayBitmap or bit
        }
        return true
    }

    private fun currentTai64n(): ByteArray {
        val nowMillis = System.currentTimeMillis()
        val sec = (nowMillis / 1000L) + 0x400000000000000aL
        val nanos = ((nowMillis % 1000L) * 1_000_000L).toInt()
        val out = ByteArray(12)
        for (i in 0 until 8) {
            out[7 - i] = ((sec ushr (i * 8)) and 0xFFL).toByte()
        }
        for (i in 0 until 4) {
            out[11 - i] = ((nanos ushr (i * 8)) and 0xFF).toByte()
        }
        return out
    }

    companion object {
        const val TYPE_INITIATION = 1
        const val TYPE_RESPONSE = 2
        const val TYPE_COOKIE_REPLY = 3
        const val TYPE_DATA = 4

        private val CONSTRUCTION = "Noise_IKpsk2_25519_ChaChaPoly_BLAKE2s".toByteArray(Charsets.US_ASCII)
        private val IDENTIFIER = "WireGuard v1 zx2c4 Jason@zx2c4.com".toByteArray(Charsets.US_ASCII)
        private val LABEL_MAC1 = "mac1----".toByteArray(Charsets.US_ASCII)
        private val LABEL_COOKIE = "cookie--".toByteArray(Charsets.US_ASCII)
        private val ZERO_NONCE_12 = ByteArray(12)

        fun decodeReservedClientId(clientIdBase64: String): ByteArray {
            if (clientIdBase64.isBlank()) return ByteArray(3)
            return try {
                val decoded = Base64.decode(clientIdBase64, Base64.DEFAULT)
                if (decoded.size >= 3) decoded.copyOfRange(0, 3) else ByteArray(3)
            } catch (_: Exception) {
                ByteArray(3)
            }
        }

        private fun readLe32(b: ByteArray, off: Int): Int {
            return (b[off].toInt() and 0xFF) or
                ((b[off + 1].toInt() and 0xFF) shl 8) or
                ((b[off + 2].toInt() and 0xFF) shl 16) or
                ((b[off + 3].toInt() and 0xFF) shl 24)
        }

        private fun writeLe32(b: ByteArray, off: Int, v: Int) {
            b[off] = (v and 0xFF).toByte()
            b[off + 1] = ((v ushr 8) and 0xFF).toByte()
            b[off + 2] = ((v ushr 16) and 0xFF).toByte()
            b[off + 3] = ((v ushr 24) and 0xFF).toByte()
        }

        private fun readLe64(b: ByteArray, off: Int): Long {
            var v = 0L
            for (i in 0 until 8) {
                v = v or ((b[off + i].toLong() and 0xFFL) shl (i * 8))
            }
            return v
        }

        private fun writeLe64(b: ByteArray, off: Int, v: Long) {
            for (i in 0 until 8) {
                b[off + i] = ((v ushr (i * 8)) and 0xFFL).toByte()
            }
        }
    }
}
