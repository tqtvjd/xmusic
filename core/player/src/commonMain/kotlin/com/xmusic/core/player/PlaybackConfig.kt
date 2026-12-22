package com.xmusic.core.player

import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.NoOpAppLogger
import com.xmusic.core.model.PlaybackPreferences
import com.xmusic.core.model.PlaybackSnapshot
import com.xmusic.core.model.Track
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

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
    val coverProvider: TrackCoverProvider? = null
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
    val scriptChanges: Flow<Long?>? = null
)
