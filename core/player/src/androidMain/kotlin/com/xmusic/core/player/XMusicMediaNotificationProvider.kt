package com.xmusic.core.player

import android.app.Notification
import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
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
 * 计算系统媒体通知栏应用名称后的副标题提示文案（位于应用名右侧：`XMusic · 正在加载...`）。
 * 优先展示显式加载状态（如“正在加载音源...” / “正在加载歌曲...”），其次在播放器缓冲时展示“正在缓冲...”。
 */
internal fun resolveNotificationStatusSubText(
    loadingStatus: String?,
    playbackState: Int,
    isLoading: Boolean
): String? {
    val explicit = loadingStatus?.trim()?.takeIf { it.isNotEmpty() }
    if (explicit != null) return explicit
    if (playbackState == Player.STATE_BUFFERING && isLoading) return "正在缓冲..."
    return null
}

/**
 * 创建面向 Android 系统媒体控制与各厂商岛形态（原子岛 / 流体云 / 超级岛）优化的 Media3 通知提供器：
 * - 固定独立媒体通知渠道（IMPORTANCE_LOW，由 DefaultMediaNotificationProvider 创建，避免高优先级弹窗打断上岛动画）；
 * - 使用 XMusic 专属纯白透明底矢量小图标，确保折叠胶囊态与状态栏显示清晰统一；
 * - 在加载音源、加载歌曲或缓冲期于应用名称后附加状态提示。
 */
@OptIn(UnstableApi::class)
internal fun createXMusicMediaNotificationProvider(
    context: Context,
    config: MediaNotificationConfig = defaultMediaNotificationConfig(),
    loadingStatusProvider: () -> String? = { null }
): MediaNotification.Provider {
    val appContext = context.applicationContext
    val delegate = DefaultMediaNotificationProvider.Builder(context)
        .setChannelId(config.channelId)
        .setChannelName(config.channelNameResId)
        .setNotificationId(config.notificationId)
        .build()
        .apply {
            setSmallIcon(config.smallIconResId)
        }

    fun applySubText(notification: MediaNotification, session: MediaSession): MediaNotification = runCatching {
        val player = session.player
        val subText = resolveNotificationStatusSubText(
            loadingStatus = loadingStatusProvider(),
            playbackState = player.playbackState,
            isLoading = player.isLoading
        )
        val currentSubText = notification.notification.extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()
        if (currentSubText == subText) return@runCatching notification
        val rebuilt = Notification.Builder.recoverBuilder(appContext, notification.notification)
            .setSubText(subText)
            .build()
        MediaNotification(notification.notificationId, rebuilt)
    }.getOrDefault(notification)

    return object : MediaNotification.Provider {
        override fun createNotification(
            mediaSession: MediaSession,
            mediaButtonPreferences: ImmutableList<CommandButton>,
            actionFactory: MediaNotification.ActionFactory,
            onNotificationChangedCallback: MediaNotification.Provider.Callback
        ): MediaNotification {
            val base = delegate.createNotification(
                mediaSession,
                mediaButtonPreferences,
                actionFactory
            ) { updated ->
                onNotificationChangedCallback.onNotificationChanged(applySubText(updated, mediaSession))
            }
            return applySubText(base, mediaSession)
        }

        override fun handleCustomCommand(
            session: MediaSession,
            action: String,
            extras: Bundle
        ): Boolean = delegate.handleCustomCommand(session, action, extras)

        override fun getNotificationChannelInfo(): MediaNotification.Provider.NotificationChannelInfo =
            delegate.notificationChannelInfo
    }
}
