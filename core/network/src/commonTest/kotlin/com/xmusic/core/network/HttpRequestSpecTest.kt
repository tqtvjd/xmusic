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
}
