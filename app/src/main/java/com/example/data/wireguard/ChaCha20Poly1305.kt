package com.example.data.wireguard

import java.math.BigInteger

/**
 * RFC 8439 ChaCha20-Poly1305 AEAD and XChaCha20-Poly1305 (for WireGuard cookie replies).
 */
object ChaCha20Poly1305 {

    private val P1305 = BigInteger.ONE.shiftLeft(130).subtract(BigInteger.valueOf(5))

    fun seal(
        key: ByteArray,
        nonce12: ByteArray,
        plaintext: ByteArray,
        aad: ByteArray = ByteArray(0)
    ): ByteArray {
        require(key.size == 32)
        require(nonce12.size == 12)

        val polyKey = chacha20Block(key, 0, nonce12).copyOf(32)
        val ciphertext = chacha20Xor(key, 1, nonce12, plaintext)
        val tag = poly1305Tag(polyKey, aad, ciphertext)
        return ciphertext + tag
    }

    fun open(
        key: ByteArray,
        nonce12: ByteArray,
        ciphertextAndTag: ByteArray,
        aad: ByteArray = ByteArray(0)
    ): ByteArray? {
        require(key.size == 32)
        require(nonce12.size == 12)
        if (ciphertextAndTag.size < 16) return null

        val ctLen = ciphertextAndTag.size - 16
        val ciphertext = ciphertextAndTag.copyOfRange(0, ctLen)
        val tag = ciphertextAndTag.copyOfRange(ctLen, ciphertextAndTag.size)

        val polyKey = chacha20Block(key, 0, nonce12).copyOf(32)
        val expectedTag = poly1305Tag(polyKey, aad, ciphertext)
        if (!constantTimeEquals(tag, expectedTag)) return null

        return chacha20Xor(key, 1, nonce12, ciphertext)
    }

    fun xOpen(
        key: ByteArray,
        nonce24: ByteArray,
        ciphertextAndTag: ByteArray,
        aad: ByteArray = ByteArray(0)
    ): ByteArray? {
        require(key.size == 32)
        require(nonce24.size == 24)
        val subkey = hChaCha20(key, nonce24.copyOfRange(0, 16))
        val nonce12 = ByteArray(12)
        nonce24.copyInto(nonce12, destinationOffset = 4, startIndex = 16, endIndex = 24)
        return open(subkey, nonce12, ciphertextAndTag, aad)
    }

    private fun hChaCha20(key: ByteArray, nonce16: ByteArray): ByteArray {
        val state = IntArray(16)
        state[0] = 0x61707865
        state[1] = 0x3320646e
        state[2] = 0x79622d32
        state[3] = 0x6b206574
        for (i in 0 until 8) state[4 + i] = le32(key, i * 4)
        for (i in 0 until 4) state[12 + i] = le32(nonce16, i * 4)

        repeat(10) {
            quarterRound(state, 0, 4, 8, 12)
            quarterRound(state, 1, 5, 9, 13)
            quarterRound(state, 2, 6, 10, 14)
            quarterRound(state, 3, 7, 11, 15)
            quarterRound(state, 0, 5, 10, 15)
            quarterRound(state, 1, 6, 11, 12)
            quarterRound(state, 2, 7, 8, 13)
            quarterRound(state, 3, 4, 9, 14)
        }

        val out = ByteArray(32)
        for (i in 0 until 4) writeLe32(out, i * 4, state[i])
        for (i in 0 until 4) writeLe32(out, 16 + i * 4, state[12 + i])
        return out
    }

    private fun chacha20Xor(key: ByteArray, initialCounter: Int, nonce12: ByteArray, input: ByteArray): ByteArray {
        val out = ByteArray(input.size)
        var counter = initialCounter
        var offset = 0
        while (offset < input.size) {
            val block = chacha20Block(key, counter, nonce12)
            val n = minOf(64, input.size - offset)
            for (i in 0 until n) {
                out[offset + i] = (input[offset + i].toInt() xor block[i].toInt()).toByte()
            }
            offset += n
            counter++
        }
        return out
    }

