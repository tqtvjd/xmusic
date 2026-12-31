package com.xmusic.app

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.xmusic.app.di.androidAppModule
import com.xmusic.app.di.commonAppModule
import com.xmusic.app.diagnostics.CrashDiagnosticsManager
import com.xmusic.app.storage.AndroidAppCacheCoordinator
import com.xmusic.feature.settings.AgreementDocument
import com.xmusic.app.storage.UserPreferencesViewModel
import com.xmusic.app.storage.UserPreferencesStorage
import com.xmusic.app.storage.AndroidWebDavRestoreStore
import com.xmusic.app.bluetooth.BluetoothLyricBroadcaster
import com.xmusic.app.overlay.DesktopLyricManager
import com.xmusic.app.widget.PlaybackWidget
import com.xmusic.core.designsystem.theme.evictSkinBitmapCache
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.CrashReporter
import com.xmusic.core.model.containsDefaultFavorite
import com.xmusic.core.network.NetworkMonitor
import com.xmusic.core.player.PLAYBACK_START_TIMEOUT_MS
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.player.AudioPlayerController
import com.xmusic.core.player.PlaybackServiceHost
import com.xmusic.core.player.StartResult
import com.xmusic.core.player.PlaybackResumeRequest
import com.xmusic.core.player.PlaybackResumptionProvider
import com.xmusic.core.player.PlaybackWidgetCommand
import com.xmusic.core.player.PlaybackSessionSnapshot
import com.xmusic.core.player.reconcileSession
import com.xmusic.core.player.XMusicPlaybackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okio.Path.Companion.toOkioPath
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import org.koin.core.context.startKoin
import org.koin.dsl.module
import java.io.File

/**
 * XMusic Android 应用入口，负责初始化 Koin 依赖注入容器。
 */
