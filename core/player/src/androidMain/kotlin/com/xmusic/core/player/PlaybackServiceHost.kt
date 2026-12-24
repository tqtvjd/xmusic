package com.xmusic.core.player

import android.app.PendingIntent
import android.graphics.Bitmap
import android.net.Uri
import com.xmusic.core.model.CrashReporter
import com.xmusic.core.model.NoOpCrashReporter
import com.xmusic.core.model.PlaybackPreferences
import com.xmusic.core.model.Track
import kotlinx.coroutines.flow.StateFlow

/**
 * 播放服务宿主契约：由宿主应用（`XMusicApplication`）在进程启动时一次性注入，
 * 收拢原先散落在 [XMusicPlaybackService.Companion] 上的全部全局静态回调与状态提供者。
 */
data class PlaybackServiceHost(
    val sessionActivity: PendingIntent? = null,
    val playbackPreferencesProvider: (() -> StateFlow<PlaybackPreferences>)? = null,
    val recentTrack: (() -> Track?)? = null,
    val isFavoriteProvider: (() -> Boolean)? = null,
    val toggleFavoriteAction: (() -> Boolean)? = null,
    val widgetServiceCreated: ((() -> Boolean) -> Unit)? = null,
    val widgetPlaybackChanged: (() -> Unit)? = null,
    val widgetTaskRemoved: (() -> Unit)? = null,
    val widgetServiceDestroyed: (() -> Unit)? = null,
    val widgetCommandHandler: (suspend (PlaybackWidgetCommand, PlaybackSessionSnapshot) -> Unit)? = null,
    val widgetStartupFailure: (() -> Unit)? = null,
    val crashReporter: CrashReporter = NoOpCrashReporter,
    val resumptionProvider: PlaybackResumptionProvider? = null,
    /**
     * 可选的异步共享图片加载器（如 Coil SingletonImageLoader），使系统通知栏复用应用内图片内存/磁盘缓存，
     * 避免同一封面重复下载。加载完成后必须回调 `onResult`（失败传 `null` 以回退到 Media3 内置加载器）。
     */
    val loadArtworkBitmap: ((Uri, Int, (Bitmap?) -> Unit) -> Unit)? = null,
    /** 在线音频流发生真实卡顿（Rebuffer，排除本地缓存/首播/主动 seek）时上报估算带宽（bps）。 */
    val onPlaybackRebuffer: ((estimatedBitrateBps: Long?) -> Unit)? = null,
    /** 音频流有效下载带宽样本回调（bps），供被动弱网评估器加速退出弱网态。 */
    val onPlaybackBandwidthSample: ((estimatedBitrateBps: Long) -> Unit)? = null
)
