package com.xmusic.app.diagnostics

import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SentryNonFatalQuotaGuardTest {

    private open class HttpDataSourceException(msg: String) : RuntimeException(msg)
    private class ObfuscatedHttpSubclass(msg: String) : HttpDataSourceException(msg)
    private class UnrecognizedInputFormatException(msg: String) : RuntimeException(msg)
    private class DecoderInitException(msg: String) : RuntimeException(msg)
    private class HttpRequestTimeoutException(msg: String) : RuntimeException(msg)

    @Test
    fun `外部网络、脚本与外部音源播放失败降级不消耗配额，内部解码器异常保留上报`() {
        val guard = SentryNonFatalQuotaGuard(maxPerSession = 5)

        assertFalse(guard.shouldCapture(IllegalStateException("script err"), "QuickJsLxScriptEngine"))
        assertFalse(guard.shouldCapture(IllegalStateException("ktor err"), "KtorNetworkHttpClient"))
        assertFalse(guard.shouldCapture(IllegalStateException("close err"), "LxScriptSession"))
        assertFalse(guard.shouldCapture(HttpDataSourceException("403 forbidden"), "Media3AudioEngine"))
        // 即使子类名被混淆，沿父类链仍可识别 HttpDataSourceException
        assertFalse(guard.shouldCapture(ObfuscatedHttpSubclass("403 subclass"), "Media3AudioEngine"))
        assertFalse(guard.shouldCapture(RuntimeException("wrapped", UnrecognizedInputFormatException("bad container")), "Media3AudioEngine"))
        assertFalse(guard.shouldCapture(HttpRequestTimeoutException("timeout"), "SongListRepo"))
        assertFalse(guard.shouldCapture(UnknownHostException("offline"), "UpdateViewModel"))
        assertFalse(guard.shouldCapture(SocketTimeoutException("slow"), "UpdateViewModel"))

        // 内部解码器故障不被误伤，仍可上报 Sentry
        assertTrue(guard.shouldCapture(DecoderInitException("decoder failed"), "Media3AudioEngine"))

        // 真正崩溃场景不受噪音过滤影响
        assertFalse(SentryNonFatalQuotaGuard.isNoiseThrowable(UnknownHostException("crash"), isCrashed = true))
    }

    @Test
    fun `单会话内同类非致命仅放行一次且总数不超过上限`() {
        val guard = SentryNonFatalQuotaGuard(maxPerSession = 3)

        assertTrue(guard.shouldCapture(IllegalStateException("e1"), "XMusicPlaybackService"))
        // 同 tag + 同异常类重复出现被抑制
        assertFalse(guard.shouldCapture(IllegalStateException("e1 again"), "XMusicPlaybackService"))

        // 不同 tag 或不同异常类在上限内放行
        assertTrue(guard.shouldCapture(SecurityException("fgs"), "XMusicPlaybackService"))
        assertTrue(guard.shouldCapture(IllegalStateException("ipc"), "PlaybackWidget"))

        // 达到单会话上限 3 条后，新的非致命也被拦截
        assertFalse(guard.shouldCapture(RuntimeException("4th"), "AndroidUserPreferencesStorage"))
    }

    @Test
    fun `限频事件守卫在24小时内仅放行一次且异常不消耗配额`() {
        var now = 1_000_000L
        val store = mutableMapOf<String, Long>()
        val guard = SentryRateLimitedEventGuard(
            readTimestamp = { key -> store[key] ?: 0L },
            writeTimestamp = { key, ts -> store[key] = ts },
            nowMs = { now }
        )
        val windowMs = 24L * 60L * 60L * 1000L

        var sentCount = 0
        // 动作抛异常时不写入时间戳，下次允许重试
        runCatching {
            guard.runIfAllowed("lx_unsupported_api:utils.crypto.aesEncrypt", windowMs) {
                error("模拟 Sentry 上报失败")
            }
        }
        assertTrue(store.isEmpty())

        // 首次成功上报放行
        assertTrue(
            guard.runIfAllowed("lx_unsupported_api:utils.crypto.aesEncrypt", windowMs) {
                sentCount++
            }
        )
        assertEquals(1, sentCount)

        // 24 小时内同一 key 再次触发被拦截
        now += 23L * 60L * 60L * 1000L
        assertFalse(
            guard.runIfAllowed("lx_unsupported_api:utils.crypto.aesEncrypt", windowMs) {
                sentCount++
            }
        )
        assertEquals(1, sentCount)

        // 不同 key 独立限频
        assertTrue(
            guard.runIfAllowed("lx_unsupported_api:utils.zlib.inflate", windowMs) {
                sentCount++
            }
        )
        assertEquals(2, sentCount)

        // 超过 24 小时后再次放行
        now += 2L * 60L * 60L * 1000L
        assertTrue(
            guard.runIfAllowed("lx_unsupported_api:utils.crypto.aesEncrypt", windowMs) {
                sentCount++
            }
        )
        assertEquals(3, sentCount)

        // 时钟回拨（now < last）不会导致永久锁死
        now -= 10_000L
        assertTrue(
            guard.runIfAllowed("lx_unsupported_api:utils.crypto.aesEncrypt", windowMs) {
                sentCount++
            }
        )
        assertEquals(4, sentCount)
    }
}