class XMusicApplication : Application(), KoinComponent {
    @Suppress("DEPRECATION") // 旧版 Android 仍会在前台发出 RUNNING_LOW。
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // 后台或系统内存紧张时释放缓存引用，仍在显示的位图由 Compose 自行管理。
        if (level >= TRIM_MEMORY_RUNNING_LOW) evictSkinBitmapCache()
    }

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
    internal val desktopLyricManager by lazy {
        DesktopLyricManager(
            context = this,
            scope = get(),
            playerController = get(),
            playerEngine = get(),
            playbackControls = get(),
            lyricController = get(),
            prefsViewModel = get(),
            openPlayerIntent = playerEntry,
            hasAcceptedAgreement = {
                get<UserPreferencesStorage>().loadAcceptedAgreementVersion() >= AgreementDocument.VERSION
            },
            logger = get()
        )
    }

    internal val bluetoothLyricBroadcaster by lazy {
        BluetoothLyricBroadcaster(
            context = this,
            scope = get(),
            playerController = get(),
            playerEngine = get(),
            lyricController = get(),
            prefsViewModel = get(),
            hasAcceptedAgreement = {
                get<UserPreferencesStorage>().loadAcceptedAgreementVersion() >= AgreementDocument.VERSION
            },
            logger = get()
        )
    }

    @Volatile
    private var bluetoothLyricInitialized: Boolean = false

    @Volatile
    private var agreementAcceptedCache: Boolean = false

    private fun isAgreementAccepted(): Boolean {
        if (agreementAcceptedCache) return true
        val accepted = get<UserPreferencesStorage>().loadAcceptedAgreementVersion() >= AgreementDocument.VERSION
        if (accepted) agreementAcceptedCache = true
        return accepted
    }

    internal fun ensureBluetoothLyricStartedIfConsented() {
        val prefs = get<UserPreferencesStorage>()
        if (prefs.loadAcceptedAgreementVersion() < AgreementDocument.VERSION) return
        bluetoothLyricInitialized = true
        bluetoothLyricBroadcaster.start()
    }

    @Volatile
    private var desktopLyricInitialized: Boolean = false

    @Volatile
    private var appInForegroundForOverlay: Boolean = false

    /** 仅在用户已同意许可协议后才惰性启动桌面歌词管理器，严守冷启动合规门禁。 */
    internal fun ensureDesktopLyricStartedIfConsented() {
        val prefs = get<UserPreferencesStorage>()
        if (prefs.loadAcceptedAgreementVersion() < AgreementDocument.VERSION) return
        desktopLyricInitialized = true
        desktopLyricManager.start(initialAppForeground = appInForegroundForOverlay)
    }

    /** 轻量转发前后台态，未初始化桌面歌词时不触发 Koin/Media3 提前实例化。 */
    internal fun setAppForegroundForDesktopLyric(foreground: Boolean) {
        appInForegroundForOverlay = foreground
        if (desktopLyricInitialized) {
            desktopLyricManager.setAppForeground(foreground)
        } else if (!foreground) {
            // 退至后台时若用户已同意协议且已开启桌面歌词，则按需启动
            val prefs = get<UserPreferencesStorage>()
            if (prefs.loadAcceptedAgreementVersion() >= AgreementDocument.VERSION &&
                prefs.loadDisplayPreferences().desktopLyric.enabled
            ) {
                ensureDesktopLyricStartedIfConsented()
            }
        }
    }
    private var notificationFavoriteJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        CrashDiagnosticsManager.install(this)
        configureSharedImageLoader()
        startKoin {
            modules(
                module {
                    single<android.content.Context> { this@XMusicApplication }
                    single<android.app.Application> { this@XMusicApplication }
                },
                androidAppModule,
                commonAppModule
            )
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
        XMusicPlaybackService.host = PlaybackServiceHost(
            sessionActivity = playerEntry,
            playbackPreferencesProvider = {
                get<UserPreferencesViewModel>().playbackPreferences
            },
            recentTrack = {
                val prefs = get<UserPreferencesStorage>()
                if (prefs.loadAcceptedAgreementVersion() < AgreementDocument.VERSION) {
                    null
                } else {
                    prefs.loadPlaybackSnapshot()?.let { snapshot ->
                        snapshot.queue.getOrNull(snapshot.currentIndex) ?: snapshot.queue.firstOrNull()
                    }
                }
            },
            isFavoriteProvider = {
                get<PlaybackControls>().isCurrentTrackFavorite()
            },
            toggleFavoriteAction = {
                val favorite = get<PlaybackControls>().toggleCurrentTrackFavorite()
                playbackWidget.refresh()
                favorite
            },
            widgetServiceCreated = { isPlaying ->
                playbackWidget.onServiceCreated(isPlaying)
                startNotificationFavoriteSync()
                if (desktopLyricInitialized) {
                    desktopLyricManager.onServiceCreated()
                } else if (get<UserPreferencesStorage>().loadAcceptedAgreementVersion() >= AgreementDocument.VERSION &&
                    get<UserPreferencesStorage>().loadDisplayPreferences().desktopLyric.enabled
                ) {
                    ensureDesktopLyricStartedIfConsented()
                }
                if (bluetoothLyricInitialized) {
                    bluetoothLyricBroadcaster.onServiceCreated()
                } else if (get<UserPreferencesStorage>().loadAcceptedAgreementVersion() >= AgreementDocument.VERSION &&
                    get<UserPreferencesStorage>().loadDisplayPreferences().bluetoothLyricEnabled
                ) {
                    ensureBluetoothLyricStartedIfConsented()
                }
            },
            widgetPlaybackChanged = { playbackWidget.reconcile() },
            widgetTaskRemoved = { playbackWidget.onTaskRemoved() },
            widgetServiceDestroyed = {
                stopNotificationFavoriteSync()
                playbackWidget.onServiceDestroyed()
                if (desktopLyricInitialized) {
                    desktopLyricManager.onServiceDestroyed()
                }
                if (bluetoothLyricInitialized) {
                    bluetoothLyricBroadcaster.onServiceDestroyed()
                }
            },
            widgetCommandHandler = ::handleWidgetCommand,
            widgetStartupFailure = { playbackWidget.reportStartupFailure() },
            crashReporter = crashReporter,
            resumptionProvider = PlaybackResumptionProvider {
                withTimeoutOrNull(PLAYBACK_START_TIMEOUT_MS) { resumeFromSnapshot() }
            },
            loadArtworkBitmap = ::loadSharedArtworkBitmap,
            onPlaybackRebuffer = { bitrateBps ->
                if (isAgreementAccepted()) {
                    get<NetworkMonitor>().weakNetworkEstimator?.recordPlaybackRebuffer(bitrateBps)
                }
            },
            onPlaybackBandwidthSample = { bitrateBps ->
                if (isAgreementAccepted()) {
                    get<NetworkMonitor>().weakNetworkEstimator?.recordPlaybackBandwidth(bitrateBps)
                }
            }
        )
        // 旧版本关闭自启动开关时会把挂件自愈组件显式置为 DISABLED，该状态会跨版本保留，
        // 启动时重置为 DEFAULT，让组件状态重新跟随 manifest，避免升级后一直收不到开机广播。
        BackgroundAutoStart.resetReceiverState(this)
        // 进程被回收时桌面会保留上次视图，重新启动时先用断点校正。
        playbackWidget.reconcile()
        // 合规门禁：仅当已同意许可协议后才在冷启动装配系统级监听器。
        val startupPrefs = get<UserPreferencesStorage>()
        if (startupPrefs.loadAcceptedAgreementVersion() >= AgreementDocument.VERSION) {
            get<NetworkMonitor>().start()
            val display = startupPrefs.loadDisplayPreferences()
            if (display.desktopLyric.enabled) {
                ensureDesktopLyricStartedIfConsented()
            }
            if (display.bluetoothLyricEnabled) {
                ensureBluetoothLyricStartedIfConsented()
            }
        }
    }

    /** 统一配置 Coil 全局磁盘缓存目录与上限，供 UI、桌面小组件与系统通知栏共享。 */
    private fun configureSharedImageLoader() {
        SingletonImageLoader.setSafe { context ->
            val diskCacheDir = File(context.cacheDir, AndroidAppCacheCoordinator.IMAGE_CACHE_DIR_NAME)
            ImageLoader.Builder(context)
                .diskCache {
                    DiskCache.Builder()
                        .directory(diskCacheDir.toOkioPath())
                        .maxSizeBytes(AndroidAppCacheCoordinator.IMAGE_DISK_CACHE_MAX_BYTES)
                        .build()
                }
                .build()
        }
    }

    /** 异步复用 Coil 全局内存/磁盘缓存加载通知栏封面位图，避免阻塞线程与重复走网。 */
    private fun loadSharedArtworkBitmap(uri: Uri, maxSizePx: Int, onResult: (Bitmap?) -> Unit) {
        val request = ImageRequest.Builder(this)
            .data(uri.toString())
            .size(maxSizePx)
            .allowHardware(false)
            .build()
        get<CoroutineScope>().launch(Dispatchers.IO) {
            val bitmap = runCatching {
                val result = withTimeoutOrNull(15_000L) {
                    SingletonImageLoader.get(this@XMusicApplication).execute(request)
                }
                (result as? SuccessResult)?.image?.toBitmap()
            }.getOrNull()
            onResult(bitmap)
        }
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

    private suspend fun resumeFromSnapshot(): PlaybackResumeRequest? {
        val prefs = get<UserPreferencesStorage>()
        if (prefs.loadAcceptedAgreementVersion() < AgreementDocument.VERSION) return null
        val controller = get<AudioPlayerController>()
        playbackWidget.attach(controller)
        val controls = get<PlaybackControls>()
        controls.restoreIfEmpty(controller)
        return controller.resolveSystemResume()
    }

    private var widgetRevision = 0L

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
            PlaybackWidgetCommand.PAUSE -> return controls.dispatch(PlaybackControls.Action.PAUSE, controller)
            PlaybackWidgetCommand.PREVIOUS -> PlaybackControls.Action.PREVIOUS
            PlaybackWidgetCommand.NEXT -> PlaybackControls.Action.NEXT
        }
        val revision = ++widgetRevision
        playbackWidget.setStartupStatus(PlaybackStatus.LOADING)
        val logger = get<AppLogger>()
        val result = try {
            logger.d("XMusicWidget", "开始处理桌面指令 $action")
            controls.dispatchAndAwaitStart(controller, action)
        } finally {
            if (widgetRevision == revision) playbackWidget.setStartupStatus(null)
        }
        logger.d("XMusicWidget", "桌面指令结束，状态=${controller.state.value.status}，回执=$result")
        if (result == StartResult.FAILED && widgetRevision == revision) playbackWidget.reportStartupFailure()
    }
}
