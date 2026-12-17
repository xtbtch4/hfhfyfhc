package com.example.data.wireguard

/**
 * RFC 7693 BLAKE2s hash, keyed MAC, HMAC-BLAKE2s, and WireGuard HKDF (KDF1/KDF2/KDF3).
 */
object Blake2s {

    private val IV = intArrayOf(
        0x6A09E667, 0xBB67AE85.toInt(), 0x3C6EF372, 0xA54FF53A.toInt(),
        0x510E527F, 0x9B05688C.toInt(), 0x1F83D9AB, 0x5BE0CD19
    )

    private val SIGMA = arrayOf(
        intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15),
        intArrayOf(14, 10, 4, 8, 9, 15, 13, 6, 1, 12, 0, 2, 11, 7, 5, 3),
        intArrayOf(11, 8, 12, 0, 5, 2, 15, 13, 10, 14, 3, 6, 7, 1, 9, 4),
        intArrayOf(7, 9, 3, 1, 13, 12, 11, 14, 2, 6, 5, 10, 4, 0, 15, 8),
        intArrayOf(9, 0, 5, 7, 2, 4, 10, 15, 14, 1, 11, 12, 6, 8, 3, 13),
        intArrayOf(2, 12, 6, 10, 0, 11, 8, 3, 4, 13, 7, 5, 15, 14, 1, 9),
        intArrayOf(12, 5, 1, 15, 14, 13, 4, 10, 0, 7, 6, 3, 9, 2, 8, 11),
        intArrayOf(13, 11, 7, 14, 12, 1, 3, 9, 5, 0, 15, 4, 8, 6, 2, 10),
        intArrayOf(6, 15, 14, 9, 11, 3, 0, 8, 12, 2, 13, 7, 1, 4, 10, 5),
        intArrayOf(10, 2, 8, 4, 7, 6, 1, 5, 15, 11, 9, 14, 3, 12, 13, 0)
    )

    fun hash(data: ByteArray, outLen: Int = 32, key: ByteArray = ByteArray(0)): ByteArray {
        require(outLen in 1..32)
        require(key.size <= 32)

        val h = IV.copyOf()
        h[0] = h[0] xor (0x01010000 or (key.size shl 8) or outLen)

        val block = ByteArray(64)
        var bytesCompressed = 0L

        fun compress(lastBlock: Boolean) {
            val v = IntArray(16)
            for (i in 0 until 8) {
                v[i] = h[i]
                v[i + 8] = IV[i]
            }
            v[12] = v[12] xor (bytesCompressed and 0xFFFFFFFFL).toInt()
            v[13] = v[13] xor (bytesCompressed ushr 32).toInt()
            if (lastBlock) {
                v[14] = v[14].inv()
            }

            val m = IntArray(16)
            for (i in 0 until 16) {
                val off = i * 4
                m[i] = (block[off].toInt() and 0xFF) or
                    ((block[off + 1].toInt() and 0xFF) shl 8) or
                    ((block[off + 2].toInt() and 0xFF) shl 16) or
                    ((block[off + 3].toInt() and 0xFF) shl 24)
            }

            for (r in 0 until 10) {
                val s = SIGMA[r]
                mix(v, 0, 4, 8, 12, m[s[0]], m[s[1]])
                mix(v, 1, 5, 9, 13, m[s[2]], m[s[3]])
                mix(v, 2, 6, 10, 14, m[s[4]], m[s[5]])
                mix(v, 3, 7, 11, 15, m[s[6]], m[s[7]])
                mix(v, 0, 5, 10, 15, m[s[8]], m[s[9]])
                mix(v, 1, 6, 11, 12, m[s[10]], m[s[11]])
                mix(v, 2, 7, 8, 13, m[s[12]], m[s[13]])
                mix(v, 3, 4, 9, 14, m[s[14]], m[s[15]])
            }

            for (i in 0 until 8) {
                h[i] = h[i] xor v[i] xor v[i + 8]
            }
        }

        val input = if (key.isNotEmpty()) {
            val paddedKey = ByteArray(64)
            key.copyInto(paddedKey)
            paddedKey + data
        } else {
            data
        }

        var offset = 0
        while (input.size - offset > 64) {
            input.copyInto(block, 0, offset, offset + 64)
            bytesCompressed += 64L
            compress(lastBlock = false)
            offset += 64
        }

        block.fill(0)
        val remaining = input.size - offset
        if (remaining > 0) {
            input.copyInto(block, 0, offset, offset + remaining)
        }
        bytesCompressed += remaining.toLong()
        compress(lastBlock = true)

        val out = ByteArray(outLen)
        for (i in 0 until outLen) {
            out[i] = ((h[i ushr 2] ushr ((i and 3) * 8)) and 0xFF).toByte()
        }
        return out
    }

    fun hmac(key: ByteArray, data: ByteArray): ByteArray {
        val k = if (key.size > 64) hash(key, 32) else key
        val iPad = ByteArray(64) { 0x36 }
        val oPad = ByteArray(64) { 0x5c }
        for (i in k.indices) {
            iPad[i] = (iPad[i].toInt() xor (k[i].toInt() and 0xFF)).toByte()
            oPad[i] = (oPad[i].toInt() xor (k[i].toInt() and 0xFF)).toByte()
        }
        val inner = hash(iPad + data, 32)
        return hash(oPad + inner, 32)
    }

    fun kdf1(key: ByteArray, input: ByteArray): ByteArray {
        val prk = hmac(key, input)
        return hmac(prk, byteArrayOf(0x01))
    }

    fun kdf2(key: ByteArray, input: ByteArray): Pair<ByteArray, ByteArray> {
        val prk = hmac(key, input)
        val t1 = hmac(prk, byteArrayOf(0x01))
        val t2 = hmac(prk, t1 + byteArrayOf(0x02))
        return t1 to t2
    }

    fun kdf3(key: ByteArray, input: ByteArray): Triple<ByteArray, ByteArray, ByteArray> {
        val prk = hmac(key, input)
        val t1 = hmac(prk, byteArrayOf(0x01))
        val t2 = hmac(prk, t1 + byteArrayOf(0x02))
        val t3 = hmac(prk, t2 + byteArrayOf(0x03))
        return Triple(t1, t2, t3)
    }

    private fun mix(v: IntArray, a: Int, b: Int, c: Int, d: Int, x: Int, y: Int) {
        v[a] = v[a] + v[b] + x
        v[d] = Integer.rotateRight(v[d] xor v[a], 16)
        v[c] = v[c] + v[d]
        v[b] = Integer.rotateRight(v[b] xor v[c], 12)
        v[a] = v[a] + v[b] + y
        v[d] = Integer.rotateRight(v[d] xor v[a], 8)
        v[c] = v[c] + v[d]
        v[b] = Integer.rotateRight(v[b] xor v[c], 7)
    }
}
