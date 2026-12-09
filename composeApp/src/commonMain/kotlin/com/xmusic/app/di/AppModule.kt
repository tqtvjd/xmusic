package com.xmusic.app.di

import com.xmusic.app.storage.UserPreferencesViewModel
import com.xmusic.core.network.KtorNetworkHttpClient
import com.xmusic.core.network.NetworkHttpClient
import com.xmusic.core.player.AudioPlayerController
import com.xmusic.core.player.DefaultAudioPlayerController
import com.xmusic.core.player.PlayUrlResolver
import com.xmusic.core.script.LxScriptEngine
import com.xmusic.core.script.QuickJsLxScriptEngine
import com.xmusic.core.source.DefaultMusicSourceRepository
import com.xmusic.core.source.MusicSourceRepository
import com.xmusic.core.source.kg.KgMetadataProvider
import com.xmusic.core.source.kw.KwMetadataProvider
import com.xmusic.core.source.mg.MgMetadataProvider
import com.xmusic.core.source.qs.QsMetadataProvider
import com.xmusic.core.source.tx.TxMetadataProvider
import com.xmusic.core.source.wy.WyMetadataProvider
import com.xmusic.feature.discover.LeaderboardViewModel
import com.xmusic.feature.discover.SongListViewModel
import com.xmusic.feature.player.PlayerViewModel
import com.xmusic.feature.search.SearchViewModel
import com.xmusic.feature.source.SourceViewModel
import org.koin.dsl.module

/**
 * 跨平台共享层 Koin 依赖注入模块。
 */
val commonAppModule = module {
    single<NetworkHttpClient> {
        KtorNetworkHttpClient(logger = get())
    }
    single<LxScriptEngine> {
        QuickJsLxScriptEngine(networkClient = get(), logger = get())
    }
    single<MusicSourceRepository> {
        DefaultMusicSourceRepository(
            providers = listOf(
                TxMetadataProvider(get()),
                KwMetadataProvider(get()),
                KgMetadataProvider(get()),
                WyMetadataProvider(get()),
                MgMetadataProvider(get()),
                QsMetadataProvider(get())
            ),
            scriptEngine = get(),
            logger = get()
        )
    }
    single<PlayUrlResolver> {
        PlayUrlResolver { track, quality ->
            get<MusicSourceRepository>().resolvePlayUrl(track, preferredQuality = quality)
        }
    }
    single<AudioPlayerController> {
        DefaultAudioPlayerController(
            urlResolver = get(),
            engine = get(),
            scope = get(),
            logger = get()
        )
    }
    single {
        SongListViewModel(
            sourceRepository = get(),
            playerController = get(),
            scope = get()
        )
    }
    single {
        LeaderboardViewModel(
            sourceRepository = get(),
            playerController = get(),
            scope = get()
        )
    }
    single {
        SourceViewModel(
            scriptEngine = get(),
            httpClient = get(),
            storage = get(),
            scope = get()
        )
    }
    single {
        SearchViewModel(
            sourceRepository = get(),
            playerController = get(),
            scope = get()
        )
    }
    single {
        PlayerViewModel(
            playerController = get(),
            sourceRepository = get(),
            scope = get()
        )
    }
    single {
        UserPreferencesViewModel(storage = get())
    }
}
