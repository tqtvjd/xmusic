package com.xmusic.app.diagnostics

import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlin.test.Test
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
}
