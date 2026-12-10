package com.xmusic.core.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.NoOpAppLogger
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
import java.util.concurrent.Executor
import kotlin.time.TimeMark
import kotlin.time.TimeSource

private const val TAG = "Media3AudioEngine"
private const val PROGRESS_POLL_INTERVAL_MS = 500L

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
    override val engineState: StateFlow<PlayerEngineState> = _engineState.asStateFlow()

    private val controllerFuture: ListenableFuture<MediaController>
    private var mediaController: MediaController? = null
    private val pendingActions = mutableListOf<(MediaController) -> Unit>()
    private var onTrackEndedListener: (() -> Unit)? = null
    private var progressPollingJob: Job? = null
    private var prepareStartMark: TimeMark? = null

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) {
                prepareStartMark?.let { mark ->
                    logger.d(TAG, "Media3 缓冲就绪耗时: ${mark.elapsedNow().inWholeMilliseconds}ms")
                    prepareStartMark = null
                }
            }
            syncPlayerState()
            if (playbackState == Player.STATE_ENDED) {
                onTrackEndedListener?.invoke()
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            syncPlayerState()
            if (isPlaying) {
                startProgressPolling()
            } else {
                stopProgressPolling()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            logger.e(TAG, "Media3 播放出错: ${error.errorCodeName}", error)
            stopProgressPolling()
            _engineState.update {
                it.copy(
                    status = PlaybackStatus.ERROR,
                    error = AppError.PlaybackError(error.message ?: "音频播放失败", error)
                )
            }
        }
    }

    init {
        val token = SessionToken(
            appContext,
            ComponentName(appContext, XMusicPlaybackService::class.java)
        )
        controllerFuture = MediaController.Builder(appContext, token).buildAsync()
        controllerFuture.addListener(
            {
                try {
                    val controller = controllerFuture.get()
                    mediaController = controller
                    controller.addListener(playerListener)
                    val actions = pendingActions.toList()
                    pendingActions.clear()
                    actions.forEach { it(controller) }
                    syncPlayerState()
                } catch (e: Exception) {
                    logger.e(TAG, "连接 MediaSessionService 失败", e)
                    _engineState.update {
                        it.copy(
                            status = PlaybackStatus.ERROR,
                            error = AppError.PlaybackError("无法连接到后台播放服务", e)
                        )
                    }
                }
            },
            mainExecutor
        )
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
        prepareStartMark = TimeSource.Monotonic.markNow()
        val safeStartMs = startPositionMs.coerceAtLeast(0L)
        val cacheKey = "${track.platform.id}_${track.id}_${resolvedUrl.quality.lxKey}"
        _engineState.update {
            it.copy(
                status = PlaybackStatus.BUFFERING,
                positionMs = safeStartMs,
                error = null
            )
        }
        withControllerOnMain { controller ->
            val metadata = MediaMetadata.Builder()
                .setTitle(track.name)
                .setArtist(track.artist)
                .setAlbumTitle(track.album)
                .apply {
                    track.coverUrl?.takeIf { it.isNotBlank() }?.let { cover ->
                        setArtworkUri(Uri.parse(cover))
                    }
                }
                .build()

            val mediaItem = MediaItem.Builder()
                .setMediaId(track.id)
                .setUri(resolvedUrl.url)
                .setCustomCacheKey(cacheKey)
                .setMediaMetadata(metadata)
                .build()

            controller.setMediaItem(mediaItem, safeStartMs)
            controller.prepare()
            if (playWhenReady) {
                controller.play()
            } else {
                controller.pause()
            }
        }
    }

    override fun play() {
        withControllerOnMain { it.play() }
    }

    override fun pause() {
        withControllerOnMain { it.pause() }
    }

    override fun seekTo(positionMs: Long) {
        withControllerOnMain { controller ->
            controller.seekTo(positionMs.coerceAtLeast(0L))
            syncPlayerState()
        }
    }

    override fun stop() {
        prepareStartMark = null
        stopProgressPolling()
        withControllerOnMain { controller ->
            controller.stop()
            controller.clearMediaItems()
            _engineState.value = PlayerEngineState(status = PlaybackStatus.IDLE)
        }
    }

    override fun release() {
        prepareStartMark = null
        stopProgressPolling()
        pendingActions.clear()
        mediaController?.removeListener(playerListener)
        mediaController = null
        MediaController.releaseFuture(controllerFuture)
    }

    override fun setOnTrackEndedListener(listener: () -> Unit) {
        onTrackEndedListener = listener
    }

    override fun setOnTransportActionsListener(
        onNext: () -> Unit,
        onPrevious: () -> Unit,
        onStop: () -> Unit
    ) {
        XMusicPlaybackService.MediaActionBridge.onSkipNext = onNext
        XMusicPlaybackService.MediaActionBridge.onSkipPrevious = onPrevious
        XMusicPlaybackService.MediaActionBridge.onStopPlayback = onStop
    }

    private fun withControllerOnMain(action: (MediaController) -> Unit) {
        mainExecutor.execute {
            val controller = mediaController
            if (controller != null) {
                action(controller)
            } else {
                pendingActions.add(action)
            }
        }
    }

    private fun syncPlayerState() {
        val controller = mediaController ?: return
        val status = when (controller.playbackState) {
            Player.STATE_IDLE -> {
                if (controller.playerError != null) PlaybackStatus.ERROR else PlaybackStatus.IDLE
            }
            Player.STATE_BUFFERING -> PlaybackStatus.BUFFERING
            Player.STATE_READY -> if (controller.isPlaying) PlaybackStatus.PLAYING else PlaybackStatus.PAUSED
            Player.STATE_ENDED -> PlaybackStatus.ENDED
            else -> PlaybackStatus.IDLE
        }
        val duration = controller.duration.takeIf { it > 0L } ?: 0L
        val position = controller.currentPosition.coerceAtLeast(0L)
        _engineState.update { current ->
            val effectivePosition = if (status == PlaybackStatus.BUFFERING && position == 0L && current.positionMs > 0L) {
                current.positionMs
            } else {
                position
            }
            current.copy(
                status = status,
                positionMs = effectivePosition,
                durationMs = duration,
                error = if (status == PlaybackStatus.ERROR) current.error else null
            )
        }
    }

    private fun startProgressPolling() {
        if (progressPollingJob?.isActive == true) return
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
