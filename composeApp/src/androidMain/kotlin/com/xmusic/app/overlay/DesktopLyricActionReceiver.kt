package com.xmusic.app.overlay

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.xmusic.app.XMusicApplication

/**
 * 桌面歌词锁定通知栏快捷操作广播接收器（仅应用内部触发，用于一键解锁或关闭）。
 */
class DesktopLyricActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val manager = (context.applicationContext as? XMusicApplication)?.desktopLyricManager ?: return
        when (intent.action) {
            ACTION_UNLOCK -> manager.unlockFromNotification()
            ACTION_DISABLE -> manager.disableFromNotification()
        }
    }

    companion object {
        const val ACTION_UNLOCK = "com.xmusic.app.action.DESKTOP_LYRIC_UNLOCK"
        const val ACTION_DISABLE = "com.xmusic.app.action.DESKTOP_LYRIC_DISABLE"
    }
}
