package com.xmusic.app

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.widget.Toast
import com.xmusic.app.widget.ExpandedPlaybackWidgetProvider
import com.xmusic.app.widget.PlaybackWidgetProvider
import com.xmusic.app.widget.WidgetMaintenanceReceiver

/**
 * 用户在本机声明的「允许后台自启动」。系统自启动权限无法直接读取，
 * 这里记录用户意图，并据此开关开机/应用更新后的挂件自愈广播；入口在「桌面播放挂件」弹窗。
 */
internal object BackgroundAutoStart {
    private const val PREFS_NAME = "widget_state"
    private const val KEY_ALLOWED = "allow_background_auto_start"

    fun isAllowed(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ALLOWED, false)

    /** 挂件弹窗里点「开启并去配置」：记录意图并启用挂件自愈广播。 */
    fun allow(context: Context) {
        prefs(context).edit().putBoolean(KEY_ALLOWED, true).apply()
        setReceiverState(context, PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
    }

    /**
     * 迁移：旧版本在关闭开关时把组件显式置为 DISABLED，该状态会跨版本保留并覆盖 manifest 默认值。
     * 启动时重置为 DEFAULT，让组件是否接收广播重新跟随 manifest。
     */
    fun resetReceiverState(context: Context) {
        if (receiverState(context) == PackageManager.COMPONENT_ENABLED_STATE_DISABLED) {
            setReceiverState(context, PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
        }
    }

    private fun receiverState(context: Context): Int =
        context.packageManager.getComponentEnabledSetting(
            ComponentName(context, WidgetMaintenanceReceiver::class.java)
        )

    private fun setReceiverState(context: Context, state: Int) {
        runCatching {
            context.packageManager.setComponentEnabledSetting(
                ComponentName(context, WidgetMaintenanceReceiver::class.java),
                state,
                PackageManager.DONT_KILL_APP
            )
        }
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}

/** 请求成功只表示桌面受理，添加状态由实际绑定的挂件决定。 */
internal fun Activity.requestPlaybackWidget(expanded: Boolean) {
    val manager = AppWidgetManager.getInstance(this)
    val provider = if (expanded) ExpandedPlaybackWidgetProvider::class.java else PlaybackWidgetProvider::class.java
    val component = ComponentName(this, provider)
    val accepted = try {
        manager.isRequestPinAppWidgetSupported &&
            manager.requestPinAppWidget(component, null, null)
    } catch (_: SecurityException) {
        false
    } catch (_: IllegalStateException) {
        false
    }
    if (!accepted) {
        showManualWidgetHint()
        return
    }
    // 部分桌面接收请求后会直接关闭确认页。仅当本页仍在前台且没有对应挂件时提示。
    window.decorView.postDelayed({
        if (!isFinishing && !isDestroyed && hasWindowFocus() && manager.getAppWidgetIds(component).isEmpty()) {
            showManualWidgetHint()
        }
    }, 1500L)
}

private fun Activity.showManualWidgetHint() {
    Toast.makeText(this, "若未弹出添加窗口，请长按桌面空白处，在卡片或小组件中找到 XMusic", Toast.LENGTH_LONG).show()
}
