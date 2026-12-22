package com.xmusic.app.diagnostics

import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SentryNonFatalQuotaGuardTest {

    private class PlaybackException(msg: String) : RuntimeException(msg)
    private class HttpRequestTimeoutException(msg: String) : RuntimeException(msg)

    @Test
    fun `外部网络、脚本与直链播放失败降级不消耗配额`() {
        val guard = SentryNonFatalQuotaGuard(maxPerSession = 5)

        assertFalse(guard.shouldCapture(IllegalStateException("script err"), "QuickJsLxScriptEngine"))
        assertFalse(guard.shouldCapture(IllegalStateException("ktor err"), "KtorNetworkHttpClient"))
        assertFalse(guard.shouldCapture(IllegalStateException("close err"), "LxScriptSession"))
        assertFalse(guard.shouldCapture(PlaybackException("403 forbidden"), "Media3AudioEngine"))
        assertFalse(guard.shouldCapture(HttpRequestTimeoutException("timeout"), "SongListRepo"))
        assertFalse(guard.shouldCapture(UnknownHostException("offline"), "UpdateViewModel"))
        assertFalse(guard.shouldCapture(SocketTimeoutException("slow"), "UpdateViewModel"))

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
