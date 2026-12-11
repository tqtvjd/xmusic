package com.xmusic.core.player

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Process
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

private const val ACTION_STOP_PLAYBACK = "com.xmusic.app.action.STOP_PLAYBACK"

/**
 * Android 后台音频播放服务，托管 ExoPlayer 与系统 MediaSession（支持跨协议 302 重定向、通知栏与锁屏完整控制）。
 */
class XMusicPlaybackService : MediaSessionService() {

    private var player: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(15_000)

        val cacheDataSourceFactory = AndroidAudioCacheManager
            .getOrCreate(applicationContext)
            .createDataSourceFactory(httpDataSourceFactory)

        val exoPlayer = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(this).setDataSourceFactory(cacheDataSourceFactory))
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        val forwardingPlayer = object : ForwardingPlayer(exoPlayer) {
            override fun getAvailableCommands(): Player.Commands {
                return super.getAvailableCommands()
                    .buildUpon()
                    .addAll(
                        COMMAND_PLAY_PAUSE,
                        COMMAND_STOP,
                        COMMAND_SEEK_TO_PREVIOUS,
                        COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                        COMMAND_SEEK_TO_NEXT,
                        COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                        COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM
                    )
                    .build()
            }

            override fun isCommandAvailable(command: Int): Boolean {
                return when (command) {
                    COMMAND_PLAY_PAUSE,
                    COMMAND_STOP,
                    COMMAND_SEEK_TO_PREVIOUS,
                    COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                    COMMAND_SEEK_TO_NEXT,
                    COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                    COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM -> true
                    else -> super.isCommandAvailable(command)
                }
            }

            override fun hasNextMediaItem(): Boolean = true

            override fun hasPreviousMediaItem(): Boolean = true

            override fun seekToNext() {
                // 已预置下一项时交给播放器内部切换，避免重建媒体项导致进入 IDLE。
                if (exoPlayer.hasNextMediaItem()) {
                    super.seekToNext()
                } else {
                    MediaActionBridge.onSkipNext?.invoke()
                }
            }

            override fun seekToNextMediaItem() {
                if (exoPlayer.hasNextMediaItem()) {
                    super.seekToNextMediaItem()
                } else {
                    MediaActionBridge.onSkipNext?.invoke()
                }
            }

            override fun seekToPrevious() {
                MediaActionBridge.onSkipPrevious?.invoke()
            }

            override fun seekToPreviousMediaItem() {
                MediaActionBridge.onSkipPrevious?.invoke()
            }

            override fun stop() {
                super.stop()
                MediaActionBridge.onStopPlayback?.invoke()
            }
        }

        val stopCommand = SessionCommand(ACTION_STOP_PLAYBACK, Bundle.EMPTY)
        val stopButton = CommandButton.Builder(CommandButton.ICON_STOP)
            .setSessionCommand(stopCommand)
            .setDisplayName("停止")
            .build()

        val callback = object : MediaSession.Callback {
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
                val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                    .buildUpon()
                    .add(stopCommand)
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
                if (customCommand.customAction == ACTION_STOP_PLAYBACK) {
                    exoPlayer.pause()
                    exoPlayer.seekTo(0L)
                    MediaActionBridge.onStopPlayback?.invoke()
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                return super.onCustomCommand(session, controller, customCommand, args)
            }

            @OptIn(UnstableApi::class)
            override fun onPlaybackResumption(
                mediaSession: MediaSession,
                controller: MediaSession.ControllerInfo
            ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
                val provider = resumptionProvider
                    ?: return super.onPlaybackResumption(mediaSession, controller)
                val future = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
                serviceScope.launch {
                    runCatching { provider.createResumeRequest() }
                        .onSuccess { request ->
                            if (request == null) {
                                future.setException(IllegalStateException("没有可恢复的播放内容"))
                                return@onSuccess
                            }
                            val track = request.track
                            val mediaItem = MediaItem.Builder()
                                .setMediaId(track.id)
                                .setUri(request.resolvedUrl.url)
                                .setCustomCacheKey(
                                    audioCacheKey(
                                        track.id,
                                        track.platform.id,
                                        request.resolvedUrl.quality.lxKey
                                    )
                                )
                                .setMediaMetadata(
                                    MediaMetadata.Builder()
                                        .setTitle(track.name)
                                        .setArtist(track.artist)
                                        .setAlbumTitle(track.album)
                                        .apply {
                                            track.coverUrl?.takeIf { it.isNotBlank() }?.let {
                                                setArtworkUri(Uri.parse(it))
                                            }
                                        }
                                        .build()
                                )
                                .build()
                            future.set(
                                MediaSession.MediaItemsWithStartPosition(
                                    listOf(mediaItem),
                                    0,
                                    request.positionMs.coerceAtLeast(0L)
                                )
                            )
                        }
                        .onFailure { future.setException(it) }
                }
                return future
            }
        }

        player = exoPlayer
        mediaSession = MediaSession.Builder(this, forwardingPlayer)
            .setCallback(callback)
            .setCustomLayout(listOf(stopButton))
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val currentPlayer = mediaSession?.player
        if (currentPlayer == null) {
            stopSelf()
            return
        }
        // 暂停时也保留服务与媒体会话，避免锁屏/通知栏控件在稍后点击时失去目标。
        if (currentPlayer.mediaItemCount == 0 && !currentPlayer.playWhenReady) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        MediaActionBridge.onSkipNext = null
        MediaActionBridge.onSkipPrevious = null
        MediaActionBridge.onStopPlayback = null
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        player = null
        super.onDestroy()
    }

    /**
     * 进程内媒体控制动作桥接：将锁屏/通知栏/线控指令转发给 DefaultAudioPlayerController。
     */
    object MediaActionBridge {
        @Volatile
        var onSkipNext: (() -> Unit)? = null

        @Volatile
        var onSkipPrevious: (() -> Unit)? = null

        @Volatile
        var onStopPlayback: (() -> Unit)? = null
    }

    companion object {
        /**
         * 由当前持有播放依赖图的进程注册；迁移到独立播放进程后在该进程注册。
         */
        @Volatile
        var resumptionProvider: PlaybackResumptionProvider? = null
    }
}
