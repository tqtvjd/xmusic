package com.xmusic.app

import android.app.Activity
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import com.xmusic.feature.settings.BackgroundProtectionStatus

/**
 * Media3 默认媒体通知渠道与 XMusic 恢复播放渠道 ID。
 * 当应用总通知开关开启、但媒体播放渠道被单独关闭时，需识别为未开启并精准引导至渠道设置页。
 */
private val PLAYBACK_NOTIFICATION_CHANNEL_IDS = listOf(
    "default_channel_id",
    "xmusic.playback.resumption"
)

/**
 * 读取当前设备的后台播放保护状态（电池优化忽略状态 + 系统通知与媒体渠道开关状态）。
 */
internal fun Context.readBackgroundProtectionStatus(): BackgroundProtectionStatus {
    val batteryIgnored = runCatching {
        val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
        powerManager?.isIgnoringBatteryOptimizations(packageName) == true
    }.getOrDefault(false)
    val notificationsEnabled = runCatching {
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val appEnabled = notificationManager?.areNotificationsEnabled() != false
        appEnabled && findBlockedPlaybackChannelId(notificationManager) == null
    }.getOrDefault(true)
    return BackgroundProtectionStatus(
        batteryOptimizationIgnored = batteryIgnored,
        notificationsEnabled = notificationsEnabled
    )
}

/**
 * 查找被用户单独关闭（IMPORTANCE_NONE）的播放通知渠道 ID。
 */
internal fun Context.findBlockedPlaybackNotificationChannelId(): String? = runCatching {
    val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
    findBlockedPlaybackChannelId(notificationManager)
}.getOrNull()

private fun findBlockedPlaybackChannelId(notificationManager: NotificationManager?): String? {
    if (notificationManager == null) return null
    return PLAYBACK_NOTIFICATION_CHANNEL_IDS.firstOrNull { channelId ->
        val channel = notificationManager.getNotificationChannel(channelId)
        channel != null && channel.importance == NotificationManager.IMPORTANCE_NONE
    }
}

/**
 * 引导用户忽略电池优化：未开启时优先通过调用方提供的 launcher 弹出系统直达确认框，
 * 失败或已开启时回退至电池优化列表或应用信息页。
 */
internal fun Activity.openBatteryOptimizationSettings(
    alreadyIgnored: Boolean,
    launchForResult: (Intent) -> Boolean = ::tryStartActivity
) {
    val opened = if (!alreadyIgnored) {
        launchForResult(
            Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:$packageName")
            )
        ) || tryStartActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    } else {
        tryStartActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    }
    if (!opened) {
        openAppInfoSettings()
        Toast.makeText(this, "请在「耗电管理」或「电池」中允许 XMusic 不受省电限制", Toast.LENGTH_LONG).show()
    }
}

/**
 * 打开系统应用通知设置页；若应用总开关开启但媒体通知渠道被单独关闭，优先直达该渠道设置页。
 */
internal fun Activity.openAppNotificationSettings() {
    val blockedChannelId = findBlockedPlaybackNotificationChannelId()
    val openedChannel = if (blockedChannelId != null) {
        val channelIntent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            .putExtra(Settings.EXTRA_CHANNEL_ID, blockedChannelId)
        tryStartActivity(channelIntent)
    } else {
        false
    }
    if (openedChannel) return

    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
    if (!tryStartActivity(intent)) {
        openAppInfoSettings()
    }
}

/**
 * 打开系统应用信息页，方便用户调整耗电管理、后台行为等厂商专属开关。
 */
internal fun Activity.openAppInfoSettings() {
    val detailsIntent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.parse("package:$packageName")
    )
    if (!tryStartActivity(detailsIntent)) {
        tryStartActivity(Intent(Settings.ACTION_SETTINGS))
    }
}

private fun Activity.tryStartActivity(intent: Intent): Boolean = try {
    startActivity(intent)
    true
} catch (_: RuntimeException) {
    false
}
