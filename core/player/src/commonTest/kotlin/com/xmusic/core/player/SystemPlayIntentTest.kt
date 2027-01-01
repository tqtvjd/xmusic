package com.xmusic.core.player

import com.xmusic.core.model.PlaybackMode
import com.xmusic.core.model.PlaybackStatus
import kotlin.test.Test
import kotlin.test.assertEquals

class SystemPlayIntentTest {
    @Test
    fun 加载和缓冲时接受系统暂停但不重复起播() {
        for (status in listOf(PlaybackStatus.LOADING, PlaybackStatus.BUFFERING)) {
            var pauses = 0
            val controls = SessionControls(
                actions = { playbackActions(1, 0, PlaybackMode.ORDER, status) },
                play = { error("等待期间不应重复播放") },
                pause = { pauses++ },
                seek = {}
            )
            controls.handleSystemPlayIntent(false) { error("暂停不应启动前台服务") }
            controls.handleSystemPlayIntent(true) { error("等待期间不应启动前台服务") }
            assertEquals(1, pauses)
        }
    }
}
