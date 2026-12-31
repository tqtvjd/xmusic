package com.xmusic.core.player

/**
 * 纯 Kotlin 音频文件头轻量解析器：
 * 在单次 Range 预检（前 64 KiB）内完成非音频文本错误页拦截、FLAC `STREAMINFO` 时长读取
 * 以及 MP3（Xing/Info/VBRI 或强 CBR 连续帧）时长估算，命中即可跳过高开销的原生播放器探测。
 */
internal object AudioStreamHeaderParser {

    sealed interface Result {
        data class InvalidText(val reason: String) : Result
        data class Duration(val durationMs: Long) : Result
        data object Unknown : Result
    }

    fun parseHeader(bytes: ByteArray, length: Int, totalBytes: Long?): Result {
        val safeLen = length.coerceIn(0, bytes.size)
        if (safeLen <= 0) return Result.Unknown

        detectTextErrorPage(bytes, safeLen)?.let { return Result.InvalidText(it) }

        if (safeLen >= 42 &&
            bytes[0] == 'f'.code.toByte() &&
            bytes[1] == 'L'.code.toByte() &&
            bytes[2] == 'a'.code.toByte() &&
            bytes[3] == 'C'.code.toByte()
        ) {
            parseFlacDurationMs(bytes, safeLen)?.let { return Result.Duration(it) }
            return Result.Unknown
        }

        if ((safeLen >= 8 && matchesAscii(bytes, 4, "ftyp")) ||
            (safeLen >= 4 && (matchesAscii(bytes, 0, "OggS") || matchesAscii(bytes, 0, "RIFF") || matchesAscii(bytes, 0, "MThd")))
        ) {
            return Result.Unknown
        }

        parseMp3DurationMs(bytes, safeLen, totalBytes)?.let { return Result.Duration(it) }
        return Result.Unknown
    }

    private fun detectTextErrorPage(bytes: ByteArray, length: Int): String? {
        var idx = 0
        if (length >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            idx = 3
        }
        while (idx < length && bytes[idx].toInt().let { it == 0x20 || it == 0x09 || it == 0x0A || it == 0x0D }) {
            idx++
        }
        if (idx >= length) return null
        val sampleEnd = minOf(length, idx + 64)
        val prefix = buildString(sampleEnd - idx) {
            for (i in idx until sampleEnd) {
                val c = bytes[i].toInt() and 0xFF
                if (c < 0x09 || (c in 0x0E..0x1F)) return null
                append(c.toChar())
            }
        }.lowercase()
        return when {
            prefix.startsWith("<html") || prefix.startsWith("<!doctype html") ->
                "音频直链返回 HTML 错误页"
            prefix.startsWith("<?xml") || prefix.startsWith("<error") ->
                "音频直链返回 XML 错误页"
            prefix.startsWith("{") && prefix.contains("\"") && prefix.contains(":") ->
                "音频直链返回 JSON 错误信息"
            else -> null
        }
    }

    private fun parseFlacDurationMs(bytes: ByteArray, length: Int): Long? {
        if (length < 42) return null
        val blockType = bytes[4].toInt() and 0x7F
        val blockLength = ((bytes[5].toInt() and 0xFF) shl 16) or
            ((bytes[6].toInt() and 0xFF) shl 8) or
            (bytes[7].toInt() and 0xFF)
        if (blockType != 0 || blockLength < 34) return null

        // STREAMINFO 起始于字节 8，采样率位于 +10..+12（高 20 bit），总采样数位于 +13..+17（低 36 bit）
        val b18 = bytes[18].toInt() and 0xFF
        val b19 = bytes[19].toInt() and 0xFF
        val b20 = bytes[20].toInt() and 0xFF
        val sampleRate = (b18 shl 12) or (b19 shl 4) or (b20 ushr 4)
        if (sampleRate <= 0) return null

        val totalSamples = ((bytes[21].toLong() and 0x0FL) shl 32) or
            ((bytes[22].toLong() and 0xFFL) shl 24) or
            ((bytes[23].toLong() and 0xFFL) shl 16) or
            ((bytes[24].toLong() and 0xFFL) shl 8) or
            (bytes[25].toLong() and 0xFFL)
        if (totalSamples <= 0L) return null

        return (totalSamples * 1000L) / sampleRate
    }

    private data class Mp3FrameHeader(
        val versionBits: Int,
        val layerBits: Int,
        val bitrateKbps: Int,
        val sampleRate: Int,
        val frameSize: Int,
        val samplesPerFrame: Int,
        val channelMode: Int
    )

    private fun parseMp3DurationMs(bytes: ByteArray, length: Int, totalBytes: Long?): Long? {
        var offset = 0
        if (length >= 10 &&
            bytes[0] == 'I'.code.toByte() &&
            bytes[1] == 'D'.code.toByte() &&
            bytes[2] == '3'.code.toByte()
        ) {
            val tagSize = ((bytes[6].toInt() and 0x7F) shl 21) or
                ((bytes[7].toInt() and 0x7F) shl 14) or
                ((bytes[8].toInt() and 0x7F) shl 7) or
                (bytes[9].toInt() and 0x7F)
            val hasFooter = (bytes[5].toInt() and 0x10) != 0
            offset = 10 + tagSize + (if (hasFooter) 10 else 0)
            if (offset >= length) return null
        }

        // 在音频起始偏移后扫描有效 MP3 帧；若首个候选是伪同步字节，继续向后扫描真帧
        val scanLimit = minOf(length - 4, offset + 4096)
        var i = offset
        while (i <= scanLimit) {
            val header = decodeMp3FrameHeader(bytes, i)
            if (header != null) {
                evaluateMp3CandidateFrame(bytes, length, i, header, totalBytes)?.let { return it }
            }
            i++
        }
        return null
    }

