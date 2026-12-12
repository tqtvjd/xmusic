package com.xmusic.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.xmusic.app.R
import com.xmusic.app.XMusicApplication
import com.xmusic.app.storage.UserPreferencesStorage
import com.xmusic.app.storage.UserPreferencesViewModel
import com.xmusic.app.storage.containsDefaultFavorite
import com.xmusic.core.model.FavoriteCategory
import com.xmusic.core.model.PlaybackMode
import com.xmusic.core.model.PlaybackState
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.model.Track
import com.xmusic.core.player.AudioPlayerController
import com.xmusic.core.player.PlaybackWidgetCommand
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private const val ACTION_WIDGET_CONTROL = "com.xmusic.app.action.WIDGET_CONTROL"
private const val EXTRA_WIDGET_COMMAND = "command"
private const val DEFAULT_CELL_WIDTH_DP = 361

/**
 * 桌面回传的尺寸是含单元格间距的 dp 值：4 格约 361dp、3 格约 279dp、2 格约 197dp。
 * 3 格及以下收起封面与循环/收藏，只留三键与 40dp 控件。
 */
private const val COMPACT_CELL_WIDTH_DP = 300
private const val DISABLED_ICON_ALPHA = 97
private const val ENABLED_ICON_ALPHA = 255

/**
 * 小组件内的全部点击动作。前四项转交前台播放服务，模式与收藏在进程内直接处理。
 */
private enum class WidgetControl(val serviceCommand: PlaybackWidgetCommand?) {
    CYCLE_MODE(null),
    PREVIOUS(PlaybackWidgetCommand.PREVIOUS),
    PLAY(PlaybackWidgetCommand.PLAY),
    PAUSE(PlaybackWidgetCommand.PAUSE),
    NEXT(PlaybackWidgetCommand.NEXT),
    TOGGLE_FAVORITE(null)
}

private val PlaybackMode.labelRes: Int
    get() = when (this) {
        PlaybackMode.REPEAT_ALL -> R.string.playback_widget_mode_repeat_all
        PlaybackMode.REPEAT_ONE -> R.string.playback_widget_mode_repeat_one
        PlaybackMode.SHUFFLE -> R.string.playback_widget_mode_shuffle
        PlaybackMode.ORDER -> R.string.playback_widget_mode_order
    }

private val PlaybackMode.nextMode: PlaybackMode
    get() = when (this) {
        PlaybackMode.REPEAT_ALL -> PlaybackMode.REPEAT_ONE
        PlaybackMode.REPEAT_ONE -> PlaybackMode.SHUFFLE
        PlaybackMode.SHUFFLE -> PlaybackMode.ORDER
        PlaybackMode.ORDER -> PlaybackMode.REPEAT_ALL
    }

class PlaybackWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        (context.applicationContext as XMusicApplication).playbackWidget.refresh()
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: android.os.Bundle
    ) {
        // 宽度变化决定隐藏封面与循环/收藏，需要立即按新尺寸重绘。
        (context.applicationContext as XMusicApplication).playbackWidget.refresh()
    }

    override fun onDisabled(context: Context) {
        (context.applicationContext as XMusicApplication).playbackWidget.stop()
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_WIDGET_CONTROL) {
            super.onReceive(context, intent)
            return
        }
        val app = context.applicationContext as XMusicApplication
        val control = WidgetControl.entries.getOrNull(intent.getIntExtra(EXTRA_WIDGET_COMMAND, -1))
            ?: return
        when (control) {
            // 切换播放模式与收藏不涉及播放链路，避免无谓启动前台服务。
            WidgetControl.CYCLE_MODE -> app.playbackWidget.cyclePlaybackMode()
            WidgetControl.TOGGLE_FAVORITE -> app.playbackWidget.toggleFavorite()
            else -> {
                val command = control.serviceCommand ?: return
                try {
                    ContextCompat.startForegroundService(context, command.asServiceIntent(context))
                } catch (_: IllegalStateException) {
                    // 桌面启动器或系统限制启动时，保留打开播放页的入口。
                    app.playbackWidget.reportStartupFailure()
                }
            }
        }
    }
}

