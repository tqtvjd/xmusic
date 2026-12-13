package com.xmusic.app.widget

import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.player.PlaybackWidgetCommand
import kotlin.test.Test
import kotlin.test.assertEquals

class WidgetPlaybackStatusTest {
    @Test
    fun `冷启动首次播放可执行且过期暂停按钮不会起播`() {
        assertEquals(true, WidgetControl.PLAY.serviceCommand?.shouldExecute(playing = false))
        assertEquals(false, WidgetControl.PAUSE.serviceCommand?.shouldExecute(playing = false))
    }

    @Test
    fun `通知栏已起播时旧播放按钮不暂停且暂停按钮仍可用`() {
        assertEquals(false, WidgetControl.PLAY.serviceCommand?.shouldExecute(playing = true))
        assertEquals(true, WidgetControl.PAUSE.serviceCommand?.shouldExecute(playing = true))
    }

    @Test
    fun `加载中不重复起播且旧版混用的按钮只刷新`() {
        assertEquals(false, PlaybackWidgetCommand.PLAY.shouldExecute(playing = false, busy = true))
        assertEquals(null, WidgetControl.entries[2].serviceCommand)
        assertEquals(PlaybackWidgetCommand.PAUSE, WidgetControl.entries[3].serviceCommand)
        assertEquals(PlaybackWidgetCommand.PLAY, WidgetControl.PLAY.serviceCommand)
    }

    @Test
    fun `移除任务前先清除播放中和加载中两种残留`() {
        for (state in listOf(PlaybackStatus.PLAYING, PlaybackStatus.LOADING, PlaybackStatus.BUFFERING)) {
            assertEquals(PlaybackStatus.PAUSED, widgetPlaybackStatus(state, null, true, true))
        }
    }

    @Test
    fun `移除任务后以会话实时信号修正旧控制器状态`() {
        assertEquals(PlaybackStatus.PAUSED, widgetPlaybackStatus(PlaybackStatus.PLAYING, null, false, false))
        assertEquals(PlaybackStatus.PLAYING, widgetPlaybackStatus(PlaybackStatus.PAUSED, null, true, false))
    }

    @Test
    fun `正常切歌时保留加载提示且起播后清理旧失败`() {
        assertEquals(PlaybackStatus.LOADING, widgetPlaybackStatus(PlaybackStatus.LOADING, null, true, false))
        assertEquals(PlaybackStatus.PLAYING, widgetPlaybackStatus(PlaybackStatus.PLAYING, PlaybackStatus.ERROR, true, false))
    }
}
