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
import android.os.SystemClock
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
import com.xmusic.app.PlaybackControls
import com.xmusic.core.model.CrashReporter
import com.xmusic.core.model.FavoriteTrackKey
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.NoOpCrashReporter
import com.xmusic.core.model.containsDefaultFavorite
import com.xmusic.core.model.FavoriteCategory
import com.xmusic.core.model.PlaybackMode
import com.xmusic.core.model.PlaybackState
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.model.Track
import com.xmusic.core.player.AudioPlayerController
import com.xmusic.core.player.PlaybackWidgetCommand
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private const val ACTION_WIDGET_CONTROL = "com.xmusic.app.action.WIDGET_CONTROL"
private const val EXTRA_WIDGET_COMMAND = "command"
private const val DISABLED_ICON_ALPHA = 97
private const val ENABLED_ICON_ALPHA = 255

/**
 * 小组件内的全部点击动作。前四项转交前台播放服务，模式与收藏在进程内直接处理。
 */
internal enum class WidgetControl(val serviceCommand: PlaybackWidgetCommand?) {
    CYCLE_MODE(null),
    PREVIOUS(PlaybackWidgetCommand.PREVIOUS),
    // 旧版序号 2 同时用于播放和暂停，无法判断原图标，只刷新。
    LEGACY_TOGGLE(null),
    PAUSE(PlaybackWidgetCommand.PAUSE),
    NEXT(PlaybackWidgetCommand.NEXT),
    TOGGLE_FAVORITE(null),
    PLAY(PlaybackWidgetCommand.PLAY)
}

private val PlaybackMode.labelRes: Int
    get() = when (this) {
        PlaybackMode.REPEAT_ALL -> R.string.playback_widget_mode_repeat_all
        PlaybackMode.REPEAT_ONE -> R.string.playback_widget_mode_repeat_one
        PlaybackMode.SHUFFLE -> R.string.playback_widget_mode_shuffle
        PlaybackMode.ORDER -> R.string.playback_widget_mode_order
    }

class ExpandedPlaybackWidgetProvider : PlaybackWidgetProvider()

open class PlaybackWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        (context.applicationContext as XMusicApplication).playbackWidget.reconcile()
    }

    override fun onAppWidgetOptionsChanged(
        context: Context, manager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle
    ) {
        (context.applicationContext as? XMusicApplication)?.playbackWidget?.reconcile()
    }

    override fun onDisabled(context: Context) {
        (context.applicationContext as? XMusicApplication)?.playbackWidget?.reconcile()
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_WIDGET_CONTROL) {
            super.onReceive(context, intent)
            return
        }
        val app = context.applicationContext as? XMusicApplication ?: return
        val control = WidgetControl.entries.getOrNull(intent.getIntExtra(EXTRA_WIDGET_COMMAND, -1))
            ?: return
        val widget = app.playbackWidget
        widget.reconcile()
        when (control) {
            // 切换播放模式与收藏不涉及播放链路，避免无谓启动前台服务。
            WidgetControl.CYCLE_MODE -> widget.cyclePlaybackMode()
            WidgetControl.TOGGLE_FAVORITE -> {
                val key = intent.data?.let { uri ->
                    val platform = MusicPlatform.entries.find { it.name == uri.getQueryParameter("platform") }
                        ?: return
                    FavoriteTrackKey(platform, uri.getQueryParameter("id") ?: return)
                }
                widget.toggleFavorite(key)
            }
            else -> {
                val command = control.serviceCommand ?: return
                if (!command.shouldExecute(widget.livePlaying() == true, widget.busy)) return
                try {
                    ContextCompat.startForegroundService(context, command.asServiceIntent(context))
                } catch (error: IllegalStateException) {
                    // 桌面启动器或系统限制启动时，保留打开播放页的入口。
                    widget.reportNonFatal("小组件启动前台播放服务被系统限制", error)
                    widget.reportStartupFailure()
                } catch (error: SecurityException) {
                    widget.reportNonFatal("小组件启动前台播放服务缺少权限", error)
                    widget.reportStartupFailure()
                }
            }
        }
    }
}

