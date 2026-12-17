package com.example

import com.example.data.wireguard.Blake2s
import com.example.data.wireguard.ChaCha20Poly1305
import com.example.data.wireguard.WireGuardSession
import com.wireguard.crypto.Curve25519
import com.wireguard.crypto.KeyPair
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WireGuardCryptoTest {

    @Test
    fun blake2s_matchesRfc7693EmptyAndAbcVectors() {
        // RFC 7693 / BLAKE2s-256("")
        val emptyExpected = hexToBytes("69217a3079908094e11121d042354a7c1f55b6482ca1a51e1b250dfd1ed0eef9")
        assertArrayEquals(emptyExpected, Blake2s.hash(ByteArray(0), 32))

        // BLAKE2s-256("abc")
        val abcExpected = hexToBytes("508c5e8c327c14e2e1a72ba34eeb452f37458b209ed63a294d999b4c86675982")
        assertArrayEquals(abcExpected, Blake2s.hash("abc".toByteArray(Charsets.US_ASCII), 32))
    }

    @Test
    fun chacha20Poly1305_matchesRfc8439TestVector() {
        // RFC 8439 Section 2.8.2 test vector
        val key = hexToBytes(
            "808182838485868788898a8b8c8d8e8f" +
                "909192939495969798999a9b9c9d9e9f"
        )
        val nonce = hexToBytes("070000004041424344454647")
        val aad = hexToBytes("50515253c0c1c2c3c4c5c6c7")
        val plaintext = "Ladies and Gentlemen of the class of '99: If I could offer you only one tip for the future, sunscreen would be it."
            .toByteArray(Charsets.US_ASCII)

        val expectedCiphertext = hexToBytes(
            "d31a8d34648e60db7b86afbc53ef7ec2" +
                "a4aded51296e08fea9e2b5a736ee62d6" +
                "3dbea45e8ca9671282fafb69da92728b" +
                "1a71de0a9e060b2905d6a5b67ecd3b36" +
                "92ddbd7f2d778b8c9803aee328091b58" +
                "fab324e4fad675945585808b4831d7bc" +
                "3ff4def08e4b7a9de576d26586cec64b" +
                "6116"
        )
        val expectedTag = hexToBytes("1ae10b594f09e26a7e902ecbd0600691")

        val sealed = ChaCha20Poly1305.seal(key, nonce, plaintext, aad)
        assertArrayEquals(expectedCiphertext + expectedTag, sealed)

        val opened = ChaCha20Poly1305.open(key, nonce, sealed, aad)
        assertNotNull(opened)
        assertArrayEquals(plaintext, opened)
    }

    @Test
    fun wireGuardNoiseIKpsk2_handshakeAndDataRoundTrip() {
        val initiatorKeys = KeyPair()
        val responderKeys = KeyPair()

        val clientId = byteArrayOf(0x11, 0x22, 0x33)
        val initiator = WireGuardSession(
            localPrivateKey = initiatorKeys.privateKey.bytes,
            localPublicKey = initiatorKeys.publicKey.bytes,
            peerPublicKey = responderKeys.publicKey.bytes,
            reservedBytes = clientId
        )

        val initiation = initiator.createInitiationPacket()
        assertEquals(148, initiation.size)
        assertEquals(1, initiation[0].toInt())
        assertEquals(0x11, initiation[1].toInt())
        assertEquals(0x22, initiation[2].toInt())
        assertEquals(0x33, initiation[3].toInt())

        // Simulate WireGuard Responder verifying initiation and producing 92-byte response
        val construction = "Noise_IKpsk2_25519_ChaChaPoly_BLAKE2s".toByteArray(Charsets.US_ASCII)
        val identifier = "WireGuard v1 zx2c4 Jason@zx2c4.com".toByteArray(Charsets.US_ASCII)
        val c0 = Blake2s.hash(construction)
        var h = Blake2s.hash(c0 + identifier)
        h = Blake2s.hash(h + responderKeys.publicKey.bytes)

        val initSenderIdx = initiation.copyOfRange(4, 8)
        val initEphPub = initiation.copyOfRange(8, 40)
        val encStatic = initiation.copyOfRange(40, 88)
        val encTimestamp = initiation.copyOfRange(88, 116)

        var c = Blake2s.kdf1(c0, initEphPub)
        h = Blake2s.hash(h + initEphPub)

        val dh1 = ByteArray(32)
        Curve25519.eval(dh1, 0, responderKeys.privateKey.bytes, initEphPub)
        val (c1, k1) = Blake2s.kdf2(c, dh1)
        c = c1

        val decStatic = ChaCha20Poly1305.open(k1, ByteArray(12), encStatic, h)
        assertNotNull(decStatic)
        assertArrayEquals(initiatorKeys.publicKey.bytes, decStatic)
        h = Blake2s.hash(h + encStatic)

        val dh2 = ByteArray(32)
        Curve25519.eval(dh2, 0, responderKeys.privateKey.bytes, decStatic!!)
        val (c2, k2) = Blake2s.kdf2(c, dh2)
        c = c2

        val decTs = ChaCha20Poly1305.open(k2, ByteArray(12), encTimestamp, h)
        assertNotNull(decTs)
        assertEquals(12, decTs!!.size)
        h = Blake2s.hash(h + encTimestamp)

        // Responder builds Response (type 2, 92 bytes)
        val respEph = KeyPair()
        val respIndex = 0x12345678
        c = Blake2s.kdf1(c, respEph.publicKey.bytes)
        h = Blake2s.hash(h + respEph.publicKey.bytes)

        val rDh1 = ByteArray(32)
        Curve25519.eval(rDh1, 0, respEph.privateKey.bytes, initEphPub)
        c = Blake2s.kdf1(c, rDh1)

        val rDh2 = ByteArray(32)
        Curve25519.eval(rDh2, 0, respEph.privateKey.bytes, decStatic)
        c = Blake2s.kdf1(c, rDh2)

        val (c3, tau, k3) = Blake2s.kdf3(c, ByteArray(32))
        c = c3
        h = Blake2s.hash(h + tau)
        val encEmpty = ChaCha20Poly1305.seal(k3, ByteArray(12), ByteArray(0), h)

        val (respRecvKey, respSendKey) = Blake2s.kdf2(c, ByteArray(0))

        val response = ByteArray(92)
        response[0] = 2
        response[4] = (respIndex and 0xFF).toByte()
        response[5] = ((respIndex ushr 8) and 0xFF).toByte()
        response[6] = ((respIndex ushr 16) and 0xFF).toByte()
        response[7] = ((respIndex ushr 24) and 0xFF).toByte()
        initSenderIdx.copyInto(response, 8)
        respEph.publicKey.bytes.copyInto(response, 12)
        encEmpty.copyInto(response, 44)

        assertTrue(initiator.consumeHandshakeResponse(response))
        assertTrue(initiator.isEstablished)

        // Initiator encrypts a mock IPv4 packet -> Responder decrypts it
        val sampleIpPacket = byteArrayOf(0x45, 0x00, 0x00, 0x1c, 0x00, 0x01, 0x00, 0x00, 0x40, 0x11)
        val wirePacket = initiator.encryptDataPacket(sampleIpPacket)
        assertNotNull(wirePacket)
        val nonce = ByteArray(12)
        wirePacket!!.copyInto(nonce, destinationOffset = 4, startIndex = 8, endIndex = 16)
        val respPlain = ChaCha20Poly1305.open(respRecvKey, nonce, wirePacket.copyOfRange(16, wirePacket.size))
        assertArrayEquals(sampleIpPacket, respPlain)

        // Responder encrypts a reply -> Initiator decrypts it
        val replyIp = byteArrayOf(0x45, 0x00, 0x00, 0x20, 0x7f, 0x00, 0x00, 0x01)
        val respNonce = ByteArray(12) // counter 0
        val sealedReply = ChaCha20Poly1305.seal(respSendKey, respNonce, replyIp)
        val respWire = ByteArray(16 + sealedReply.size)
        respWire[0] = 4
        initSenderIdx.copyInto(respWire, 4)
        sealedReply.copyInto(respWire, 16)

        val initDecrypted = initiator.decryptDataPacket(respWire)
        assertArrayEquals(replyIp, initDecrypted)
    }

    @Test
    fun blake2s_keyedMacAndHmac_matchStandardVectors() {
        val k = "mac1----".toByteArray(Charsets.US_ASCII) + ByteArray(32) { it.toByte() }
        val mac1Key = Blake2s.hash(k, 32)
        val msg = ByteArray(116) { it.toByte() }
        val mac1 = Blake2s.hash(msg, 16, key = mac1Key)
        assertArrayEquals(hexToBytes("3a7d1b865f062f4af4677f1d88d7ea74"), mac1)

        val hmac = Blake2s.hmac("key".toByteArray(), "data".toByteArray())
        assertArrayEquals(
            hexToBytes("84f646acda0776ee848b7f9dc5771c7d8cf023999c0c3dd84dc78636a146e805"),
            hmac
        )
    }

    @Test
    fun curve25519_matchesRfc7748Vector() {
        val alicePriv = hexToBytes("77076d0a7318a57d3c16c17251b26645df4c2f87ebc0992ab177fba51db92c2a")
        val bobPub = hexToBytes("de9edb7d7b7dc1b4d35b61c2ece435373f8343c85b78674dadfc7e146f882b4f")
        val expectedShared = hexToBytes("4a5d9d5ba4ce2de1728e3bf480350f25e07e21c947d19e3376f09b3c1e161742")
        val out = ByteArray(32)
        Curve25519.eval(out, 0, alicePriv, bobPub)
        assertArrayEquals(expectedShared, out)
    }

    private fun hexToBytes(hex: String): ByteArray {
        return ByteArray(hex.length / 2) { i ->
            hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }
}