    private fun evaluateMp3CandidateFrame(
        bytes: ByteArray,
        length: Int,
        frameOffset: Int,
        header: Mp3FrameHeader,
        totalBytes: Long?
    ): Long? {
        // 1. 优先尝试 Xing / Info 头（VBR 或带精确总帧数的 CBR）
        val sideInfoSize = when {
            header.versionBits == 3 -> if (header.channelMode == 3) 17 else 32
            else -> if (header.channelMode == 3) 9 else 17
        }
        val xingOffset = frameOffset + 4 + sideInfoSize
        if (xingOffset + 12 <= length &&
            (matchesAscii(bytes, xingOffset, "Xing") || matchesAscii(bytes, xingOffset, "Info"))
        ) {
            val flags = readInt32BE(bytes, xingOffset + 4)
            if ((flags and 0x01) != 0) {
                val totalFrames = readInt32BE(bytes, xingOffset + 8).toLong() and 0xFFFFFFFFL
                if (totalFrames > 0L) {
                    return (totalFrames * header.samplesPerFrame * 1000L) / header.sampleRate
                }
            }
        }

        // 2. 尝试 VBRI 头（固定位于第一帧头后 32 字节）
        val vbriOffset = frameOffset + 4 + 32
        if (vbriOffset + 18 <= length && matchesAscii(bytes, vbriOffset, "VBRI")) {
            val totalFrames = readInt32BE(bytes, vbriOffset + 14).toLong() and 0xFFFFFFFFL
            if (totalFrames > 0L) {
                return (totalFrames * header.samplesPerFrame * 1000L) / header.sampleRate
            }
        }

        // 3. 无 VBR 头时：必须连续验证后续至少 2 帧（共 3 帧）且核心参数完全一致才按强 CBR 估算
        if (totalBytes == null || totalBytes <= frameOffset) return null
        var nextOffset = frameOffset + header.frameSize
        repeat(2) {
            if (nextOffset + 4 > length) return null
            val next = decodeMp3FrameHeader(bytes, nextOffset) ?: return null
            if (next.versionBits != header.versionBits ||
                next.layerBits != header.layerBits ||
                next.sampleRate != header.sampleRate ||
                next.bitrateKbps != header.bitrateKbps
            ) {
                return null
            }
            nextOffset += next.frameSize
        }

        val audioBytes = totalBytes - frameOffset
        return (audioBytes * 8L) / header.bitrateKbps
    }

    private fun decodeMp3FrameHeader(bytes: ByteArray, offset: Int): Mp3FrameHeader? {
        if (offset + 4 > bytes.size) return null
        val b0 = bytes[offset].toInt() and 0xFF
        val b1 = bytes[offset + 1].toInt() and 0xFF
        val b2 = bytes[offset + 2].toInt() and 0xFF
        val b3 = bytes[offset + 3].toInt() and 0xFF
        if (b0 != 0xFF || (b1 and 0xE0) != 0xE0) return null

        val versionBits = (b1 ushr 3) and 0x03 // 3=MPEG1, 2=MPEG2, 0=MPEG2.5
        val layerBits = (b1 ushr 1) and 0x03   // 1=Layer III (MP3)
        if (versionBits == 1 || layerBits != 1) return null

        val bitrateIdx = (b2 ushr 4) and 0x0F
        val sampleRateIdx = (b2 ushr 2) and 0x03
        val padding = (b2 ushr 1) and 0x01
        val channelMode = (b3 ushr 6) and 0x03
        if (bitrateIdx == 0 || bitrateIdx == 15 || sampleRateIdx == 3) return null

        val bitrateKbps = if (versionBits == 3) {
            MPEG1_L3_BITRATES[bitrateIdx]
        } else {
            MPEG2_L3_BITRATES[bitrateIdx]
        }
        val sampleRate = when (versionBits) {
            3 -> MPEG1_SAMPLE_RATES[sampleRateIdx]
            2 -> MPEG2_SAMPLE_RATES[sampleRateIdx]
            else -> MPEG25_SAMPLE_RATES[sampleRateIdx]
        }
        val samplesPerFrame = if (versionBits == 3) 1152 else 576
        val frameSize = if (versionBits == 3) {
            (144 * bitrateKbps * 1000) / sampleRate + padding
        } else {
            (72 * bitrateKbps * 1000) / sampleRate + padding
        }
        if (frameSize < 24) return null

        return Mp3FrameHeader(
            versionBits = versionBits,
            layerBits = layerBits,
            bitrateKbps = bitrateKbps,
            sampleRate = sampleRate,
            frameSize = frameSize,
            samplesPerFrame = samplesPerFrame,
            channelMode = channelMode
        )
    }

    private fun matchesAscii(bytes: ByteArray, offset: Int, text: String): Boolean {
        if (offset + text.length > bytes.size) return false
        for (i in text.indices) {
            if (bytes[offset + i] != text[i].code.toByte()) return false
        }
        return true
    }

    private fun readInt32BE(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)

    private val MPEG1_L3_BITRATES = intArrayOf(
        0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 0
    )
    private val MPEG2_L3_BITRATES = intArrayOf(
        0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160, 0
    )
    private val MPEG1_SAMPLE_RATES = intArrayOf(44100, 48000, 32000)
    private val MPEG2_SAMPLE_RATES = intArrayOf(22050, 24000, 16000)
    private val MPEG25_SAMPLE_RATES = intArrayOf(11025, 12000, 8000)
}
