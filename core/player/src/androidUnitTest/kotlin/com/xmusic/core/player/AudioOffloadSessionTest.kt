package com.xmusic.core.player

import androidx.media3.common.PlaybackException
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AudioOffloadSessionTest {
    private val initError = PlaybackException.ERROR_CODE_AUDIO_TRACK_OFFLOAD_INIT_FAILED
    private val writeError = PlaybackException.ERROR_CODE_AUDIO_TRACK_OFFLOAD_WRITE_FAILED

    @Test
    fun `原速可用固定速率卸载且仅跨变速边界时重新选轨`() {
        val session = AudioOffloadSession(33)
        session.updatePreference(true)
        assertFalse(session.requiresSpeedChange)
        assertFalse(session.updateSpeed(1f, 1f))
        assertTrue(session.updateSpeed(1.25f, 1f))
        assertTrue(session.requiresSpeedChange)
        assertFalse(session.updateSpeed(0.75f, 1f))
        assertTrue(session.updateSpeed(1f, 1f))
        assertFalse(session.requiresSpeedChange)
        assertTrue(session.updateSpeed(1f, 1.1f))
    }

    @Test
    fun `变速后开启开关保留能力要求且恢复原速不解除熔断`() {
        val session = AudioOffloadSession(37)
        assertFalse(session.updateSpeed(1.5f, 1f))
        assertTrue(session.updatePreference(true))
        assertTrue(session.requiresSpeedChange)
        assertTrue(session.trip(writeError, true))
        assertFalse(session.updateSpeed(1f, 1f))
        assertFalse(session.updatePreference(true))
        assertFalse(session.enabled)
    }

    @Test
    fun `默认关闭且旧系统开启偏好后仍使用常规解码`() {
        val legacy = AudioOffloadSession(32)
        assertFalse(legacy.updatePreference(true))
        val session = AudioOffloadSession(37)
        assertFalse(session.enabled)
        assertFalse(session.trip(initError, true))
        assertTrue(session.updatePreference(true))
        assertFalse(session.updatePreference(true))
        assertTrue(session.updatePreference(false))
        assertFalse(session.enabled)
        assertTrue(session.updatePreference(true))
    }

    @Test
    fun `旧曲目回调和非卸载错误不触发熔断`() {
        val session = AudioOffloadSession(33)
        session.updatePreference(true)
        assertFalse(session.trip(writeError, currentError = false))
        assertFalse(session.trip(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, true))
        assertFalse(session.trip(PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED, true))
        assertFalse(session.trip(PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED, true))
        assertTrue(session.enabled)
    }

    @Test
    fun `初始化和写入错误共享一次回退额度且新会话独立`() {
        for (first in listOf(initError, writeError)) {
            val session = AudioOffloadSession(33)
            assertTrue(session.updatePreference(true))
            assertTrue(session.trip(first, true))
            session.updatePreference(false)
            assertFalse(session.updatePreference(true))
            assertFalse(session.enabled)
            assertFalse(session.trip(initError, true))
            assertFalse(session.trip(writeError, true))
        }
    }
}
