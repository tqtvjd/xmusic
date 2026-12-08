package com.xmusic.core.script

/**
 * 纯 Kotlin 实现的 RFC 1321 MD5 摘要工具，避免引入 java.security 破坏 KMP 跨平台兼容性。
 */
internal object PureMd5 {

    private val shiftAmounts = intArrayOf(
        7, 12, 17, 22, 7, 12, 17, 22, 7, 12, 17, 22, 7, 12, 17, 22,
        5, 9, 14, 20, 5, 9, 14, 20, 5, 9, 14, 20, 5, 9, 14, 20,
        4, 11, 16, 23, 4, 11, 16, 23, 4, 11, 16, 23, 4, 11, 16, 23,
        6, 10, 15, 21, 6, 10, 15, 21, 6, 10, 15, 21, 6, 10, 15, 21
    )

    private val tableT = IntArray(64) { i ->
        ((1L shl 32) * kotlin.math.abs(kotlin.math.sin((i + 1).toDouble()))).toLong().toInt()
    }

    fun digestHex(input: String): String {
        return digestBytes(input.encodeToByteArray()).joinToString("") { byte ->
            val v = byte.toInt() and 0xFF
            val hi = "0123456789abcdef"[v ushr 4]
            val lo = "0123456789abcdef"[v and 0x0F]
            "$hi$lo"
        }
    }

    private fun digestBytes(message: ByteArray): ByteArray {
        val msgLen = message.size
        val numBlocks = ((msgLen + 8) ushr 6) + 1
        val totalLen = numBlocks shl 6
        val padded = ByteArray(totalLen)
        message.copyInto(padded)
        padded[msgLen] = 0x80.toByte()

        val bitLen = msgLen.toLong() * 8L
        for (i in 0 until 8) {
            padded[totalLen - 8 + i] = ((bitLen ushr (i * 8)) and 0xFFL).toByte()
        }

        var a = 0x67452301
        var b = 0xefcdab89.toInt()
        var c = 0x98badcfe.toInt()
        var d = 0x10325476

        val blockWords = IntArray(16)
        for (blockIdx in 0 until numBlocks) {
            val base = blockIdx shl 6
            for (j in 0 until 16) {
                val idx = base + (j shl 2)
                blockWords[j] = (padded[idx].toInt() and 0xFF) or
                    ((padded[idx + 1].toInt() and 0xFF) shl 8) or
                    ((padded[idx + 2].toInt() and 0xFF) shl 16) or
                    ((padded[idx + 3].toInt() and 0xFF) shl 24)
            }

            val origA = a
            val origB = b
            val origC = c
            val origD = d

            for (i in 0 until 64) {
                val f: Int
                val g: Int
                when {
                    i < 16 -> {
                        f = (b and c) or (b.inv() and d)
                        g = i
                    }
                    i < 32 -> {
                        f = (d and b) or (d.inv() and c)
                        g = (5 * i + 1) and 0x0F
                    }
                    i < 48 -> {
                        f = b xor c xor d
                        g = (3 * i + 5) and 0x0F
                    }
                    else -> {
                        f = c xor (b or d.inv())
                        g = (7 * i) and 0x0F
                    }
                }
                val temp = d
                d = c
                c = b
                val sum = a + f + tableT[i] + blockWords[g]
                b += sum.rotateLeft(shiftAmounts[i])
                a = temp
            }

            a += origA
            b += origB
            c += origC
            d += origD
        }

        val out = ByteArray(16)
        val state = intArrayOf(a, b, c, d)
        for (i in 0 until 4) {
            val value = state[i]
            for (j in 0 until 4) {
                out[i * 4 + j] = ((value ushr (j * 8)) and 0xFF).toByte()
            }
        }
        return out
    }
}
