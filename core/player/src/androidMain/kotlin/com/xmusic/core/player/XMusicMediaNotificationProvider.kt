package com.xmusic.core.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaNotification
import com.xmusic.core.model.Track

internal const val MEDIA_NOTIFICATION_CHANNEL_ID = "xmusic.playback.media"
internal const val MEDIA_NOTIFICATION_ID = 7800

/**
 * 媒体通知静态配置快照（便于纯 JVM 单测校验渠道、通知 ID 与小图标配置）。
 */
internal data class MediaNotificationConfig(
    val channelId: String,
    val channelNameResId: Int,
    val notificationId: Int,
    val smallIconResId: Int
)

internal fun defaultMediaNotificationConfig(): MediaNotificationConfig = MediaNotificationConfig(
    channelId = MEDIA_NOTIFICATION_CHANNEL_ID,
    channelNameResId = R.string.xmusic_media_notification_channel_name,
    notificationId = MEDIA_NOTIFICATION_ID,
    smallIconResId = R.drawable.ic_xmusic_notification
)

/**
 * 仅对正数曲目时长写入 MediaMetadata.durationMs，避免 0 或负数污染系统进度条。
 */
internal fun resolveMetadataDurationMs(durationMs: Long): Long? = durationMs.takeIf { it > 0L }

/**
 * 统一构造面向 Media3 与系统媒体容器（锁屏 / 通知栏 / 原子岛 / 流体云 / 超级岛）的曲目元数据。
 * 预先填入已知时长，避免流媒体起播缓冲期胶囊进度条隐藏或闪烁。
 */
@OptIn(UnstableApi::class)
internal fun buildTrackMediaMetadata(
    track: Track,
    markPlayable: Boolean = false
): MediaMetadata = MediaMetadata.Builder()
    .setTitle(track.name)
    .setArtist(track.artist)
    .setAlbumTitle(track.album)
    .apply {
        resolveMetadataDurationMs(track.durationMs)?.let(::setDurationMs)
        if (markPlayable) {
            setIsBrowsable(false)
            setIsPlayable(true)
        }
        track.coverUrl?.takeIf(String::isNotBlank)?.let { cover ->
            setArtworkUri(Uri.parse(cover))
        }
    }
    .build()

/**
 * 创建面向 Android 系统媒体控制与各厂商岛形态（原子岛 / 流体云 / 超级岛）优化的 Media3 通知提供器：
 * - 固定独立媒体通知渠道（IMPORTANCE_LOW，由 DefaultMediaNotificationProvider 创建，避免高优先级弹窗打断上岛动画）；
 * - 使用 XMusic 专属纯白透明底矢量小图标，确保折叠胶囊态与状态栏显示清晰统一。
 */
@OptIn(UnstableApi::class)
internal fun createXMusicMediaNotificationProvider(
    context: Context,
    config: MediaNotificationConfig = defaultMediaNotificationConfig()
): MediaNotification.Provider {
    return DefaultMediaNotificationProvider.Builder(context)
        .setChannelId(config.channelId)
        .setChannelName(config.channelNameResId)
        .setNotificationId(config.notificationId)
        .build()
        .apply {
            setSmallIcon(config.smallIconResId)
        }
}
