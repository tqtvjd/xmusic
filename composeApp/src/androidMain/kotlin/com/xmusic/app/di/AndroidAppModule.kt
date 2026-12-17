package com.xmusic.app.di

import android.util.Log
import android.content.Context
import com.xmusic.feature.settings.UpdateViewModel
import com.xmusic.core.network.AndroidManifestVerifier
import com.xmusic.core.network.UpdateRoute
import com.xmusic.core.network.ReleaseUpdates
import com.xmusic.core.network.UpdatePolicy
import com.xmusic.app.storage.AndroidLeaderboardCacheStorage
import com.xmusic.app.storage.AndroidLyricOffsetStorage
import com.xmusic.app.storage.AndroidMediaMetadataCacheStorage
import com.xmusic.app.storage.AndroidRestoreAccess
import com.xmusic.app.storage.AndroidScriptStorage
import com.xmusic.app.storage.AndroidSearchHistoryStorage
import com.xmusic.app.storage.AndroidSongListCacheStorage
import com.xmusic.app.storage.AndroidUserPreferencesStorage
import com.xmusic.app.storage.AndroidWebDavRestoreStore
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
import com.xmusic.feature.player.LyricOffsetStorage
import com.xmusic.feature.search.SearchHistoryStorage
import com.xmusic.feature.source.ScriptStorage
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

/**
 * Android 端日志实现。
 */
private class AndroidAppLogger : AppLogger {
    override fun d(tag: String, message: String) {
        Log.d(tag, message)
    }

    override fun w(tag: String, message: String, throwable: Throwable?) {
        Log.w(tag, message, throwable)
    }

    override fun e(tag: String, message: String, throwable: Throwable?) {
        Log.e(tag, message, throwable)
    }
}

/**
 * Android 平台专属 Koin 依赖注入模块。
 */
val androidAppModule = module {
    single {
        val context = androidContext()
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
    single<AppLogger> { AndroidAppLogger() }
    single<CoroutineScope> {
        val logger = get<AppLogger>()
        val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
            logger.e("XMusicAppScope", "未捕获的协程异常", throwable)
        }
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + exceptionHandler)
    }
    single<AudioPlayerEngine> {
        Media3AudioPlayerEngine(
            context = androidContext(),
            scope = get(),
            logger = get()
        )
    }
    single { AndroidRestoreAccess() }
    single {
        AndroidScriptStorage(
            context = androidContext(),
            logger = get(),
            restoreAccess = get()
        )
    }
    single<ScriptStorage> { get<AndroidScriptStorage>() }
    single {
        AndroidUserPreferencesStorage(
            context = androidContext(),
            logger = get(),
            restoreAccess = get()
        )
    }
    single<UserPreferencesStorage> { get<AndroidUserPreferencesStorage>() }
    single { AndroidWebDavRestoreStore(androidContext(), get(), get(), get(), get()) }
    single<WebDavRestoreStore> { get<AndroidWebDavRestoreStore>() }
    single<SongListCacheStorage> {
        AndroidSongListCacheStorage(
            context = androidContext(),
            logger = get()
        )
    }
    single<SearchHistoryStorage> {
        AndroidSearchHistoryStorage(
            context = androidContext(),
            logger = get()
        )
    }
    single<LyricOffsetStorage> {
        AndroidLyricOffsetStorage(
            context = androidContext(),
            logger = get()
        )
    }
    single<LeaderboardCacheStorage> {
        AndroidLeaderboardCacheStorage(
            context = androidContext(),
            logger = get()
        )
    }
    single<TrackMetadataCacheStorage> {
        AndroidMediaMetadataCacheStorage(
            context = androidContext(),
            logger = get()
        )
    }
    single<AudioCacheManager> {
        val prefs = get<UserPreferencesStorage>().loadPlaybackPreferences()
        AndroidAudioCacheManager.getOrCreate(
            context = androidContext(),
            initialMaxBytes = prefs.maxCacheSizeBytes
        )
    }
    single<AudioDurationProber> { AndroidAudioDurationProber(logger = get()) }
}
