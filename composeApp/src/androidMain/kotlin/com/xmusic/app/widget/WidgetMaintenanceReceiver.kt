package com.xmusic.app.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.xmusic.app.BackgroundAutoStart
import com.xmusic.app.XMusicApplication

/**
 * 用户在「桌面播放挂件」弹窗声明允许后台自启动后，开机或应用更新时启动进程，
 * 由 Application 与 [PlaybackWidget.reconcile] 把挂件校正到断点状态。
 */
class WidgetMaintenanceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> Unit
            else -> return
        }
        if (!BackgroundAutoStart.isAllowed(context)) return
        val app = context.applicationContext as? XMusicApplication ?: return
        app.playbackWidget.reconcile()
    }
}
