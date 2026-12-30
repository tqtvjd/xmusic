package com.xmusic.core.player

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.LocalTrackExtras
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.NetworkAvailability
import com.xmusic.core.model.NetworkStatus
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.Track
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class LocalTrackPlaybackTest {

    private class FakeLocalEngine : AudioPlayerEngine {
        private val _engineState = MutableStateFlow(PlayerEngineState())
        override val engineState: StateFlow<PlayerEngineState> = _engineState.asStateFlow()
        val prepared = mutableListOf<Pair<Track, String>>()
        private var trackEndedListener: (() -> Unit)? = null

        override fun prepareAndPlay(track: Track, resolvedUrl: ResolvedMusicUrl) {
            prepareAndPlay(track, resolvedUrl, 0L, true)
        }

        override fun prepareAndPlay(
            track: Track,
            resolvedUrl: ResolvedMusicUrl,
            startPositionMs: Long,
            playWhenReady: Boolean
        ) {
            prepared.add(track to resolvedUrl.url)
            _engineState.value = PlayerEngineState(
                status = if (playWhenReady) PlaybackStatus.PLAYING else PlaybackStatus.PAUSED,
                positionMs = startPositionMs,
                durationMs = track.durationMs,
                mediaId = track.id
            )
        }

        override fun play() = Unit
        override fun pause() = Unit
        override fun seekTo(positionMs: Long) = Unit
        override fun stop() = Unit
        override fun release() = Unit
        override fun setOnTrackEndedListener(listener: () -> Unit) {
            trackEndedListener = listener
        }
    }

    private fun localTrack(
        id: String,
        uri: String = "content://media/external/audio/media/$id",
        missing: Boolean = false
    ): Track = Track(
        id = "local_$id",
        songMid = "local_$id",
        name = "本地歌曲_$id",
        artist = "本地歌手",
        album = "本地专辑",
        durationMs = 200_000L,
        platform = MusicPlatform.LOCAL,
        availableQualities = listOf(AudioQuality.STANDARD_128K),
        extra = mapOf(
            LocalTrackExtras.EXTRA_LOCAL_URI to uri,
            LocalTrackExtras.EXTRA_LOCAL_MISSING to missing.toString()
        )
    )

    private fun onlineTrack(id: String): Track = Track(
        id = id,
        songMid = id,
        name = "在线歌曲_$id",
        artist = "歌手",
        durationMs = 210_000L,
        platform = MusicPlatform.TX,
        availableQualities = listOf(AudioQuality.HIGH_320K)
    )

    @Test
    fun `local track plays directly when offline and without script ready`() = runTest {
        val engine = FakeLocalEngine()
        var scriptReadyCalled = false
        var fallbackSearchCalled = false
        val networkFlow = MutableStateFlow(NetworkStatus(availability = NetworkAvailability.OFFLINE))

        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { _, _ ->
                AppResult.Failure(AppError.ScriptInitFailed("无音源"))
            },
            engine = engine,
            scope = backgroundScope,
            collaborators = PlaybackCollaborators(
                networkStatus = networkFlow,
                fallbackProvider = TrackSourceFallbackProvider { _ ->
                    fallbackSearchCalled = true
                    emptyList()
                },
                localUriReadable = { true }
            ),
            policy = PlaybackPolicyConfig(
                isAutoSwitchSourceEnabled = { true },
                ensureScriptReady = {
                    scriptReadyCalled = true
                    false
                }
            )
        )

        val local = localTrack("1")
        controller.playQueue(listOf(local), 0)
        runCurrent()

        assertEquals(1, engine.prepared.size)
        assertEquals("content://media/external/audio/media/1", engine.prepared.first().second)
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
        assertTrue(!scriptReadyCalled)
        assertTrue(!fallbackSearchCalled)
    }

    @Test
    fun `missing or unreadable local track fails without triggering cross-platform switch`() = runTest {
        val engine = FakeLocalEngine()
        var fallbackSearchCalled = false
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { _, _ -> AppResult.Failure(AppError.ScriptInitFailed("无音源")) },
            engine = engine,
            scope = backgroundScope,
            collaborators = PlaybackCollaborators(
                fallbackProvider = TrackSourceFallbackProvider { _ ->
                    fallbackSearchCalled = true
                    emptyList()
                },
                localUriReadable = { false }
            ),
            policy = PlaybackPolicyConfig(
                isAutoSwitchSourceEnabled = { true },
                isSmartSkipEnabled = { false }
            )
        )

        controller.playQueue(listOf(localTrack("broken", missing = false)), 0)
        runCurrent()

        assertTrue(engine.prepared.isEmpty())
        assertTrue(!fallbackSearchCalled)
        assertNotNull(controller.state.value.error)
    }

    @Test
    fun `mixed queue switches seamlessly between local and online tracks`() = runTest {
        val engine = FakeLocalEngine()
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, _ ->
                AppResult.Success(
                    ResolvedMusicUrl(
                        url = "https://example.com/${track.id}.mp3",
                        quality = AudioQuality.HIGH_320K,
                        platform = track.platform
                    )
                )
            },
            engine = engine,
            scope = backgroundScope,
            collaborators = PlaybackCollaborators(
                localUriReadable = { true }
            )
        )

        val local = localTrack("10")
        val online = onlineTrack("tx_1")
        controller.playQueue(listOf(local, online), 0)
        runCurrent()

        assertEquals("local_10", engine.prepared[0].first.id)
        assertEquals("content://media/external/audio/media/10", engine.prepared[0].second)

        controller.skipToNext()
        runCurrent()

        assertEquals("tx_1", engine.prepared[1].first.id)
        assertEquals("https://example.com/tx_1.mp3", engine.prepared[1].second)
    }
}
