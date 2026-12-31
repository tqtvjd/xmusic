package com.xmusic.app.di

import android.util.Log
import android.content.Context
import com.xmusic.app.BuildConfig
import com.xmusic.app.PlaybackControls
import com.xmusic.app.local.AndroidLocalMusicScanner
import com.xmusic.app.local.AndroidLocalMusicStorage
import com.xmusic.app.local.LocalMusicScanner
import com.xmusic.app.local.LocalMusicStorage
import com.xmusic.app.skin.AndroidSkinRepository
import com.xmusic.app.skin.SkinMirrorRouter
import com.xmusic.core.designsystem.theme.SkinRepository
import com.xmusic.app.diagnostics.SentryCrashReporter
import com.xmusic.app.diagnostics.CrashDiagnosticsManager
import com.xmusic.core.model.CompositeCrashReporter
import com.xmusic.core.model.CrashReporter
import com.xmusic.core.model.UserFeedbackReporter
import kotlinx.coroutines.CancellationException
import com.xmusic.feature.settings.UpdateViewModel
import com.xmusic.core.network.AndroidManifestVerifier
import com.xmusic.core.network.AndroidNetworkMonitor
import com.xmusic.core.network.NetworkMonitor
import com.xmusic.core.network.UpdateRoute
import com.xmusic.core.network.ReleaseUpdates
import com.xmusic.core.network.UpdatePolicy
import com.xmusic.app.storage.AndroidAppCacheCoordinator
import com.xmusic.app.storage.AndroidLeaderboardCacheStorage
import com.xmusic.app.storage.AndroidLyricOffsetStorage
import com.xmusic.app.storage.AndroidMediaMetadataCacheStorage
import com.xmusic.app.storage.AndroidRestoreAccess
import com.xmusic.app.storage.AndroidScriptStorage
import com.xmusic.app.storage.AndroidSearchHistoryStorage
import com.xmusic.app.storage.AndroidSongListCacheStorage
import com.xmusic.app.storage.AndroidUserPreferencesStorage
import com.xmusic.app.storage.AndroidWebDavRestoreStore
import com.xmusic.app.storage.AppCacheCoordinator
import com.xmusic.app.storage.UserPreferencesStorage
import com.xmusic.app.sync.WebDavRestoreStore
import com.xmusic.core.model.AppLogger
import com.xmusic.core.player.AndroidAudioCacheManager
import com.xmusic.core.player.AndroidAudioDurationProber
import com.xmusic.core.player.AudioCacheManager
import com.xmusic.core.player.AudioDurationProber
import com.xmusic.core.player.AudioPlayerEngine
import com.xmusic.core.player.Media3AudioPlayerEngine
import com.xmusic.core.source.TrackMetadataCacheStorage
import com.xmusic.feature.discover.LeaderboardCacheStorage
import com.xmusic.feature.discover.SongListCacheStorage
import com.xmusic.core.player.LyricOffsetStorage
import com.xmusic.feature.search.SearchHistoryStorage
import com.xmusic.feature.source.ScriptStorage
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.dsl.module

/**
 * Android 端日志实现（同时写入轻量级诊断环形缓冲、滚动错误日志与可插拔崩溃上报插件）。
 */
private class AndroidAppLogger(
    private val crashReporter: CrashReporter
) : AppLogger {
    override fun playback(tag: String, message: String) {
        // 正式版会移除普通调试日志。性能事件仅写系统日志，不进入错误文件或远端面包屑。
        Log.println(Log.INFO, tag, message)
    }

    override fun d(tag: String, message: String) {
        Log.d(tag, message)
        CrashDiagnosticsManager.recordLog("D", tag, message)
    }

    override fun w(tag: String, message: String, throwable: Throwable?) {
        Log.w(tag, message, throwable)
        CrashDiagnosticsManager.recordLog("W", tag, message, throwable)
        crashReporter.recordBreadcrumb(tag, message)
    }

    override fun e(tag: String, message: String, throwable: Throwable?) {
        Log.e(tag, message, throwable)
        CrashDiagnosticsManager.recordLog("E", tag, message, throwable)
        crashReporter.recordBreadcrumb(tag, message)
        if (throwable != null && throwable !is CancellationException) {
            crashReporter.recordNonFatal(throwable, tag, message)
        }
    }
}

/**
 * Android 平台专属 Koin 依赖注入模块。
 */
