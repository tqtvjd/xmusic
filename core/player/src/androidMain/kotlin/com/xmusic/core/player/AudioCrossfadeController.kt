package com.xmusic.core.player

import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 切歌渐入渐出（Crossfade）控制器：基于单 ExoPlayer 音量包络在主线程平滑执行起播淡入与曲尾淡出。
 *
 * 安全保证：
 * 1. 仅在距曲尾较远时使用单次精准 delay 等待，不空转轮询耗电；
 * 2. 关闭开关、暂停、手动拖动进度或释放时立即取消动画并无条件恢复 volume = 1f，杜绝音量卡死在低音量态。
 */
internal class AudioCrossfadeController(
    private val player: ExoPlayer,
    private val scope: CoroutineScope
) {
    private var durationSeconds: Int = 0
    private var fadeInJob: Job? = null
    private var fadeOutWatcherJob: Job? = null
    private var pendingFadeInOnPlay: Boolean = false

    fun updateDurationSeconds(seconds: Int) {
        val normalized = when {
            seconds <= 0 -> 0
            seconds <= 2 -> 2
            seconds <= 4 -> 4
            else -> 6
        }
        if (durationSeconds == normalized) return
        durationSeconds = normalized
        if (durationSeconds == 0) {
            cancelAllAndRestoreVolume()
        } else if (player.isPlaying) {
            scheduleFadeOutWatcher()
        }
    }

    fun onMediaItemTransition() {
        cancelAllAndRestoreVolume()
        if (durationSeconds > 0) {
            pendingFadeInOnPlay = true
            if (player.isPlaying) {
                triggerFadeInIfEligible()
                scheduleFadeOutWatcher()
            }
        }
    }

    fun onIsPlayingChanged(isPlaying: Boolean) {
        if (!isPlaying || durationSeconds <= 0) {
            cancelAllAndRestoreVolume()
            return
        }
        if (pendingFadeInOnPlay) {
            triggerFadeInIfEligible()
        } else if (player.volume < 0.99f) {
            player.volume = 1f
        }
        scheduleFadeOutWatcher()
    }

    fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_READY && player.isPlaying && durationSeconds > 0) {
            if (pendingFadeInOnPlay) {
                triggerFadeInIfEligible()
            }
            scheduleFadeOutWatcher()
        } else if (playbackState == Player.STATE_ENDED || playbackState == Player.STATE_IDLE) {
            cancelAllAndRestoreVolume()
        }
    }

    fun onSeekDiscontinuity() {
        // 用户手动拖动进度条时立即取消正在进行的淡入/淡出，恢复正常音量并重新计算曲尾触发点。
        pendingFadeInOnPlay = false
        cancelAllAndRestoreVolume()
        if (player.isPlaying && durationSeconds > 0) {
            scheduleFadeOutWatcher()
        }
    }

    fun onPlaybackSpeedChanged() {
        if (player.isPlaying && durationSeconds > 0) {
            scheduleFadeOutWatcher()
        }
    }

    fun release() {
        cancelAllAndRestoreVolume()
    }

    private fun triggerFadeInIfEligible() {
        pendingFadeInOnPlay = false
        val fadeMs = (durationSeconds * 1000L).coerceAtMost(MAX_FADE_IN_MS)
        if (fadeMs <= 0L) return
        // 仅在曲目开头 2 秒内执行淡入，避免断点续播从曲中恢复时误拉低音量。
        if (player.currentPosition > 2_000L) {
            player.volume = 1f
            return
        }
        fadeInJob?.cancel()
        fadeInJob = scope.launch {
            val steps = (fadeMs / STEP_MS).toInt().coerceAtLeast(1)
            player.volume = MIN_VOLUME
            for (step in 1..steps) {
                delay(STEP_MS)
                if (!player.isPlaying || durationSeconds <= 0) {
                    player.volume = 1f
                    return@launch
                }
                val fraction = step.toFloat() / steps.toFloat()
                player.volume = MIN_VOLUME + (1f - MIN_VOLUME) * fraction
            }
            player.volume = 1f
        }
    }

    private fun scheduleFadeOutWatcher() {
        fadeOutWatcherJob?.cancel()
        if (durationSeconds <= 0 || !player.isPlaying) return
        fadeOutWatcherJob = scope.launch {
            val durationMs = player.duration
            if (durationMs == C.TIME_UNSET || durationMs < MIN_TRACK_DURATION_FOR_FADE_OUT_MS) {
                return@launch
            }
            val fadeOutMs = (durationSeconds * 1000L).coerceAtMost(durationMs / 3L)
            val fadeStartPosMs = (durationMs - fadeOutMs).coerceAtLeast(0L)
            val mediaWaitMs = fadeStartPosMs - player.currentPosition
            val speed = player.playbackParameters.speed.coerceAtLeast(0.25f)
            val realWaitMs = (mediaWaitMs / speed).toLong()
            if (realWaitMs > 120L) {
                delay(realWaitMs)
            }
            if (!player.isPlaying || durationSeconds <= 0) {
                player.volume = 1f
                return@launch
            }
            val currentDuration = player.duration
            if (currentDuration == C.TIME_UNSET || currentDuration < MIN_TRACK_DURATION_FOR_FADE_OUT_MS) {
                return@launch
            }
            fadeInJob?.cancel()
            val currentSpeed = player.playbackParameters.speed.coerceAtLeast(0.25f)
            val remainingRealMs = ((currentDuration - player.currentPosition) / currentSpeed)
                .toLong()
                .coerceIn(STEP_MS, fadeOutMs)
            val steps = (remainingRealMs / STEP_MS).toInt().coerceAtLeast(1)
            val startVolume = player.volume.coerceIn(MIN_VOLUME, 1f)
            for (step in 1..steps) {
                delay(STEP_MS)
                if (!player.isPlaying || durationSeconds <= 0) {
                    player.volume = 1f
                    return@launch
                }
                val fraction = step.toFloat() / steps.toFloat()
                player.volume = (startVolume - (startVolume - MIN_VOLUME) * fraction)
                    .coerceIn(MIN_VOLUME, 1f)
            }
        }
    }

    private fun cancelAllAndRestoreVolume() {
        fadeInJob?.cancel()
        fadeInJob = null
        fadeOutWatcherJob?.cancel()
        fadeOutWatcherJob = null
        runCatching {
            if (player.volume != 1f) {
                player.volume = 1f
            }
        }
    }

    companion object {
        private const val STEP_MS: Long = 35L
        private const val MIN_VOLUME: Float = 0.08f
        private const val MAX_FADE_IN_MS: Long = 1_800L
        private const val MIN_TRACK_DURATION_FOR_FADE_OUT_MS: Long = 15_000L
    }
}
