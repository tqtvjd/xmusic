package com.xmusic.core.script

import com.xmusic.core.model.NoOpAppLogger
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LxScriptFanoutObservationTest {

    @Test
    fun `extractUrlHost 应纯 Kotlin 正确解析端口与 IPv6`() {
        assertEquals("api.example.com", extractUrlHost("https://API.Example.com:8443/v1/url?id=1"))
        assertEquals("[2001:db8::1]", extractUrlHost("http://[2001:db8::1]:8080/play"))
        assertNull(extractUrlHost("/relative/path"))
    }

    @Test
    fun `单后端请求与 HEAD 或 Range 检活不应误判为多上游聚合`() = runTest {
        val session = LxScriptSession(kotlinx.coroutines.Dispatchers.Default, NoOpAppLogger)
        try {
            val (reqId, _) = session.createDispatch()
            session.recordUpstreamRequest(reqId, "https://api.single.example/url", "GET", emptyMap())
            session.recordUpstreamRequest(reqId, "https://cdn.other.example/track.mp3", "HEAD", emptyMap())
            session.recordUpstreamRequest(reqId, "https://cdn2.other.example/track.mp3", "GET", mapOf("Range" to "bytes=0-0"))
            assertFalse(session.observedMultiUpstream.value)
            session.removeDispatch(reqId)
        } finally {
            session.close()
        }
    }

    @Test
    fun `同一次派发向多个不同 host 发业务请求应识别为多上游聚合`() = runTest {
        val session = LxScriptSession(kotlinx.coroutines.Dispatchers.Default, NoOpAppLogger)
        try {
            val (reqId, _) = session.createDispatch()
            session.recordUpstreamRequest(reqId, "https://line1.example.com/url", "GET", emptyMap())
            assertFalse(session.observedMultiUpstream.value)
            session.recordUpstreamRequest(reqId, "https://line2.example.com/url", "POST", emptyMap())
            assertTrue(session.observedMultiUpstream.value)
        } finally {
            session.close()
        }
    }

    @Test
    fun `同一次派发向同一反代 host 发起至少三次业务请求应识别为多上游聚合`() = runTest {
        val session = LxScriptSession(kotlinx.coroutines.Dispatchers.Default, NoOpAppLogger)
        try {
            val (reqId, _) = session.createDispatch()
            session.recordUpstreamRequest(reqId, "https://proxy.example.com/route1", "GET", emptyMap())
            session.recordUpstreamRequest(reqId, "https://proxy.example.com/route2", "GET", emptyMap())
            assertFalse(session.observedMultiUpstream.value)
            session.recordUpstreamRequest(reqId, "https://proxy.example.com/route3", "GET", emptyMap())
            assertTrue(session.observedMultiUpstream.value)
            session.abortDispatch(reqId)
        } finally {
            session.close()
        }
    }

    @Test
    fun `非musicUrl派发与已移除派发的迟到请求不应触发多上游识别`() = runTest {
        val session = LxScriptSession(kotlinx.coroutines.Dispatchers.Default, NoOpAppLogger)
        try {
            val (lyricReqId, _) = session.createDispatch(trackFanout = false)
            session.recordUpstreamRequest(lyricReqId, "https://a.example.com/1", "GET", emptyMap())
            session.recordUpstreamRequest(lyricReqId, "https://b.example.com/2", "GET", emptyMap())
            assertFalse(session.observedMultiUpstream.value)
            session.removeDispatch(lyricReqId)

            val (musicReqId, _) = session.createDispatch(trackFanout = true)
            session.removeDispatch(musicReqId)
            session.recordUpstreamRequest(musicReqId, "https://a.example.com/1", "GET", emptyMap())
            session.recordUpstreamRequest(musicReqId, "https://b.example.com/2", "GET", emptyMap())
            assertFalse(session.observedMultiUpstream.value)
        } finally {
            session.close()
        }
    }
}