val androidAppModule = module {
    single {
        val context = get<Context>()
        val prefs = context.getSharedPreferences("release_updates", Context.MODE_PRIVATE)
        @Suppress("DEPRECATION")
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        @Suppress("DEPRECATION")
        val releases = ReleaseUpdates(AndroidManifestVerifier, installedCode = info.versionCode)
        @Suppress("DEPRECATION")
        UpdateViewModel(
            scope = get(),
            installedCode = info.versionCode,
            installedName = info.versionName.orEmpty(),
            initial = UpdatePolicy(
                route = UpdateRoute.fromHost(prefs.getString("downloadHost", null)),
                enabled = prefs.getBoolean("enabled", true),
                lastAttemptMs = prefs.getLong("lastAttempt", -1L).takeIf { it >= 0 },
                skippedCode = prefs.getInt("skipped", 0).takeIf { it > 0 }
            ),
            save = { policy ->
                prefs.edit().putBoolean("enabled", policy.enabled)
                    .putString("downloadHost", policy.route.host)
                    .putLong("lastAttempt", policy.lastAttemptMs ?: -1L)
                    .putInt("skipped", policy.skippedCode ?: 0).apply()
            },
            now = System::currentTimeMillis,
            fetch = releases::fetch,
            logger = get()
        )
    }
    single {
        SentryCrashReporter(
            context = get<Context>(),
            dsn = BuildConfig.SENTRY_DSN,
            isDebug = BuildConfig.DEBUG,
            enableInDebug = BuildConfig.SENTRY_ENABLE_IN_DEBUG,
            appVersion = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
            proguardUuid = BuildConfig.SENTRY_PROGUARD_UUID,
            extraDataProvider = {
                val active = runCatching { get<PlaybackControls>().active?.state?.value }.getOrNull()
                if (active == null) {
                    mapOf("playback_state" to "inactive")
                } else {
                    val track = active.currentTrack
                    mapOf(
                        "playback_status" to active.status.name,
                        "playback_platform" to (track?.platform?.id ?: "-"),
                        "playback_quality" to active.currentQuality.lxKey,
                        "playback_switched" to active.isSourceSwitched.toString(),
                        "playback_queue_size" to active.queue.size.toString()
                    )
                }
            }
        )
    }
    single<CrashReporter> {
        // 插件式崩溃上报装配点：后续扩展其他上报通道只需追加插件列表。
        CompositeCrashReporter(plugins = listOf(get<SentryCrashReporter>()))
    }
    single<UserFeedbackReporter> { get<SentryCrashReporter>() }
    single<AppLogger> { AndroidAppLogger(crashReporter = get()) }
    single<CoroutineScope> {
        val logger = get<AppLogger>()
        val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
            logger.e("XMusicAppScope", "未捕获的协程异常", throwable)
        }
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + exceptionHandler)
    }
    single<AudioPlayerEngine> {
        Media3AudioPlayerEngine(
            context = get<Context>(),
            scope = get(),
            logger = get()
        )
    }
    single { AndroidRestoreAccess() }
    single {
        AndroidScriptStorage(
            context = get<Context>(),
            logger = get(),
            restoreAccess = get()
        )
    }
    single<ScriptStorage> { get<AndroidScriptStorage>() }
    single {
        AndroidUserPreferencesStorage(
            context = get<Context>(),
            logger = get(),
            restoreAccess = get()
        )
    }
    single<UserPreferencesStorage> { get<AndroidUserPreferencesStorage>() }
    single { AndroidWebDavRestoreStore(get<Context>(), get(), get(), get(), get()) }
    single<WebDavRestoreStore> { get<AndroidWebDavRestoreStore>() }
    single {
        AndroidSongListCacheStorage(
            context = get<Context>(),
            logger = get()
        )
    }
    single<SongListCacheStorage> { get<AndroidSongListCacheStorage>() }
    single<SearchHistoryStorage> {
        AndroidSearchHistoryStorage(
            context = get<Context>(),
            logger = get()
        )
    }
    single<LyricOffsetStorage> {
        AndroidLyricOffsetStorage(
            context = get<Context>(),
            logger = get()
        )
    }
    single {
        AndroidLeaderboardCacheStorage(
            context = get<Context>(),
            logger = get()
        )
    }
    single<LeaderboardCacheStorage> { get<AndroidLeaderboardCacheStorage>() }
    single {
        AndroidMediaMetadataCacheStorage(
            context = get<Context>(),
            logger = get()
        )
    }
    single<TrackMetadataCacheStorage> { get<AndroidMediaMetadataCacheStorage>() }
    single<AudioCacheManager> {
        val prefs = get<UserPreferencesStorage>().loadPlaybackPreferences()
        AndroidAudioCacheManager.getOrCreate(
            context = get<Context>(),
            initialMaxBytes = prefs.maxCacheSizeBytes
        )
    }
    single<AppCacheCoordinator> {
        AndroidAppCacheCoordinator(
            context = get<Context>(),
            audioCacheManager = get(),
            metadataCacheStorage = get(),
            sourceRepository = get(),
            songListCacheStorage = get(),
            leaderboardCacheStorage = get()
        )
    }
    single<AudioDurationProber> { AndroidAudioDurationProber(logger = get()) }
    single<NetworkMonitor> {
        AndroidNetworkMonitor(
            context = get<Context>(),
            scope = get(),
            logger = get()
        )
    }
    single<SkinRepository> {
        val context = get<Context>()
        val versionName = runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull()
        val prefsVm = get<com.xmusic.app.storage.UserPreferencesViewModel>()
        AndroidSkinRepository(
            context = context,
            appVersionName = versionName,
            currentSkinIdProvider = { prefsVm.displayPreferences.value.skinId },
            onSkinIdPersist = prefsVm::setSkinId,
            scope = get(),
            logger = get(),
            remoteIndexUrl = SkinMirrorRouter.OFFICIAL_INDEX_URL
        )
    }
    single<LocalMusicScanner> {
        AndroidLocalMusicScanner(
            context = get<Context>(),
            logger = get()
        )
    }
    single<LocalMusicStorage> {
        AndroidLocalMusicStorage(
            context = get<Context>(),
            logger = get()
        )
    }
}
