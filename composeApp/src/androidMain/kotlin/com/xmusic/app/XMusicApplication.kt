package com.xmusic.app

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import com.xmusic.app.di.androidAppModule
import com.xmusic.app.di.commonAppModule
import com.xmusic.app.agreement.AgreementDocument
import com.xmusic.app.storage.UserPreferencesStorage
import com.xmusic.app.storage.AndroidWebDavRestoreStore
import com.xmusic.app.widget.PlaybackWidget
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.player.AudioCacheManager
import com.xmusic.core.player.AudioPlayerController
import com.xmusic.core.player.PlaybackResumeRequest
import com.xmusic.core.player.PlaybackResumptionProvider
import com.xmusic.core.player.PlaybackWidgetCommand
import com.xmusic.core.player.XMusicPlaybackService
import com.xmusic.core.source.MusicSourceRepository
import com.xmusic.feature.source.SourceViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.android.ext.koin.androidContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import org.koin.core.context.startKoin

/**
 * XMusic Android 应用入口，负责初始化 Koin 依赖注入容器。
 */
class XMusicApplication : Application(), KoinComponent {
    private val playerEntry by lazy {
        PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java)
                .setAction(ACTION_OPEN_CURRENT_TRACK)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    internal val playbackWidget by lazy {
        PlaybackWidget(this, get(), get(), { get<AudioPlayerController>() }, get(), playerEntry)
    }

    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@XMusicApplication)
            modules(androidAppModule, commonAppModule)
        }
        get<AndroidWebDavRestoreStore>().recoverAtStartup()
        XMusicPlaybackService.sessionActivity = playerEntry
        XMusicPlaybackService.widgetCommandHandler = ::handleWidgetCommand
        XMusicPlaybackService.widgetStartupFailure = { playbackWidget.reportStartupFailure() }
        registerPlaybackResumption()
    }

    /**
     * 注册系统媒体恢复入口。依赖在真正恢复时才通过 Koin 获取，避免拖慢冷启动；
     * 迁移到独立播放进程后，这段注册会随 Application 一起在播放进程执行。
     */
    private fun registerPlaybackResumption() {
        XMusicPlaybackService.recentTrack = {
            val prefs = get<UserPreferencesStorage>()
            if (prefs.loadAcceptedAgreementVersion() < AgreementDocument.VERSION) {
                null
            } else {
                prefs.loadPlaybackSnapshot()?.let { snapshot ->
                    snapshot.queue.getOrNull(snapshot.currentIndex) ?: snapshot.queue.firstOrNull()
                }
            }
        }
        XMusicPlaybackService.resumptionProvider = PlaybackResumptionProvider {
            resumeFromSnapshot()
        }
    }

    private suspend fun resumeFromSnapshot(): PlaybackResumeRequest? {
        val prefs = get<UserPreferencesStorage>()
        if (prefs.loadAcceptedAgreementVersion() < AgreementDocument.VERSION) return null
        val controller = get<AudioPlayerController>()
        playbackWidget.attach(controller)
        val initial = controller.captureSnapshot()
        val snapshot = initial.takeIf { it.queue.isNotEmpty() }
            ?: prefs.loadPlaybackSnapshot() ?: return null
        if (snapshot.queue.isEmpty()) return null
        val index = snapshot.currentIndex.coerceIn(0, snapshot.queue.lastIndex)
        val track = snapshot.queue[index]
        get<SourceViewModel>().restoreSavedScriptsSuspend()
        val resolved = get<MusicSourceRepository>().resolvePlayUrl(track, snapshot.preferredQuality)
        val request = if (resolved is AppResult.Success) {
            PlaybackResumeRequest(track, resolved.data.quality, resolved.data.url, snapshot.positionMs)
        } else {
            val cache = get<AudioCacheManager>()
            val cached = (listOf(snapshot.preferredQuality) + AudioQuality.entries).distinct().firstOrNull {
                cache.isTrackFullyCached(track.id, track.platform.id, it.lxKey)
            } ?: return null
            PlaybackResumeRequest(track, cached, null, snapshot.positionMs)
        }
        val latest = controller.captureSnapshot()
        if (latest != initial && latest != snapshot.copy(savedAtEpochMs = latest.savedAtEpochMs)) return null
        controller.adoptResumedSnapshot(snapshot.copy(currentIndex = index, preferredQuality = request.quality))
        return request.copy(positionMs = request.positionMs.coerceAtLeast(0L))
    }

    private suspend fun handleWidgetCommand(command: PlaybackWidgetCommand) {
        val prefs = get<UserPreferencesStorage>()
        if (prefs.loadAcceptedAgreementVersion() < AgreementDocument.VERSION) return
        val controller = get<AudioPlayerController>()
        playbackWidget.attach(controller)
        if (command == PlaybackWidgetCommand.PAUSE) {
            if (controller.state.value.currentTrack != null) controller.pause()
            return
        }
        playbackWidget.setStartupStatus(PlaybackStatus.LOADING)
        val played = try {
            withTimeoutOrNull(25_000L) {
                if (controller.state.value.queue.isEmpty()) {
                    val snapshot = prefs.loadPlaybackSnapshot() ?: return@withTimeoutOrNull false
                    controller.restoreSnapshot(snapshot, autoPlay = false)
                }
                if (controller.state.value.currentTrack == null) return@withTimeoutOrNull false
                get<SourceViewModel>().restoreSavedScriptsSuspend()
                when (command) {
                    PlaybackWidgetCommand.PLAY -> {
                        val status = controller.state.value.status
                        if (status == PlaybackStatus.ENDED || status == PlaybackStatus.ERROR) {
                            controller.togglePlayPause()
                        } else {
                            controller.play()
                        }
                    }
                    PlaybackWidgetCommand.PREVIOUS -> controller.skipToPrevious()
                    PlaybackWidgetCommand.NEXT -> controller.skipToNext()
                    PlaybackWidgetCommand.PAUSE -> Unit
                }
                controller.state.first {
                    it.status == PlaybackStatus.PLAYING || it.status == PlaybackStatus.ERROR
                }.status == PlaybackStatus.PLAYING
            } == true
        } finally {
            playbackWidget.setStartupStatus(null)
        }
        if (!played) {
            controller.pause()
            playbackWidget.reportStartupFailure()
        }
    }
}
