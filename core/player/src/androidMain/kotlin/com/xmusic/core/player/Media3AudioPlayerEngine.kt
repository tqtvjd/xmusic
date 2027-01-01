package com.xmusic.core.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.HttpDataSource
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.NoOpAppLogger
import com.xmusic.core.model.PlaybackClockAnchor
import com.xmusic.core.model.PlaybackErrorKind
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executor
import kotlin.time.TimeMark
import kotlin.time.TimeSource

private const val TAG = "Media3AudioEngine"
private const val PROGRESS_POLL_INTERVAL_MS = 500L
private const val MAX_PENDING_ACTIONS = 16

/** Media3 窗口有独立身份。缓存和业务队列仍使用原资源标识。 */
internal fun String.playbackTrackId(): String =
    if (startsWith("xm-load:") && substringAfter(':').substringBefore(':').toLongOrNull() != null)
        substringAfter(':').substringAfter(':') else this

private fun String?.instanceNumber(): Long =
    this?.takeIf { it.startsWith("xm-load:") }?.substringAfter(':')?.substringBefore(':')?.toLongOrNull() ?: 0L

/** 只在同一播放轮次的临时缓冲中保留进度，真实切项和主动定位允许回到零。 */
internal fun PlayerEngineState.resolvePosition(
    status: PlaybackStatus,
    currentId: String?,
    position: Long,
    allowBufferingReset: Boolean
): Long = if (!allowBufferingReset && status == PlaybackStatus.BUFFERING &&
    position == 0L && currentId != null && currentId == mediaId && positionMs > 0L
) positionMs else position

/** 窗口首项是原曲，单曲循环也通过追加同 ID 的下一项实现。 */
internal fun isPreloadedTransition(
    reason: Int,
    currentIndex: Int,
    currentId: String?,
    reportedId: String,
    expectedId: String?
): Boolean {
    if (currentIndex <= 0 || currentId != reportedId) return false
    return when (reason) {
        Player.MEDIA_ITEM_TRANSITION_REASON_AUTO, Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT -> true
        Player.MEDIA_ITEM_TRANSITION_REASON_SEEK -> reportedId == expectedId
        else -> false
    }
}

/**
 * Android 端基于 Jetpack Media3 MediaController 的音频播放引擎实现。
 */