    private fun chacha20Block(key: ByteArray, counter: Int, nonce12: ByteArray): ByteArray {
        val state = IntArray(16)
        state[0] = 0x61707865
        state[1] = 0x3320646e
        state[2] = 0x79622d32
        state[3] = 0x6b206574
        for (i in 0 until 8) state[4 + i] = le32(key, i * 4)
        state[12] = counter
        state[13] = le32(nonce12, 0)
        state[14] = le32(nonce12, 4)
        state[15] = le32(nonce12, 8)

        val working = state.copyOf()
        repeat(10) {
            quarterRound(working, 0, 4, 8, 12)
            quarterRound(working, 1, 5, 9, 13)
            quarterRound(working, 2, 6, 10, 14)
            quarterRound(working, 3, 7, 11, 15)
            quarterRound(working, 0, 5, 10, 15)
            quarterRound(working, 1, 6, 11, 12)
            quarterRound(working, 2, 7, 8, 13)
            quarterRound(working, 3, 4, 9, 14)
        }

        val out = ByteArray(64)
        for (i in 0 until 16) {
            writeLe32(out, i * 4, working[i] + state[i])
        }
        return out
    }

    private fun quarterRound(s: IntArray, a: Int, b: Int, c: Int, d: Int) {
        s[a] += s[b]; s[d] = Integer.rotateLeft(s[d] xor s[a], 16)
        s[c] += s[d]; s[b] = Integer.rotateLeft(s[b] xor s[c], 12)
        s[a] += s[b]; s[d] = Integer.rotateLeft(s[d] xor s[a], 8)
        s[c] += s[d]; s[b] = Integer.rotateLeft(s[b] xor s[c], 7)
    }

    private fun poly1305Tag(oneTimeKey: ByteArray, aad: ByteArray, ciphertext: ByteArray): ByteArray {
        val rBytes = oneTimeKey.copyOfRange(0, 16)
        rBytes[3] = (rBytes[3].toInt() and 15).toByte()
        rBytes[7] = (rBytes[7].toInt() and 15).toByte()
        rBytes[11] = (rBytes[11].toInt() and 15).toByte()
        rBytes[15] = (rBytes[15].toInt() and 15).toByte()
        rBytes[4] = (rBytes[4].toInt() and 252).toByte()
        rBytes[8] = (rBytes[8].toInt() and 252).toByte()
        rBytes[12] = (rBytes[12].toInt() and 252).toByte()

        val r = fromLittleEndianUnsigned(rBytes)
        val s = fromLittleEndianUnsigned(oneTimeKey.copyOfRange(16, 32))

        var acc = BigInteger.ZERO

        fun feedPadded(bytes: ByteArray) {
            var offset = 0
            while (offset < bytes.size) {
                val len = minOf(16, bytes.size - offset)
                val block = ByteArray(17)
                bytes.copyInto(block, 0, offset, offset + len)
                block[16] = 1
                acc = acc.add(fromLittleEndianUnsigned(block)).multiply(r).mod(P1305)
                offset += len
            }
        }

        feedPadded(aad)
        feedPadded(ciphertext)

        val lengths = ByteArray(16)
        writeLe64(lengths, 0, aad.size.toLong())
        writeLe64(lengths, 8, ciphertext.size.toLong())
        val lenBlock = lengths + byteArrayOf(1)
        acc = acc.add(fromLittleEndianUnsigned(lenBlock)).multiply(r).mod(P1305)

        val result = acc.add(s)
        val out = ByteArray(16)
        val be = result.toByteArray()
        for (i in 0 until 16) {
            val beIdx = be.size - 1 - i
            out[i] = if (beIdx >= 0) be[beIdx] else 0
        }
        return out
    }

    private fun fromLittleEndianUnsigned(bytes: ByteArray): BigInteger {
        val be = ByteArray(bytes.size + 1)
        for (i in bytes.indices) {
            be[bytes.size - i] = bytes[i]
        }
        return BigInteger(1, be)
    }

    private fun le32(b: ByteArray, off: Int): Int {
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

    private fun writeLe64(b: ByteArray, off: Int, v: Long) {
        for (i in 0 until 8) {
            b[off + i] = ((v ushr (i * 8)) and 0xFFL).toByte()
        }
    }

    private fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean {
        if (a.size != b.size) return false
        var diff = 0
        for (i in a.indices) {
            diff = diff or ((a[i].toInt() xor b[i].toInt()) and 0xFF)
        }
        return diff == 0
    }
}
