package com.xmusic.core.player

import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.util.Log
import androidx.media3.common.C
import com.xmusic.core.model.AudioEffectPreferences
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * Android 原生音频特效控制器：按需挂载系统 [Equalizer] 与 [LoudnessEnhancer] 到当前 ExoPlayer audioSessionId。
 *
 * 设计要点：
 * 1. 所有方法仅在主线程调用，与 ExoPlayer 回调线程保持一致，零锁竞争。
 * 2. 开关关闭时立即释放原生特效实例，避免空闲占用音频管线与功耗。
 * 3. 对任意硬件频段数量通过 Log 频率轴插值映射，并用 [runCatching] 隔离部分机型 ROM 异常。
 */
internal class AndroidAudioEffectsController {

    private var boundSessionId: Int = C.AUDIO_SESSION_ID_UNSET
    private var lastApplied: AudioEffectPreferences? = null
    private var equalizer: Equalizer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null

    fun apply(sessionId: Int, preferences: AudioEffectPreferences) {
        if (sessionId == C.AUDIO_SESSION_ID_UNSET || sessionId <= 0) {
            releaseEffects()
            boundSessionId = C.AUDIO_SESSION_ID_UNSET
            lastApplied = null
            return
        }
        if (sessionId != boundSessionId) {
            releaseEffects()
            boundSessionId = sessionId
            lastApplied = null
        }
        if (lastApplied == preferences) return
        applyEqualizer(sessionId, preferences)
        applyLoudness(sessionId, preferences)
        lastApplied = preferences
    }

    fun ensureAttached(sessionId: Int, preferences: AudioEffectPreferences) {
        val eqMissing = preferences.equalizerEnabled && equalizer == null
        val loudMissing = preferences.loudnessEnabled && loudnessEnhancer == null
        if (eqMissing || loudMissing || sessionId != boundSessionId) {
            lastApplied = null
            apply(sessionId, preferences)
        }
    }

    fun release() {
        releaseEffects()
        boundSessionId = C.AUDIO_SESSION_ID_UNSET
        lastApplied = null
    }

    private fun applyEqualizer(sessionId: Int, preferences: AudioEffectPreferences) {
        if (!preferences.equalizerEnabled) {
            releaseEqualizer()
            return
        }
        val eq = equalizer ?: runCatching {
            Equalizer(0, sessionId)
        }.onFailure { error ->
            Log.w(TAG, "初始化系统均衡器失败，已自动降级跳过: ${error.message}")
        }.getOrNull()?.also { equalizer = it } ?: return

        runCatching {
            val bandCount = eq.numberOfBands.toInt().coerceAtLeast(0)
            val range = eq.bandLevelRange
            val minMb = range.getOrNull(0)?.toInt() ?: -1200
            val maxMb = range.getOrNull(1)?.toInt() ?: 1200
            val targetBands = preferences.normalizedBandLevelsDb()
            for (band in 0 until bandCount) {
                val bandShort = band.toShort()
                val centerFreqHz = (eq.getCenterFreq(bandShort) / 1000).coerceAtLeast(20)
                val mappedDb = interpolateFiveBandDb(targetBands, centerFreqHz)
                val targetMb = (mappedDb * 100f).roundToInt().coerceIn(minMb, maxMb).toShort()
                eq.setBandLevel(bandShort, targetMb)
            }
            if (!eq.enabled) {
                eq.enabled = true
            }
        }.onFailure { error ->
            Log.w(TAG, "应用均衡器频段失败: ${error.message}")
            releaseEqualizer()
        }
    }

    private fun applyLoudness(sessionId: Int, preferences: AudioEffectPreferences) {
        if (!preferences.loudnessEnabled) {
            releaseLoudness()
            return
        }
        val enhancer = loudnessEnhancer ?: runCatching {
            LoudnessEnhancer(sessionId)
        }.onFailure { error ->
            Log.w(TAG, "初始化响度均衡器失败，已自动降级跳过: ${error.message}")
        }.getOrNull()?.also { loudnessEnhancer = it } ?: return

        runCatching {
            enhancer.setTargetGain(preferences.loudnessLevel.gainMillibels)
            if (!enhancer.enabled) {
                enhancer.enabled = true
            }
        }.onFailure { error ->
            Log.w(TAG, "应用响度增益失败: ${error.message}")
            releaseLoudness()
        }
    }

    private fun releaseEffects() {
        releaseEqualizer()
        releaseLoudness()
    }

    private fun releaseEqualizer() {
        val current = equalizer ?: return
        equalizer = null
        runCatching { current.enabled = false }
        runCatching { current.release() }
    }

    private fun releaseLoudness() {
        val current = loudnessEnhancer ?: return
        loudnessEnhancer = null
        runCatching { current.enabled = false }
        runCatching { current.release() }
    }

    companion object {
        private const val TAG = "AudioEffects"

        /**
         * 将 5 段逻辑 EQ 曲线（60Hz / 230Hz / 910Hz / 3.6kHz / 14kHz）按对数频率轴线性插值到任意硬件频段中心频率。
         */
        internal fun interpolateFiveBandDb(fiveBandDb: List<Float>, centerFreqHz: Int): Float {
            val freqs = AudioEffectPreferences.BAND_CENTER_FREQUENCIES_HZ
            if (fiveBandDb.size != freqs.size) return 0f
            val freq = centerFreqHz.coerceAtLeast(1)
            if (freq <= freqs.first()) return fiveBandDb.first()
            if (freq >= freqs.last()) return fiveBandDb.last()
            for (i in 0 until freqs.lastIndex) {
                val low = freqs[i]
                val high = freqs[i + 1]
                if (freq in low..high) {
                    val ratio = ((ln(freq.toDouble()) - ln(low.toDouble())) /
                        (ln(high.toDouble()) - ln(low.toDouble()))).toFloat().coerceIn(0f, 1f)
                    return fiveBandDb[i] + (fiveBandDb[i + 1] - fiveBandDb[i]) * ratio
                }
            }
            return 0f
        }
    }
}
