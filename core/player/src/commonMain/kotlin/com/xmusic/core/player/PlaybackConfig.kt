package com.xmusic.core.player

import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.NetworkStatus
import com.xmusic.core.model.NoOpAppLogger
import com.xmusic.core.model.PlaybackPreferences
import com.xmusic.core.model.PlaybackSnapshot
import com.xmusic.core.model.Track
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** 默认联网恢复自动续播防抖延迟（毫秒）。 */
const val DEFAULT_NETWORK_AUTO_RESUME_DELAY_MS: Long = 1_500L

/** 默认联网恢复自动续播有效时间窗（毫秒）：断网失败超过 5 分钟后不再自动起播，避免打扰用户。 */
const val DEFAULT_NETWORK_AUTO_RESUME_WINDOW_MS: Long = 5L * 60_000L

/**
 * 播控核心外部协作者集合，收拢 [DefaultAudioPlayerController] 的多路外部依赖。
 */
data class PlaybackCollaborators(
    val queueManager: PlaybackQueueManager = PlaybackQueueManager(),
    val logger: AppLogger = NoOpAppLogger,
    val audioCacheManager: AudioCacheManager? = null,
    val onSaveSnapshot: ((PlaybackSnapshot) -> Unit)? = null,
    val fallbackProvider: TrackSourceFallbackProvider? = null,
    val durationProber: AudioDurationProber? = null,
    val platformPriorityTracker: PlatformPriorityTracker = PlatformPriorityTracker(),
    val invalidateUrl: (Track) -> Unit = {},
    val coverProvider: TrackCoverProvider? = null,
    val networkStatus: StateFlow<NetworkStatus>? = null,
    val cachedTrackMatchScore: (target: Track, candidate: Track) -> Int = { _, _ -> -1 },
    val localUriReadable: (suspend (Track) -> Boolean)? = null,
    val onSwitchSourceSucceeded: (suspend (original: Track, replacement: Track, isManual: Boolean) -> Unit)? = null
)

/**
 * 换源竞速与宽限时序策略（默认值与现网一致，支持在压测或 A/B 实验中覆盖调优）。
 */
data class TrackResolveTimingPolicy(
    val preSearchDelayMs: Long = 800L,
    val primaryGraceMs: Long = 2_500L,
    val aggregatePrimaryGraceMs: Long = 4_000L,
    val earlyAlternativeMs: Long = 1_800L,
    val slowAlternativeMs: Long = 1_500L,
    val trustedAlternativeMs: Long = 2_500L
)

/**
 * 播控策略与动态配置源，集中管理自动换源、智能跳过、预加载延迟与脚本代次监听。
 */
data class PlaybackPolicyConfig(
    val isAutoSwitchSourceEnabled: () -> Boolean = { false },
    val isSmartSkipEnabled: () -> Boolean = { false },
    val smartSkipDiffThresholdMs: Long = DEFAULT_SMART_SKIP_DURATION_DIFF_MS,
    val prefetchDelayMs: Long = 0L,
    val pluginSettings: StateFlow<PlaybackPreferences>? = null,
    val scriptGeneration: () -> Long? = { null },
    val scriptChanges: Flow<Long?>? = null,
    val ensureScriptReady: suspend () -> Boolean = { true },
    val isAggregateScript: () -> Boolean = { false },
    val networkAutoResumeDelayMs: Long = DEFAULT_NETWORK_AUTO_RESUME_DELAY_MS,
    val networkAutoResumeWindowMs: Long = DEFAULT_NETWORK_AUTO_RESUME_WINDOW_MS,
    val monotonicTimeMs: (() -> Long)? = null,
    val resolveTimingPolicy: TrackResolveTimingPolicy = TrackResolveTimingPolicy()
)
