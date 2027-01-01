package com.xmusic.core.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.BandwidthMeter
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.SessionError
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.xmusic.core.model.CrashReporter
import com.xmusic.core.model.NoOpCrashReporter
import com.xmusic.core.model.PlaybackPreferences
import com.xmusic.core.model.Track
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

private const val ACTION_TOGGLE_FAVORITE = "com.xmusic.app.action.TOGGLE_FAVORITE"
private const val RECENT_ROOT_ID = "xmusic.recent"
private const val RECENT_TRACK_ID = "xmusic.recent.track"
private const val RESUME_CHANNEL_ID = "xmusic.playback.resumption"
private const val RESUME_NOTIFICATION_ID = 7801
private const val STREAM_MAX_BUFFER_MS = 90_000

/**
 * Android 后台音频播放服务，托管 ExoPlayer 与系统 MediaSession（支持跨协议 302 重定向、通知栏与锁屏完整控制）。
 */
class XMusicPlaybackService : MediaLibraryService() {

    private var mediaSession: MediaLibrarySession? = null
    private val serviceExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        reportServiceError("后台播放服务协程异常", throwable)
    }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + serviceExceptionHandler)
    private var startingForeground: Job? = null
    private val widgetCommandStarts = WidgetCommandStarts()
    private var currentFavorite: Boolean = false
    private var artworkBitmapLoader: NotificationArtworkBitmapLoader? = null
    private val audioEffectsController = AndroidAudioEffectsController()
    private var crossfadeController: AudioCrossfadeController? = null
    private var latestAudioEffects = com.xmusic.core.model.AudioEffectPreferences()
    @OptIn(UnstableApi::class)
    private var bandwidthMeter: DefaultBandwidthMeter? = null
    @OptIn(UnstableApi::class)
    private var bandwidthEventListener: BandwidthMeter.EventListener? = null
    private var rebufferObserverListener: Player.Listener? = null
    private var observedExoPlayer: ExoPlayer? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        setListener(object : Listener {
            override fun onForegroundServiceStartNotAllowedException() {
                recordForegroundRestriction("系统禁止后台启动媒体前台服务，已拦截避免闪退")
                runCatching { host.widgetStartupFailure?.invoke() }
            }
        })
        setMediaNotificationProvider(
            createXMusicMediaNotificationProvider(this) { MediaActionBridge.loadingStatus }
        )
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(15_000)

        // 通知封面交给统一的方图加载器，优先复用应用内共享图片缓存，避免重复下载并防止各路系统容器拉伸变形。
        val artworkBitmapLoader = NotificationArtworkBitmapLoader(
            context = this,
            dataSourceFactory = httpDataSourceFactory,
            onUnexpectedError = { error ->
                reportServiceError("通知封面解码发生非网络异常", error)
            },
            sharedBitmapLoader = host.loadArtworkBitmap
        ).also { this.artworkBitmapLoader = it }

        val preferences = host.playbackPreferencesProvider?.invoke()
        // 服务可能早于 Koin 首次解析 AudioCacheManager 启动，提前应用已保存的缓存上限，避免冷启动阶段缓存读写被静默关闭。
        val cacheDataSourceFactory = AndroidAudioCacheManager
            .getOrCreate(applicationContext, initialMaxBytes = preferences?.value?.maxCacheSizeBytes)
            .createDataSourceFactory(httpDataSourceFactory)
        val localDataSourceFactory = DefaultDataSource.Factory(this, httpDataSourceFactory)
        val playbackDataSourceFactory = LocalAwareDataSourceFactory(
            localFactory = localDataSourceFactory,
            cachedFactory = cacheDataSourceFactory
        )

        // 只拉开网络补缓冲的上下限，保留默认起播、卡顿恢复、本地播放和字节预算。
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMsForStreaming(
                DefaultLoadControl.DEFAULT_MIN_BUFFER_MS,
                STREAM_MAX_BUFFER_MS,
                DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_MS,
                DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS
            )
            .build()
        // 旧系统保留息屏 Wi-Fi 兼容策略，新系统由播放器管理 CPU 唤醒锁。
        val wakeMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            C.WAKE_MODE_LOCAL
        } else {
            C.WAKE_MODE_NETWORK
        }
        val offload = AudioOffloadSession(Build.VERSION.SDK_INT)
        val selector = DefaultTrackSelector(this)
        val initialPrefs = preferences?.value
        latestAudioEffects = initialPrefs?.audioEffects ?: com.xmusic.core.model.AudioEffectPreferences()
        offload.setRequested(
            selector,
            initialPrefs?.audioOffload == true && !latestAudioEffects.requiresSoftwareAudioPath
        )
        val meter = DefaultBandwidthMeter.Builder(this).build().also { bandwidthMeter = it }
        var lastMeasuredBitrateBps: Long? = null
        var lastMeasuredBitrateAtMs = 0L
        val bwListener = BandwidthMeter.EventListener { _, bytesTransferred, bitrateEstimate ->
            // 仅使用真实传输 >= 32KB 的有效样本，避免 DefaultBandwidthMeter 静态初始估值污染弱网判定。
            if (bytesTransferred >= MIN_BANDWIDTH_SAMPLE_BYTES && bitrateEstimate > 0L) {
                lastMeasuredBitrateBps = bitrateEstimate
                lastMeasuredBitrateAtMs = SystemClock.elapsedRealtime()
                host.onPlaybackBandwidthSample?.invoke(bitrateEstimate)
            }
        }.also { bandwidthEventListener = it }
        meter.addEventListener(Handler(Looper.getMainLooper()), bwListener)

        val exoPlayer = ExoPlayer.Builder(
            this,
            createAudioOnlyRenderersFactory(this),
            ProgressiveMediaSource.Factory(playbackDataSourceFactory, createAudioOnlyExtractorsFactory())
        )
            .setTrackSelector(selector)
            .setLoadControl(loadControl)
            .setBandwidthMeter(meter)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(wakeMode)
            .setStuckPlayingDetectionTimeoutMs(15_000)
            .build()
        observedExoPlayer = exoPlayer

        val rebufferListener = object : Player.Listener {
            private var currentItemReady = false
            private var lastSeekOrTransitionMs = 0L

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                currentItemReady = false
                lastSeekOrTransitionMs = SystemClock.elapsedRealtime()
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK ||
                    reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT
                ) {
                    lastSeekOrTransitionMs = SystemClock.elapsedRealtime()
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_READY -> {
                        currentItemReady = true
                    }
                    Player.STATE_IDLE, Player.STATE_ENDED -> {
                        currentItemReady = false
                    }
                    Player.STATE_BUFFERING -> {
                        val uri = exoPlayer.currentMediaItem?.localConfiguration?.uri
                        val isLocalScheme = uri?.scheme.equals("content", ignoreCase = true) ||
                            uri?.scheme.equals("file", ignoreCase = true)
                        val isCachedStream = uri != null && (isCachedAudioUri(uri) || isLocalScheme)
                        val nowElapsed = SystemClock.elapsedRealtime()
                        val recentlySeeked = (nowElapsed - lastSeekOrTransitionMs) < REBUFFER_SEEK_GRACE_MS
                        if (currentItemReady && exoPlayer.playWhenReady && !isCachedStream && !recentlySeeked) {
                            val freshMeasured = lastMeasuredBitrateBps?.takeIf {
                                (nowElapsed - lastMeasuredBitrateAtMs) <= MEASURED_BITRATE_FRESH_MS
                            }
                            host.onPlaybackRebuffer?.invoke(freshMeasured)
                        }
                    }
                }
            }
        }.also { rebufferObserverListener = it }
        exoPlayer.addListener(rebufferListener)

        val crossfade = AudioCrossfadeController(exoPlayer, serviceScope).also {
            it.updateDurationSeconds(latestAudioEffects.normalizedCrossfadeSeconds)
            crossfadeController = it
        }
        audioEffectsController.apply(exoPlayer.audioSessionId, latestAudioEffects)

        // 在 MediaSession 注册监听前处理卸载错误，避免控制器先触发自动跳歌。
        offload.attach(this, exoPlayer, selector)
        if (preferences != null) {
            serviceScope.launch {
                preferences.collect { pref ->
                    latestAudioEffects = pref.audioEffects
                    // 开启均衡器或响度均衡期间自动暂停省电硬解以确保软件音效管线生效，关闭音效后自动恢复。
                    offload.setRequested(selector, pref.audioOffload && !pref.audioEffects.requiresSoftwareAudioPath)
                    audioEffectsController.apply(exoPlayer.audioSessionId, pref.audioEffects)
                    crossfade.updateDurationSeconds(pref.audioEffects.normalizedCrossfadeSeconds)
                }
            }
        }

        val projection = SessionTargetPlayer(exoPlayer)
        MediaActionBridge.refresh = projection::refresh
        MediaActionBridge.showTarget = projection::show
        MediaActionBridge.refreshNotification = {
            serviceScope.launch {
                MediaActionBridge.refresh?.invoke()
                val session = mediaSession ?: return@launch
                if (startingForeground != null) {
                    postResumeForegroundNotification(MediaActionBridge.loadingStatus ?: LOADING_TRACK_STATUS)
                }
                if (isPlaybackOngoing || session.player.currentMediaItem != null) {
                    triggerNotificationUpdate()
                }
            }
        }
        projection.show(MediaActionBridge.pending)
        val forwardingPlayer = object : ForwardingPlayer(projection) {
            // 先让不支持变速的卸载输出退出，再将变速请求交给播放器。
            // 恢复原速时等播放器确认参数后再放宽限制。
            override fun setPlaybackParameters(playbackParameters: PlaybackParameters) {
                if (playbackParameters.speed != 1f || playbackParameters.pitch != 1f) {
                    offload.setSpeed(selector, playbackParameters.speed, playbackParameters.pitch)
                }
                super.setPlaybackParameters(playbackParameters)
            }

            override fun setPlaybackSpeed(speed: Float) {
                setPlaybackParameters(playbackParameters.withSpeed(speed))
            }

            // 仅明确识别为应用内部 Media3AudioPlayerEngine 回写时放行底层 ExoPlayer；
            // 其余来源（含 controllerForCurrentRequest == null 或桥接尚未就绪的外部控制）绝不穿透到 super.*。
            private fun isInternalCaller(): Boolean {
                val caller = mediaSession?.controllerForCurrentRequest ?: return false
                return caller.uid == Process.myUid() && caller.connectionHints.getBoolean(INTERNAL_PLAYBACK)
            }

            private fun externalControls(): SessionControls? =
                if (isInternalCaller()) null else MediaActionBridge.controls

            override fun play() = setPlayWhenReady(true)

            override fun pause() = setPlayWhenReady(false)

            override fun setPlayWhenReady(playWhenReady: Boolean) {
                if (isInternalCaller() || projection.consumeResume(playWhenReady)) {
                    super.setPlayWhenReady(playWhenReady)
                    return
                }
                if (currentMediaItem != null) {
                    val controls = MediaActionBridge.controls ?: return
                    if (!controls.actions().toggle) return
                    if (!playWhenReady) controls.pause()
                    else if (beginResumeForeground()) controls.play()
                } else if (playWhenReady) {
                    if (beginResumeForeground()) super.setPlayWhenReady(true)
                }
            }

            override fun seekTo(positionMs: Long) {
                if (isInternalCaller()) super.seekTo(positionMs)
                else MediaActionBridge.controls?.seek?.invoke(positionMs)
            }

            override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
                if (isInternalCaller()) super.seekTo(mediaItemIndex, positionMs)
                else if (mediaItemIndex == currentMediaItemIndex) MediaActionBridge.controls?.seek?.invoke(positionMs)
            }

            override fun hasNextMediaItem(): Boolean = MediaActionBridge.controls?.actions?.invoke()?.next == true

            override fun hasPreviousMediaItem(): Boolean = MediaActionBridge.controls?.actions?.invoke()?.previous == true

            private fun requestNext(fallback: () -> Unit) {
                if (isInternalCaller()) {
                    fallback()
                    return
                }
                val controls = MediaActionBridge.controls
                if (controls != null && !controls.actions().next) return
                val next = controls?.next ?: MediaActionBridge.onSkipNext
                Log.d("XMusicSession", "收到下一首，状态=$playbackState，已连接=${next != null}")
                next?.invoke()
            }

            override fun seekToNext() = requestNext { super.seekToNext() }

            override fun seekToNextMediaItem() = requestNext { super.seekToNextMediaItem() }

            private fun requestPrevious(fallback: () -> Unit) {
                if (isInternalCaller()) {
                    fallback()
                    return
                }
                val controls = MediaActionBridge.controls
                if (controls != null && !controls.actions().previous) return
                (controls?.previous ?: MediaActionBridge.onSkipPrevious)?.invoke()
            }

            override fun seekToPrevious() = requestPrevious { super.seekToPrevious() }

            override fun seekToPreviousMediaItem() = requestPrevious { super.seekToPreviousMediaItem() }

            override fun stop() {
                if (isInternalCaller()) super.stop()
                else (MediaActionBridge.controls?.stop ?: MediaActionBridge.onStopPlayback)?.invoke()
            }
        }

        val toggleFavoriteCommand = SessionCommand(ACTION_TOGGLE_FAVORITE, Bundle.EMPTY)
        currentFavorite = host.isFavoriteProvider?.invoke() == true
        val initialFavoriteButton = buildNotificationFavoriteButton(currentFavorite)

        val callback = object : MediaLibrarySession.Callback {
            override fun onGetLibraryRoot(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                params: LibraryParams?
            ): ListenableFuture<LibraryResult<MediaItem>> {
                if (!canBrowseRecent(browser)) {
                    return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_PERMISSION_DENIED))
                }
                val root = MediaItem.Builder()
                    .setMediaId(RECENT_ROOT_ID)
                    .setMediaMetadata(MediaMetadata.Builder()
                        .setTitle("最近播放")
                        .setIsBrowsable(true)
                        .setIsPlayable(false)
                        .build())
                    .build()
                return Futures.immediateFuture(LibraryResult.ofItem(root, params))
            }

            override fun onGetChildren(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                parentId: String,
                page: Int,
                pageSize: Int,
                params: LibraryParams?
            ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
                if (!canBrowseRecent(browser) || parentId != RECENT_ROOT_ID) {
                    return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_BAD_VALUE))
                }
                val track = host.recentTrack?.invoke().takeIf { page == 0 }
                val items = listOfNotNull(track?.let {
                    MediaItem.Builder().setMediaId(RECENT_TRACK_ID).setMediaMetadata(it.toMediaMetadata()).build()
                })
                return Futures.immediateFuture(LibraryResult.ofItemList(items, params))
            }

            override fun onSetMediaItems(
                mediaSession: MediaSession,
                controller: MediaSession.ControllerInfo,
                mediaItems: List<MediaItem>,
                startIndex: Int,
                startPositionMs: Long
            ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
                if (mediaItems.singleOrNull()?.mediaId == RECENT_TRACK_ID && canBrowseRecent(controller)) {
                    return resolveResumeMediaItems()
                }
                return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
            }

            override fun onAddMediaItems(
                mediaSession: MediaSession,
                controller: MediaSession.ControllerInfo,
                mediaItems: List<MediaItem>
            ): ListenableFuture<List<MediaItem>> {
                val resolvedItems = mediaItems.map { item ->
                    val uri = item.localConfiguration?.uri ?: item.requestMetadata.mediaUri
                    if (uri == null || !isCachedAudioUri(uri)) return@map item
                    val key = cachedAudioKey(uri)
                    if (controller.uid != Process.myUid() || key == null) {
                        return Futures.immediateFailedFuture(IllegalArgumentException("无法播放本地音频缓存"))
                    }
                    item.buildUpon().setUri(uri).setCustomCacheKey(key).build()
                }
                return super.onAddMediaItems(mediaSession, controller, resolvedItems)
            }

            override fun onConnect(
                session: MediaSession,
                controller: MediaSession.ControllerInfo
            ): MediaSession.ConnectionResult {
                val sessionCommands = (if (canBrowseRecent(controller)) {
                    MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
                } else {
                    MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                })
                    .buildUpon()
                    .add(toggleFavoriteCommand)
                    .build()
                val playerCommands = MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS
                    .buildUpon()
                    .addAll(
                        Player.COMMAND_SEEK_TO_PREVIOUS,
                        Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                        Player.COMMAND_SEEK_TO_NEXT,
                        Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                        Player.COMMAND_STOP
                    )
                    .build()
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailableSessionCommands(sessionCommands)
                    .setAvailablePlayerCommands(playerCommands)
                    .build()
            }

            override fun onCustomCommand(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                customCommand: SessionCommand,
                args: Bundle
            ): ListenableFuture<SessionResult> {
                if (customCommand.customAction == ACTION_TOGGLE_FAVORITE) {
                    host.toggleFavoriteAction?.invoke()?.let(::updateFavoriteButton)
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                return super.onCustomCommand(session, controller, customCommand, args)
            }

            @OptIn(UnstableApi::class)
            override fun onPlaybackResumption(
                mediaSession: MediaSession,
                controller: MediaSession.ControllerInfo
            ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
                return resolveResumeMediaItems()
            }
        }

        mediaSession = MediaLibrarySession.Builder(this, forwardingPlayer, callback)
            .setLibraryErrorReplicationMode(MediaLibrarySession.LIBRARY_ERROR_REPLICATION_MODE_NONE)
            .setMediaButtonPreferences(listOf(initialFavoriteButton))
            .setBitmapLoader(artworkBitmapLoader)
            .apply { host.sessionActivity?.let(::setSessionActivity) }
            .build()
        activeInstance = this
        // 控制器可能先于播放器发出暂停，必须再按播放器最终结果重绘。
        exoPlayer.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                audioEffectsController.apply(audioSessionId, latestAudioEffects)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                crossfadeController?.onIsPlayingChanged(isPlaying)
                host.widgetPlaybackChanged?.invoke()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY && latestAudioEffects.requiresSoftwareAudioPath) {
                    audioEffectsController.ensureAttached(exoPlayer.audioSessionId, latestAudioEffects)
                }
                crossfadeController?.onPlaybackStateChanged(playbackState)
            }

            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                crossfadeController?.onPlaybackSpeedChanged()
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                crossfadeController?.onMediaItemTransition()
                host.isFavoriteProvider?.invoke()?.let(::updateFavoriteButton)
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK ||
                    reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT
                ) {
                    crossfadeController?.onSeekDiscontinuity()
                }
            }
        })
        host.widgetServiceCreated?.invoke { exoPlayer.isPlaying }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // 部分系统在最近任务移除后直接回收进程，不保证执行服务销毁回调。
        Log.d("XMusicWidget", "最近任务已移除，实际播放=${mediaSession?.player?.isPlaying}")
        host.widgetTaskRemoved?.invoke()
        super.onTaskRemoved(rootIntent)
    }

    private fun canBrowseRecent(controller: MediaSession.ControllerInfo): Boolean =
        controller.uid == Process.myUid() ||
            (controller.isTrusted && controller.packageName == "com.android.systemui")

    @OptIn(UnstableApi::class)
    private fun resolveResumeMediaItems(): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        val recentProvider = host.recentTrack
        if (host.resumptionProvider == null || (recentProvider != null && recentProvider.invoke() == null)) {
            finishResumeForeground()
            if (!isPlaybackOngoing && mediaSession?.player?.currentMediaItem == null) stopSelf()
            return Futures.immediateFailedFuture(IllegalStateException("没有可恢复的播放内容"))
        }
        val future = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
        if (!isPlaybackOngoing && startingForeground == null) {
            beginResumeForeground()
        }
        val job = serviceScope.launch {
            try {
                val request = checkNotNull(host.resumptionProvider?.createResumeRequest()) { "没有可恢复的播放内容" }
                val track = request.track
                val cacheKey = audioCacheKey(track.id, track.platform.id, request.quality.lxKey)
                val item = MediaItem.Builder()
                    .setMediaId(request.mediaId)
                    .setUri(request.streamUrl?.let(Uri::parse) ?: cachedAudioUri(cacheKey))
                    .setCustomCacheKey(cacheKey)
                    .setMediaMetadata(track.toMediaMetadata())
                    .build()
                MediaActionBridge.resume = request
                if (!future.set(MediaSession.MediaItemsWithStartPosition(listOf(item), 0, request.positionMs))) {
                    MediaActionBridge.resume = null
                    request.reject()
                }
            } catch (error: CancellationException) {
                finishResumeForeground()
                throw error
            } catch (error: Exception) {
                finishResumeForeground()
                if (!isPlaybackOngoing && mediaSession?.player?.currentMediaItem == null) stopSelf()
                future.setException(error)
            }
        }
        job.invokeOnCompletion { cause ->
            if (cause != null) future.setException(cause)
        }
        future.addListener({ if (future.isCancelled) job.cancel() }, { it.run() })
        return future
    }

    @OptIn(UnstableApi::class)
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val widgetCommand = PlaybackWidgetCommand.readServiceIntent(intent)
        if (widgetCommand != null) {
            if (!beginResumeForeground()) {
                host.widgetStartupFailure?.invoke()
                stopSelf(startId)
                return START_NOT_STICKY
            }
            if (widgetCommandStarts.receive(startId, widgetCommand == PlaybackWidgetCommand.NEXT ||
                    widgetCommand == PlaybackWidgetCommand.PREVIOUS)) {
                serviceScope.launch {
                    try {
                        val player = checkNotNull(mediaSession).player
                        val session = PlaybackSessionSnapshot(
                            mediaId = player.currentMediaItem?.mediaId?.playbackTrackId(),
                            positionMs = player.currentPosition,
                            prepared = player.playbackState == Player.STATE_READY ||
                                player.playbackState == Player.STATE_BUFFERING,
                            playing = player.isPlaying
                        )
                        host.widgetCommandHandler?.invoke(widgetCommand, session)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        reportServiceError("桌面播放控制失败", error)
                        host.widgetStartupFailure?.invoke()
                    } finally {
                        val stopId = widgetCommandStarts.finish()
                        if (!widgetCommandStarts.busy) finishResumeForeground()
                        if (stopId != null && !isPlaybackOngoing) stopSelf(stopId)
                    }
                }
            }
            return START_NOT_STICKY
        }
        widgetCommandStarts.receiveOtherStart()
        // 暂停后即使仍有媒体项，服务也可能已退出前台。先履行媒体按钮的前台启动要求，再分发命令。
        if (intent?.action == Intent.ACTION_MEDIA_BUTTON && !beginResumeForeground()) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        return super.onStartCommand(intent, flags, startId)
    }

    @OptIn(UnstableApi::class)
    private fun buildResumeForegroundNotification(subText: String?): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(RESUME_CHANNEL_ID, "恢复播放", NotificationManager.IMPORTANCE_LOW)
        )
        return Notification.Builder(this, RESUME_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_xmusic_notification)
            .setContentTitle("正在恢复播放")
            .setSubText(subText)
            .setContentIntent(host.sessionActivity)
            .setOnlyAlertOnce(true)
            .build()
    }

    @OptIn(UnstableApi::class)
    private fun postResumeForegroundNotification(subText: String?) {
        if (startingForeground == null) return
        val manager = getSystemService(NotificationManager::class.java)
        runCatching {
            manager.notify(RESUME_NOTIFICATION_ID, buildResumeForegroundNotification(subText))
        }.onFailure { error ->
            reportServiceError("刷新恢复播放临时通知失败", error)
        }
    }

    @OptIn(UnstableApi::class)
    private fun beginResumeForeground(): Boolean {
        if (isPlaybackOngoing || startingForeground != null) return true
        val notification = buildResumeForegroundNotification(
            MediaActionBridge.loadingStatus ?: LOADING_TRACK_STATUS
        )
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(RESUME_NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(RESUME_NOTIFICATION_ID, notification)
            }
        } catch (error: IllegalStateException) {
            if (isForegroundStartRestricted(error)) {
                recordForegroundRestriction("系统限制了后台恢复播放", error)
            } else {
                reportServiceError("系统限制了后台恢复播放", error)
            }
            return false
        } catch (error: SecurityException) {
            reportServiceError("缺少前台媒体播放权限或系统限制", error)
            return false
        }
        startingForeground = serviceScope.launch {
            delay(30_000L)
            finishResumeForeground()
        }
        return true
    }

    @OptIn(UnstableApi::class)
    private fun finishResumeForeground() {
        val timeout = startingForeground ?: return
        startingForeground = null
        timeout.cancel()
        if (!isPlaybackOngoing) stopForeground(STOP_FOREGROUND_REMOVE)
        getSystemService(NotificationManager::class.java).cancel(RESUME_NOTIFICATION_ID)
    }

    @OptIn(UnstableApi::class)
    override fun onUpdateNotificationAsync(session: MediaSession, startInForegroundRequired: Boolean): ListenableFuture<Void?> {
        // 恢复期间媒体项可能尚未加载，先保留临时前台通知。正式媒体通知创建后立即交接。
        if (startingForeground != null && !startInForegroundRequired) return Futures.immediateVoidFuture()
        val update = try {
            super.onUpdateNotificationAsync(session, startInForegroundRequired)
        } catch (error: IllegalStateException) {
            if (isForegroundStartRestricted(error)) {
                recordForegroundRestriction("更新媒体前台通知受系统限制", error)
            } else {
                reportServiceError("更新媒体前台通知受系统限制", error)
            }
            runCatching { host.widgetStartupFailure?.invoke() }
            return Futures.immediateVoidFuture()
        } catch (error: SecurityException) {
            reportServiceError("更新媒体前台通知缺少权限或受系统限制", error)
            runCatching { host.widgetStartupFailure?.invoke() }
            return Futures.immediateVoidFuture()
        } catch (error: RuntimeException) {
            reportServiceError("更新媒体通知发生意外异常", error)
            return Futures.immediateVoidFuture()
        }
        val pending = startingForeground
        if (pending != null) {
            update.addListener({
                serviceScope.launch {
                    if (startingForeground === pending && isPlaybackOngoing) finishResumeForeground()
                }
            }, com.google.common.util.concurrent.MoreExecutors.directExecutor())
        }
        return update
    }

    @OptIn(UnstableApi::class)
    private fun Track.toMediaMetadata(): MediaMetadata = buildTrackMediaMetadata(
        track = this,
        markPlayable = true
    )

    @OptIn(UnstableApi::class)
    private fun updateFavoriteButton(isFavorite: Boolean) {
        if (currentFavorite == isFavorite) return
        currentFavorite = isFavorite
        runCatching {
            mediaSession?.setMediaButtonPreferences(listOf(buildNotificationFavoriteButton(isFavorite)))
        }.onFailure { error ->
            reportServiceError("更新通知栏收藏按钮失败", error)
        }
    }

    private fun isForegroundStartRestricted(error: Throwable): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            error is android.app.ForegroundServiceStartNotAllowedException

    private fun recordForegroundRestriction(message: String, throwable: Throwable? = null) {
        if (throwable != null) {
            Log.w("XMusicPlaybackService", message, throwable)
        } else {
            Log.w("XMusicPlaybackService", message)
        }
        host.crashReporter.recordBreadcrumb("XMusicPlaybackService", message)
    }

    private fun reportServiceError(message: String, throwable: Throwable) {
        Log.w("XMusicPlaybackService", message, throwable)
        host.crashReporter.recordNonFatal(throwable, "XMusicPlaybackService", message)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? {
        return mediaSession
    }

    @OptIn(UnstableApi::class)
    override fun onDestroy() {
        clearListener()
        val isActive = activeInstance === this
        if (isActive) {
            activeInstance = null
            // 仅清理属于当前服务实例的投影/恢复桥接与宿主生命周期通知；
            // 不抹除长生命周期引擎持有的 controls 与切歌回调，避免服务交错或重连期按钮与小组件失联。
            MediaActionBridge.resume?.reject?.invoke()
            MediaActionBridge.resume = null
            MediaActionBridge.refresh = null
            MediaActionBridge.showTarget = null
            MediaActionBridge.refreshNotification = null
            MediaActionBridge.loadingStatus = null
            host.widgetServiceDestroyed?.invoke()
        }
        artworkBitmapLoader?.clearCache()
        artworkBitmapLoader = null
        rebufferObserverListener?.let { listener ->
            observedExoPlayer?.removeListener(listener)
        }
        rebufferObserverListener = null
        observedExoPlayer = null
        bandwidthEventListener?.let { listener ->
            bandwidthMeter?.removeEventListener(listener)
        }
        bandwidthEventListener = null
        bandwidthMeter = null
        crossfadeController?.release()
        crossfadeController = null
        audioEffectsController.release()
        finishResumeForeground()
        serviceScope.cancel()
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }

    /**
     * 进程内媒体控制动作桥接：将锁屏/通知栏/线控指令转发给 DefaultAudioPlayerController。
     */
    object MediaActionBridge {
        internal var controls: SessionControls? = null
        internal var refresh: (() -> Unit)? = null
        internal var resume: PlaybackResumeRequest? = null
        internal var expectedWindow: String? = null
        internal var pending: PlaybackTarget? = null
        internal var showTarget: ((PlaybackTarget?) -> Unit)? = null
        internal var refreshNotification: (() -> Unit)? = null

        @Volatile
        internal var loadingStatus: String? = null

        @Volatile
        var onSkipNext: (() -> Unit)? = null

        @Volatile
        var onSkipPrevious: (() -> Unit)? = null

        @Volatile
        var onStopPlayback: (() -> Unit)? = null
    }

    companion object {
        private const val MIN_BANDWIDTH_SAMPLE_BYTES = 32L * 1024L
        private const val REBUFFER_SEEK_GRACE_MS = 1_500L
        private const val MEASURED_BITRATE_FRESH_MS = 15_000L

        @Volatile
        private var activeInstance: XMusicPlaybackService? = null

        /** 由宿主应用在启动时一次性注入的播放服务宿主契约。 */
        @Volatile
        var host: PlaybackServiceHost = PlaybackServiceHost()

        /**
         * 由应用层在切歌或收藏状态变化时调用，实时同步锁屏与通知栏爱心图标。
         */
        fun syncFavoriteState(isFavorite: Boolean) {
            val service = activeInstance ?: return
            service.serviceScope.launch {
                service.updateFavoriteButton(isFavorite)
            }
        }

        /** 清理当前服务实例持有的通知栏封面内存 LRU 缓存。 */
        fun clearArtworkCache() {
            activeInstance?.artworkBitmapLoader?.clearCache()
        }
    }
}