internal class PlaybackWidget(
    private val context: Context,
    private val preferences: UserPreferencesStorage,
    private val favorites: UserPreferencesViewModel,
    private val controllerProvider: () -> AudioPlayerController,
    private val scope: CoroutineScope,
    private val openPlayer: PendingIntent
) {
    private val manager = AppWidgetManager.getInstance(context)
    private val provider = ComponentName(context, PlaybackWidgetProvider::class.java)
    private val startupStatus = MutableStateFlow<PlaybackStatus?>(null)
    private var controller: AudioPlayerController? = null
    private var watchJob: Job? = null
    private var coverUrl: String? = null
    private var cover: Bitmap? = null

    fun attach(controller: AudioPlayerController) {
        if (this.controller !== controller) stop()
        this.controller = controller
        refresh()
    }

    fun stop() {
        watchJob?.cancel()
        watchJob = null
        coverUrl = null
        cover = null
    }

    fun reportStartupFailure() {
        startupStatus.value = PlaybackStatus.ERROR
        refresh()
    }

    fun setStartupStatus(status: PlaybackStatus?) {
        startupStatus.value = status
        refresh()
    }

    /**
     * 按 列表循环 → 单曲循环 → 随机 → 顺序 的既有顺序推进播放模式。
     * 播放器尚未恢复时只改写快照，避免创建空队列状态覆盖最近播放记录。
     */
    fun cyclePlaybackMode() {
        val active = controllerProvider()
        val state = active.state.value
        if (state.currentTrack == null && state.queue.isEmpty()) {
            preferences.loadPlaybackSnapshot()?.let { snapshot ->
                preferences.savePlaybackSnapshot(snapshot.copy(playbackMode = snapshot.playbackMode.nextMode))
            }
        } else {
            active.cyclePlaybackMode()
        }
        attach(active)
    }

    /** 直接切换默认收藏分组，不弹分组选择。 */
    fun toggleFavorite() {
        val track = currentTrack() ?: return
        favorites.toggleFavorite(track)
        refresh()
    }

    private fun currentTrack(): Track? {
        controller?.state?.value?.currentTrack?.let { return it }
        val snapshot = preferences.loadPlaybackSnapshot() ?: return null
        return snapshot.queue.getOrNull(snapshot.currentIndex) ?: snapshot.queue.firstOrNull()
    }

    fun refresh() {
        if (manager.getAppWidgetIds(provider).isEmpty()) return
        val active = controller
        val model = toModel(active?.state?.value, startupStatus.value, favorites.favoriteCategories.value)
        render(model, cover.takeIf { model.track?.coverUrl == coverUrl })
        if (watchJob?.isActive == true) return
        watchJob = scope.launch {
            if (active == null) {
                renderWithArtwork(model)
            } else {
                combine(active.state, startupStatus, favorites.favoriteCategories, ::toModel)
                    .distinctUntilChanged()
                    .collectLatest(::renderWithArtwork)
            }
        }
    }

    private fun toModel(
        state: PlaybackState?,
        startup: PlaybackStatus?,
        categories: List<FavoriteCategory>
    ): WidgetModel {
        val snapshot = if (state?.currentTrack == null) preferences.loadPlaybackSnapshot() else null
        val queue = snapshot?.queue ?: state?.queue.orEmpty()
        val index = snapshot?.currentIndex ?: state?.currentIndex ?: -1
        val mode = snapshot?.playbackMode ?: state?.playbackMode ?: PlaybackMode.REPEAT_ALL
        val ordered = mode == PlaybackMode.ORDER
        val track = state?.currentTrack ?: queue.getOrNull(index) ?: queue.firstOrNull()
        return WidgetModel(
            track = track,
            status = if (state?.status == PlaybackStatus.PLAYING && startup == PlaybackStatus.ERROR) {
                PlaybackStatus.PLAYING
            } else {
                startup ?: state?.status ?: PlaybackStatus.IDLE
            },
            hasPrevious = queue.size > 1 && (!ordered || index > 0),
            hasNext = queue.size > 1 && (!ordered || index < queue.lastIndex),
            mode = mode,
            favorite = track != null && categories.containsDefaultFavorite(track)
        )
    }

    private suspend fun renderWithArtwork(model: WidgetModel) {
        if (model.status == PlaybackStatus.PLAYING) startupStatus.compareAndSet(PlaybackStatus.ERROR, null)
        val url = model.track?.coverUrl?.takeIf(String::isNotBlank)
        render(model, cover.takeIf { url == coverUrl })
        if (url == null || url == coverUrl) return
        val request = ImageRequest.Builder(context).data(url).size(168).allowHardware(false).build()
        val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult
        cover = result?.image?.toBitmap()
        coverUrl = url
        render(model, cover)
    }

    private fun render(model: WidgetModel, bitmap: Bitmap?) {
        val ids = manager.getAppWidgetIds(provider)
        if (ids.isEmpty()) return
        val playing = model.status == PlaybackStatus.PLAYING
        val loading = model.status == PlaybackStatus.LOADING || model.status == PlaybackStatus.BUFFERING
        val failed = model.status == PlaybackStatus.ERROR
        val locked = model.track == null || loading || failed
        val modeIcon = when (model.mode) {
            PlaybackMode.REPEAT_ONE -> R.drawable.playback_widget_repeat_one
            PlaybackMode.SHUFFLE -> R.drawable.playback_widget_shuffle
            PlaybackMode.REPEAT_ALL -> R.drawable.playback_widget_repeat
            // 顺序播放仍可点击，仅弱化为普通前景色。
            PlaybackMode.ORDER -> R.drawable.playback_widget_repeat_muted
        }
        ids.forEach { id ->
            val width = manager.getAppWidgetOptions(id)
                .getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, DEFAULT_CELL_WIDTH_DP)
            val compact = width <= COMPACT_CELL_WIDTH_DP
            val views = RemoteViews(
                context.packageName,
                if (compact) R.layout.playback_widget_compact else R.layout.playback_widget
            )
            if (!compact) {
                // 无封面时清空上一张位图，仅保留占位音符。
                views.setImageViewResource(R.id.playback_widget_artwork, android.R.color.transparent)
                if (bitmap != null) views.setImageViewBitmap(R.id.playback_widget_artwork, bitmap)
                views.setViewVisibility(
                    R.id.playback_widget_artwork_placeholder,
                    if (bitmap == null) View.VISIBLE else View.GONE
                )
            }
            views.setTextViewText(
                R.id.playback_widget_title,
                model.track?.name ?: context.getString(R.string.playback_widget_empty_title)
            )
            views.setTextViewText(R.id.playback_widget_subtitle, when {
                model.track == null -> context.getString(R.string.playback_widget_empty_subtitle)
                failed -> context.getString(R.string.playback_widget_failed)
                loading -> context.getString(R.string.playback_widget_loading)
                else -> model.track.artist
            })
            views.setOnClickPendingIntent(R.id.playback_widget_info, openPlayer)
            if (!compact) {
                views.setContentDescription(
                    R.id.playback_widget_mode,
                    context.getString(model.mode.labelRes)
                )
                bind(views, R.id.playback_widget_mode, WidgetControl.CYCLE_MODE, !locked, modeIcon)
                views.setContentDescription(
                    R.id.playback_widget_favorite,
                    context.getString(
                        if (model.favorite) R.string.playback_widget_unfavorite else R.string.playback_widget_favorite
                    )
                )
                bind(
                    views,
                    R.id.playback_widget_favorite,
                    WidgetControl.TOGGLE_FAVORITE,
                    !locked,
                    if (model.favorite) R.drawable.playback_widget_favorite else R.drawable.playback_widget_favorite_border
                )
            }
            views.setInt(
                R.id.playback_widget_toggle,
                "setBackgroundResource",
                if (locked) R.drawable.playback_widget_primary_disabled else R.drawable.playback_widget_primary
            )
            views.setContentDescription(
                R.id.playback_widget_toggle,
                context.getString(if (playing) R.string.playback_widget_pause else R.string.playback_widget_play)
            )
            bind(
                views,
                R.id.playback_widget_toggle,
                if (playing) WidgetControl.PAUSE else WidgetControl.PLAY,
                !locked,
                if (playing) R.drawable.playback_widget_pause else R.drawable.playback_widget_play
            )
            bind(views, R.id.playback_widget_previous, WidgetControl.PREVIOUS, !locked && model.hasPrevious,
                R.drawable.playback_widget_skip_previous)
            bind(views, R.id.playback_widget_next, WidgetControl.NEXT, !locked && model.hasNext,
                R.drawable.playback_widget_skip_next)
            manager.updateAppWidget(id, views)
        }
    }

    private fun bind(
        views: RemoteViews,
        viewId: Int,
        control: WidgetControl,
        enabled: Boolean,
        icon: Int
    ) {
        views.setImageViewResource(viewId, icon)
        views.setInt(
            viewId,
            "setImageAlpha",
            if (enabled) ENABLED_ICON_ALPHA else DISABLED_ICON_ALPHA
        )
        val click = if (enabled) {
            val intent = Intent(context, PlaybackWidgetProvider::class.java)
                .setAction(ACTION_WIDGET_CONTROL)
                .addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                .putExtra(EXTRA_WIDGET_COMMAND, control.ordinal)
            PendingIntent.getBroadcast(context, control.ordinal, intent, PendingIntent.FLAG_IMMUTABLE)
        } else {
            null
        }
        views.setOnClickPendingIntent(viewId, click)
    }

    private data class WidgetModel(
        val track: Track?,
        val status: PlaybackStatus,
        val hasPrevious: Boolean,
        val hasNext: Boolean,
        val mode: PlaybackMode,
        val favorite: Boolean
    )
}
