package com.xmusic.core.source

import com.xmusic.core.model.AppError
import com.xmusic.core.model.isSourceCooldown
import com.xmusic.core.model.isSourceMaintenance
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.playbackLogFields
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.ScriptInitResult
import com.xmusic.core.model.Track
import com.xmusic.core.script.LxScriptEngine
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.TimeSource

private const val TAG = "ScriptPlayUrlResolver"
private const val SINGLE_QUALITY_TIMEOUT_MS = 3_500L
private const val AGGREGATE_SINGLE_QUALITY_TIMEOUT_MS = 8_500L

/** 只接受逐线路、逐档明确的否定响应。混合超时、未知格式或部分失败均保留重试。 */
internal fun AppError.isExplicitRouteMiss(): Boolean {
    if (this !is AppError.ScriptExecutionFailed || message.length > 4096) return false
    return message.trim().removePrefix("Error:").trim().split("||").all { part ->
        val group = part.trim()
        val rawKey = group.substringBefore(" [").removePrefix("所有API均失败(").removeSuffix(")").trim()
        val key = rawKey.lowercase()
        if (AudioQuality.fromLxKey(key) == null || !group.startsWith("所有API均失败($rawKey) [") ||
            !group.endsWith("]")) return@all false
        group.substringAfter(" [").dropLast(1).split('|').all { route ->
            val reason = route.substringAfter(':', "").trim()
            reason == "响应中未找到有效链接" || reason.equals("不支持$key", ignoreCase = true)
        }
    }
}

private val AGGREGATE_META_KEYWORDS = listOf(
    "整合", "聚合", "allinone", "all-in-one", "aggregate"
)

private val AGGREGATE_ROUTE_KEYWORDS = listOf(
    "apiList", "providers", "所有API"
)
private val AGGREGATE_DISPATCH_MARKERS = listOf(
    "Promise.any", "Promise.race", "hedgeDelay", "totalTimeoutMs", "cooldown", "冷却", "所有API"
)
private val EXHAUSTED_QUALITY_REGEX = Regex("""所有API均失败\(\s*([^)]+?)\s*\)""")

/** 从聚合脚本的多路汇总报错中提取已穷举失败的音质档位（如 `所有API均失败(320k)`）。 */
internal fun extractExhaustedQualitiesFromError(message: String): Set<AudioQuality> {
    if (!message.contains("所有API均失败")) return emptySet()
    val exhausted = mutableSetOf<AudioQuality>()
    for (match in EXHAUSTED_QUALITY_REGEX.findAll(message)) {
        val rawKey = match.groupValues.getOrNull(1)?.trim()?.lowercase() ?: continue
        AudioQuality.fromLxKey(rawKey)?.let(exhausted::add)
    }
    return exhausted
}

/** 判断当前已初始化脚本是否为多线路聚合调度脚本，若是则放宽单音质解析超时。 */
internal fun isAggregateScript(initResult: ScriptInitResult?): Boolean {
    if (initResult == null) return false
    val meta = initResult.meta
    val metaText = "${meta.name} ${meta.description} ${meta.homepage}".lowercase()
    if (AGGREGATE_META_KEYWORDS.any { it in metaText }) {
        return true
    }
    if (initResult.sources.size >= 3) {
        val raw = meta.rawScript
        val hasMultiProviders = raw.contains("providers", ignoreCase = true)
        val hasProbeOrHedge = (raw.contains("HEAD", ignoreCase = true) &&
            (raw.contains("bytes=0-", ignoreCase = true) || raw.contains("Range", ignoreCase = true))) ||
            raw.contains("hedgeDelay", ignoreCase = true) ||
            raw.contains("totalTimeoutMs", ignoreCase = true)
        if (hasMultiProviders && hasProbeOrHedge) {
            return true
        }
        val hasRouteKeyword = AGGREGATE_ROUTE_KEYWORDS.any { raw.contains(it, ignoreCase = true) }
        val hasDispatchPattern = AGGREGATE_DISPATCH_MARKERS.any { raw.contains(it, ignoreCase = true) }
        if (hasRouteKeyword && hasDispatchPattern) {
            return true
        }
    }
    return false
}

