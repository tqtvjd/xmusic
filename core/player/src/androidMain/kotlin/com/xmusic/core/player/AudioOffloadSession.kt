package com.xmusic.core.player

import android.content.Context
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters.AudioOffloadPreferences
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioOffloadSupportProvider
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector

/** 每个播放器独立持有，所有决策均在播放器应用线程串行执行。 */
@OptIn(UnstableApi::class)
internal class AudioOffloadSession(private val sdk: Int) {
    private var tripped = false
    internal var requiresSpeedChange = false
        private set
    internal var enabled = false
        private set

    /** 用户偏好独立于本次会话的熔断状态，只有新建播放器才重置熔断。 */
    internal fun updatePreference(requested: Boolean): Boolean {
        val next = requested && sdk >= 33 && !tripped
        if (enabled == next) return false
        enabled = next
        return true
    }

    /** 只在跨越正常速度与变速的边界时重新选轨，关闭期间仍记录当前要求。 */
    internal fun updateSpeed(speed: Float, pitch: Float): Boolean {
        val required = speed != 1f || pitch != 1f
        if (requiresSpeedChange == required) return false
        requiresSpeedChange = required
        return enabled
    }

    fun setSpeed(selector: DefaultTrackSelector, speed: Float, pitch: Float) {
        if (updateSpeed(speed, pitch)) applyMode(selector)
    }

    private fun applyMode(selector: DefaultTrackSelector) {
        // 由 Media3 按真实格式和输出能力选轨，输出路由改变时重新评估。
        val preferences = AudioOffloadPreferences.Builder().apply {
            if (enabled) {
                setAudioOffloadMode(AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED)
                setIsGaplessSupportRequired(true)
                setIsSpeedChangeSupportRequired(requiresSpeedChange)
            } else {
                setAudioOffloadMode(AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED)
            }
        }.build()
        selector.setParameters(
            selector.parameters.buildUpon()
                .setAllowInvalidateSelectionsOnRendererCapabilitiesChange(enabled)
                .setAudioOffloadPreferences(preferences)
        )
        Log.d("XMusicOffload", "允许音频卸载：$enabled，要求硬件变速：$requiresSpeedChange")
    }

    fun setRequested(selector: DefaultTrackSelector, requested: Boolean) {
        if (updatePreference(requested)) applyMode(selector)
    }

    internal fun trip(errorCode: Int, currentError: Boolean): Boolean {
        if (!enabled || !currentError) return false
        if (errorCode != PlaybackException.ERROR_CODE_AUDIO_TRACK_OFFLOAD_INIT_FAILED &&
            errorCode != PlaybackException.ERROR_CODE_AUDIO_TRACK_OFFLOAD_WRITE_FAILED
        ) return false
        tripped = true
        enabled = false
        return true
    }

    fun attach(context: Context, player: ExoPlayer, selector: DefaultTrackSelector) {
        // 初始为普通输出时可能没有状态变化回调，单独记录每次成功初始化的输出。
        val provider = DefaultAudioOffloadSupportProvider(context)
        player.addAnalyticsListener(object : AnalyticsListener {
            override fun onAudioTrackInitialized(
                eventTime: AnalyticsListener.EventTime,
                audioTrackConfig: AudioSink.AudioTrackConfig
            ) {
                Log.d("XMusicOffload", "输出初始化：卸载=${audioTrackConfig.offload}，采样率=${audioTrackConfig.sampleRate}")
                if (!enabled) return
                val format = player.audioFormat ?: return
                val support = try {
                    provider.getAudioOffloadSupport(format, player.audioAttributes)
                } catch (e: RuntimeException) {
                    Log.w("XMusicOffload", "获取卸载能力失败：${e.javaClass.simpleName}")
                    return
                }
                Log.d(
                    "XMusicOffload",
                    "格式=${format.sampleMimeType}，支持卸载=${support.isFormatSupported}，" +
                        "支持无缝=${support.isGaplessSupported}，支持变速=${support.isSpeedChangeSupported}，" +
                        "需要无缝=${format.encoderDelay != 0 || format.encoderPadding != 0}"
                )
            }
        })
        // 读取底层 AudioTrack 的实际状态，不用开关或选轨偏好推断卸载是否成功。
        player.addAudioOffloadListener(object : ExoPlayer.AudioOffloadListener {
            private var reportedSleep = false

            override fun onOffloadedPlayback(isOffloadedPlayback: Boolean) {
                reportedSleep = false
                Log.d("XMusicOffload", "AudioTrack 实际硬件卸载：$isOffloadedPlayback")
            }

            override fun onSleepingForOffloadChanged(isSleepingForOffload: Boolean) {
                if (isSleepingForOffload && !reportedSleep) {
                    reportedSleep = true
                    Log.d("XMusicOffload", "播放循环已进入卸载休眠")
                }
            }
        })
        if (sdk < 33) return
        player.addListener(object : Player.Listener {
            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                setSpeed(selector, playbackParameters.speed, playbackParameters.pitch)
            }

            override fun onPlayerErrorChanged(error: PlaybackException?) {
                if (error == null || !trip(error.errorCode, player.playerError === error)) return
                val item = player.currentMediaItem
                Log.w("XMusicOffload", "本次播放会话关闭音频卸载，错误码 ${error.errorCode}")
                applyMode(selector)
                // 原地准备保留队列、当前位置、倍速和暂停意图，不排队执行延迟重播。
                if (player.playerError === error && player.playbackState == Player.STATE_IDLE &&
                    item != null && player.currentMediaItem === item
                ) {
                    player.prepare()
                }
            }
        })
    }
}
