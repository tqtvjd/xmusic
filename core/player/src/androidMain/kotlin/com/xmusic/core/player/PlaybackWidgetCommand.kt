package com.xmusic.core.player

import android.content.Context
import android.content.Intent
import java.util.UUID

/** 由同进程的小组件接收器转交给播放服务的动作。 */
enum class PlaybackWidgetCommand {
    PLAY, PAUSE, PREVIOUS, NEXT;

    /** 接收器和服务分别采样，避免派发期间的状态变化导致反向操作。 */
    fun shouldExecute(playing: Boolean, busy: Boolean = false): Boolean = when (this) {
        PLAY -> !playing && !busy
        PAUSE -> playing
        PREVIOUS, NEXT -> true
    }

    private val action: String get() = "com.xmusic.app.widget.$name"

    fun asServiceIntent(context: Context): Intent =
        Intent(context, XMusicPlaybackService::class.java)
            .setAction(action)
            .putExtra(EXTRA_PROCESS_TOKEN, processToken)

    companion object {
        private const val EXTRA_PROCESS_TOKEN = "com.xmusic.app.widget.PROCESS_TOKEN"
        private val processToken = UUID.randomUUID().toString()

        internal fun readServiceIntent(intent: Intent?): PlaybackWidgetCommand? {
            if (intent?.getStringExtra(EXTRA_PROCESS_TOKEN) != processToken) return null
            return entries.firstOrNull { it.action == intent.action }
        }
    }
}

/** 仅在服务主线程使用，记录合并后的启动请求是否仍由小组件独占。 */
internal class WidgetCommandStarts {
    private var latestStartId: Int? = null
    private var mayStopService = true

    private var count = 0
    val busy get() = count > 0

    fun receive(startId: Int, navigation: Boolean = false): Boolean {
        val shouldHandle = !busy || navigation
        if (shouldHandle) count++
        latestStartId = startId
        return shouldHandle
    }

    fun receiveOtherStart() {
        if (latestStartId != null) mayStopService = false
    }

    fun finish(): Int? {
        if (!busy || --count > 0) return null
        val stopId = latestStartId.takeIf { mayStopService }
        latestStartId = null
        mayStopService = true
        return stopId
    }
}
