package com.xmusic.core.network

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HttpRequestSpecTest {

    @Test
    fun `验证默认请求参数与超时阈值`() {
        val spec = HttpRequestSpec(url = "https://example.com/api")

        assertEquals("GET", spec.method)
        assertEquals(15_000L, spec.timeoutMs)
        assertEquals(emptyMap(), spec.headers)
        assertNull(spec.body)
    }

    @Test
    fun `验证自定义请求头与 POST 请求体`() {
        val spec = HttpRequestSpec(
            url = "https://example.com/post",
            method = "POST",
            headers = mapOf("Content-Type" to "application/json"),
            body = """{"key":"value"}""",
            timeoutMs = 5_000L
        )

        assertEquals("POST", spec.method)
        assertEquals("application/json", spec.headers["Content-Type"])
        assertEquals("""{"key":"value"}""", spec.body)
        assertEquals(5_000L, spec.timeoutMs)
    }

    @Test
    fun `日志 URL 脱敏剥离凭证、查询参数与锚点`() {
        assertEquals(
            "https://api.example.com/v1/url",
            KtorNetworkHttpClient.sanitizeUrlForLog("https://user:pass@api.example.com/v1/url?token=secret&id=1#frag")
        )
        assertEquals(
            "https://dav.example.com:8443/xmusic/backup.json",
            KtorNetworkHttpClient.sanitizeUrlForLog("https://alice:pwd@dav.example.com:8443/xmusic/backup.json")
        )
        assertEquals(
            "https://example.com",
            KtorNetworkHttpClient.sanitizeUrlForLog("https://example.com?key=123")
        )
    }
}
