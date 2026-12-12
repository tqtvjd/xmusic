package com.xmusic.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.graphics.Bitmap
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import androidx.core.content.ContextCompat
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

class ExpandedPlaybackWidgetProvider : PlaybackWidgetProvider()

open class PlaybackWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        (context.applicationContext as XMusicApplication).playbackWidget.refresh()
    }

    override fun onAppWidgetOptionsChanged(
        context: Context, manager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle
    ) {
        (context.applicationContext as XMusicApplication).playbackWidget.refresh()
    }

    override fun onDisabled(context: Context) {
        (context.applicationContext as XMusicApplication).playbackWidget.refresh()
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
    private val expandedProvider = ComponentName(context, ExpandedPlaybackWidgetProvider::class.java)
    private var coverJob: Job? = null
    private var coverUrl: String? = null
    private var cover: Bitmap? = null
    private val startupStatus = MutableStateFlow<PlaybackStatus?>(null)
    private var controller: AudioPlayerController? = null
    private var watchJob: Job? = null

    fun attach(controller: AudioPlayerController) {
        if (this.controller !== controller) stop()
        this.controller = controller
        refresh()
    }

    fun stop() {
        watchJob?.cancel()
        watchJob = null
        coverJob?.cancel()
        coverJob = null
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
        if (manager.getAppWidgetIds(provider).isEmpty() && manager.getAppWidgetIds(expandedProvider).isEmpty()) return stop()
        val active = controller
        render(toModel(active?.state?.value, startupStatus.value, favorites.favoriteCategories.value))
        if (watchJob?.isActive == true) return
        if (active == null) return
        watchJob = scope.launch {
            combine(active.state, startupStatus, favorites.favoriteCategories, ::toModel)
                .distinctUntilChanged()
                .collectLatest { render(it) }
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

    private fun render(model: WidgetModel) {
        // 播放已恢复时清掉残留的启动失败状态。
        if (model.status == PlaybackStatus.PLAYING) startupStatus.compareAndSet(PlaybackStatus.ERROR, null)
        val expandedIds = manager.getAppWidgetIds(expandedProvider)
        val ids = manager.getAppWidgetIds(provider) + expandedIds
        val url = model.track?.coverUrl?.takeIf { expandedIds.isNotEmpty() && it.isNotBlank() }
        if (url != coverUrl) {
            coverJob?.cancel()
            cover = null
            coverUrl = url
            if (url != null) coverJob = scope.launch {
                val request = ImageRequest.Builder(context).data(url).size(312).allowHardware(false).build()
                val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult
                if (result != null && coverUrl == url) {
                    cover = result.image.toBitmap()
                    // 加载期间可能已经切歌或暂停，始终按最新状态刷新。
                    refresh()
                }
            }
        }
        if (ids.isEmpty()) return
        val playing = model.status == PlaybackStatus.PLAYING
        val loading = model.status == PlaybackStatus.LOADING || model.status == PlaybackStatus.BUFFERING
        val failed = model.status == PlaybackStatus.ERROR
        val locked = model.track == null || loading || failed
        // 单行形态只有一行文字：曲名与状态文案共用这一行，任何状态都不额外占行。
        val title = when {
            model.track == null -> context.getString(R.string.playback_widget_empty_title)
            failed -> context.getString(R.string.playback_widget_failed)
            loading -> context.getString(R.string.playback_widget_loading)
            else -> model.track.name
        }
        val playIconPadding = context.resources.getDimensionPixelSize(R.dimen.playback_widget_play_icon_padding)
        val modeIcon = when (model.mode) {
            PlaybackMode.REPEAT_ONE -> R.drawable.playback_widget_repeat_one
            PlaybackMode.SHUFFLE -> R.drawable.playback_widget_shuffle
            PlaybackMode.REPEAT_ALL -> R.drawable.playback_widget_repeat
            // 顺序播放仍可点击，仅弱化为普通前景色。
            PlaybackMode.ORDER -> R.drawable.playback_widget_repeat_muted
        }
        ids.forEach { id ->
            val expanded = id in expandedIds
            val options = manager.getAppWidgetOptions(id)
            val landscape = context.resources.configuration.orientation ==
                android.content.res.Configuration.ORIENTATION_LANDSCAPE
            val width = options.getInt(if (landscape) AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH
                else AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).takeIf { it > 0 } ?: 250
            val height = options.getInt(if (landscape) AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT
                else AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).takeIf { it > 0 } ?: if (expanded) 170 else 69
            val stacked = !expanded && width < 300 && height >= 66
            val layout = when {
                expanded -> R.layout.playback_widget_expanded
                stacked -> R.layout.playback_widget_stacked
                else -> R.layout.playback_widget
            }
            val views = RemoteViews(context.packageName, layout)
            fun px(dp: Int) = (dp * context.resources.displayMetrics.density + 0.5f).toInt()
            val edge = ((width - 240) / 2).coerceIn(0, if (expanded) 20 else 5)
            when {
                expanded -> {
                    val bottom = ((height - 128) / 4).coerceIn(0, 10)
                    views.setViewPadding(android.R.id.background, px(edge), 0, px(edge), px(bottom))
                    val inset = px((14 - edge).coerceAtLeast(0))
                    views.setViewPadding(R.id.playback_widget_info, inset, 0, inset, 0)
                    if (Build.VERSION.SDK_INT >= 31) {
                        val side = minOf(height - 82, (width * .265f).toInt().coerceIn(80, 104))
                            .coerceAtLeast(48).toFloat()
                        views.setViewLayoutWidth(R.id.playback_widget_artwork, side, TypedValue.COMPLEX_UNIT_DIP)
                        views.setViewLayoutHeight(R.id.playback_widget_artwork, side, TypedValue.COMPLEX_UNIT_DIP)
                    }
                    val bitmap = cover
                    if (bitmap == null) views.setImageViewResource(R.id.playback_widget_artwork, R.drawable.playback_widget_note)
                    else views.setImageViewBitmap(R.id.playback_widget_artwork, bitmap)
                    val subtitle = if (failed || loading) model.track?.name else model.track?.artist
                    views.setTextViewText(R.id.playback_widget_artist, subtitle.orEmpty())
                    views.setViewVisibility(R.id.playback_widget_artist,
                        if (subtitle.isNullOrBlank()) android.view.View.GONE else android.view.View.VISIBLE)
                }
                stacked -> views.setViewPadding(android.R.id.background, px(edge), 0, px(edge), 0)
                else -> {
                    val compact = width < 360
                    val start = if (width < 300) 0 else if (compact) 12 else 16
                    val end = if (width < 300) 0 else if (compact) 6 else 12
                    views.setViewPadding(android.R.id.background, px(start), 0, px(end), 0)
                    views.setViewPadding(R.id.playback_widget_info, 0, 0, px(end), 0)
                    val size = when {
                        width >= 400 -> 16f
                        width >= 360 -> 15f
                        width >= 300 -> 14f
                        else -> 13f
                    }
                    views.setTextViewTextSize(R.id.playback_widget_title, TypedValue.COMPLEX_UNIT_SP, size)
                }
            }
            views.setTextViewText(R.id.playback_widget_title, title)
            views.setContentDescription(R.id.playback_widget_info, title)
            views.setOnClickPendingIntent(R.id.playback_widget_info, openPlayer)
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
            views.setInt(
                R.id.playback_widget_toggle,
                "setBackgroundResource",
                if (locked) R.drawable.playback_widget_primary_disabled else R.drawable.playback_widget_primary
            )
            // 切换内缩背景后重新指定图标内边距，避免 Drawable 的内边距顶替原布局。
            views.setViewPadding(R.id.playback_widget_toggle, playIconPadding, playIconPadding, playIconPadding, playIconPadding)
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
