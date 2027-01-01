package com.xmusic.core.player

import androidx.media3.common.PlaybackException
import com.xmusic.core.model.PlaybackErrorKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class Media3PlaybackErrorClassificationTest {

    @Test
    fun `HTTP 403 归类为 HTTP_FORBIDDEN 且属于外部源错误`() {
        val code = PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS

        assertEquals(PlaybackErrorKind.HTTP_FORBIDDEN, classifyPlaybackErrorCode(code, httpStatusCode = 403))
        assertTrue(isExternalSourcePlaybackErrorCode(code))
    }

    @Test
    fun `HTTP 500 仍属于外部源错误但不误判为 HTTP_FORBIDDEN`() {
        val code = PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS

        assertEquals(PlaybackErrorKind.GENERIC, classifyPlaybackErrorCode(code, httpStatusCode = 500))
        assertTrue(isExternalSourcePlaybackErrorCode(code))
    }

    @Test
    fun `容器格式不支持归类为 UNSUPPORTED_FORMAT 且属于外部源错误`() {
        val unsupported = PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED
        val malformed = PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED

        assertEquals(PlaybackErrorKind.UNSUPPORTED_FORMAT, classifyPlaybackErrorCode(unsupported))
        assertEquals(PlaybackErrorKind.UNSUPPORTED_FORMAT, classifyPlaybackErrorCode(malformed))
        assertTrue(isExternalSourcePlaybackErrorCode(unsupported))
        assertTrue(isExternalSourcePlaybackErrorCode(malformed))
    }

    @Test
    fun `内部解码器初始化失败不属于外部源错误`() {
        val code = PlaybackException.ERROR_CODE_DECODER_INIT_FAILED

        assertEquals(PlaybackErrorKind.GENERIC, classifyPlaybackErrorCode(code))
        assertFalse(isExternalSourcePlaybackErrorCode(code))
    }

    @Test
    fun `硬解失败归类为 UNSUPPORTED_FORMAT 以便触发坏缓存清理与换源兜底`() {
        val code = PlaybackException.ERROR_CODE_DECODING_FAILED

        assertEquals(PlaybackErrorKind.UNSUPPORTED_FORMAT, classifyPlaybackErrorCode(code))
        assertFalse(isExternalSourcePlaybackErrorCode(code))
    }

    @Test
    fun `卡顿超时错误仅在同一播放窗口且有意播放时触发一次原位自愈`() {
        val timeout = PlaybackException.ERROR_CODE_TIMEOUT
        assertTrue(isStuckPlayerTimeoutErrorCode(timeout))
        assertFalse(isStuckPlayerTimeoutErrorCode(PlaybackException.ERROR_CODE_DECODING_FAILED))

        assertTrue(
            shouldAttemptStuckPlaybackSelfHeal(
                errorCode = timeout,
                currentWindowId = "xm-load:1:track-1",
                lastRecoveredWindowId = null,
                playWhenReady = true
            )
        )
        assertFalse(
            shouldAttemptStuckPlaybackSelfHeal(
                errorCode = timeout,
                currentWindowId = "xm-load:1:track-1",
                lastRecoveredWindowId = "xm-load:1:track-1",
                playWhenReady = true
            )
        )
        assertFalse(
            shouldAttemptStuckPlaybackSelfHeal(
                errorCode = timeout,
                currentWindowId = "xm-load:1:track-1",
                lastRecoveredWindowId = null,
                playWhenReady = false
            )
        )
        assertTrue(
            shouldAttemptStuckPlaybackSelfHeal(
                errorCode = timeout,
                currentWindowId = "xm-load:2:track-1",
                lastRecoveredWindowId = "xm-load:1:track-1",
                playWhenReady = true
            )
        )
    }

    @Test
    fun `STATE_IDLE 先行回调时正确抑制 ERROR 泄露并在二次超时放行报错`() {
        val timeout = PlaybackException.ERROR_CODE_TIMEOUT
        val window = "xm-load:1:track-1"

        // 1. onPlayerError 尚未标记但 STATE_IDLE 先回调时，应抑制 ERROR 防止击穿自愈
        assertTrue(
            shouldSuppressErrorForStuckSelfHeal(
                errorCode = timeout,
                currentWindowId = window,
                lastRecoveredWindowId = null,
                recoveryInFlightWindowId = null,
                playWhenReady = true
            )
        )
        // 2. 已进入 in-flight（lastRecovered 已记录、post 尚未执行），仍需保持抑制（即使期间用户暂停）
        assertTrue(
            shouldSuppressErrorForStuckSelfHeal(
                errorCode = timeout,
                currentWindowId = window,
                lastRecoveredWindowId = window,
                recoveryInFlightWindowId = window,
                playWhenReady = false
            )
        )
        // 3. 自愈执行完毕（in-flight 清零）后若同一窗口二次超时，不再抑制，正常上报 ERROR
        assertFalse(
            shouldSuppressErrorForStuckSelfHeal(
                errorCode = timeout,
                currentWindowId = window,
                lastRecoveredWindowId = window,
                recoveryInFlightWindowId = null,
                playWhenReady = true
            )
        )
        // 4. 非超时错误绝不抑制
        assertFalse(
            shouldSuppressErrorForStuckSelfHeal(
                errorCode = PlaybackException.ERROR_CODE_DECODING_FAILED,
                currentWindowId = window,
                lastRecoveredWindowId = null,
                recoveryInFlightWindowId = window,
                playWhenReady = true
            )
        )
    }
}
