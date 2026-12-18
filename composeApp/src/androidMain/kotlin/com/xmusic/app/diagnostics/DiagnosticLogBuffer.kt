package com.xmusic.app.diagnostics

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 轻量级线程安全环形日志缓冲区与日志脱敏工具。
 *
 * 用于在内存中保留最近一段时间的运行轨迹（切歌、换源、预加载、服务状态等），
 * 在发生崩溃或用户主动导出诊断日志时一并落盘，帮助还原现场。
 */
internal class DiagnosticLogBuffer(
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val maxMessageLength: Int = DEFAULT_MAX_MESSAGE_LENGTH
) {
    private val entries = ArrayDeque<String>(maxEntries)

    @Synchronized
    fun append(
        level: String,
        tag: String,
        message: String,
        throwable: Throwable? = null,
        timestampMs: Long = System.currentTimeMillis()
    ): String {
        val safeMsg = redactSensitiveText(message).take(maxMessageLength)
        val suffix = if (throwable != null) {
            val errMsg = redactSensitiveText(throwable.message.orEmpty()).take(160)
            " | ${throwable::class.java.simpleName}: $errMsg"
        } else {
            ""
        }
        val line = "${formatTimestamp(timestampMs)} [$level/$tag] $safeMsg$suffix"
        if (entries.size >= maxEntries) {
            entries.removeFirst()
        }
        entries.addLast(line)
        return line
    }

    @Synchronized
    fun snapshot(): List<String> = entries.toList()

    @Synchronized
    fun clear() {
        entries.clear()
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES = 300
        const val DEFAULT_MAX_MESSAGE_LENGTH = 512

        private val urlRegex = Regex("""https?://[^\s"'<>]+""", RegexOption.IGNORE_CASE)
        private val secretPairRegex = Regex(
            """(?i)\b(password|passwd|pwd|token|access_token|refresh_token|authorization|cookie|secret)\s*([:=])\s*([^\s,;'"&}]+)"""
        )

        /**
         * 对日志文本进行脱敏：
         * 1. 剥离 URL 中的 userinfo、query 参数与 fragment，避免泄漏音源临时鉴权参数或 WebDAV 账号；
         * 2. 对常见密码 / Token / Authorization 键值对做掩码替换。
         */
        fun redactSensitiveText(raw: String): String {
            if (raw.isBlank()) return raw
            val urlRedacted = urlRegex.replace(raw) { match ->
                sanitizeUrl(match.value)
            }
            return secretPairRegex.replace(urlRedacted) { match ->
                "${match.groupValues[1]}${match.groupValues[2]}***"
            }
        }

        private fun sanitizeUrl(url: String): String {
            val schemeEnd = url.indexOf("://")
            if (schemeEnd < 0) return url
            val scheme = url.substring(0, schemeEnd + 3)
            val rest = url.substring(schemeEnd + 3)
            val withoutFrag = rest.substringBefore('#')
            val withoutQuery = withoutFrag.substringBefore('?')
            val slashIdx = withoutQuery.indexOf('/')
            val authority = if (slashIdx >= 0) withoutQuery.substring(0, slashIdx) else withoutQuery
            val path = if (slashIdx >= 0) withoutQuery.substring(slashIdx) else ""
            val cleanAuthority = authority.substringAfter('@')
            val hasQuery = withoutFrag.contains('?')
            return buildString {
                append(scheme)
                append(cleanAuthority)
                append(path)
                if (hasQuery) append("?<redacted>")
            }
        }

        private fun formatTimestamp(timestampMs: Long): String {
            val formatter = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
            return formatter.format(Date(timestampMs))
        }
    }
}
