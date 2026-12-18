package com.xmusic.app

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import com.xmusic.app.di.androidAppModule
import com.xmusic.app.di.commonAppModule
import com.xmusic.app.diagnostics.CrashDiagnosticsManager
import com.xmusic.feature.settings.AgreementDocument
import com.xmusic.app.storage.UserPreferencesStorage
import com.xmusic.app.storage.AndroidWebDavRestoreStore
import com.xmusic.app.widget.PlaybackWidget
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.CrashReporter
import com.xmusic.core.model.containsDefaultFavorite
import com.xmusic.core.player.cachedQuality
import com.xmusic.core.player.PLAYBACK_START_TIMEOUT_MS
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.player.AudioCacheManager
import com.xmusic.core.player.AudioPlayerController
import com.xmusic.core.player.PlaybackResumeRequest
import com.xmusic.core.player.PlaybackResumptionProvider
import com.xmusic.core.player.PlaybackWidgetCommand
import com.xmusic.core.player.PlaybackSessionSnapshot
import com.xmusic.core.player.reconcileSession
import com.xmusic.core.player.XMusicPlaybackService
import com.xmusic.core.player.PlayUrlResolver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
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
        PlaybackWidget(this, get(), get(), playerEntry, get())
    }
    private var notificationFavoriteJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        CrashDiagnosticsManager.install(this)
        startKoin {
            androidContext(this@XMusicApplication)
            modules(androidAppModule, commonAppModule)
        }
        CrashDiagnosticsManager.setPlaybackSummaryProvider {
            val active = runCatching { get<PlaybackControls>().active?.state?.value }.getOrNull()
            if (active == null) {
                "controller=未激活"
            } else {
                val track = active.currentTrack
                "status=${active.status}, platform=${track?.platform?.id ?: "-"}, " +
                    "quality=${active.currentQuality.lxKey}, switched=${active.isSourceSwitched}, " +
                    "queueSize=${active.queue.size}, index=${active.currentIndex}"
            }
        }
        val crashReporter = get<CrashReporter>()
        XMusicPlaybackService.crashReporter = crashReporter
        // 合规门禁：仅在用户已同意当前版本许可协议后才初始化第三方崩溃上报插件。
        if (get<UserPreferencesStorage>().loadAcceptedAgreementVersion() >= AgreementDocument.VERSION) {
            crashReporter.initialize()
            get<CoroutineScope>().launch(Dispatchers.IO) {
                val exitSummary = CrashDiagnosticsManager.collectProcessExitSummary(this@XMusicApplication)
                val latestLine = exitSummary.lineSequence().firstOrNull().orEmpty()
                if (latestLine.isNotBlank()) {
                    crashReporter.setContext("last_process_exit", latestLine)
                }
            }
        }
        get<AndroidWebDavRestoreStore>().recoverAtStartup()
        XMusicPlaybackService.sessionActivity = playerEntry
        XMusicPlaybackService.isFavoriteProvider = {
            get<PlaybackControls>().isCurrentTrackFavorite()
        }
        XMusicPlaybackService.toggleFavoriteAction = {
            val favorite = get<PlaybackControls>().toggleCurrentTrackFavorite()
            playbackWidget.refresh()
            favorite
        }
        XMusicPlaybackService.widgetCommandHandler = ::handleWidgetCommand
        XMusicPlaybackService.widgetStartupFailure = { playbackWidget.reportStartupFailure() }
        XMusicPlaybackService.widgetServiceCreated = { isPlaying ->
            playbackWidget.onServiceCreated(isPlaying)
            startNotificationFavoriteSync()
        }
        XMusicPlaybackService.widgetPlaybackChanged = { playbackWidget.reconcile() }
        XMusicPlaybackService.widgetTaskRemoved = { playbackWidget.onTaskRemoved() }
        XMusicPlaybackService.widgetServiceDestroyed = {
            stopNotificationFavoriteSync()
            playbackWidget.onServiceDestroyed()
        }
        registerPlaybackResumption()
        // 旧版本关闭自启动开关时会把挂件自愈组件显式置为 DISABLED，该状态会跨版本保留，
        // 启动时重置为 DEFAULT，让组件状态重新跟随 manifest，避免升级后一直收不到开机广播。
        BackgroundAutoStart.resetReceiverState(this)
        // 进程被回收时桌面会保留上次视图，重新启动时先用断点校正。
        playbackWidget.reconcile()
    }

    /**
     * 监听当前播放曲目与默认收藏分组变化，实时刷新锁屏与通知栏爱心图标。
     */
    private fun startNotificationFavoriteSync() {
        notificationFavoriteJob?.cancel()
        val scope = get<CoroutineScope>()
        val controls = get<PlaybackControls>()
        val controller = controls.active ?: get<AudioPlayerController>()
        notificationFavoriteJob = scope.launch {
            val currentTrackFlow = controller.state
                .map { it.currentTrack }
                .distinctUntilChanged()
            combine(currentTrackFlow, controls.categories) { track, categories ->
                val resolved = track ?: controls.currentTrack()
                resolved != null && categories.containsDefaultFavorite(resolved)
            }
                .distinctUntilChanged()
                .collect { isFavorite ->
                    XMusicPlaybackService.syncFavoriteState(isFavorite)
                }
        }
    }

    private fun stopNotificationFavoriteSync() {
        notificationFavoriteJob?.cancel()
        notificationFavoriteJob = null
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
            withTimeoutOrNull(PLAYBACK_START_TIMEOUT_MS) { resumeFromSnapshot() }
        }
    }

    private suspend fun resumeFromSnapshot(): PlaybackResumeRequest? {
        val prefs = get<UserPreferencesStorage>()
        if (prefs.loadAcceptedAgreementVersion() < AgreementDocument.VERSION) return null
        val controller = get<AudioPlayerController>()
        playbackWidget.attach(controller)
        val controls = get<PlaybackControls>()
        controls.restoreIfEmpty(controller)
        val initial = controller.requestId
        val snapshot = controller.captureSnapshot()
        if (snapshot.queue.isEmpty()) return null
        val index = snapshot.currentIndex.coerceIn(0, snapshot.queue.lastIndex)
        val track = snapshot.queue[index]
        val resolved = get<PlayUrlResolver>().resolve(track, snapshot.preferredQuality)
        val request = if (resolved is AppResult.Success) {
            PlaybackResumeRequest(track, resolved.data.quality, resolved.data.url, snapshot.positionMs)
        } else {
            val cache = get<AudioCacheManager>()
            val cached = cache.cachedQuality(track, snapshot.preferredQuality) ?: return null
            PlaybackResumeRequest(track, cached, null, snapshot.positionMs)
        }
        currentCoroutineContext().ensureActive()
        val latest = controller.captureSnapshot()
        if (controller.requestId != initial || latest.copy(playbackMode = snapshot.playbackMode) != snapshot) return null
        controller.adoptResumedSnapshot(latest.copy(currentIndex = index, preferredQuality = request.quality))
        return request.copy(positionMs = request.positionMs.coerceAtLeast(0L))
    }

    private suspend fun handleWidgetCommand(command: PlaybackWidgetCommand, session: PlaybackSessionSnapshot) {
        playbackWidget.reconcile()
        val prefs = get<UserPreferencesStorage>()
        if (prefs.loadAcceptedAgreementVersion() < AgreementDocument.VERSION) return
        if (!command.shouldExecute(session.playing, playbackWidget.busy)) return
        val controller = get<AudioPlayerController>()
        val controls = get<PlaybackControls>()
        // 命令执行前先对齐真实会话与持久化断点：被强停后 controller 为空，
        // 这里用与系统恢复同一份快照补齐队列与位置（reconcileSession 内部即 adoptResumedSnapshot），
        // 再按真实播放状态执行，避免按过期图标反向操作。
        val restored = controller.state.value.queue.isEmpty()
        controls.restoreIfEmpty(controller)
        controller.reconcileSession(session, restored)
        playbackWidget.reconcile()
        val action = when (command) {
            PlaybackWidgetCommand.PLAY -> PlaybackControls.Action.PLAY
            PlaybackWidgetCommand.PAUSE -> return controller.pause()
            PlaybackWidgetCommand.PREVIOUS -> PlaybackControls.Action.PREVIOUS
            PlaybackWidgetCommand.NEXT -> PlaybackControls.Action.NEXT
        }
        playbackWidget.setStartupStatus(PlaybackStatus.LOADING)
        val logger = get<AppLogger>()
        val played = try {
            logger.d("XMusicWidget", "开始处理桌面指令 $action")
            controls.dispatchAndAwaitStart(controller, action)
        } finally {
            playbackWidget.setStartupStatus(null)
        }
        logger.d("XMusicWidget", "桌面指令结束，状态=${controller.state.value.status}，完成=$played")
        if (!played) playbackWidget.reportStartupFailure()
    }
}