/**
 * 锁屏、通知栏与厂商岛展开卡片中收藏按钮的纯数据结构（便于在纯 JVM 单测中验证图标、文案、动作与槽位）。
 */
internal data class NotificationFavoriteButtonSpec(
    val icon: Int,
    val displayName: String,
    val customAction: String,
    val slots: List<Int>
)

@OptIn(UnstableApi::class)
internal fun notificationFavoriteButtonSpec(isFavorite: Boolean): NotificationFavoriteButtonSpec =
    NotificationFavoriteButtonSpec(
        icon = if (isFavorite) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED,
        displayName = if (isFavorite) "取消收藏" else "收藏",
        customAction = ACTION_TOGGLE_FAVORITE,
        // 系统通知转换只保留支持溢出槽位的自定义操作，同时保留次要槽位供其他控制器使用。
        slots = listOf(CommandButton.SLOT_BACK_SECONDARY, CommandButton.SLOT_OVERFLOW)
    )

/**
 * 构建锁屏、通知栏与厂商岛媒体控制中的收藏按钮（空心/实心爱心，显式声明 Media3 标准副槽位）。
 */
@OptIn(UnstableApi::class)
internal fun buildNotificationFavoriteButton(isFavorite: Boolean): CommandButton {
    val spec = notificationFavoriteButtonSpec(isFavorite)
    return CommandButton.Builder(spec.icon)
        .setSessionCommand(SessionCommand(spec.customAction, Bundle.EMPTY))
        .setDisplayName(spec.displayName)
        .setSlots(*spec.slots.toIntArray())
        .build()
}

/**
 * 本地音频（`content://` / `file://`）直接走 [localFactory]，避免经过 `CacheDataSource` 被重复写入音频缓存目录。
 */
@OptIn(UnstableApi::class)
private class LocalAwareDataSourceFactory(
    private val localFactory: DataSource.Factory,
    private val cachedFactory: DataSource.Factory
) : DataSource.Factory {
    override fun createDataSource(): DataSource = LocalAwareDataSource(
        local = localFactory.createDataSource(),
        cached = cachedFactory.createDataSource()
    )
}

@OptIn(UnstableApi::class)
private class LocalAwareDataSource(
    private val local: DataSource,
    private val cached: DataSource
) : DataSource {
    private var active: DataSource = cached
    private val listeners = mutableListOf<TransferListener>()

    override fun addTransferListener(transferListener: TransferListener) {
        listeners += transferListener
        local.addTransferListener(transferListener)
        cached.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val scheme = dataSpec.uri.scheme?.lowercase()
        active = if (scheme == "content" || scheme == "file") local else cached
        return active.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        active.read(buffer, offset, length)

    override fun getUri(): Uri? = active.uri

    override fun getResponseHeaders(): Map<String, List<String>> = active.responseHeaders

    override fun close() {
        active.close()
    }
}
