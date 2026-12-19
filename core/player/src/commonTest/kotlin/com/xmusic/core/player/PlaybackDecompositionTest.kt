package com.xmusic.core.player

import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.PlaybackState
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.model.Track
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** 拆分出的纯状态归约与切项决策单测，不依赖协程与模拟引擎。 */
class PlaybackDecompositionTest {

    private fun track(id: String) = Track(
        id = "kw_$id",
        songMid = id,
        name = "测试歌曲 $id",
        artist = "歌手 $id",
        durationMs = 200_000L,
        platform = MusicPlatform.KW
    )

    private fun changeInput(
        naturallyEnded: Boolean = false,
        isResolving: Boolean = false,
        hasPrepared: Boolean = true,
        transitioned: Boolean = true,
        plan: PrefetchManager.Plan? = null,
        revoked: PrefetchManager.Plan? = null,
        quality: AudioQuality = AudioQuality.STANDARD_128K,
        leftCurrentItem: Boolean = false,
        stopAfterCurrent: Boolean = false,
        playAfterResolve: Boolean = true,
        pending: Long? = null,
        resumeUntilPlaying: Long? = null,
        entryIds: List<Long> = listOf(10L, 11L)
    ): EngineItemChangeInput {
        // 与控制器一致：目标在最新队列中的索引由调用方预先算好，条目变化、删除或重复均为空。
        fun indexOf(entryId: Long) = entryIds.indices.singleOrNull { entryIds[it] == entryId }
        return EngineItemChangeInput(
            naturallyEnded = naturallyEnded,
            isResolving = isResolving,
            hasPreparedCurrentTrack = hasPrepared,
            transitioned = transitioned,
            plan = plan,
            revoked = revoked,
            planIndex = plan?.let { indexOf(it.entryId) },
            revokedIndex = revoked?.let { indexOf(it.entryId) },
            currentQuality = quality,
            leftCurrentItem = leftCurrentItem,
            stopAfterCurrent = stopAfterCurrent,
            playAfterResolve = playAfterResolve,
            pendingRestorePositionMs = pending,
            resumePositionUntilPlaying = resumeUntilPlaying
        )
    }

    @Test
    fun `引擎在目标断点起播后才消费断点意图`() {
        val current = PlaybackState(currentTrack = track("1"), status = PlaybackStatus.LOADING, positionMs = 1_000L)
        val session = PlaybackSessionState().apply {
            commitPrepared(mediaId = "kw_1", generation = null, resource = null, restorePositionMs = 38_000L)
        }
        val ready = reduceEngineState(
            current,
            PlayerEngineState(status = PlaybackStatus.PLAYING, positionMs = 38_000L, durationMs = 200_000L, mediaId = "kw_1"),
            session,
            hasCurrentTrack = true
        )
        assertEquals(PlaybackStatus.PLAYING, ready.state.status)
        assertEquals(38_000L, ready.state.positionMs)
        assertTrue(ready.pendingRestoreConsumed)

        val buffering = reduceEngineState(
            current,
            PlayerEngineState(status = PlaybackStatus.BUFFERING, positionMs = 0L, mediaId = "kw_1"),
            session,
            hasCurrentTrack = true
        )
        assertEquals(38_000L, buffering.state.positionMs)
        assertFalse(buffering.pendingRestoreConsumed)
    }

    @Test
    fun `引擎采样曲目不一致时归约保持原状态`() {
        val current = PlaybackState(currentTrack = track("1"), status = PlaybackStatus.PLAYING, positionMs = 5_000L)
        val session = PlaybackSessionState().apply {
            commitPrepared(mediaId = "kw_1", generation = null, resource = null, restorePositionMs = null)
        }
        val reduced = reduceEngineState(
            current,
            PlayerEngineState(status = PlaybackStatus.IDLE, positionMs = 0L, mediaId = "kw_other"),
            session,
            hasCurrentTrack = true
        )
        assertEquals(current, reduced.state)
        assertFalse(reduced.pendingRestoreConsumed)
    }