internal class PlaybackWidget(
    private val context: Context,
    private val controls: PlaybackControls,
    private val scope: CoroutineScope,
    private val openPlayer: PendingIntent,
    private val crashReporter: CrashReporter = NoOpCrashReporter
) {
    private val manager = AppWidgetManager.getInstance(context)
    private val provider = ComponentName(context, PlaybackWidgetProvider::class.java)
    private val expandedProvider = ComponentName(context, ExpandedPlaybackWidgetProvider::class.java)
    private val _added = MutableStateFlow(false)
    val added: kotlinx.coroutines.flow.StateFlow<Boolean> = _added

    internal fun reportNonFatal(message: String, error: Throwable) {
        android.util.Log.w("PlaybackWidget", message, error)
        crashReporter.recordNonFatal(error, "PlaybackWidget", message)
    }

    fun checkAdded() {
        runCatching {
            _added.value = manager.getAppWidgetIds(provider).isNotEmpty() ||
                manager.getAppWidgetIds(expandedProvider).isNotEmpty()
        }.onFailure { error ->
            reportNonFatal("查询桌面小组件状态失败", error)
        }
    }

    private var coverJob: Job? = null
    private var coverUrl: String? = null
    private var cover: Bitmap? = null
    private val startupStatus = MutableStateFlow<PlaybackStatus?>(null)
    private var controller: AudioPlayerController? = null
    private var watchJob: Job? = null
    var busy = false
        private set

    private var sessionPlaying: (() -> Boolean)? = null
    private var exitCheck: Job? = null

    fun onServiceCreated(isPlaying: () -> Boolean) {
        sessionPlaying = isPlaying
        controls.active?.let(::attach)
    }

    /** 入口都先按存活的会话或最近断点重绘，不能把上一进程留下的图标当成命令。 */
    fun reconcile() {
        val active = controls.active
        if (active != null && controller !== active) attach(active) else refresh()
    }

    /** null 表示当前进程没有存活的播放会话（进程或服务已被强停）。 */
    fun livePlaying(): Boolean? = sessionPlaying?.invoke()

    fun onTaskRemoved() {
        if (exitCheck?.isActive == true || watchJob?.isActive != true) return
        // 在回调返回前覆盖桌面最后一帧。服务能继续运行时再按真实播放状态校正。
        exitCheck = scope.launch {
            delay(1_500L)
            exitCheck = null
            refresh()
        }
        refresh()
    }

    fun attach(controller: AudioPlayerController) {
        if (this.controller !== controller) stop()
        this.controller = controller
        refresh()
    }

    private var loadingGateJob: Job? = null
    private val loadingGate = WidgetLoadingIndicatorGate()

    fun stop() {
        exitCheck?.cancel()
        exitCheck = null
        busy = false
        loadingGateJob?.cancel()
        loadingGateJob = null
        loadingGate.reset()
        watchJob?.cancel()
        watchJob = null
        coverJob?.cancel()
        coverJob = null
        coverUrl = null
        cover = null
    }

    private var failureReset: Job? = null

    fun reportStartupFailure() {
        setStartupStatus(PlaybackStatus.ERROR)
        failureReset = scope.launch {
            delay(3_000L)
            if (startupStatus.compareAndSet(PlaybackStatus.ERROR, null)) refresh()
        }
    }

    fun setStartupStatus(status: PlaybackStatus?) {
        failureReset?.cancel()
        if (status == PlaybackStatus.LOADING || status == PlaybackStatus.PLAYING) {
            exitCheck?.cancel()
            exitCheck = null
        }
        startupStatus.value = status
        refresh()
    }

    fun cyclePlaybackMode() {
        controls.cycleMode()
        refresh()
    }

    fun toggleFavorite(key: FavoriteTrackKey?) {
        controls.toggleFavorite(key)
        refresh()
    }

    fun onServiceDestroyed() {
        sessionPlaying = null
        stop()
        controller = null
        setStartupStatus(null)
    }

    fun refresh() {
        checkAdded()
        if (!added.value) return stop()
        val active = controller
        render(toModel(active?.state?.value, startupStatus.value, controls.categories.value))
        if (watchJob?.isActive == true) return
        if (active == null) return
        watchJob = scope.launch {
            val widgetPlayback = active.state
                .map { state ->
                    WidgetPlaybackSlice(
                        currentTrack = state.currentTrack,
                        status = state.status,
                        queue = state.queue,
                        currentIndex = state.currentIndex,
                        playbackMode = state.playbackMode
                    )
                }
                .distinctUntilChanged()
            combine(widgetPlayback, startupStatus, controls.categories) { slice, startup, categories ->
                toModel(
                    PlaybackState(
                        currentTrack = slice.currentTrack,
                        status = slice.status,
                        queue = slice.queue,
                        currentIndex = slice.currentIndex,
                        playbackMode = slice.playbackMode
                    ),
                    startup,
                    categories
                )
            }
                .distinctUntilChanged()
                .collectLatest { render(it) }
        }
    }

    private fun toModel(
        state: PlaybackState?,
        startup: PlaybackStatus?,
        categories: List<FavoriteCategory>
    ): WidgetModel {
        val snapshot = if (state?.currentTrack == null) controls.snapshot() else null
        val live = sessionPlaying?.invoke()
        val queue = snapshot?.queue ?: state?.queue.orEmpty()
        val index = snapshot?.currentIndex ?: state?.currentIndex ?: -1
        val mode = snapshot?.playbackMode ?: state?.playbackMode ?: PlaybackMode.REPEAT_ALL
        val ordered = mode == PlaybackMode.ORDER
        val track = state?.currentTrack ?: queue.getOrNull(index) ?: queue.firstOrNull()
        return WidgetModel(
            track = track,
            status = widgetPlaybackStatus(
                state?.status, startup, live == true, exitCheck != null
            ),
            hasPrevious = queue.size > 1 && (!ordered || index > 0),
            hasNext = queue.size > 1 && (!ordered || index < queue.lastIndex),
            mode = mode,
            favorite = track != null && categories.containsDefaultFavorite(track)
        )
    }

    private fun render(model: WidgetModel) {
        // 播放已恢复时清掉残留的启动失败状态。
        if (model.status == PlaybackStatus.PLAYING) startupStatus.compareAndSet(PlaybackStatus.ERROR, null)
        val expandedIds = runCatching { manager.getAppWidgetIds(expandedProvider) }
            .onFailure { reportNonFatal("获取扩展小组件列表失败", it) }
            .getOrDefault(IntArray(0))
        val compactIds = runCatching { manager.getAppWidgetIds(provider) }
            .onFailure { reportNonFatal("获取小组件列表失败", it) }
            .getOrDefault(IntArray(0))
        val ids = compactIds + expandedIds
        val url = model.track?.coverUrl?.takeIf { expandedIds.isNotEmpty() && it.isNotBlank() }
        if (url != coverUrl) {
            coverJob?.cancel()
            cover = null
            coverUrl = url
            if (url != null) coverJob = scope.launch {
                val loadedBitmap = try {
                    withContext(Dispatchers.IO) {
                        val request = ImageRequest.Builder(context)
                            .data(url)
                            .size(312)
                            .allowHardware(false)
                            .build()
                        val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult
                        result?.image?.toBitmap()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    android.util.Log.w("PlaybackWidget", "加载小组件封面失败", e)
                    crashReporter.recordBreadcrumb("PlaybackWidget", "加载小组件封面失败: ${e::class.java.simpleName}")
                    null
                }
                if (loadedBitmap != null && coverUrl == url) {
                    cover = loadedBitmap
                    // 加载期间可能已经切歌或暂停，始终按最新状态刷新。
                    refresh()
                }
            }
        }
        if (ids.isEmpty()) return
        val playing = model.status == PlaybackStatus.PLAYING
        val rawLoading = model.status == PlaybackStatus.LOADING || model.status == PlaybackStatus.BUFFERING
        val failed = model.status == PlaybackStatus.ERROR
        busy = rawLoading
        val gateDecision = loadingGate.update(
            loading = rawLoading,
            immediateClear = model.track == null || failed,
            nowMs = SystemClock.elapsedRealtime()
        )
        loadingGateJob?.cancel()
        loadingGateJob = gateDecision.nextCheckDelayMs?.let { delayMs ->
            scope.launch {
                delay(delayMs)
                refresh()
            }
        }
        val loading = gateDecision.showLoading
        val locked = model.track == null || rawLoading
        // 单行形态只有一行文字：曲名与状态文案共用这一行，任何状态都不额外占行。
        val title = when {
            model.track == null -> context.getString(R.string.playback_widget_empty_title)
            failed -> context.getString(R.string.playback_widget_failed)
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
            try {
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
                        val subtitle = if (failed) model.track?.name else model.track?.artist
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
                val artist = model.track?.artist?.trim()
                val label = if (stacked && !failed && !loading && !artist.isNullOrEmpty()) {
                    "$title - $artist"
                } else title
                views.setTextViewText(R.id.playback_widget_title, label)
                views.setContentDescription(R.id.playback_widget_info, label)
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
                    if (model.favorite) R.drawable.playback_widget_favorite else R.drawable.playback_widget_favorite_border,
                    favoriteTrack = model.track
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
                    context.getString(when {
                        rawLoading -> R.string.playback_widget_loading
                        playing -> R.string.playback_widget_pause
                        else -> R.string.playback_widget_play
                    })
                )
                bind(
                    views,
                    R.id.playback_widget_toggle,
                    if (playing) WidgetControl.PAUSE else WidgetControl.PLAY,
                    !locked,
                    when {
                        rawLoading -> R.drawable.playback_widget_wait
                        playing -> R.drawable.playback_widget_pause
                        else -> R.drawable.playback_widget_play
                    },
                    // 加载中的旧视图也要能唤起新进程。当前进程仍在加载时由接收器去重。
                    recoverable = model.track != null && (rawLoading || loading || failed)
                )
                bind(views, R.id.playback_widget_previous, WidgetControl.PREVIOUS, model.hasPrevious,
                    R.drawable.playback_widget_skip_previous)
                bind(views, R.id.playback_widget_next, WidgetControl.NEXT, model.hasNext,
                    R.drawable.playback_widget_skip_next)
                manager.updateAppWidget(id, views)
            } catch (error: Throwable) {
                if (error is Error && error !is OutOfMemoryError) throw error
                reportNonFatal("刷新桌面小组件失败(id=$id)", error)
            }
        }
    }

    private fun bind(
        views: RemoteViews,
        viewId: Int,
        control: WidgetControl,
        enabled: Boolean,
        icon: Int,
        favoriteTrack: Track? = null,
        recoverable: Boolean = false
    ) {
        views.setImageViewResource(viewId, icon)
        views.setInt(
            viewId,
            "setImageAlpha",
            if (enabled) ENABLED_ICON_ALPHA else DISABLED_ICON_ALPHA
        )
        val click = if (enabled || recoverable) {
            val intent = Intent(context, PlaybackWidgetProvider::class.java)
                .setAction(ACTION_WIDGET_CONTROL)
                .addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                .putExtra(EXTRA_WIDGET_COMMAND, control.ordinal)
            if (favoriteTrack != null) {
                intent.data = android.net.Uri.Builder().scheme("xmusic").authority("favorite")
                    .appendQueryParameter("platform", favoriteTrack.platform.name)
                    .appendQueryParameter("id", favoriteTrack.id).build()
            }
            PendingIntent.getBroadcast(
                context,
                control.ordinal,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        } else {
            null
        }
        views.setOnClickPendingIntent(viewId, click)
    }

    private data class WidgetPlaybackSlice(
        val currentTrack: Track?,
        val status: PlaybackStatus,
        val queue: List<Track>,
        val currentIndex: Int,
        val playbackMode: PlaybackMode
    )

    private data class WidgetModel(
        val track: Track?,
        val status: PlaybackStatus,
        val hasPrevious: Boolean,
        val hasNext: Boolean,
        val mode: PlaybackMode,
        val favorite: Boolean
    )
}

/** 主线程调用。保留原有加载和错误提示，播放图标以播放器实时信号为准。 */
internal fun widgetPlaybackStatus(
    status: PlaybackStatus?,
    startup: PlaybackStatus?,
    playing: Boolean,
    leavingTask: Boolean
): PlaybackStatus = when {
    leavingTask -> PlaybackStatus.PAUSED
    startup == PlaybackStatus.LOADING -> startup
    status == PlaybackStatus.LOADING -> status
    playing -> PlaybackStatus.PLAYING
    startup != null -> startup
    status == PlaybackStatus.PLAYING -> PlaybackStatus.PAUSED
    else -> status ?: PlaybackStatus.IDLE
}

/**
 * 加载/恢复文案的防闪烁门控：
 * - 延迟显现（默认 220ms）：短时切歌或命中缓存时不显示「正在恢复播放…」，避免标题闪烁；
 * - 最小驻留（默认 450ms）：一旦显示则至少保持一段可读时间再切回歌名，避免一闪而过；
 * - 失败或空队列时立即清除，保证异常反馈不被拖延。
 */
internal class WidgetLoadingIndicatorGate(
    private val showDelayMs: Long = WIDGET_LOADING_SHOW_DELAY_MS,
    private val minVisibleMs: Long = WIDGET_LOADING_MIN_VISIBLE_MS
) {
    private var loadingSinceMs: Long? = null
    private var shownAtMs: Long? = null

    data class Decision(
        val showLoading: Boolean,
        val nextCheckDelayMs: Long? = null
    )

    fun reset() {
        loadingSinceMs = null
        shownAtMs = null
    }

    fun update(loading: Boolean, immediateClear: Boolean, nowMs: Long): Decision {
        if (immediateClear) {
            reset()
            return Decision(showLoading = false)
        }
        if (loading) {
            if (shownAtMs != null) {
                return Decision(showLoading = true)
            }
            val start = loadingSinceMs ?: nowMs.also { loadingSinceMs = it }
            val elapsed = (nowMs - start).coerceAtLeast(0L)
            return if (elapsed >= showDelayMs) {
                shownAtMs = nowMs
                Decision(showLoading = true)
            } else {
                Decision(showLoading = false, nextCheckDelayMs = showDelayMs - elapsed)
            }
        }
        loadingSinceMs = null
        val shownAt = shownAtMs ?: return Decision(showLoading = false)
        val visibleElapsed = (nowMs - shownAt).coerceAtLeast(0L)
        return if (visibleElapsed >= minVisibleMs) {
            shownAtMs = null
            Decision(showLoading = false)
        } else {
            Decision(showLoading = true, nextCheckDelayMs = minVisibleMs - visibleElapsed)
        }
    }
}

internal const val WIDGET_LOADING_SHOW_DELAY_MS: Long = 220L
internal const val WIDGET_LOADING_MIN_VISIBLE_MS: Long = 450L