class Media3AudioPlayerEngine(
    context: Context,
    private val scope: CoroutineScope,
    private val logger: AppLogger = NoOpAppLogger
) : AudioPlayerEngine {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val mainExecutor = Executor { runnable -> mainHandler.post(runnable) }

    private val _engineState = MutableStateFlow(PlayerEngineState())
    override fun elapsedRealtimeMs(): Long = SystemClock.elapsedRealtime()

    override val engineState: StateFlow<PlayerEngineState> = _engineState.asStateFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null
    private val pendingActions = mutableListOf<(MediaController) -> Unit>()
    private var onTrackEndedListener: (() -> Unit)? = null
    private var onSessionReconnectedListener: (() -> Unit)? = null
    private var onMediaItemChangedListener: ((String, Boolean) -> Unit)? = null
    private var transportOnNext: (() -> Unit)? = null
    private var transportOnPrevious: (() -> Unit)? = null
    private var transportOnStop: (() -> Unit)? = null
    private var reconnectJob: Job? = null
    private var reconnectAttempt = 0
    private var hasConnectedOnce = false
    private var desiredPlaybackSpeed: Float = 1.0f
    private val isReleased = java.util.concurrent.atomic.AtomicBoolean(false)
    private var progressPollingJob: Job? = null
    private var prepareStartMark: TimeMark? = null
    /** 活跃进度校准消费者集合（应用前台、桌面歌词等）；非空且播放中时保持 500ms 锚点刷新。 */
    private val activeProgressDemands = CopyOnWriteArraySet<ProgressDemandSource>()
    /** 最新播放进度时钟锚点，供桌面歌词与逐字卡拉 OK 无锁读取并做 60fps 本地插值。 */
    @Volatile
    private var clockAnchor: PlaybackClockAnchor = PlaybackClockAnchor()
    /** 当前会话期望播放的唯一曲目 ID，在 MediaController 尚未完成切换前丢弃旧曲目轮询与回调。 */
    @Volatile
    private var expectedMediaId: String? = null
    @Volatile
    private var lastStuckRecoveryWindowId: String? = null
    @Volatile
    private var stuckRecoveryInFlightWindowId: String? = null

    private var instanceCounter = 0L
    private var seekRevision = 0L
    private fun newWindow(track: Track) = "xm-load:" + (++instanceCounter) + ":" + track.id
    private var playerListener: Player.Listener? = null
    private fun listenerFor(owner: MediaController) = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (owner !== mediaController || isReleased.get()) return
            if (playbackState == Player.STATE_BUFFERING || playbackState == Player.STATE_READY) {
                stuckRecoveryInFlightWindowId = null
            }
            if (playbackState == Player.STATE_READY) {
                prepareStartMark?.let { mark ->
                    logger.d(TAG, "Media3 缓冲就绪耗时: ${mark.elapsedNow().inWholeMilliseconds}ms")
                    prepareStartMark = null
                }
            }
            syncPlayerState()
            if (playbackState == Player.STATE_ENDED && owner.playbackState == Player.STATE_ENDED &&
                owner.currentMediaItem?.mediaId == expectedMediaId
            ) {
                onTrackEndedListener?.invoke()
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (owner !== mediaController || isReleased.get()) return
            syncPlayerState()
            if (isPlaying) {
                startProgressPolling()
            } else {
                stopProgressPolling()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (owner !== mediaController || isReleased.get()) return
            val mediaId = mediaItem?.mediaId ?: return
            val player = mediaController ?: return
            val indexAtTransition = player.currentMediaItemIndex
            val currentId = player.currentMediaItem?.mediaId
            if (!isPreloadedTransition(reason, indexAtTransition, currentId, mediaId, expectedMediaId)) {
                logger.d(TAG, "忽略未进入预置项的回调，原因=$reason，索引=$indexAtTransition")
                return
            }
            val isAutoAdvance = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
            expectedMediaId = mediaId
            lastStuckRecoveryWindowId = null
            stuckRecoveryInFlightWindowId = null
            logger.d(TAG, "播放器切换媒体项: $mediaId，原因=$reason，索引=$indexAtTransition")
            syncPlayerState(allowBufferingReset = true)
            if (player.isPlaying) startProgressPolling()
            onMediaItemChangedListener?.invoke(mediaId.playbackTrackId(), isAutoAdvance)
            // 只保留「当前项 + 预置下一项」的窗口，回收已播放的历史项。
            mainHandler.post {
                val controller = mediaController?.takeIf { it === player } ?: return@post
                if (controller.currentMediaItem?.mediaId != mediaId || expectedMediaId != mediaId) return@post
                try {
                    val index = controller.currentMediaItemIndex
                    val count = controller.mediaItemCount
                    if (index > 0 && count > 0) {
                        controller.removeMediaItems(0, index.coerceAtMost(count))
                    }
                } catch (e: RuntimeException) {
                    logger.w(TAG, "回收已播放历史媒体项失败", e)
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            if (owner !== mediaController || isReleased.get()) return
            if (owner.currentMediaItem?.mediaId != expectedMediaId || owner.playerError == null) return
            val activeWindowId = expectedMediaId
            if (shouldAttemptStuckPlaybackSelfHeal(
                    errorCode = error.errorCode,
                    currentWindowId = activeWindowId,
                    lastRecoveredWindowId = lastStuckRecoveryWindowId,
                    playWhenReady = owner.playWhenReady
                )
            ) {
                lastStuckRecoveryWindowId = activeWindowId
                stuckRecoveryInFlightWindowId = activeWindowId
                val resumePositionMs = owner.currentPosition.coerceAtLeast(0L)
                logger.w(TAG, "Media3 播放卡顿超时，尝试原位恢复一次: window=$activeWindowId, pos=${resumePositionMs}ms", error)
                stopProgressPolling()
                _engineState.update {
                    it.copy(
                        status = PlaybackStatus.BUFFERING,
                        error = null
                    )
                }
                mainHandler.post {
                    val controller = mediaController?.takeIf { it === owner }
                    if (controller == null || isReleased.get() || expectedMediaId != activeWindowId) {
                        if (stuckRecoveryInFlightWindowId == activeWindowId) {
                            stuckRecoveryInFlightWindowId = null
                        }
                        return@post
                    }
                    try {
                        val shouldResumePlay = controller.playWhenReady
                        controller.seekTo(resumePositionMs)
                        controller.prepare()
                        if (shouldResumePlay) {
                            controller.play()
                        }
                    } catch (e: RuntimeException) {
                        logger.w(TAG, "Media3 卡顿超时原位恢复失败", e)
                        if (stuckRecoveryInFlightWindowId == activeWindowId) {
                            stuckRecoveryInFlightWindowId = null
                        }
                        publishPlayerError(error)
                        return@post
                    } finally {
                        if (stuckRecoveryInFlightWindowId == activeWindowId) {
                            stuckRecoveryInFlightWindowId = null
                        }
                    }
                }
                return
            }
            publishPlayerError(error)
        }

        private fun publishPlayerError(error: PlaybackException) {
            val errorKind = classifyPlaybackError(error)
            if (isExternalSourcePlaybackError(error)) {
                logger.w(TAG, "Media3 播放出错: ${error.errorCodeName}", error)
            } else {
                logger.e(TAG, "Media3 播放出错: ${error.errorCodeName}", error)
            }
            stopProgressPolling()
            _engineState.update {
                it.copy(
                    status = PlaybackStatus.ERROR,
                    error = AppError.PlaybackError(error.message ?: "音频播放失败", error, kind = errorKind)
                )
            }
        }
    }

    private val controllerListener = object : MediaController.Listener {
        override fun onDisconnected(controller: MediaController) {
            if (controller !== mediaController) return
            playerListener?.let(controller::removeListener)
            playerListener = null
            logger.w(TAG, "MediaSessionService 连接断开，准备重连")
            mediaController = null
            stopProgressPolling()
            clockAnchor = PlaybackClockAnchor()
            _engineState.update {
                it.copy(status = PlaybackStatus.IDLE, error = null)
            }
            scheduleReconnect()
        }
    }

    init {
        connectToSession()
    }

    /**
     * 建立或重建与 MediaSessionService 的连接，断线后按退避间隔自动重试。
     */
    private fun connectToSession() {
        if (isReleased.get()) return
        val token = SessionToken(
            appContext,
            ComponentName(appContext, XMusicPlaybackService::class.java)
        )
        val future = MediaController.Builder(appContext, token)
            .setConnectionHints(android.os.Bundle().apply { putBoolean(INTERNAL_PLAYBACK, true) })
            .setListener(controllerListener)
            .buildAsync()
        controllerFuture = future
        future.addListener(
            {
                if (isReleased.get()) return@addListener
                try {
                    val controller = future.get()
                    mediaController = controller
                    playerListener = listenerFor(controller).also(controller::addListener)
                    reconnectAttempt = 0
                    val isReconnect = hasConnectedOnce
                    hasConnectedOnce = true
                    transportOnNext?.let { onNext ->
                        transportOnPrevious?.let { onPrevious ->
                            transportOnStop?.let { onStop ->
                                applyTransportActions(onNext, onPrevious, onStop)
                            }
                        }
                    }
                    val actions = pendingActions.toList()
                    pendingActions.clear()
                    actions.forEach { action ->
                        try {
                            action(controller)
                        } catch (e: RuntimeException) {
                            logger.e(TAG, "回放待执行 MediaController 指令失败", e)
                            reportCommandFailure("重连后播放命令执行失败")
                        }
                    }
                    if (desiredPlaybackSpeed != 1.0f) {
                        controller.setPlaybackSpeed(desiredPlaybackSpeed)
                    }
                    syncPlayerState()
                    if (isReconnect) {
                        logger.d(TAG, "MediaSessionService 已重连，重建当前播放内容")
                        onSessionReconnectedListener?.invoke()
                    }
                } catch (e: Exception) {
                    logger.e(TAG, "连接 MediaSessionService 失败", e)
                    scheduleReconnect()
                }
            },
            mainExecutor
        )
    }

    private fun scheduleReconnect() {
        if (isReleased.get() || reconnectJob?.isActive == true) return
        reconnectAttempt++
        val delayMs = (1_000L * reconnectAttempt).coerceAtMost(10_000L)
        reconnectJob = scope.launch {
            delay(delayMs)
            if (!isReleased.get() && mediaController == null) connectToSession()
        }
    }

    private var controls: SessionControls? = null

    override fun reserveWindow(track: Track): String = newWindow(track)

    override fun acceptWindow(id: String) {
        commandGeneration.incrementAndGet()
        pendingActions.clear()
        expectedMediaId = id
        lastStuckRecoveryWindowId = null
        stuckRecoveryInFlightWindowId = null
    }

    override fun registerControls(controls: SessionControls) {
        this.controls = controls
        XMusicPlaybackService.MediaActionBridge.controls = controls
        refreshActions()
    }

    override fun refreshActions() {
        XMusicPlaybackService.MediaActionBridge.refresh?.invoke()
    }

    override fun showTarget(target: PlaybackTarget?) {
        if (target != null && !target.failed) {
            commandGeneration.incrementAndGet()
            pendingActions.clear()
        }
        val bridge = XMusicPlaybackService.MediaActionBridge
        bridge.expectedWindow = null
        bridge.pending = target
        bridge.showTarget?.invoke(target)
        if (target == null || target.failed) {
            updateLoadingStatus(null)
        } else if (target.statusHint != null) {
            updateLoadingStatus(target.statusHint)
        }
    }

    override fun updateLoadingStatus(statusText: String?) {
        mainExecutor.execute {
            if (isReleased.get()) return@execute
            val bridge = XMusicPlaybackService.MediaActionBridge
            if (bridge.loadingStatus == statusText) return@execute
            bridge.loadingStatus = statusText
            bridge.refreshNotification?.invoke()
        }
    }

    override fun prepareAndPlay(track: Track, resolvedUrl: ResolvedMusicUrl) {
        prepareAndPlay(track, resolvedUrl, startPositionMs = 0L, playWhenReady = true)
    }

    override fun prepareAndPlay(
        track: Track,
        resolvedUrl: ResolvedMusicUrl,
        startPositionMs: Long,
        playWhenReady: Boolean
    ) {
        val uri = Uri.parse(resolvedUrl.url)
        if (isCachedAudioUri(uri)) {
            _engineState.update {
                it.copy(status = PlaybackStatus.ERROR, error = AppError.PlaybackError("音频播放失败"))
            }
            return
        }
        prepareTrack(track, uri, resolvedUrl.quality, startPositionMs, playWhenReady)
    }

    override fun prepareCachedAndPlay(
        track: Track,
        quality: AudioQuality,
        startPositionMs: Long,
        playWhenReady: Boolean
    ): Boolean {
        val uri = cachedAudioUri(audioCacheKey(track.id, track.platform.id, quality.lxKey))
        prepareTrack(track, uri, quality, startPositionMs, playWhenReady)
        return true
    }

    private fun prepareTrack(
        track: Track,
        uri: Uri,
        quality: AudioQuality,
        startPositionMs: Long,
        playWhenReady: Boolean
    ) {
        val generation = commandGeneration.incrementAndGet()
        prepareStartMark = TimeSource.Monotonic.markNow()
        stopProgressPolling()
        val window = newWindow(track)
        expectedMediaId = window
        lastStuckRecoveryWindowId = null
        stuckRecoveryInFlightWindowId = null
        val safeStartMs = startPositionMs.coerceAtLeast(0L)
        clockAnchor = PlaybackClockAnchor(positionMs = safeStartMs, speed = desiredPlaybackSpeed, isPlaying = false)
        _engineState.update {
            it.copy(
                status = PlaybackStatus.BUFFERING,
                positionMs = safeStartMs,
                durationMs = 0L,
                error = null,
                mediaId = track.id, instance = instanceCounter, seekRevision = seekRevision
            )
        }
        withControllerOnMain(generation) { controller ->
            val metadata = buildMetadata(track)

            val mediaItem = buildMediaItem(track, uri, quality, metadata, window)

            XMusicPlaybackService.MediaActionBridge.expectedWindow = window
            controller.setMediaItem(mediaItem, safeStartMs)
            controller.setPlaybackSpeed(desiredPlaybackSpeed)
            controller.prepare()
            if (playWhenReady) {
                controller.play()
            } else {
                controller.pause()
            }
        }
    }

    private fun buildMediaItem(
        track: Track,
        uri: Uri,
        quality: AudioQuality,
        metadata: MediaMetadata = buildMetadata(track),
        window: String = newWindow(track)
    ): MediaItem {
        val cacheKey = if (track.platform == MusicPlatform.LOCAL) {
            null
        } else {
            audioCacheKey(track.id, track.platform.id, quality.lxKey)
        }
        return MediaItem.Builder()
            .setMediaId(window)
            .setUri(uri)
            .setCustomCacheKey(cacheKey)
            .setMediaMetadata(metadata)
            .apply {
                if (isCachedAudioUri(uri)) {
                    setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
                }
            }
            .build()
    }

    override var appendedInstance: Long = 0L
        private set

    private fun appendConfirmed(item: MediaItem): Boolean {
        if (Looper.myLooper() != Looper.getMainLooper()) return false
        val controller = mediaController ?: return false
        if (!controller.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS)) return false
        val next = controller.currentMediaItemIndex + 1
        if (next <= 0 || next != controller.mediaItemCount) return false
        return try {
            controller.addMediaItem(item)
            val confirmed = controller.mediaItemCount == next + 1 && controller.getMediaItemAt(next).mediaId == item.mediaId
            if (confirmed) appendedInstance = item.mediaId.instanceNumber()
            confirmed
        } catch (_: IllegalStateException) {
            false
        }
    }

    override fun appendToPlaylist(track: Track, resolvedUrl: ResolvedMusicUrl): Boolean {
        val uri = Uri.parse(resolvedUrl.url)
        if (isCachedAudioUri(uri)) return false
        return appendConfirmed(buildMediaItem(track, uri, resolvedUrl.quality))
    }

    override fun appendCachedToPlaylist(track: Track, quality: AudioQuality): Boolean {
        val uri = cachedAudioUri(audioCacheKey(track.id, track.platform.id, quality.lxKey))
        return appendConfirmed(buildMediaItem(track, uri, quality))
    }

    override fun playNextInPlaylist(targetMediaId: String): Boolean {
        if (Looper.myLooper() != Looper.getMainLooper()) return false
        val controller = mediaController ?: return false
        val currentIndex = controller.currentMediaItemIndex
        if (currentIndex < 0 || currentIndex >= controller.mediaItemCount - 1) return false
        // 已在主线程，校验和定位之间不能再排队，否则插队或清理历史可能改变索引。
        return try {
            if (!controller.isCommandAvailable(Player.COMMAND_SEEK_TO_MEDIA_ITEM) ||
                controller.getMediaItemAt(currentIndex + 1).mediaId.playbackTrackId() != targetMediaId
            ) return false
            commandGeneration.incrementAndGet()
            expectedMediaId = controller.getMediaItemAt(currentIndex + 1).mediaId
            controller.seekTo(currentIndex + 1, 0L)
            controller.play()
            true
        } catch (e: RuntimeException) {
            logger.w(TAG, "定位预置项失败，回退重建", e)
            false
        }
    }

    override fun setOnMediaItemChangedListener(listener: (mediaId: String, naturallyEnded: Boolean) -> Unit) {
        onMediaItemChangedListener = listener
    }

    override fun updateTrackMetadata(track: Track) {
        withControllerOnMain { controller ->
            val currentItem = controller.currentMediaItem ?: return@withControllerOnMain
            if (currentItem.mediaId.playbackTrackId() != track.id) return@withControllerOnMain
            controller.replaceMediaItem(
                controller.currentMediaItemIndex,
                currentItem.buildUpon()
                    .setMediaMetadata(buildMetadata(track))
                    .build()
            )
        }
    }

    private fun buildMetadata(track: Track): MediaMetadata = buildTrackMediaMetadata(track)

    override fun play() {
        withControllerOnMain { it.play() }
    }

    override fun pause() {
        withControllerOnMain { it.pause() }
    }

    override fun seekTo(positionMs: Long) {
        withControllerOnMain { controller ->
            seekRevision++
            controller.seekTo(positionMs.coerceAtLeast(0L))
            syncPlayerState(allowBufferingReset = true)
        }
    }

    override fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        desiredPlaybackSpeed = clamped
        withControllerOnMain {
            it.setPlaybackSpeed(clamped)
            syncPlayerState()
        }
    }

    override fun setUiForeground(foreground: Boolean) {
        setProgressDemandActive(ProgressDemandSource.APP_FOREGROUND, foreground)
    }

    override fun setProgressDemandActive(source: ProgressDemandSource, active: Boolean) {
        val changed = if (active) activeProgressDemands.add(source) else activeProgressDemands.remove(source)
        if (!changed) return
        // 统一派发到主线程幂等启停进度轮询，彻底消除多线程并发启停竞态
        mainExecutor.execute {
            if (isReleased.get()) return@execute
            if (activeProgressDemands.isEmpty()) {
                stopProgressPolling()
            } else {
                syncPlayerState()
                if (mediaController?.isPlaying == true) {
                    startProgressPolling()
                }
            }
        }
    }

    override fun currentClockAnchor(): PlaybackClockAnchor = clockAnchor

    override fun currentEstimatedPositionMs(): Long =
        clockAnchor.estimatedPositionMs(SystemClock.elapsedRealtime())

    override fun clearUpcoming() {
        withControllerOnMain { controller ->
            val first = controller.currentMediaItemIndex + 1
            if (first > 0 && first < controller.mediaItemCount) {
                controller.removeMediaItems(first, controller.mediaItemCount)
            }
        }
    }

    override fun stop() {
        updateLoadingStatus(null)
        showTarget(null)
        // 会话尚未连接时，不能在重连后重放已经取消的准备、播放或预置命令。
        val generation = commandGeneration.incrementAndGet()
        prepareStartMark = null
        expectedMediaId = null
        stopProgressPolling()
        mainExecutor.execute {
            if (generation != commandGeneration.get() || isReleased.get()) return@execute
            pendingActions.clear()
            val controller = mediaController
            if (controller != null) {
                controller.stop()
                controller.clearMediaItems()
                _engineState.value = PlayerEngineState(status = PlaybackStatus.IDLE)
                clockAnchor = PlaybackClockAnchor()
            } else {
                _engineState.value = PlayerEngineState(status = PlaybackStatus.IDLE)
                clockAnchor = PlaybackClockAnchor()
            }
        }
    }

    override fun release() {
        updateLoadingStatus(null)
        showTarget(null)
        if (!isReleased.compareAndSet(false, true)) return
        commandGeneration.incrementAndGet()
        prepareStartMark = null
        expectedMediaId = null
        stopProgressPolling()
        reconnectJob?.cancel()
        reconnectJob = null
        if (controls === XMusicPlaybackService.MediaActionBridge.controls) {
            showTarget(null)
            controls = null
            applyTransportActions(null, null, null)
        }
        mainExecutor.execute {
            pendingActions.clear()
            playerListener?.let { mediaController?.removeListener(it) }
            playerListener = null
            mediaController = null
            controllerFuture?.let { MediaController.releaseFuture(it) }
            controllerFuture = null
        }
    }

    override fun setOnTrackEndedListener(listener: () -> Unit) {
        onTrackEndedListener = listener
    }

    override fun setOnSessionReconnectedListener(listener: () -> Unit) {
        onSessionReconnectedListener = listener
    }

    override fun setOnTransportActionsListener(
        onNext: () -> Unit,
        onPrevious: () -> Unit,
        onStop: () -> Unit
    ) {
        transportOnNext = onNext
        transportOnPrevious = onPrevious
        transportOnStop = onStop
        applyTransportActions(onNext, onPrevious, onStop)
    }

    private fun applyTransportActions(
        onNext: (() -> Unit)?,
        onPrevious: (() -> Unit)?,
        onStop: (() -> Unit)?
    ) {
        XMusicPlaybackService.MediaActionBridge.controls = controls
        XMusicPlaybackService.MediaActionBridge.onSkipNext = onNext
        XMusicPlaybackService.MediaActionBridge.onSkipPrevious = onPrevious
        XMusicPlaybackService.MediaActionBridge.onStopPlayback = onStop
    }

    private val commandGeneration = java.util.concurrent.atomic.AtomicLong(0L)

    private fun withControllerOnMain(
        generation: Long = commandGeneration.get(),
        action: (MediaController) -> Unit
    ) {
        mainExecutor.execute {
            if (generation != commandGeneration.get() || isReleased.get()) return@execute
            val controller = mediaController
            if (controller != null) {
                try {
                    action(controller)
                } catch (e: RuntimeException) {
                    logger.e(TAG, "执行 MediaController 指令失败", e)
                    reportCommandFailure("播放命令执行失败")
                }
            } else {
                if (pendingActions.size >= MAX_PENDING_ACTIONS) {
                    pendingActions.clear()
                    reportCommandFailure("待执行的播放命令过多")
                } else pendingActions.add { connected ->
                    if (generation == commandGeneration.get() && !isReleased.get()) action(connected)
                }
            }
        }
    }

    private fun reportCommandFailure(message: String) {
        _engineState.update { it.copy(status = PlaybackStatus.ERROR, error = AppError.PlaybackError(message)) }
    }

    private fun syncPlayerState(allowBufferingReset: Boolean = false) {
        val controller = mediaController ?: return
        val status: PlaybackStatus
        val duration: Long
        val position: Long
        val currentMediaId: String?
        try {
            currentMediaId = controller.currentMediaItem?.mediaId
            val playerError = controller.playerError
            status = when (controller.playbackState) {
                Player.STATE_IDLE -> {
                    when {
                        playerError == null -> PlaybackStatus.IDLE
                        shouldSuppressErrorForStuckSelfHeal(
                            errorCode = playerError.errorCode,
                            currentWindowId = currentMediaId,
                            lastRecoveredWindowId = lastStuckRecoveryWindowId,
                            recoveryInFlightWindowId = stuckRecoveryInFlightWindowId,
                            playWhenReady = controller.playWhenReady
                        ) -> PlaybackStatus.BUFFERING
                        else -> PlaybackStatus.ERROR
                    }
                }
                Player.STATE_BUFFERING -> PlaybackStatus.BUFFERING
                Player.STATE_READY -> if (controller.isPlaying) PlaybackStatus.PLAYING else PlaybackStatus.PAUSED
                Player.STATE_ENDED -> PlaybackStatus.ENDED
                else -> PlaybackStatus.IDLE
            }
            duration = controller.duration.takeIf { it > 0L } ?: 0L
            position = controller.currentPosition.coerceAtLeast(0L)
        } catch (e: RuntimeException) {
            logger.w(TAG, "同步 MediaController 状态失败", e)
            return
        }
        val expected = expectedMediaId
        if (expected != null && currentMediaId != expected) {
            return
        }
        if (expected == null && currentMediaId != null && controller.playbackState != Player.STATE_IDLE) {
            expectedMediaId = currentMediaId
        }
        val businessId = currentMediaId?.playbackTrackId()
        var resolvedPos = position
        _engineState.update { current ->
            resolvedPos = current.resolvePosition(status, businessId, position, allowBufferingReset)
            current.copy(
                status = status,
                positionMs = resolvedPos,
                durationMs = duration,
                error = if (status == PlaybackStatus.ERROR) current.error else null,
                mediaId = businessId, instance = currentMediaId.instanceNumber(), seekRevision = seekRevision
            )
        }
        clockAnchor = PlaybackClockAnchor(
            positionMs = resolvedPos,
            anchoredRealtimeMs = SystemClock.elapsedRealtime(),
            speed = desiredPlaybackSpeed,
            isPlaying = status == PlaybackStatus.PLAYING
        )
    }

    private fun startProgressPolling() {
        if (activeProgressDemands.isEmpty() || progressPollingJob?.isActive == true) return
        progressPollingJob = scope.launch(Dispatchers.Main.immediate) {
            while (isActive) {
                syncPlayerState()
                delay(PROGRESS_POLL_INTERVAL_MS)
            }
        }
    }

    private fun stopProgressPolling() {
        progressPollingJob?.cancel()
        progressPollingJob = null
    }
}