/** 在同一音源运行代次内按请求策略解析和复用播放地址。 */
internal class ScriptPlayUrlResolver(
    private val scriptEngine: LxScriptEngine,
    private val logger: AppLogger,
    timeSource: TimeSource
) {
    private val cache = PlayUrlCache(timeSource)
    @kotlin.concurrent.Volatile
    private var cachedAggregateDecision: Pair<Long, Boolean>? = null

    fun isCurrentScriptAggregate(): Boolean =
        resolveIsAggregateScript(scriptEngine.currentSessionGeneration)

    private fun resolveIsAggregateScript(generation: Long?): Boolean {
        if (generation != null) {
            cachedAggregateDecision?.takeIf { it.first == generation }?.let { cached ->
                if (cached.second) return true
                if (scriptEngine.hasObservedMultiUpstreamFanout) {
                    cachedAggregateDecision = generation to true
                    return true
                }
                return false
            }
        }
        val decision = isAggregateScript(scriptEngine.currentInitResult) ||
            scriptEngine.hasObservedMultiUpstreamFanout
        if (generation != null) {
            cachedAggregateDecision = generation to decision
        }
        return decision
    }

    suspend fun resolve(
        track: Track,
        preferredQuality: AudioQuality,
        allowFallback: Boolean
    ): AppResult<ResolvedMusicUrl> {
        currentCoroutineContext().ensureActive()
        val generation = scriptEngine.currentSessionGeneration
        val context = playbackLogFields()
        val cacheKey = generation?.let {
            PlayUrlCache.Key(it, track.platform, track.id, preferredQuality, allowFallback)
        }
        val lookup = cacheKey?.let(cache::lookup)
        if (sessionChanged(generation)) return changedSession()
        lookup?.url?.let { url ->
            logger.playback(
                TAG,
                "[PlaybackPerf] event=URL_RESOLVE $context platform=${track.platform.id} " +
                    "reqQuality=${preferredQuality.lxKey} actualQuality=${url.quality.lxKey} cacheHit=true " +
                    "aggregate=${resolveIsAggregateScript(generation)} stepMs=0 totalMs=0 ok=true error=NONE"
            )
            currentCoroutineContext().ensureActive()
            return if (sessionChanged(generation)) changedSession() else AppResult.Success(url)
        }

        val candidates = buildQualityCandidates(track, preferredQuality, allowFallback)
        if (candidates.isEmpty()) {
            return AppResult.Failure(AppError.UnsupportedAction("当前音源不支持音质 ${preferredQuality.lxKey}"))
        }
        var lastError: AppError = AppError.ScriptExecutionFailed("无法解析播放链接")
        val totalStartMark = TimeSource.Monotonic.markNow()
        var singleQualityTimeoutMs = if (resolveIsAggregateScript(generation)) {
            AGGREGATE_SINGLE_QUALITY_TIMEOUT_MS
        } else {
            SINGLE_QUALITY_TIMEOUT_MS
        }
        val exhaustedQualities = mutableSetOf<AudioQuality>()
        var allExplicitMisses = true
        for (quality in candidates) {
            if (sessionChanged(generation)) return changedSession()
            if (quality in exhaustedQualities) {
                continue
            }
            val stepStartMark = TimeSource.Monotonic.markNow()
            val result = if (candidates.size > 1) {
                coroutineScope {
                    val resolveDeferred = async(start = CoroutineStart.UNDISPATCHED) {
                        scriptEngine.resolveMusicUrl(track, quality)
                    }
                    try {
                        val initialWait = withTimeoutOrNull(singleQualityTimeoutMs) { resolveDeferred.await() }
                        if (initialWait != null) {
                            initialWait
                        } else if (singleQualityTimeoutMs < AGGREGATE_SINGLE_QUALITY_TIMEOUT_MS &&
                            scriptEngine.hasObservedMultiUpstreamFanout
                        ) {
                            if (generation != null) {
                                cachedAggregateDecision = generation to true
                            }
                            singleQualityTimeoutMs = AGGREGATE_SINGLE_QUALITY_TIMEOUT_MS
                            val extraWaitMs = AGGREGATE_SINGLE_QUALITY_TIMEOUT_MS - SINGLE_QUALITY_TIMEOUT_MS
                            withTimeoutOrNull(extraWaitMs) { resolveDeferred.await() }
                                ?: AppResult.Failure(AppError.Timeout("解析音质 ${quality.lxKey} 超时"))
                        } else {
                            AppResult.Failure(AppError.Timeout("解析音质 ${quality.lxKey} 超时"))
                        }
                    } finally {
                        resolveDeferred.cancel()
                    }
                }
            } else {
                scriptEngine.resolveMusicUrl(track, quality)
            }
            currentCoroutineContext().ensureActive()
            if (sessionChanged(generation)) return changedSession()
            when (result) {
                is AppResult.Success -> {
                    if (!allowFallback && result.data.quality != preferredQuality) {
                        return AppResult.Failure(AppError.ScriptExecutionFailed("音源未返回指定音质"))
                    }
                    val stepMs = stepStartMark.elapsedNow().inWholeMilliseconds
                    val totalMs = totalStartMark.elapsedNow().inWholeMilliseconds
                    logger.playback(
                        TAG,
                        "[PlaybackPerf] event=URL_RESOLVE $context platform=${track.platform.id} " +
                            "reqQuality=${preferredQuality.lxKey} actualQuality=${result.data.quality.lxKey} cacheHit=false " +
                            "aggregate=${resolveIsAggregateScript(generation)} stepMs=$stepMs totalMs=$totalMs ok=true error=NONE"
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
                    val msg = result.error.message
                    if (msg.contains("所有API") || result.error.isSourceCooldown()) {
                        if (generation != null) {
                            cachedAggregateDecision = generation to true
                        }
                        singleQualityTimeoutMs = AGGREGATE_SINGLE_QUALITY_TIMEOUT_MS
                    }
                    val explicitMiss = result.error.isExplicitRouteMiss()
                    allExplicitMisses = allExplicitMisses && explicitMiss
                    val reason = when {
                        explicitMiss -> "NO_LINK"
                        lastError is AppError.Timeout || lastError is AppError.ScriptTimeout -> "TIMEOUT"
                        lastError is AppError.Network -> "NETWORK"
                        lastError.isSourceMaintenance() -> "MAINTENANCE"
                        lastError.isSourceCooldown() -> "COOLDOWN"
                        else -> "OTHER"
                    }
                    logger.playback(
                        TAG,
                        "[PlaybackPerf] event=URL_RESOLVE $context platform=${track.platform.id} " +
                            "reqQuality=${preferredQuality.lxKey} actualQuality=${quality.lxKey} cacheHit=false " +
                            "aggregate=${resolveIsAggregateScript(generation)} stepMs=$stepMs totalMs=${totalStartMark.elapsedNow().inWholeMilliseconds} ok=false errorKind=$reason"
                    )
                    exhaustedQualities += extractExhaustedQualitiesFromError(result.error.message)
                    if (result.error.isSourceMaintenance() || result.error is AppError.ScriptInitFailed ||
                        result.error is AppError.UnsupportedAction || result.error.isSourceCooldown()
                    ) {
                        return result
                    }
                }
            }
        }

        if (allExplicitMisses && lastError is AppError.ScriptExecutionFailed) {
            return AppResult.Failure(lastError.copy(routesExhausted = true))
        }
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
        val declaredQualities = scriptEngine.currentInitResult
            ?.sources
            ?.get(track.platform.id)
            ?.qualities
            ?.mapNotNull { AudioQuality.fromLxKey(it) }
            ?.toSet()
            .orEmpty()

        if (!allowFallback) {
            if (declaredQualities.isNotEmpty() && preferredQuality !in declaredQualities) {
                return emptyList()
            }
            return listOf(preferredQuality)
        }

        val fallbackChain = preferredQuality.fallbackOrder()
        val afterScript = if (declaredQualities.isEmpty()) {
            fallbackChain
        } else {
            fallbackChain.filter { it in declaredQualities }.ifEmpty { fallbackChain }
        }

        val trackQualities = track.availableQualities.toSet()
        if (trackQualities.isEmpty()) return afterScript
        return afterScript.filter { it in trackQualities }.ifEmpty { afterScript }
    }
}