    @Test
    fun `主动解析期或未交付资源时忽略引擎切项回调`() {
        // 守卫必须优先于音质重建分支，否则解析期间会误重建。
        val plan = PrefetchManager.Plan(1, track("2"), 11L, AudioQuality.STANDARD_128K)
        assertIs<EngineItemChangeDecision.Ignore>(decideEngineItemChange(changeInput(
            isResolving = true,
            plan = plan,
            quality = AudioQuality.HIGH_320K
        )))
        // 未交付资源时同样不能进入撤销窗口重建分支。
        val revoked = PrefetchManager.Plan(1, track("2"), 11L, AudioQuality.STANDARD_128K).apply {
            instance = 5L
            invalidated = true
        }
        assertIs<EngineItemChangeDecision.Ignore>(decideEngineItemChange(changeInput(
            hasPrepared = false,
            transitioned = true,
            leftCurrentItem = true,
            revoked = revoked
        )))
    }

    @Test
    fun `预置音质与当前偏好不一致时按当前偏好重建`() {
        val original = track("2")
        val plan = PrefetchManager.Plan(1, original, 11L, AudioQuality.STANDARD_128K)
        val decision = decideEngineItemChange(changeInput(
            plan = plan,
            quality = AudioQuality.HIGH_320K,
            pending = 4_000L,
            resumeUntilPlaying = 4_000L
        ))
        val rebuild = assertIs<EngineItemChangeDecision.Rebuild>(decision)
        assertEquals(1, rebuild.selectIndex)
        assertEquals(4_000L, rebuild.positionMs)
        assertTrue(rebuild.playWhenReady)
        assertEquals(4_000L, rebuild.resumeFailurePositionMs)
        assertFalse(rebuild.checkNaturalEnded)
        assertFalse(rebuild.followQueue)
    }

    @Test
    fun `预置条目一致时切入且不清除引擎后续项`() {
        val original = track("2")
        val plan = PrefetchManager.Plan(1, original, 11L, AudioQuality.STANDARD_128K)
        val decision = decideEngineItemChange(changeInput(plan = plan))
        val enter = assertIs<EngineItemChangeDecision.Enter>(decision)
        assertEquals(1, enter.index)
        assertEquals(plan, enter.entered)
        assertFalse(enter.clearUpcoming)
    }

    @Test
    fun `撤销窗口失效时暂停并按队列实际条目重建`() {
        val revoked = PrefetchManager.Plan(1, track("2"), 11L, AudioQuality.STANDARD_128K).apply {
            instance = 5L
            invalidated = true
        }
        val decision = decideEngineItemChange(changeInput(
            revoked = revoked,
            transitioned = true
        ))
        val rebuild = assertIs<EngineItemChangeDecision.Rebuild>(decision)
        assertEquals(1, rebuild.selectIndex)
        assertEquals(0L, rebuild.positionMs)
        assertTrue(rebuild.playWhenReady)
    }

    @Test
    fun `自然结束且开启播完即停时停止当前播放`() {
        val revoked = PrefetchManager.Plan(1, track("2"), 11L, AudioQuality.STANDARD_128K).apply {
            instance = 5L
        }
        val decision = decideEngineItemChange(changeInput(
            naturallyEnded = true,
            stopAfterCurrent = true,
            leftCurrentItem = true,
            revoked = revoked
        ))
        assertEquals(EngineItemChangeDecision.StopAfterCurrent, decision)
    }

    @Test
    fun `撤销目标已从队列删除时交由最新队列重选并询问自然结束监听`() {
        val revoked = PrefetchManager.Plan(1, track("2"), 99L, AudioQuality.STANDARD_128K).apply {
            instance = 5L
        }
        val decision = decideEngineItemChange(changeInput(
            naturallyEnded = true,
            revoked = revoked
        ))
        val rebuild = assertIs<EngineItemChangeDecision.Rebuild>(decision)
        // 决策只负责判定“需按最新队列重选”，具体目标由控制器读取队列，避免随机模式多消耗一次随机数。
        assertTrue(rebuild.followQueue)
        assertEquals(null, rebuild.selectIndex)
        assertEquals(0L, rebuild.positionMs)
        assertTrue(rebuild.playWhenReady)
        assertTrue(rebuild.checkNaturalEnded)
    }
}
