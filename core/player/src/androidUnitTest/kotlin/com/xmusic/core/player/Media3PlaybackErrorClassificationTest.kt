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
}
