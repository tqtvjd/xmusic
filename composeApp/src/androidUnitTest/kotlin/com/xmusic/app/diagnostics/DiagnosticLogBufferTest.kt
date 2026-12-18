package com.xmusic.app.diagnostics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DiagnosticLogBufferTest {

    @Test
    fun `超过容量上限时淘汰最旧日志并保持顺序`() {
        val buffer = DiagnosticLogBuffer(maxEntries = 3)
        buffer.append("D", "Tag", "msg-1", timestampMs = 1_000L)
        buffer.append("D", "Tag", "msg-2", timestampMs = 2_000L)
        buffer.append("W", "Tag", "msg-3", timestampMs = 3_000L)
        buffer.append("E", "Tag", "msg-4", timestampMs = 4_000L)

        val snapshot = buffer.snapshot()
        assertEquals(3, snapshot.size)
        assertTrue(snapshot[0].contains("msg-2"))
        assertTrue(snapshot[1].contains("msg-3"))
        assertTrue(snapshot[2].contains("msg-4"))
    }

    @Test
    fun `敏感 URL 参数、userinfo 与密码凭证应自动脱敏`() {
        val raw = "同步失败 https://alice:secret123@dav.example.com/xmusic/backup.json?token=abc&sig=xyz#frag " +
            "Authorization: BearerTopSecret password=my_pass"
        val redacted = DiagnosticLogBuffer.redactSensitiveText(raw)

        assertFalse(redacted.contains("alice"))
        assertFalse(redacted.contains("secret123"))
        assertFalse(redacted.contains("abc"))
        assertFalse(redacted.contains("xyz"))
        assertFalse(redacted.contains("BearerTopSecret"))
        assertFalse(redacted.contains("my_pass"))
        assertTrue(redacted.contains("https://dav.example.com/xmusic/backup.json?<redacted>"))
        assertTrue(redacted.contains("Authorization:***"))
        assertTrue(redacted.contains("password=***"))
    }

    @Test
    fun `超长日志消息会被截断且附加异常类型摘要`() {
        val buffer = DiagnosticLogBuffer(maxEntries = 5, maxMessageLength = 32)
        val longText = "A".repeat(120)
        val line = buffer.append(
            level = "E",
            tag = "Player",
            message = longText,
            throwable = IllegalStateException("播放状态异常 token=12345"),
            timestampMs = 5_000L
        )

        assertTrue(line.contains("[E/Player]"))
        assertTrue(line.contains("IllegalStateException"))
        assertFalse(line.contains("12345"))
        assertFalse(line.contains("A".repeat(40)))
    }
}
