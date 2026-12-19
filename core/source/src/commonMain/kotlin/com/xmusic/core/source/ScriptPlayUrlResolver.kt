package com.xmusic.core.source

import com.xmusic.core.model.AppError
import com.xmusic.core.model.isSourceMaintenance
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.Track
import com.xmusic.core.script.LxScriptEngine
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.time.TimeSource

private const val TAG = "ScriptPlayUrlResolver"

/** 在同一音源运行代次内按请求策略解析和复用播放地址。 */
internal class ScriptPlayUrlResolver(
    private val scriptEngine: LxScriptEngine,
    private val logger: AppLogger,
    timeSource: TimeSource
) {
    private val cache = PlayUrlCache(timeSource)
    private val qualityFallbackOrder = listOf(
        AudioQuality.FLAC_24BIT,
        AudioQuality.FLAC,
        AudioQuality.HIGH_320K,
        AudioQuality.STANDARD_128K
    )

    suspend fun resolve(
        track: Track,
        preferredQuality: AudioQuality,
        allowFallback: Boolean
    ): AppResult<ResolvedMusicUrl> {
        currentCoroutineContext().ensureActive()
        val generation = scriptEngine.currentSessionGeneration
        val cacheKey = generation?.let {
            PlayUrlCache.Key(it, track.platform, track.id, preferredQuality, allowFallback)
        }
        val lookup = cacheKey?.let(cache::lookup)
        if (sessionChanged(generation)) return changedSession()
        lookup?.url?.let { url ->
            logger.d(TAG, "命中直链缓存: ${track.name} (${preferredQuality.lxKey})")
            currentCoroutineContext().ensureActive()
            return if (sessionChanged(generation)) changedSession() else AppResult.Success(url)
        }

        val candidates = buildQualityCandidates(track, preferredQuality, allowFallback)
        var lastError: AppError = AppError.ScriptExecutionFailed("无法解析播放链接")
        val totalStartMark = TimeSource.Monotonic.markNow()
        for (quality in candidates) {
            if (sessionChanged(generation)) return changedSession()
            val stepStartMark = TimeSource.Monotonic.markNow()
            val result = scriptEngine.resolveMusicUrl(track, quality)
            currentCoroutineContext().ensureActive()
            if (sessionChanged(generation)) return changedSession()
            when (result) {
                is AppResult.Success -> {
                    if (!allowFallback && result.data.quality != preferredQuality) {
                        return AppResult.Failure(AppError.ScriptExecutionFailed("音源未返回指定音质"))
                    }
                    val stepMs = stepStartMark.elapsedNow().inWholeMilliseconds
                    val totalMs = totalStartMark.elapsedNow().inWholeMilliseconds
                    logger.d(
                        TAG,
                        "解析成功: ${track.name} (${quality.lxKey}), 本次耗时 ${stepMs}ms, 总耗时 ${totalMs}ms"
                    )
                    currentCoroutineContext().ensureActive()
                    if (sessionChanged(generation)) return changedSession()
                    if (cacheKey != null && lookup != null) {
                        cache.store(cacheKey, lookup.revision, result.data)
                    }
                    if (sessionChanged(generation)) return changedSession()
                    return result
                }
                is AppResult.Failure -> {
                    val stepMs = stepStartMark.elapsedNow().inWholeMilliseconds
                    lastError = result.error
                    logger.w(TAG, "解析音质 ${quality.lxKey} 失败 (${stepMs}ms): ${result.error.message}")
                    if (result.error.isSourceMaintenance() || result.error is AppError.ScriptInitFailed ||
                        result.error is AppError.UnsupportedAction
                    ) {
                        return result
                    }
                }
            }
        }

        val totalMs = totalStartMark.elapsedNow().inWholeMilliseconds
        logger.w(TAG, "全部音质解析失败 (${totalMs}ms): ${track.name} (${lastError.message})")
        return AppResult.Failure(lastError)
    }

    fun invalidate(track: Track, quality: AudioQuality?) {
        cache.invalidate(track.platform, track.id, quality)
    }

    private fun sessionChanged(generation: Long?): Boolean {
        if (scriptEngine.currentSessionGeneration == generation) return false
        cache.discardGeneration(generation)
        return true
    }

    private fun changedSession(): AppResult.Failure =
        AppResult.Failure(AppError.ScriptInitFailed("音源已变更，请重新播放"))

    private fun buildQualityCandidates(
        track: Track,
        preferredQuality: AudioQuality,
        allowFallback: Boolean
    ): List<AudioQuality> {
        if (!allowFallback) return listOf(preferredQuality)

        val startIndex = qualityFallbackOrder.indexOf(preferredQuality).coerceAtLeast(0)
        val fallbackChain = qualityFallbackOrder.subList(startIndex, qualityFallbackOrder.size)
        val declaredQualities = scriptEngine.currentInitResult
            ?.sources
            ?.get(track.platform.id)
            ?.qualities
            ?.mapNotNull { AudioQuality.fromLxKey(it) }
            ?.toSet()
            .orEmpty()

        if (declaredQualities.isEmpty()) return fallbackChain
        val filtered = fallbackChain.filter { it in declaredQualities }
        return filtered.ifEmpty { fallbackChain }
    }
}
