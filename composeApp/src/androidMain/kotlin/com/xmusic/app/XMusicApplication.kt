package com.xmusic.app

import android.app.Application
import com.xmusic.app.di.androidAppModule
import com.xmusic.app.di.commonAppModule
import com.xmusic.app.storage.UserPreferencesStorage
import com.xmusic.app.storage.AndroidWebDavRestoreStore
import com.xmusic.core.model.AppResult
import com.xmusic.core.player.PlaybackResumeRequest
import com.xmusic.core.player.PlaybackResumptionProvider
import com.xmusic.core.player.XMusicPlaybackService
import com.xmusic.core.source.MusicSourceRepository
import org.koin.android.ext.koin.androidContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import org.koin.core.context.startKoin

/**
 * XMusic Android 应用入口，负责初始化 Koin 依赖注入容器。
 */
class XMusicApplication : Application(), KoinComponent {
    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@XMusicApplication)
            modules(androidAppModule, commonAppModule)
        }
        get<AndroidWebDavRestoreStore>().recoverAtStartup()
        registerPlaybackResumption()
    }

    /**
     * 注册系统媒体恢复入口。依赖在真正恢复时才通过 Koin 获取，避免拖慢冷启动；
     * 迁移到独立播放进程后，这段注册会随 Application 一起在播放进程执行。
     */
    private fun registerPlaybackResumption() {
        XMusicPlaybackService.resumptionProvider = PlaybackResumptionProvider {
            resumeFromSnapshot()
        }
    }

    private suspend fun resumeFromSnapshot(): PlaybackResumeRequest? {
        val prefs = get<UserPreferencesStorage>()
        val repository = get<MusicSourceRepository>()
        val snapshot = prefs.loadPlaybackSnapshot() ?: return null
        val track = snapshot.queue.getOrNull(snapshot.currentIndex)
            ?: snapshot.queue.firstOrNull()
            ?: return null
        val resolved = repository.resolvePlayUrl(
            track,
            preferredQuality = snapshot.preferredQuality
        )
        return if (resolved is AppResult.Success) {
            PlaybackResumeRequest(
                track = track,
                resolvedUrl = resolved.data,
                positionMs = snapshot.positionMs
            )
        } else {
            null
        }
    }
}
