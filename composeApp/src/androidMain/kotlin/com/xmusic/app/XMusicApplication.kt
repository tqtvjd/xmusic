package com.xmusic.app

import android.app.Application
import com.xmusic.app.di.androidAppModule
import com.xmusic.app.di.commonAppModule
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

/**
 * XMusic Android 应用入口，负责初始化 Koin 依赖注入容器。
 */
class XMusicApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@XMusicApplication)
            modules(androidAppModule, commonAppModule)
        }
    }
}
