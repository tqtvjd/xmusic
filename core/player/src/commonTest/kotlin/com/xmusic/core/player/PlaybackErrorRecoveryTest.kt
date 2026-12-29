package com.xmusic.core.player

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.PlaybackErrorKind
import com.xmusic.core.model.PlaybackMode
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.Track
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackErrorRecoveryTest {

    private val txTrack = Track(
        id = "tx_1",
        songMid = "tx_1",
        name = "测试曲目",
        artist = "歌手",
        durationMs = 240_000L,
        platform = MusicPlatform.TX
    )
    private val kwAlt = txTrack.copy(id = "kw_alt", songMid = "kw_alt", platform = MusicPlatform.KW)
    private val wyAlt = txTrack.copy(id = "wy_alt", songMid = "wy_alt", platform = MusicPlatform.WY)

    private class RecordingCacheManager : AudioCacheManager {
        val evictedKeys = mutableListOf<String>()
        override val clearEvents: Flow<Long> = emptyFlow()
        override suspend fun getCacheSizeBytes(): Long = 0L
        override fun getMaxCacheSizeBytes(): Long = 512L * 1024 * 1024
        override suspend fun updateMaxCacheSizeBytes(maxBytes: Long) = Unit
        override suspend fun clearCache() = Unit
        override suspend fun isTrackFullyCached(trackId: String, platformId: String, qualityKey: String): Boolean = false
        override suspend fun evictTrackCache(trackId: String, platformId: String, qualityKey: String) {
            evictedKeys += "$platformId:$trackId:$qualityKey"
        }
    }

    @Test
    fun `容器格式不支持时清理缓存并自动降级至低一档音质重试`() = runTest {
        val requestedQualities = mutableListOf<AudioQuality>()
        val invalidated = mutableListOf<String>()
        val cache = RecordingCacheManager()
        val engine = RecordingEngine()
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                requestedQualities += quality
                AppResult.Success(ResolvedMusicUrl("https://mock.local/${track.id}/${quality.lxKey}", quality, track.platform))
            },
            engine = engine,
            scope = backgroundScope,
            audioCacheManager = cache,
            invalidateUrl = { track -> invalidated += "${track.platform.id}:${track.id}" }
        )

        controller.setPreferredQuality(AudioQuality.FLAC_24BIT)
        controller.playTrack(txTrack)
        runCurrent()
        assertEquals(listOf(AudioQuality.FLAC_24BIT), requestedQualities)

        // 模拟 Media3 报容器格式不支持（如 flac24bit 返回无法识别的流）
        engine.engineState.value = engine.engineState.value.copy(
            status = PlaybackStatus.ERROR,
            error = AppError.PlaybackError("Source error", kind = PlaybackErrorKind.UNSUPPORTED_FORMAT)
        )
        runCurrent()

        assertTrue("tx:tx_1" in invalidated)
        assertTrue("tx:tx_1:flac24bit" in cache.evictedKeys)
        assertEquals(listOf(AudioQuality.FLAC_24BIT, AudioQuality.FLAC), requestedQualities)
        assertEquals(AudioQuality.FLAC, controller.state.value.activeQuality)
    }

    @Test
    fun `已换源备选平台发生 HTTP 403 时排除该平台并切换下一可用源`() = runTest {
        val invalidated = mutableListOf<String>()
        val cache = RecordingCacheManager()
        val engine = RecordingEngine()
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                when (track.platform) {
                    MusicPlatform.TX -> AppResult.Failure(AppError.PlaybackError("原平台无版权"))
                    else -> AppResult.Success(ResolvedMusicUrl("https://mock.local/${track.id}", quality, track.platform))
                }
            },
            engine = engine,
            scope = backgroundScope,
            audioCacheManager = cache,
            isAutoSwitchSourceEnabled = { true },
            fallbackProvider = TrackSourceFallbackProvider { _ -> listOf(kwAlt, wyAlt) },
            invalidateUrl = { track -> invalidated += "${track.platform.id}:${track.id}" }
        )

        controller.setPreferredQuality(AudioQuality.HIGH_320K)
        controller.playTrack(txTrack)
        runCurrent()
        assertEquals(MusicPlatform.KW, controller.state.value.activeSourcePlatform)
        assertTrue(controller.state.value.isSourceSwitched)

        // 模拟已换源的 kw 平台在播放时返回 HTTP 403
        engine.engineState.value = engine.engineState.value.copy(
            status = PlaybackStatus.ERROR,
            error = AppError.PlaybackError("Response code: 403", kind = PlaybackErrorKind.HTTP_FORBIDDEN)
        )
        runCurrent()

        assertTrue("kw:kw_alt" in invalidated)
        assertTrue("kw:kw_alt:320k" in cache.evictedKeys)
        assertEquals(MusicPlatform.WY, controller.state.value.activeSourcePlatform)
        assertTrue(controller.state.value.isSourceSwitched)
    }

    @Test
    fun `原平台发生 HTTP 403 时清理缓存并保留原平台刷新直链重试`() = runTest {
        var txResolveCount = 0
        val invalidated = mutableListOf<String>()
        val cache = RecordingCacheManager()
        val engine = RecordingEngine()
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                if (track.platform == MusicPlatform.TX) txResolveCount++
                AppResult.Success(ResolvedMusicUrl("https://mock.local/${track.id}?n=$txResolveCount", quality, track.platform))
            },
            engine = engine,
            scope = backgroundScope,
            audioCacheManager = cache,
            isAutoSwitchSourceEnabled = { true },
            fallbackProvider = TrackSourceFallbackProvider { _ -> listOf(kwAlt) },
            invalidateUrl = { track -> invalidated += "${track.platform.id}:${track.id}" }
        )

        controller.setPreferredQuality(AudioQuality.HIGH_320K)
        controller.playTrack(txTrack)
        runCurrent()
        assertEquals(1, txResolveCount)

        // 模拟原平台直链过期返回 403
        engine.engineState.value = engine.engineState.value.copy(
            status = PlaybackStatus.ERROR,
            error = AppError.PlaybackError("Response code: 403", kind = PlaybackErrorKind.HTTP_FORBIDDEN)
        )
        runCurrent()

        assertTrue("tx:tx_1" in invalidated)
        assertTrue("tx:tx_1:320k" in cache.evictedKeys)
        assertEquals(2, txResolveCount)
        assertEquals(MusicPlatform.TX, controller.state.value.activeSourcePlatform)
    }

    @Test
    fun `容器格式不支持降级时若更低音质全不可用绝不反跳回原失败音质`() = runTest {
        val retryRequestedQualities = mutableListOf<AudioQuality>()
        var initialPlayed = false
        val engine = RecordingEngine()
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                if (!initialPlayed) {
                    initialPlayed = true
                    AppResult.Success(ResolvedMusicUrl("https://mock.local/${track.id}/${quality.lxKey}", quality, track.platform))
                } else {
                    retryRequestedQualities += quality
                    AppResult.Failure(AppError.PlaybackError("低音质不可用"))
                }
            },
            engine = engine,
            scope = backgroundScope
        )

        controller.setPreferredQuality(AudioQuality.FLAC_24BIT)
        controller.playTrack(txTrack)
        runCurrent()

        engine.engineState.value = engine.engineState.value.copy(
            status = PlaybackStatus.ERROR,
            error = AppError.PlaybackError("Source error", kind = PlaybackErrorKind.UNSUPPORTED_FORMAT)
        )
        runCurrent()

        assertEquals(listOf(AudioQuality.FLAC, AudioQuality.HIGH_320K, AudioQuality.STANDARD_128K), retryRequestedQualities)
        assertEquals(PlaybackStatus.ERROR, controller.state.value.status)
    }

    @Test
    fun `重试前严格先完成脏缓存清理再发起在线解析`() = runTest {
        val timeline = mutableListOf<String>()
        var callIndex = 0
        val cache = object : AudioCacheManager {
            override val clearEvents: Flow<Long> = emptyFlow()
            override suspend fun getCacheSizeBytes(): Long = 0L
            override fun getMaxCacheSizeBytes(): Long = 512L * 1024 * 1024
            override suspend fun updateMaxCacheSizeBytes(maxBytes: Long) = Unit
            override suspend fun clearCache() = Unit
            override suspend fun isTrackFullyCached(trackId: String, platformId: String, qualityKey: String): Boolean = false
            override suspend fun evictTrackCache(trackId: String, platformId: String, qualityKey: String) {
                kotlinx.coroutines.delay(50L)
                timeline += "evict:$qualityKey"
            }
        }
        val engine = RecordingEngine()
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                callIndex++
                if (callIndex > 1) timeline += "resolve:${quality.lxKey}"
                AppResult.Success(ResolvedMusicUrl("https://mock.local/${track.id}?n=$callIndex", quality, track.platform))
            },
            engine = engine,
            scope = backgroundScope,
            audioCacheManager = cache
        )

        controller.setPreferredQuality(AudioQuality.HIGH_320K)
        controller.playTrack(txTrack)
        runCurrent()

        engine.engineState.value = engine.engineState.value.copy(
            status = PlaybackStatus.ERROR,
            error = AppError.PlaybackError("Response code: 403", kind = PlaybackErrorKind.HTTP_FORBIDDEN)
        )
        testScheduler.advanceTimeBy(100L)
        runCurrent()

        assertEquals(listOf("evict:320k", "resolve:320k"), timeline)
    }

    @Test
    fun `唯一备选平台发生 HTTP 403 且无更多备选源时稳定进入错误态`() = runTest {
        val engine = RecordingEngine()
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                when (track.platform) {
                    MusicPlatform.TX -> AppResult.Failure(AppError.PlaybackError("原平台无版权"))
                    else -> AppResult.Success(ResolvedMusicUrl("https://mock.local/${track.id}", quality, track.platform))
                }
            },
            engine = engine,
            scope = backgroundScope,
            isAutoSwitchSourceEnabled = { true },
            fallbackProvider = TrackSourceFallbackProvider { _ -> listOf(kwAlt) }
        )

        controller.setPreferredQuality(AudioQuality.HIGH_320K)
        controller.playTrack(txTrack)
        runCurrent()
        assertEquals(MusicPlatform.KW, controller.state.value.activeSourcePlatform)

        engine.engineState.value = engine.engineState.value.copy(
            status = PlaybackStatus.ERROR,
            error = AppError.PlaybackError("Response code: 403", kind = PlaybackErrorKind.HTTP_FORBIDDEN)
        )
        runCurrent()

        assertEquals(PlaybackStatus.ERROR, controller.state.value.status)
    }

    @Test
    fun `发生 HTTP 403 时若本地已有完整有效缓存则保留缓存并直切本地秒播`() = runTest {
        var onlineCalls = 0
        var cacheReady = false
        val evicted = mutableListOf<String>()
        val cache = object : AudioCacheManager {
            override suspend fun getCacheSizeBytes(): Long = 0L
            override fun getMaxCacheSizeBytes(): Long = 512L * 1024 * 1024
            override suspend fun updateMaxCacheSizeBytes(maxBytes: Long) = Unit
            override suspend fun clearCache() = Unit
            override suspend fun isTrackFullyCached(trackId: String, platformId: String, qualityKey: String): Boolean =
                cacheReady && trackId == txTrack.id && platformId == txTrack.platform.id && qualityKey == AudioQuality.HIGH_320K.lxKey
            override suspend fun cachedDurationMs(trackId: String, platformId: String, qualityKey: String): Long? =
                if (cacheReady) 240_000L else null
            override suspend fun evictTrackCache(trackId: String, platformId: String, qualityKey: String) {
                evicted += "$platformId:$trackId:$qualityKey"
            }
        }
        val preparedCached = mutableListOf<String>()
        val raw = RecordingEngine()
        val engine = object : AudioPlayerEngine by raw {
            override fun prepareCachedAndPlay(
                track: Track,
                quality: AudioQuality,
                startPositionMs: Long,
                playWhenReady: Boolean
            ): Boolean {
                preparedCached += "cached:${track.id}:${quality.lxKey}"
                raw.engineState.value = PlayerEngineState(
                    status = if (playWhenReady) PlaybackStatus.PLAYING else PlaybackStatus.PAUSED,
                    mediaId = track.id,
                    instance = raw.engineState.value.instance + 1L,
                    positionMs = startPositionMs,
                    durationMs = track.durationMs
                )
                return true
            }
        }
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                onlineCalls++
                AppResult.Success(ResolvedMusicUrl("https://mock.local/${track.id}?n=$onlineCalls", quality, track.platform))
            },
            engine = engine,
            scope = backgroundScope,
            audioCacheManager = cache
        )

        controller.setPreferredQuality(AudioQuality.HIGH_320K)
        controller.playTrack(txTrack)
        runCurrent()
        assertEquals(1, onlineCalls)

        // 模拟播放期间完整缓存已落盘，随后重播/切段时直链过期返回 HTTP 403
        cacheReady = true
        raw.engineState.value = raw.engineState.value.copy(
            status = PlaybackStatus.ERROR,
            error = AppError.PlaybackError("Response code: 403", kind = PlaybackErrorKind.HTTP_FORBIDDEN)
        )
        runCurrent()

        assertTrue(evicted.isEmpty(), "已有完整有效缓存时 403 不应删除本地缓存")
        assertEquals(1, onlineCalls, "已有完整有效缓存时 403 不应重新发起在线解析")
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
        assertEquals(listOf("cached:${txTrack.id}:320k"), preparedCached)
    }

    @Test
    fun `单曲循环在缓存写完后预置与重播自动升级为本地缓存而不再复用直链`() = runTest {
        var onlineCalls = 0
        var cacheReady = false
        val cache = object : AudioCacheManager {
            override suspend fun getCacheSizeBytes(): Long = 0L
            override fun getMaxCacheSizeBytes(): Long = 512L * 1024 * 1024
            override suspend fun updateMaxCacheSizeBytes(maxBytes: Long) = Unit
            override suspend fun clearCache() = Unit
            override suspend fun isTrackFullyCached(trackId: String, platformId: String, qualityKey: String): Boolean =
                cacheReady && trackId == txTrack.id && platformId == txTrack.platform.id && qualityKey == AudioQuality.HIGH_320K.lxKey
            override suspend fun cachedDurationMs(trackId: String, platformId: String, qualityKey: String): Long? =
                if (cacheReady) 240_000L else null
        }
        val appended = mutableListOf<String>()
        val raw = RecordingEngine()
        val engine = object : AudioPlayerEngine by raw {
            override fun appendCachedToPlaylist(track: Track, quality: AudioQuality): Boolean {
                appended += "cached:${track.id}:${quality.lxKey}"
                return raw.appendCachedToPlaylist(track, quality)
            }
            override fun appendToPlaylist(track: Track, resolvedUrl: ResolvedMusicUrl): Boolean {
                appended += "stream:${track.id}:${resolvedUrl.quality.lxKey}"
                return raw.appendToPlaylist(track, resolvedUrl)
            }
        }
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                onlineCalls++
                AppResult.Success(ResolvedMusicUrl("https://mock.local/${track.id}?n=$onlineCalls", quality, track.platform))
            },
            engine = engine,
            scope = backgroundScope,
            audioCacheManager = cache,
            prefetchDelayMs = 100L
        )

        controller.setPlaybackMode(PlaybackMode.REPEAT_ONE)
        controller.setPreferredQuality(AudioQuality.HIGH_320K)
        controller.playTrack(txTrack)
        runCurrent()
        assertEquals(1, onlineCalls)

        // 播放期间缓存写入完成，预置任务触发时应自动升级为 cached 而非 stream
        cacheReady = true
        testScheduler.advanceTimeBy(150L)
        runCurrent()
        assertTrue(appended.contains("cached:${txTrack.id}:320k"), "单曲循环预置应升级为本地缓存: $appended")

        // 即使直接走到自然结束重播分支，也应升级为本地缓存而非重复发起在线解析
        raw.ended?.invoke()
        runCurrent()
        assertEquals(1, onlineCalls)
    }
}