internal fun isExternalSourcePlaybackError(error: PlaybackException): Boolean =
    isExternalSourcePlaybackErrorCode(error.errorCode)

internal fun isExternalSourcePlaybackErrorCode(errorCode: Int): Boolean =
    errorCode in 2000..3999

internal fun classifyPlaybackError(error: PlaybackException): PlaybackErrorKind =
    classifyPlaybackErrorCode(error.errorCode, extractHttpStatusCode(error.cause))

internal fun isStuckPlayerTimeoutErrorCode(errorCode: Int): Boolean =
    errorCode == PlaybackException.ERROR_CODE_TIMEOUT

internal fun shouldAttemptStuckPlaybackSelfHeal(
    errorCode: Int,
    currentWindowId: String?,
    lastRecoveredWindowId: String?,
    playWhenReady: Boolean
): Boolean = isStuckPlayerTimeoutErrorCode(errorCode) &&
    playWhenReady &&
    !currentWindowId.isNullOrBlank() &&
    currentWindowId != lastRecoveredWindowId

internal fun shouldSuppressErrorForStuckSelfHeal(
    errorCode: Int,
    currentWindowId: String?,
    lastRecoveredWindowId: String?,
    recoveryInFlightWindowId: String?,
    playWhenReady: Boolean
): Boolean {
    if (!isStuckPlayerTimeoutErrorCode(errorCode) || currentWindowId.isNullOrBlank()) return false
    if (recoveryInFlightWindowId == currentWindowId) return true
    return shouldAttemptStuckPlaybackSelfHeal(
        errorCode = errorCode,
        currentWindowId = currentWindowId,
        lastRecoveredWindowId = lastRecoveredWindowId,
        playWhenReady = playWhenReady
    )
}

internal fun classifyPlaybackErrorCode(errorCode: Int, httpStatusCode: Int? = null): PlaybackErrorKind {
    if (errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
        errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
        errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED
    ) {
        return PlaybackErrorKind.UNSUPPORTED_FORMAT
    }
    if (errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS && httpStatusCode == 403) {
        return PlaybackErrorKind.HTTP_FORBIDDEN
    }
    return PlaybackErrorKind.GENERIC
}

private fun extractHttpStatusCode(rootCause: Throwable?): Int? {
    var cause: Throwable? = rootCause
    var depth = 0
    while (cause != null && depth < 6) {
        if (cause is HttpDataSource.InvalidResponseCodeException) {
            return cause.responseCode
        }
        cause = cause.cause
        depth++
    }
    return null
}
