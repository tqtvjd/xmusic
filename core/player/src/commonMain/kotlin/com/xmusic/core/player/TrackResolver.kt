package com.xmusic.core.player

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.isLocalMissing
import com.xmusic.core.model.isLocalTrack
import com.xmusic.core.model.isSourceCooldown
import com.xmusic.core.model.isSourceMaintenance
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.AutoSwitchSourceMode
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.NetworkAvailability
import com.xmusic.core.model.NetworkStatus
import com.xmusic.core.model.NoOpAppLogger
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.Track
import com.xmusic.core.model.localUri
import com.xmusic.core.model.playbackLogFields
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.TimeSource

private const val MIN_CACHED_CROSS_PLATFORM_MATCH_SCORE = 5
private const val PERF_TAG = "TrackResolver"

internal sealed interface EnginePlayTarget {
    data class Stream(val resolvedUrl: ResolvedMusicUrl) : EnginePlayTarget
    data class Cached(val quality: AudioQuality) : EnginePlayTarget
}

internal enum class FailureKind { UNAVAILABLE, COOLDOWN, GLOBAL, NETWORK_OFFLINE, UNKNOWN_DURATION, MISMATCH, MAINTENANCE }

internal sealed interface Resolution {
    data class Ready(
        val track: Track, val target: EnginePlayTarget, val duration: Long?,
        val eligible: () -> Boolean = { true },
        /** true 表示已通过起播前时长校验（L1）或无需探测；false 表示时长未知兜底放行（L2）。 */
        val durationVerified: Boolean = true
    ) : Resolution
    data class Failed(
        val error: AppError,
        val kind: FailureKind = FailureKind.UNAVAILABLE,
        /** 若为完整曲目版本时长不匹配（实测 > 90s），无需对同一曲目轮询其他音质。 */
        val retryAlternateQualities: Boolean = true,
        /** 聚合换源已用尽整轮预算，不再重复相同的在线查找。 */
        val exhaustedAggregateRace: Boolean = false,
        val candidateTimedOut: Boolean = false,
        /** 仅供当前点播的错版重试去重，不跨歌曲、脚本或后续手动操作。 */
        val triedVersions: Set<Pair<MusicPlatform, String>> = emptySet()
    ) : Resolution
}

/** 只返回可用资源。播放意图、重试次数、跳曲与引擎提交由会话决定。 */
internal class TrackResolver(
    private val urls: PlayUrlResolver,
    private val cache: AudioCacheManager?,
    private val prober: AudioDurationProber?,
    provider: TrackSourceFallbackProvider?,
    scores: PlatformPriorityTracker,
    enabled: () -> Boolean = { true },
    private val invalidateUrl: (Track) -> Unit = {},
    private val autoSwitchMode: () -> AutoSwitchSourceMode = {
        if (runCatching(enabled).getOrDefault(false)) AutoSwitchSourceMode.PLAYABLE_FIRST
        else AutoSwitchSourceMode.DISABLED
    },
    private val networkStatus: StateFlow<NetworkStatus>? = null,
    private val scriptGeneration: () -> Long? = { null },
    private val ensureScriptReady: suspend () -> Boolean = { true },
    private val cachedTrackMatchScore: (Track, Track) -> Int = { _, _ -> -1 },
    private val isAggregateScript: () -> Boolean = { false },
    private val localUriReadable: (suspend (Track) -> Boolean)? = null,
    private val logger: AppLogger = NoOpAppLogger,
    private val timingPolicy: TrackResolveTimingPolicy = TrackResolveTimingPolicy()
) {
    val plugin = AutoSwitchPlugin(provider, scores) { autoSwitchMode() != AutoSwitchSourceMode.DISABLED }
    private val mismatch = Resolution.Failed(AppError.PlaybackError("音频时长与原曲相差至少 30 秒"), FailureKind.MISMATCH)
    private val unknown = Resolution.Failed(AppError.PlaybackError("无法确认音频时长"), FailureKind.UNKNOWN_DURATION)

    private suspend fun <T> attempt(block: suspend () -> T?): T? = try {
        block()
    } catch (_: Exception) {
        // 单路脚本可能自行取消，父任务被取消则必须继续传播。
        currentCoroutineContext().ensureActive()
        null
    }

    private suspend fun duration(read: suspend () -> Long?): Long? {
        repeat(2) {
            val value = attempt(read)
            if (value != null && value > 0) return value
        }
        return null
    }

    private suspend fun ensureScriptReadyForOnline(
        onLoadingStatus: (String) -> Unit,
        onScriptReadyGeneration: (Long?) -> Unit
    ) {
        if (scriptGeneration() == null) {
            onLoadingStatus(LOADING_SCRIPT_STATUS)
            try {
                ensureScriptReady()
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (_: Exception) {
                // 脚本初始化失败不阻断后续错误归因（由 PlayUrlResolver 返回 ScriptInitFailed）
            }
            currentCoroutineContext().ensureActive()
        }
        onScriptReadyGeneration(scriptGeneration())
        onLoadingStatus(LOADING_TRACK_STATUS)
    }

    suspend fun resolve(
        original: Track, quality: AudioQuality, auto: Boolean,
        selected: Track = original, onlineOnly: Boolean = false, alternativesOnly: Boolean = false,
        position: () -> Long = { 0L },
        excludedPlatforms: Set<MusicPlatform> = emptySet(),
        strictQualityCandidates: List<AudioQuality>? = null,
        allowQualityFallback: Boolean = true,
        preferExactCacheQuality: Boolean = false,
        onLoadingStatus: (String) -> Unit = {},
        onScriptReadyGeneration: (Long?) -> Unit = {},
        triedVersions: Set<Pair<MusicPlatform, String>> = emptySet()
    ): Resolution {
        if (strictQualityCandidates != null) {
            return resolveStrictCandidates(
                original, selected, strictQualityCandidates, onlineOnly, position,
                onLoadingStatus, onScriptReadyGeneration
            )
        }
        // 本地曲目直通分支：跳过脚本初始化、在线网络检查、跨平台换源与试听探测。
        val targetLocalTrack = when {
            selected.isLocalTrack -> selected
            original.isLocalTrack -> original
            else -> null
        }
        if (targetLocalTrack != null) {
            return resolveLocalTrack(targetLocalTrack)
        }
        val mode = runCatching(autoSwitchMode).getOrDefault(AutoSwitchSourceMode.DISABLED)
        // 临时降级后的重试仍可换源，但不能通过缓存或脚本的双向回退再次升至无损。
        val qualityFirst = allowQualityFallback && auto && mode == AutoSwitchSourceMode.QUALITY_FIRST
        // 除手动升音质等精确匹配场景外，只要本地存在任意完整有效缓存即优先秒播。
        val logFields = playbackLogFields()
        val resolveStartMark = TimeSource.Monotonic.markNow()
        fun logResolveSummary(res: Resolution) {
            val elapsedMs = resolveStartMark.elapsedNow().inWholeMilliseconds
            val aggregateNow = runCatching(isAggregateScript).getOrDefault(false)
            when (res) {
                is Resolution.Ready -> {
                    val targetType = when (res.target) {
                        is EnginePlayTarget.Cached -> "CACHED"
                        is EnginePlayTarget.Stream -> "STREAM"
                    }
                    val actualQuality = when (res.target) {
                        is EnginePlayTarget.Cached -> res.target.quality.lxKey
                        is EnginePlayTarget.Stream -> res.target.resolvedUrl.quality.lxKey
                    }
                    val switched = res.track.platform != original.platform || res.track.id != original.id
                    logger.playback(
                        PERF_TAG,
                        "[PlaybackPerf] event=RESOLVE_SUMMARY $logFields platform=${original.platform.id} srcPlatform=${res.track.platform.id} " +
                            "switched=$switched reqQuality=${quality.lxKey} actualQuality=$actualQuality targetType=$targetType " +
                            "durationVerified=${res.durationVerified} aggregate=$aggregateNow ms=$elapsedMs outcome=READY errorKind=NONE"
                    )
                }
                is Resolution.Failed -> {
                    logger.playback(
                        PERF_TAG,
                        "[PlaybackPerf] event=RESOLVE_SUMMARY $logFields platform=${original.platform.id} srcPlatform=none " +
                            "switched=false reqQuality=${quality.lxKey} actualQuality=none targetType=NONE " +
                            "durationVerified=false aggregate=$aggregateNow ms=$elapsedMs outcome=FAILED errorKind=${res.kind.name}"
                    )
                }
            }
        }
        val primaryCacheQualities = if (!allowQualityFallback || preferExactCacheQuality) {
            listOf(quality)
        } else {
            quality.fallbackOrder()
        }
        val l1Mark = TimeSource.Monotonic.markNow()
        val checked = if (!onlineOnly && !alternativesOnly && selected.platform !in excludedPlatforms && cache != null) {
            var rejection: Resolution.Failed? = null
            withTimeoutOrNull(2_000L) {
                checkCache(cache, selected, original, primaryCacheQualities, position) { rejection = it }
            } ?: rejection ?: unknown
        } else null
        val l1Ms = l1Mark.elapsedNow().inWholeMilliseconds
        if (checked is Resolution.Ready) {
            val hitQ = (checked.target as? EnginePlayTarget.Cached)?.quality?.lxKey ?: quality.lxKey
            logger.playback(
                PERF_TAG,
                "[PlaybackPerf] event=CACHE_CHECK $logFields layer=L1_LOCAL platform=${original.platform.id} " +
                    "srcPlatform=${checked.track.platform.id} quality=$hitQ score=-1 ms=$l1Ms"
            )
            logResolveSummary(checked)
            return checked
        }

        // 第 2 & 3 层：允许自动换源且非手动指定源/手动升音质时，前置匹配其他平台的本地完整缓存（优先换源记忆，其次同曲打分）。
        if (auto && !onlineOnly && !alternativesOnly && !preferExactCacheQuality &&
            cache != null && mode != AutoSwitchSourceMode.DISABLED
        ) {
            val crossMark = TimeSource.Monotonic.markNow()
            var crossLayer = "MISS"
            var crossScore = -1
            val crossCached = withTimeoutOrNull(1_000L) {
                checkCrossPlatformCache(cache, original, selected, quality, position, excludedPlatforms) { layer, score ->
                    crossLayer = layer
                    crossScore = score
                }
            }
            val crossMs = crossMark.elapsedNow().inWholeMilliseconds
            if (crossCached is Resolution.Ready) {
                val hitQ = (crossCached.target as? EnginePlayTarget.Cached)?.quality?.lxKey ?: quality.lxKey
                logger.playback(
                    PERF_TAG,
                    "[PlaybackPerf] event=CACHE_CHECK $logFields layer=$crossLayer platform=${original.platform.id} " +
                        "srcPlatform=${crossCached.track.platform.id} quality=$hitQ score=$crossScore ms=$crossMs"
                )
                logResolveSummary(crossCached)
                return crossCached
            }
        }
        if (!onlineOnly && !alternativesOnly && cache != null) {
            logger.playback(
                PERF_TAG,
                "[PlaybackPerf] event=CACHE_CHECK $logFields layer=MISS platform=${original.platform.id} srcPlatform=none quality=${quality.lxKey} score=-1 ms=$l1Ms"
            )
        }

        // 明确离线时：若此前仅检查了精确音质缓存而未命中，仍尝试其他本地完整缓存；全部未命中则直接短路返回。
        if (networkStatus?.value?.isOffline == true) {
            if (preferExactCacheQuality && !onlineOnly && !alternativesOnly && selected.platform !in excludedPlatforms && cache != null) {
                val fallbackCacheQualities = quality.fallbackOrder().filterNot { it == quality }
                if (fallbackCacheQualities.isNotEmpty()) {
                    val fallbackCached = withTimeoutOrNull(1_500L) {
                        checkCache(cache, selected, original, fallbackCacheQualities, position) {}
                    }
                    if (fallbackCached is Resolution.Ready) return fallbackCached
                }
            }
            return Resolution.Failed(
                AppError.Network(OFFLINE_PLAYBACK_MESSAGE),
                FailureKind.NETWORK_OFFLINE
            )
        }

        val result = if (qualityFirst) {
            // 音质优先：第一阶段跨平台严格查找偏好音质（不因曲目缺高音质惩罚平台健康分）；若全部不可用，第二阶段再允许双向音质回退兜底。
            ensureScriptReadyForOnline(onLoadingStatus, onScriptReadyGeneration)
            val strictResult = withTimeoutOrNull(12_000L) {
                race(original, selected, quality, auto = true, alternativesOnly, onlineOnly, position,
                    allowFallback = false, excludedPlatforms = excludedPlatforms, recordFailuresOnMiss = false)
            } ?: Resolution.Failed(AppError.Timeout("查找音频超时"), FailureKind.GLOBAL)
            if (strictResult is Resolution.Ready ||
                (strictResult is Resolution.Failed && strictResult.kind == FailureKind.MAINTENANCE)
            ) {
                strictResult
            } else {
                val fallbackCacheQualities = if (preferExactCacheQuality) {
                    quality.fallbackOrder().filterNot { it == quality }
                } else {
                    emptyList()
                }
                val fallbackCached = if (!onlineOnly && !alternativesOnly && selected.platform !in excludedPlatforms &&
                    cache != null && fallbackCacheQualities.isNotEmpty()
                ) {
                    withTimeoutOrNull(1_500L) {
                        checkCache(cache, selected, original, fallbackCacheQualities, position) {}
                    }
                } else null
                if (fallbackCached is Resolution.Ready) {
                    fallbackCached
                } else {
                    logger.playback(
                        PERF_TAG,
                        "[PlaybackPerf] event=RACE_STAGE $logFields stage=QUALITY_FIRST_FALLBACK platform=${original.platform.id} reqQuality=${quality.lxKey} ms=${resolveStartMark.elapsedNow().inWholeMilliseconds}"
                    )
                    val fallbackResult = withTimeoutOrNull(12_000L) {
                        race(original, selected, quality, auto = true, alternativesOnly, onlineOnly, position,
                            allowFallback = true, excludedPlatforms = excludedPlatforms)
                    } ?: Resolution.Failed(AppError.Timeout("查找音频超时"), FailureKind.GLOBAL)
                    val strictFailed = strictResult as? Resolution.Failed
                    if (fallbackResult is Resolution.Failed && strictFailed != null && fallbackResult.kind < strictFailed.kind) {
                        strictFailed
                    } else {
                        fallbackResult
                    }
                }
            }
        } else {
            ensureScriptReadyForOnline(onLoadingStatus, onScriptReadyGeneration)
            val adaptiveRace = mode == AutoSwitchSourceMode.PLAYABLE_FIRST && auto &&
                allowQualityFallback && !preferExactCacheQuality && runCatching(isAggregateScript).getOrDefault(false)
            // 聚合竞速保留完整的 23 秒候选窗口，外层额外留出结算和取消子任务的时间。
            val hardLimit = RACE_DEADLINE_MS + if (adaptiveRace) 500L else 0L
            withTimeoutOrNull(hardLimit) {
                race(original, selected, quality, auto, alternativesOnly, onlineOnly, position,
                    allowFallback = allowQualityFallback, excludedPlatforms = excludedPlatforms,
                    adaptiveRace = adaptiveRace,
                    triedVersions = if (adaptiveRace) triedVersions else emptySet())
            } ?: Resolution.Failed(
                AppError.Timeout("查找音频超时"), FailureKind.GLOBAL, exhaustedAggregateRace = adaptiveRace
            )
        }
        val rejected = checked as? Resolution.Failed
        val merged = if (result is Resolution.Failed && rejected != null && result.kind < rejected.kind) rejected else result
        return refineFailureWithNetwork(merged).also(::logResolveSummary)
    }

    /**
     * 弱网临时降低音质专用解析路径：按 [candidates]（由低到高）先查本地完整缓存，
     * 再依次严格请求更低音质并做试听/失效校验；全部不可用返回失败由控制器无损回滚。
     */
    private suspend fun resolveStrictCandidates(
        original: Track,
        selected: Track,
        candidates: List<AudioQuality>,
        onlineOnly: Boolean,
        position: () -> Long,
        onLoadingStatus: (String) -> Unit,
        onScriptReadyGeneration: (Long?) -> Unit
    ): Resolution {
        val distinct = candidates.distinct()
        if (distinct.isEmpty()) {
            return Resolution.Failed(AppError.PlaybackError("暂无可用的更低音质"))
        }
        if (!onlineOnly && cache != null) {
            val cached = withTimeoutOrNull(1_500L) {
                checkCache(cache, selected, original, distinct, position) {}
            }
            if (cached is Resolution.Ready) return cached
        }
        if (networkStatus?.value?.isOffline == true) {
            return Resolution.Failed(AppError.Network(OFFLINE_PLAYBACK_MESSAGE), FailureKind.NETWORK_OFFLINE)
        }
        ensureScriptReadyForOnline(onLoadingStatus, onScriptReadyGeneration)
        val available = selected.availableQualities.toSet()
        val ordered = if (available.isNotEmpty()) {
            distinct.filter { it in available }.ifEmpty { distinct }
        } else {
            distinct
        }
        var unverifiedFallback: Resolution.Ready? = null
        val startMark = TimeSource.Monotonic.markNow()
        val totalBudgetMs = 10_000L
        for (q in ordered) {
            val remaining = totalBudgetMs - startMark.elapsedNow().inWholeMilliseconds
            if (remaining < MIN_ALTERNATE_QUALITY_BUDGET_MS) break
            val stepTimeout = remaining.coerceAtMost(ALTERNATE_QUALITY_STEP_TIMEOUT_MS)
            val res = withTimeoutOrNull(stepTimeout) {
                urls.resolve(selected, q, allowFallback = false)
            } ?: continue
            when (res) {
                is AppResult.Failure -> {
                    if (res.error.isSourceMaintenance()) {
                        return Resolution.Failed(res.error, FailureKind.MAINTENANCE)
                    }
                }
                is AppResult.Success -> {
                    if (res.data.quality !in ordered) continue
                    val checked = validateStreamUrl(original, selected, res.data)
                    if (checked is Resolution.Ready) {
                        val latest = position()
                        if (checked.duration != null && latest >= checked.duration) continue
                        if (checked.durationVerified) return checked
                        if (unverifiedFallback == null) unverifiedFallback = checked
                    }
                }
            }
        }
        return unverifiedFallback ?: Resolution.Failed(AppError.PlaybackError("暂无可用的更低音质"))
    }

    /** 解析失败后结合当前网络可用性细化错误归因（仅在失败路径生效，不硬拦截已连接但未验证的正常请求）。 */
    private fun refineFailureWithNetwork(resolution: Resolution): Resolution {
        if (resolution !is Resolution.Failed) return resolution
        if (resolution.kind == FailureKind.MAINTENANCE ||
            resolution.kind == FailureKind.MISMATCH ||
            resolution.kind == FailureKind.COOLDOWN
        ) return resolution
        val status = networkStatus?.value ?: return resolution
        return when (status.availability) {
            NetworkAvailability.OFFLINE -> Resolution.Failed(
                AppError.Network(OFFLINE_PLAYBACK_MESSAGE, cause = resolution.error.cause),
                FailureKind.NETWORK_OFFLINE
            )
            NetworkAvailability.CAPTIVE_PORTAL -> {
                if (resolution.error is AppError.Network ||
                    resolution.error is AppError.Timeout ||
                    (resolution.error is AppError.PlaybackError && resolution.kind != FailureKind.UNKNOWN_DURATION)
                ) {
                    Resolution.Failed(
                        AppError.Network(CAPTIVE_PORTAL_PLAYBACK_MESSAGE, cause = resolution.error.cause),
                        FailureKind.GLOBAL
                    )
                } else {
                    resolution
                }
            }
            NetworkAvailability.NO_INTERNET -> {
                if (resolution.error is AppError.Network || resolution.error is AppError.Timeout) {
                    Resolution.Failed(
                        AppError.Network(NO_INTERNET_PLAYBACK_MESSAGE, cause = resolution.error.cause),
                        FailureKind.GLOBAL
                    )
                } else {
                    resolution
                }
            }
            NetworkAvailability.ONLINE -> resolution
        }
    }

    private suspend fun checkCache(
        cache: AudioCacheManager, selected: Track, original: Track, qualities: List<AudioQuality>,
        position: () -> Long, onMismatch: (Resolution.Failed) -> Unit
    ): Resolution {
        var rejected: Resolution.Failed? = null
        for (q in qualities.distinct()) {
            val id = selected.id
            val platform = selected.platform.id
            if (attempt { cache.isTrackFullyCached(id, platform, q.lxKey) } != true) continue
            val measured = duration { cache.cachedDurationMs(id, platform, q.lxKey) }
            if (measured == null) {
                if (rejected == null) rejected = unknown
                continue
            }
            if (TrialClipDetector.isTrialClip(measured, original.durationMs)) {
                rejected = mismatch
                onMismatch(mismatch)
                // 只有已实测不合格才移除，防止同键在线播放读回旧文件。
                attempt { cache.evictTrackCache(id, platform, q.lxKey) }
                continue
            }
            if (position() >= measured) {
                if (rejected == null) rejected = unknown
                continue
            }
            return Resolution.Ready(selected, EnginePlayTarget.Cached(q), measured, durationVerified = true)
        }
        return rejected ?: Resolution.Failed(AppError.PlaybackError("无完整缓存"))
    }

    private data class RankedCachedCandidate(
        val entry: CachedAudioEntry,
        val isOriginMatch: Boolean,
        val score: Int
    )

    private suspend fun checkCrossPlatformCache(
        cache: AudioCacheManager,
        original: Track,
        selected: Track,
        quality: AudioQuality,
        position: () -> Long,
        excludedPlatforms: Set<MusicPlatform>,
        onHitLayer: (String, Int) -> Unit = { _, _ -> }
    ): Resolution.Ready? {
        val entries = attempt { cache.listCompleteCachedEntries() }.orEmpty()
        if (entries.isEmpty()) return null
        val originKey = "${original.platform.id}:${original.id}"
        val qualityOrder = quality.fallbackOrder()
        val ranked = entries.mapNotNull { entry ->
            val candidate = entry.track
            if (candidate.platform in excludedPlatforms) return@mapNotNull null
            if (candidate.id == selected.id && candidate.platform == selected.platform) return@mapNotNull null
            val isOriginMatch = originKey in entry.originTrackKeys
            val score = if (isOriginMatch) {
                Int.MAX_VALUE
            } else {
                runCatching { cachedTrackMatchScore(original, candidate) }.getOrDefault(-1)
            }
            if (!isOriginMatch && score < MIN_CACHED_CROSS_PLATFORM_MATCH_SCORE) return@mapNotNull null
            RankedCachedCandidate(entry, isOriginMatch, score)
        }.sortedWith(
            compareByDescending<RankedCachedCandidate> { it.isOriginMatch }
                .thenBy {
                    val idx = qualityOrder.indexOf(it.entry.quality)
                    if (idx >= 0) idx else Int.MAX_VALUE
                }
                .thenByDescending { it.score }
        )
        for (item in ranked) {
            val entry = item.entry
            val measured = entry.durationMs?.takeIf { it > 0L }
                ?: duration { cache.cachedDurationMs(entry.track.id, entry.track.platform.id, entry.quality.lxKey) }
                ?: continue
            if (TrialClipDetector.isTrialClip(measured, original.durationMs)) continue
            if (position() >= measured) continue
            onHitLayer(if (item.isOriginMatch) "L2_ORIGIN_MEM" else "L3_CROSS_MATCH", item.score)
            return Resolution.Ready(entry.track, EnginePlayTarget.Cached(entry.quality), measured, durationVerified = true)
        }
        return null
    }

    private suspend fun validateStreamUrl(original: Track, candidate: Track, url: ResolvedMusicUrl): Resolution {
        if (url.url.isBlank()) return Resolution.Failed(AppError.PlaybackError("播放链接为空"))
        val probeMark = TimeSource.Monotonic.markNow()
        val probe = prober?.let {
            withTimeoutOrNull(STREAM_PROBE_TIMEOUT_MS) {
                attempt { it.probeStream(url.url, url.headers, url.quality, original.durationMs) }
            } ?: StreamProbeResult.Unknown
        } ?: return Resolution.Ready(
            candidate,
            EnginePlayTarget.Stream(url),
            duration = null,
            durationVerified = true
        )
        val probeMs = probeMark.elapsedNow().inWholeMilliseconds
        val outcomeLabel = when (probe) {
            is StreamProbeResult.Duration -> {
                val isTrial = TrialClipDetector.isTrialClip(probe.durationMs, original.durationMs)
                if (isTrial) "TRIAL" else "DURATION"
            }
            is StreamProbeResult.SuspectedTrial -> "TRIAL"
            is StreamProbeResult.Invalid -> "INVALID"
            StreamProbeResult.Unknown -> "UNKNOWN"
        }
        val sourceLabel = when (probe) {
            is StreamProbeResult.Duration -> if (probe.fromHeader) "HEADER" else "MMR"
            is StreamProbeResult.Invalid, is StreamProbeResult.SuspectedTrial -> "PREFLIGHT"
            StreamProbeResult.Unknown -> "MMR"
        }
        logger.playback(
            PERF_TAG,
            "[PlaybackPerf] event=PROBE ${playbackLogFields()} platform=${candidate.platform.id} quality=${url.quality.lxKey} ms=$probeMs outcome=$outcomeLabel source=$sourceLabel"
        )

        return when (probe) {
            is StreamProbeResult.Duration -> {
                if (TrialClipDetector.isTrialClip(probe.durationMs, original.durationMs)) {
                    if (probe.durationMs > MAX_TRIAL_ALT_QUALITY_DURATION_MS) {
                        mismatch.copy(retryAlternateQualities = false)
                    } else {
                        mismatch
                    }
                } else {
                    // 实测时长合格（含无标称时长但实测 > 32s）均归为 L1 确定合格。
                    Resolution.Ready(candidate, EnginePlayTarget.Stream(url), probe.durationMs, durationVerified = true)
                }
            }
            is StreamProbeResult.SuspectedTrial -> mismatch
            is StreamProbeResult.Invalid -> Resolution.Failed(
                AppError.PlaybackError(probe.reason),
                FailureKind.UNAVAILABLE
            )
            StreamProbeResult.Unknown -> Resolution.Ready(
                candidate,
                EnginePlayTarget.Stream(url),
                duration = null,
                durationVerified = false
            )
        }
    }

    private fun buildAlternateQualities(
        preferred: AudioQuality,
        firstQuality: AudioQuality,
        candidate: Track,
        isTrialMismatch: Boolean
    ): List<AudioQuality> {
        // firstQuality != preferred 说明在 allowFallback 下 preferred 已先失败，无需重复请求。
        val alreadyTried = if (firstQuality != preferred) setOf(firstQuality, preferred) else setOf(firstQuality)
        val baseOrder = if (
            isTrialMismatch &&
            (firstQuality == AudioQuality.STANDARD_128K || firstQuality == AudioQuality.HIGH_320K)
        ) {
            // 有损音质命中 30 秒试听时，优先向上跨档尝试无损/Hi-Res，再补试剩余未试音质。
            listOf(
                AudioQuality.FLAC,
                AudioQuality.FLAC_24BIT,
                AudioQuality.HIGH_320K,
                AudioQuality.STANDARD_128K
            )
        } else {
            preferred.fallbackOrder()
        }.filterNot { it in alreadyTried }

        val available = candidate.availableQualities.toSet()
        if (available.isEmpty()) return baseOrder
        return baseOrder.filter { it in available }.ifEmpty { baseOrder }
    }

    private suspend fun online(
        original: Track,
        candidate: Track,
        quality: AudioQuality,
        timeout: Long,
        allowFallback: Boolean,
        onSlowLookup: ((Job) -> Unit)?
    ): Resolution {
        val startMark = TimeSource.Monotonic.markNow()
        val totalBudgetMs = timeout + STREAM_PROBE_TIMEOUT_MS
        fun remainingBudgetMs(): Long = totalBudgetMs - startMark.elapsedNow().inWholeMilliseconds

        val first = when (val result = withTimeoutOrNull(timeout) {
            // 只标记直链查找本身，进入预检或试听回退后该 Job 已结束，不能据此提前取消。
            val lookup = coroutineContext[Job]
            val timer = if (onSlowLookup != null && lookup != null) launch {
                delay(STALLED_LOOKUP_MS)
                onSlowLookup(lookup)
            } else null
            try {
                urls.resolve(candidate, quality, allowFallback)
            } finally {
                timer?.cancel()
            }
        }
            ?: return Resolution.Failed(AppError.Timeout("解析超时"), candidateTimedOut = true)) {
            is AppResult.Failure -> {
                val e = result.error
                if (e.isSourceMaintenance()) return Resolution.Failed(e, FailureKind.MAINTENANCE)
                if (e.isSourceCooldown()) return Resolution.Failed(e, FailureKind.COOLDOWN)
                val global = e is AppError.ScriptInitFailed || e is AppError.Network && e.statusCode == null
                return Resolution.Failed(e, if (global) FailureKind.GLOBAL else FailureKind.UNAVAILABLE)
            }
            is AppResult.Success -> result.data
        }
        if (!allowFallback && first.quality != quality) {
            return Resolution.Failed(AppError.PlaybackError("返回音质与指定档位不符"), FailureKind.UNAVAILABLE)
        }
        val firstChecked = validateStreamUrl(original, candidate, first)
        val shouldTryAlternateQualities = allowFallback &&
            firstChecked is Resolution.Failed &&
            firstChecked.retryAlternateQualities &&
            (firstChecked.kind == FailureKind.MISMATCH || firstChecked.kind == FailureKind.UNAVAILABLE)
        if (!shouldTryAlternateQualities) {
            return firstChecked
        }
        // 拿到 30 秒试听片段或单档直链失效时，在剩余总预算内尝试其他可用音质（有损试听优先跳试无损/Hi-Res）。
        var unverifiedFallback: Resolution.Ready? = null
        val alternateQualities = buildAlternateQualities(
            preferred = quality,
            firstQuality = first.quality,
            candidate = candidate,
            isTrialMismatch = firstChecked.kind == FailureKind.MISMATCH
        )
        for (altQuality in alternateQualities) {
            val remaining = remainingBudgetMs()
            if (remaining < MIN_ALTERNATE_QUALITY_BUDGET_MS) break
            logger.playback(
                PERF_TAG,
                "[PlaybackPerf] event=RACE_STAGE ${playbackLogFields()} stage=ALT_QUALITY platform=${candidate.platform.id} from=${first.quality.lxKey} to=${altQuality.lxKey} reason=${firstChecked.kind.name}"
            )
            val stepTimeout = remaining.coerceAtMost(ALTERNATE_QUALITY_STEP_TIMEOUT_MS)
            val altResult = withTimeoutOrNull(stepTimeout) {
                urls.resolve(candidate, altQuality, allowFallback = false)
            } ?: continue
            when (altResult) {
                is AppResult.Failure -> {
                    if (altResult.error.isSourceMaintenance()) {
                        return Resolution.Failed(altResult.error, FailureKind.MAINTENANCE)
                    }
                    if (altResult.error.isSourceCooldown()) {
                        return Resolution.Failed(altResult.error, FailureKind.COOLDOWN)
                    }
                }
                is AppResult.Success -> {
                    if (altResult.data.url == first.url) continue
                    val altChecked = validateStreamUrl(original, candidate, altResult.data)
                    if (altChecked is Resolution.Ready) {
                        if (altChecked.durationVerified) return altChecked
                        if (unverifiedFallback == null) unverifiedFallback = altChecked
                    }
                }
            }
        }
        return unverifiedFallback ?: firstChecked
    }

    private sealed interface Reply {
        data class Enabled(val owner: AutoSwitchPlugin.Round) : Reply
        data class PreSearchElapsed(val owner: AutoSwitchPlugin.Round) : Reply
        data class PrimaryGraceElapsed(val owner: AutoSwitchPlugin.Round) : Reply
        data class EarlyAlternative(val owner: AutoSwitchPlugin.Round) : Reply
        data object UnverifiedDeadline : Reply
        data object AggregateDeadline : Reply
        data object ReviewBudget : Reply
        data class ReleaseDuplicate(val platform: MusicPlatform, val owner: AutoSwitchPlugin.Round) : Reply
        data class StalledLookup(val lookup: Job, val platform: MusicPlatform) : Reply
        data class SlowAlternative(val owner: AutoSwitchPlugin.Round, val attempt: Job) : Reply
        data class CachedCandidates(val tracks: List<Track>, val owner: AutoSwitchPlugin.Round) : Reply
        data class Candidates(val tracks: List<Track>, val owner: AutoSwitchPlugin.Round, val failed: MusicPlatform? = null) : Reply
        data class Completed(
            val platform: MusicPlatform,
            val trackId: String,
            val result: Resolution?,
            val owner: AutoSwitchPlugin.Round?,
            val isPrimary: Boolean
        ) : Reply
    }

    private data class QueuedCandidate(
        val track: Track,
        val owner: AutoSwitchPlugin.Round,
        val rankInPlatform: Int,
        val isOriginalPlatform: Boolean,
        val arrivalOrder: Int,
        val isCached: Boolean = false
    )

    private data class UnverifiedCandidate(
        val ready: Resolution.Ready,
        val platform: MusicPlatform,
        val owner: AutoSwitchPlugin.Round?,
        val isPrimary: Boolean,
        val order: Int
    )

    private suspend fun race(
        original: Track, selected: Track, quality: AudioQuality, auto: Boolean, alternativesOnly: Boolean,
        refresh: Boolean, position: () -> Long, allowFallback: Boolean,
        excludedPlatforms: Set<MusicPlatform> = emptySet(),
        recordFailuresOnMiss: Boolean = true,
        adaptiveRace: Boolean = false,
        triedVersions: Set<Pair<MusicPlatform, String>> = emptySet()
    ): Resolution = coroutineScope {
        var round = if (auto) plugin.begin() else null
        val initial = round
        val replies = Channel<Reply>(Channel.UNLIMITED)
        val jobs = mutableListOf<Job>()
        val failed = mutableSetOf<MusicPlatform>()
        val activeResolveCounts = mutableMapOf<MusicPlatform, Int>()
        var failure = Resolution.Failed(AppError.PlaybackError("没有可播放的资源"))
        var pending = 0
        var cachedLookupRound: AutoSwitchPlugin.Round? = null
        var cachedLookupCompletedRound: AutoSwitchPlugin.Round? = null
        var searchedRound: AutoSwitchPlugin.Round? = null
        var preSearchJob: Job? = null
        var primaryGraceJob: Job? = null
        var unverifiedDeadlineJob: Job? = null
        var resolveGateOpen = false
        var earlyAlternativeAllowed = false
        var activeAlternativeResolves = 0
        var attemptedAlternatives = 0
        var candidateArrivalOrder = 0
        var unverifiedOrder = 0
        val requiredQuality: AudioQuality? = if (!allowFallback) quality else null
        fun isAggregateNow(): Boolean = runCatching(isAggregateScript).getOrDefault(false)
        val pendingCandidates = mutableListOf<QueuedCandidate>()
        val queuedTrackKeys = mutableSetOf<Pair<MusicPlatform, String>>()
        val platformRankCounters = mutableMapOf<MusicPlatform, Int>()
        val unverifiedPool = mutableListOf<UnverifiedCandidate>()
        val blockedPlatforms = mutableSetOf<MusicPlatform>()
        val slowAlternatives = mutableListOf<Reply.SlowAlternative>()
        val timedOutPlatforms = mutableSetOf<MusicPlatform>()
        val exhaustedVersions = mutableSetOf<Pair<MusicPlatform, String>>()
        val emptyVersions = mutableSetOf<Pair<MusicPlatform, String>>()
        val deferredDuplicates = mutableSetOf<MusicPlatform>()
        val stalled = mutableListOf<Reply.StalledLookup>()
        var budgetReviewDue = false
        var primaryActive = false
        var cooldownTriggered = false
        fun repeatedMiss(platform: MusicPlatform) = emptyVersions.count { it.first == platform } >= 2
        val logFields = playbackLogFields()
        val raceStartMark = TimeSource.Monotonic.markNow()

        fun blockPlatform(platform: MusicPlatform) {
            if (blockedPlatforms.add(platform)) {
                pendingCandidates.removeAll { it.track.platform == platform }
                logger.playback(
                    PERF_TAG,
                    "[PlaybackPerf] event=RACE_STAGE $logFields stage=BLOCK_PLATFORM platform=${platform.id} aggregate=${isAggregateNow()}"
                )
            }
        }

        fun commitRoundScore(winner: MusicPlatform? = null, unverifiedWinner: MusicPlatform? = null) {
            val activeRound = round ?: return
            if (!recordFailuresOnMiss) {
                if (winner != null) activeRound.finish(emptySet(), winner)
                return
            }
            // 网络中断或处于无外网/需认证态且本轮无胜出时，不因环境断网惩罚音源平台健康分。
            if (winner == null && unverifiedWinner == null && networkStatus?.value?.hasConnectivityIssue == true) {
                return
            }
            // 仅对“本轮无胜出/放行，且已无在途或待试候选”的平台记失败分，避免误伤多版本同平台或 L2 放行平台。
            val unfinishedPlatforms = buildSet {
                activeResolveCounts.forEach { (platform, count) -> if (count > 0) add(platform) }
                pendingCandidates.forEach { add(it.track.platform) }
                if (winner != null) add(winner)
                if (unverifiedWinner != null) add(unverifiedWinner)
            }
            val effectiveFailed = failed - unfinishedPlatforms
            activeRound.finish(effectiveFailed, winner)
        }

        fun startResolve(track: Track, owner: AutoSwitchPlugin.Round? = null, isPrimary: Boolean = false) {
            pending++
            logger.playback(PERF_TAG, "[PlaybackPerf] event=CANDIDATE_START $logFields platform=${track.platform.id} " +
                "primary=$isPrimary elapsedMs=${raceStartMark.elapsedNow().inWholeMilliseconds}")
            activeResolveCounts[track.platform] = (activeResolveCounts[track.platform] ?: 0) + 1
            if (isPrimary) {
                primaryActive = true
            } else {
                activeAlternativeResolves++
            }
            val job = launch {
                var result: Resolution? = null
                try {
                    result = attempt {
                        if (!isPrimary && !refresh && cache != null) {
                            val cached = withTimeoutOrNull(1_000L) {
                                checkCache(cache, track, original, quality.fallbackOrder(), position) {}
                            }
                            if (cached is Resolution.Ready) return@attempt cached
                        }
                        if (refresh) invalidateUrl(track)
                        val resolveTimeout = if (round != null) ALTERNATIVE_RESOLVE_TIMEOUT_MS else SINGLE_RESOLVE_TIMEOUT_MS
                        val watch: ((Job) -> Unit)? = if (adaptiveRace && owner != null) {
                            { lookup -> replies.trySend(Reply.StalledLookup(lookup, track.platform)) }
                        } else null
                        online(original, track, quality, resolveTimeout, allowFallback, watch)
                    }
                } finally {
                    // finally 保证无论正常完成还是取消均有且仅有一次投递，杜绝 pending 双减竞态。
                    replies.trySend(Reply.Completed(track.platform, track.id, result, owner, isPrimary))
                }
            }
            jobs += job
            if (!isPrimary) {
                owner?.attach(job)
                // 快速失败仍串行轮转。只在同一备选持续无结果时允许异平台补位。
                if (adaptiveRace && owner != null && isAggregateNow()) {
                    val timer = launch {
                        delay(
                            if (owner.priority(track.platform) > 0) timingPolicy.trustedAlternativeMs
                            else timingPolicy.slowAlternativeMs
                        )
                        replies.trySend(Reply.SlowAlternative(owner, job))
                    }
                    jobs += timer
                    job.invokeOnCompletion { timer.cancel() }
                }
            }
        }

        val attemptedTracks = triedVersions.toMutableSet().apply { add(selected.platform to selected.id) }

        fun pumpCandidates() {
            if (!resolveGateOpen && (!earlyAlternativeAllowed || attemptedAlternatives > 0)) return
            val aggregateNow = isAggregateNow()
            val maxConcurrentAlternatives = when {
                !aggregateNow -> MAX_CONCURRENT_ALTERNATIVE_RESOLVES
                cooldownTriggered -> 1
                adaptiveRace && !primaryActive && unverifiedPool.isEmpty() -> 2
                else -> {
                    val slow = slowAlternatives.any { it.owner.valid && it.attempt.isActive }
                    if (slow && unverifiedPool.isEmpty()) 2 else 1
                }
            }
            val maxTotalConcurrent = if (aggregateNow && cooldownTriggered) {
                2
            } else {
                AGGREGATE_MAX_TOTAL_CONCURRENT_RESOLVES
            }
            val maxAttemptedCandidates = if (aggregateNow) {
                AGGREGATE_MAX_ATTEMPTED_CANDIDATES
            } else {
                MAX_ATTEMPTED_CANDIDATES
            }
            while (
                activeAlternativeResolves < maxConcurrentAlternatives &&
                (!aggregateNow || activeResolveCounts.values.sum() < maxTotalConcurrent) &&
                attemptedAlternatives < maxAttemptedCandidates &&
                pendingCandidates.isNotEmpty()
            ) {
                // 宽限期内仅放行有成功记录且领先主平台的异平台。聚合脚本同平台始终串行。
                val eligibleIndices = pendingCandidates.indices.filter { idx ->
                    val item = pendingCandidates[idx]
                    val platform = item.track.platform
                    val eligibleEarly = !resolveGateOpen && aggregateNow && platform != selected.platform &&
                        item.owner.priority(platform) > maxOf(0, item.owner.priority(selected.platform))
                    // 给在途异平台短暂的优先窗口，避免第三版一直等到其他慢源超时。
                    val deferDuplicate = platform in deferredDuplicates && activeResolveCounts.values.any { it > 0 } &&
                        !budgetReviewDue
                    !deferDuplicate && (resolveGateOpen || eligibleEarly) && platform !in blockedPlatforms &&
                        (!aggregateNow || (activeResolveCounts[platform] ?: 0) == 0)
                }
                // 负分平台保留兜底机会，但不因旧匹配记录抢占健康候选的首个名额。
                val bestIndex = eligibleIndices.minWithOrNull(
                    compareBy<Int> { repeatedMiss(pendingCandidates[it].track.platform) }
                        .thenBy { adaptiveRace && aggregateNow && pendingCandidates[it].rankInPlatform > 0 }
                        .thenBy {
                            val item = pendingCandidates[it]
                            adaptiveRace && aggregateNow && item.owner.priority(item.track.platform) < 0
                        }
                        .thenByDescending { pendingCandidates[it].isCached }
                        .thenBy { pendingCandidates[it].rankInPlatform }
                        .thenByDescending { pendingCandidates[it].owner.priority(pendingCandidates[it].track.platform) }
                        .thenByDescending { pendingCandidates[it].isOriginalPlatform }
                        .thenBy { pendingCandidates[it].arrivalOrder }
                ) ?: break
                val next = pendingCandidates.removeAt(bestIndex)
                if (!next.owner.valid) continue
                if (next.track.platform in excludedPlatforms || next.track.platform in blockedPlatforms) continue
                val key = next.track.platform to next.track.id
                if (attemptedTracks.add(key)) {
                    attemptedAlternatives++
                    startResolve(next.track, next.owner, isPrimary = false)
                    if (!resolveGateOpen) return
                }
            }
        }

        fun triggerSearch(owner: AutoSwitchPlugin.Round) {
            if (!owner.valid || searchedRound === owner) return
            searchedRound = owner
            preSearchJob?.cancel()
            preSearchJob = null
            val searches = runCatching { owner.searches(original, requiredQuality) }.getOrDefault(emptyList())
            for (search in searches) {
                if (search.platform != null && search.platform in excludedPlatforms) continue
                pending++
                val job = launch {
                    var reply: Reply = Reply.Candidates(emptyList(), owner)
                    try {
                        reply = when (val result = withTimeoutOrNull(SEARCH_CANDIDATE_TIMEOUT_MS) { search.query() }) {
                            null -> Reply.Candidates(emptyList(), owner, search.platform)
                            is CandidateSearchResult.Found -> Reply.Candidates(result.tracks, owner, null)
                            CandidateSearchResult.Failed -> Reply.Candidates(emptyList(), owner, search.platform)
                            CandidateSearchResult.Ignored -> Reply.Candidates(emptyList(), owner, null)
                        }
                    } catch (_: kotlinx.coroutines.CancellationException) {
                        currentCoroutineContext().ensureActive()
                    } catch (_: Exception) {
                        reply = Reply.Candidates(emptyList(), owner, search.platform)
                    } finally {
                        replies.trySend(reply)
                    }
                }
                jobs += job
                owner.attach(job)
            }
        }

        fun triggerCachedLookup(owner: AutoSwitchPlugin.Round) {
            if (!owner.valid || cachedLookupRound === owner) return
            cachedLookupRound = owner
            pending++
            val job = launch {
                var tracks: List<Track> = emptyList()
                try {
                    tracks = withTimeoutOrNull(CACHED_CANDIDATE_LOOKUP_TIMEOUT_MS) {
                        owner.cachedCandidates(original, requiredQuality)
                    }.orEmpty()
                } catch (_: kotlinx.coroutines.CancellationException) {
                    currentCoroutineContext().ensureActive()
                } catch (_: Exception) {
                    tracks = emptyList()
                } finally {
                    replies.trySend(Reply.CachedCandidates(tracks, owner))
                }
            }
            jobs += job
            owner.attach(job)
        }

        fun canFallbackSearch(): Boolean {
            val activeRound = round ?: return false
            return resolveGateOpen &&
                activeRound.valid &&
                cachedLookupCompletedRound === activeRound &&
                searchedRound !== activeRound
        }

        fun openResolveGate(owner: AutoSwitchPlugin.Round?) {
            primaryGraceJob?.cancel()
            primaryGraceJob = null
            resolveGateOpen = true
            if (owner != null) {
                if (cachedLookupRound !== owner) {
                    triggerCachedLookup(owner)
                } else if (cachedLookupCompletedRound === owner && pendingCandidates.isEmpty() && searchedRound !== owner) {
                    triggerSearch(owner)
                }
            }
            pumpCandidates()
        }

        fun schedulePreSearch(owner: AutoSwitchPlugin.Round) {
            preSearchJob?.cancel()
            preSearchJob = launch {
                delay(timingPolicy.preSearchDelayMs.coerceAtLeast(0L))
                replies.send(Reply.PreSearchElapsed(owner))
            }.also { job ->
                jobs += job
                owner.attach(job)
            }
        }

        fun schedulePrimaryGrace(owner: AutoSwitchPlugin.Round) {
            primaryGraceJob?.cancel()
            val graceMs = if (isAggregateNow()) {
                timingPolicy.aggregatePrimaryGraceMs.coerceAtLeast(0L)
            } else {
                timingPolicy.primaryGraceMs.coerceAtLeast(0L)
            }
            primaryGraceJob = launch {
                if (adaptiveRace && isAggregateNow()) {
                    val earlyMs = timingPolicy.earlyAlternativeMs.coerceIn(0L, graceMs)
                    delay(earlyMs)
                    replies.send(Reply.EarlyAlternative(owner))
                    delay((graceMs - earlyMs).coerceAtLeast(0L))
                } else delay(graceMs)
                replies.send(Reply.PrimaryGraceElapsed(owner))
            }.also { job ->
                jobs += job
                owner.attach(job)
            }
        }

        fun armUnverifiedDeadline() {
            if (unverifiedDeadlineJob != null) return
            unverifiedDeadlineJob = launch {
                delay(UNVERIFIED_FALLBACK_WAIT_MS)
                replies.send(Reply.UnverifiedDeadline)
            }.also { jobs += it }
        }

        fun pickBestUnverified(): Resolution.Ready? {
            val best = unverifiedPool
                .filter { it.owner == null || it.owner.valid }
                .minWithOrNull(
                    compareByDescending<UnverifiedCandidate> { it.isPrimary }
                        .thenByDescending { round?.priority(it.platform) ?: 0 }
                        .thenBy { it.order }
                ) ?: return null
            val owner = best.owner
            return if (owner == null) best.ready else best.ready.copy(eligible = { owner.valid })
        }

        val primaryExcluded = selected.platform in excludedPlatforms
        var deferredPrimary = !alternativesOnly && !primaryExcluded && round?.skip(selected.platform) == true
        val startPrimaryNow = !alternativesOnly && !primaryExcluded && !deferredPrimary
        if (startPrimaryNow) {
            startResolve(selected, owner = null, isPrimary = true)
            round?.let { owner ->
                // 原平台健康分 < 0（刚失败过或半开恢复）时 0 延迟并行搜源并开闸解析；
                // 健康原平台延迟 800ms 仅预搜元数据（不调脚本），满 2.5s 宽限再开闸解析候选。
                if (owner.priority(selected.platform) < 0) {
                    openResolveGate(owner)
                } else {
                    schedulePreSearch(owner)
                    schedulePrimaryGrace(owner)
                }
            }
        } else {
            openResolveGate(round)
        }

        val unsubscribe = if (auto) plugin.observeEnabled { replies.trySend(Reply.Enabled(it)) } else null
        // 在硬超时之前收尾，保留已有兜底，并只结算已完成的平台。
        if (adaptiveRace && initial != null) jobs += launch {
            delay(BUDGET_REVIEW_MS)
            replies.trySend(Reply.ReviewBudget)
            delay(RACE_DEADLINE_MS - BUDGET_REVIEW_MS)
            replies.trySend(Reply.AggregateDeadline)
        }
        val available = ArrayDeque<Reply>()
        try {
            while (pending > 0 || deferredPrimary || canFallbackSearch()) {
                // 熔断只影响请求顺序，候选耗尽且无 L2 兜底时给原平台一次探活机会。
                if (pending == 0) {
                    if (canFallbackSearch()) {
                        round?.let(::triggerSearch)
                        if (pending > 0) continue
                    }
                    if (!resolveGateOpen && pendingCandidates.isNotEmpty()) {
                        openResolveGate(round)
                        if (pending > 0) continue
                    }
                    val fallbackReady = pickBestUnverified()
                    if (fallbackReady != null) {
                        commitRoundScore(unverifiedWinner = fallbackReady.track.platform)
                        return@coroutineScope fallbackReady
                    }
                    if (deferredPrimary) {
                        deferredPrimary = false
                        if (selected.platform in blockedPlatforms) continue
                        startResolve(selected, owner = null, isPrimary = true)
                    } else {
                        break
                    }
                }
                if (available.isEmpty()) {
                    val batch = mutableListOf(replies.receive())
                    // 只比较此刻已经到达的同批回复，不等待慢平台；L1 确定可播源永远最高优先。
                    while (true) batch.add(replies.tryReceive().getOrNull() ?: break)
                    val owner = round
                    available.addAll(batch.sortedByDescending { msg ->
                        when {
                            msg is Reply.Completed && msg.result is Resolution.Ready && msg.result.durationVerified ->
                                100_000 + (if (msg.isPrimary) 10_000 else 0) + (owner?.priority(msg.platform) ?: 0)
                            msg is Reply.Completed && msg.result is Resolution.Failed && msg.result.kind == FailureKind.MAINTENANCE ->
                                90_000
                            msg is Reply.Enabled || msg is Reply.PreSearchElapsed || msg is Reply.PrimaryGraceElapsed ->
                                50_000
                            msg is Reply.CachedCandidates ->
                                20_000
                            msg is Reply.Candidates ->
                                10_000 + (msg.tracks.maxOfOrNull { msg.owner.priority(it.platform) } ?: 0)
                            msg is Reply.Completed && msg.result is Resolution.Ready ->
                                -10_000 + (if (msg.isPrimary) 1_000 else 0) + (owner?.priority(msg.platform) ?: 0)
                            msg is Reply.AggregateDeadline || msg is Reply.SlowAlternative -> -30_000
                            msg is Reply.UnverifiedDeadline ->
                                -20_000
                            else -> 0
                        }
                    })
                }
                val reply = available.removeFirst()
                if (reply is Reply.CachedCandidates || reply is Reply.Candidates || reply is Reply.Completed) pending--
                currentCoroutineContext().ensureActive()
                when (reply) {
                    is Reply.Enabled -> if (reply.owner.valid) {
                        round = reply.owner
                        failed.clear()
                        timedOutPlatforms.clear()
                        exhaustedVersions.clear()
                        emptyVersions.clear()
                        deferredDuplicates.clear()
                        stalled.clear()
                        cooldownTriggered = false
                        openResolveGate(reply.owner)
                    }
                    is Reply.PreSearchElapsed -> {
                        if (reply.owner.valid && round === reply.owner) {
                            logger.playback(
                                PERF_TAG,
                                "[PlaybackPerf] event=RACE_STAGE $logFields stage=PRE_SEARCH platform=${original.platform.id} aggregate=${isAggregateNow()} ms=${raceStartMark.elapsedNow().inWholeMilliseconds}"
                            )
                            triggerCachedLookup(reply.owner)
                        }
                    }
                    is Reply.EarlyAlternative -> if (reply.owner.valid && round === reply.owner && !resolveGateOpen) {
                        earlyAlternativeAllowed = true
                        pumpCandidates()
                    }
                    is Reply.PrimaryGraceElapsed -> {
                        if (reply.owner.valid && round === reply.owner) {
                            logger.playback(
                                PERF_TAG,
                                "[PlaybackPerf] event=RACE_STAGE $logFields stage=PRIMARY_GRACE platform=${original.platform.id} aggregate=${isAggregateNow()} ms=${raceStartMark.elapsedNow().inWholeMilliseconds}"
                            )
                            openResolveGate(reply.owner)
                        }
                    }
                    is Reply.SlowAlternative -> if (reply.owner.valid && reply.attempt.isActive) {
                        slowAlternatives += reply
                        // 命中的历史映射可能已经失效，提前补搜，避免空等单路 12 秒。
                        if (unverifiedPool.isEmpty() && searchedRound !== reply.owner) triggerSearch(reply.owner)
                        pumpCandidates()
                    }
                    Reply.ReviewBudget -> {
                        budgetReviewDue = true
                        pumpCandidates()
                    }
                    is Reply.StalledLookup -> stalled += reply
                    is Reply.ReleaseDuplicate -> if (reply.owner.valid && reply.owner === round) {
                        deferredDuplicates -= reply.platform
                        pumpCandidates()
                    }
                    Reply.AggregateDeadline -> if (initial?.valid == true && isAggregateNow()) {
                        val ready = pickBestUnverified()
                        commitRoundScore(unverifiedWinner = ready?.track?.platform)
                        return@coroutineScope ready ?: Resolution.Failed(
                            AppError.Timeout("查找音频超时"), FailureKind.GLOBAL, exhaustedAggregateRace = true
                        )
                    }
                    Reply.UnverifiedDeadline -> {
                        val fallbackReady = pickBestUnverified()
                        if (fallbackReady != null) {
                            commitRoundScore(unverifiedWinner = fallbackReady.track.platform)
                            return@coroutineScope fallbackReady
                        }
                    }
                    is Reply.CachedCandidates -> if (reply.owner.valid) {
                        cachedLookupCompletedRound = reply.owner
                        val usable = reply.tracks
                            .filterNot { it.platform in excludedPlatforms || it.platform in blockedPlatforms }
                            .filter { candidate ->
                                val key = candidate.platform to candidate.id
                                key !in attemptedTracks && key !in queuedTrackKeys
                            }
                        if (usable.isNotEmpty()) {
                            logger.playback(
                                PERF_TAG,
                                "[PlaybackPerf] event=RACE_STAGE $logFields stage=CACHED_CANDIDATES platform=${original.platform.id} count=${usable.size}"
                            )
                            if (adaptiveRace && usable.all { reply.owner.priority(it.platform) < 0 }) {
                                triggerSearch(reply.owner)
                            }
                            usable.forEach { candidate ->
                                val key = candidate.platform to candidate.id
                                if (queuedTrackKeys.add(key)) {
                                    val rank = platformRankCounters[candidate.platform] ?: 0
                                    platformRankCounters[candidate.platform] = rank + 1
                                    pendingCandidates += QueuedCandidate(
                                        track = candidate,
                                        owner = reply.owner,
                                        rankInPlatform = rank,
                                        isOriginalPlatform = candidate.platform == original.platform,
                                        arrivalOrder = candidateArrivalOrder++,
                                        isCached = true
                                    )
                                }
                            }
                            pumpCandidates()
                        } else if (searchedRound !== reply.owner) {
                            triggerSearch(reply.owner)
                        }
                    }
                    is Reply.Candidates -> if (reply.owner.valid) {
                        reply.failed?.let(failed::add)
                        logger.playback(
                            PERF_TAG,
                            "[PlaybackPerf] event=RACE_STAGE $logFields stage=SEARCH_CANDIDATES platform=${original.platform.id} count=${reply.tracks.size} failedPlatform=${reply.failed?.id ?: "none"}"
                        )
                        val ordered = reply.owner.order(reply.tracks)
                            .filterNot { it.platform in excludedPlatforms || it.platform in blockedPlatforms }
                        ordered.forEach { candidate ->
                            val key = candidate.platform to candidate.id
                            if (key !in attemptedTracks && queuedTrackKeys.add(key)) {
                                val rank = platformRankCounters[candidate.platform] ?: 0
                                platformRankCounters[candidate.platform] = rank + 1
                                pendingCandidates += QueuedCandidate(
                                    track = candidate,
                                    owner = reply.owner,
                                    rankInPlatform = rank,
                                    isOriginalPlatform = candidate.platform == original.platform,
                                    arrivalOrder = candidateArrivalOrder++
                                )
                            }
                        }
                        pumpCandidates()
                    }
                    is Reply.Completed -> {
                        activeResolveCounts[reply.platform] = ((activeResolveCounts[reply.platform] ?: 1) - 1).coerceAtLeast(0)
                        if (reply.isPrimary) {
                            primaryActive = false
                        } else {
                            activeAlternativeResolves = (activeAlternativeResolves - 1).coerceAtLeast(0)
                        }
                        if (reply.owner?.valid == false) {
                            pumpCandidates()
                            continue
                        }
                        when (val result = reply.result) {
                            null -> {
                                if (reply.isPrimary) openResolveGate(round)
                            }
                            is Resolution.Ready -> {
                                val latest = position()
                                if (result.duration != null && latest >= result.duration) {
                                    // 无效断点不能归咎于提供音频的平台。
                                    if (latest < original.durationMs) failed += reply.platform
                                    if (failure.kind < unknown.kind) failure = unknown
                                    if (reply.isPrimary) openResolveGate(round)
                                    pumpCandidates()
                                    continue
                                }
                                if (result.durationVerified) {
                                    val owner = reply.owner
                                    if (owner != null || reply.platform == selected.platform && initial === round) {
                                        commitRoundScore(winner = reply.platform)
                                    }
                                    return@coroutineScope if (owner == null) result else result.copy(eligible = { owner.valid })
                                }
                                // L2 时长未知：存入兜底池，优先继续寻找 L1 确定可播源。
                                unverifiedPool += UnverifiedCandidate(
                                    ready = result,
                                    platform = reply.platform,
                                    owner = reply.owner,
                                    isPrimary = reply.isPrimary,
                                    order = unverifiedOrder++
                                )
                                if (reply.isPrimary) {
                                    openResolveGate(round)
                                }
                                if (pending > 0 || pendingCandidates.isNotEmpty()) {
                                    armUnverifiedDeadline()
                                }
                            }
                            is Resolution.Failed -> {
                                // 整个脚本不可用，终止本轮并取消仍在路上的候选，不提交平台评分。
                                if (result.kind == FailureKind.MAINTENANCE) return@coroutineScope result
                                if (result.candidateTimedOut) timedOutPlatforms += reply.platform
                                if (adaptiveRace && (result.error as? AppError.ScriptExecutionFailed)?.routesExhausted == true) {
                                    emptyVersions += reply.platform to reply.trackId
                                    val owner = round
                                    if (owner != null && owner.valid && !budgetReviewDue &&
                                        emptyVersions.count { it.first == reply.platform } == 2
                                    ) {
                                        deferredDuplicates += reply.platform
                                        val timer = launch {
                                            delay(DUPLICATE_GRACE_MS)
                                            replies.trySend(Reply.ReleaseDuplicate(reply.platform, owner))
                                        }
                                        jobs += timer
                                        owner.attach(timer)
                                    }
                                }
                                // 短暂网络故障仍允许刷新，不能被另一条候选的错版证据连带排除。
                                if (adaptiveRace && !reply.isPrimary &&
                                    (result.kind == FailureKind.MISMATCH || result.candidateTimedOut)
                                ) {
                                    exhaustedVersions += reply.platform to reply.trackId
                                }
                                val isPlatformLevelAggregateFailure = isAggregateNow() && (
                                    result.kind == FailureKind.GLOBAL ||
                                        result.error is AppError.Timeout ||
                                        result.error is AppError.ScriptTimeout
                                )
                                if (result.kind == FailureKind.COOLDOWN) {
                                    cooldownTriggered = true
                                }
                                if (result.kind == FailureKind.COOLDOWN || isPlatformLevelAggregateFailure) {
                                    blockPlatform(reply.platform)
                                }
                                if (result.kind != FailureKind.GLOBAL) failed += reply.platform
                                if (result.kind >= failure.kind) failure = result
                                if (reply.isPrimary) {
                                    openResolveGate(round)
                                }
                            }
                        }
                        pumpCandidates()
                    }
                }
                // 多版本全档无链接且已有其他平台耗尽预算时，才考虑提前收尾。
                // 不抢占健康来源、原曲探活、未完成搜索、已取得的链接或同批返回的结果。
                if (budgetReviewDue && available.isEmpty() && pending == 1 && activeAlternativeResolves == 1 &&
                    initial?.valid == true && isAggregateNow() && !deferredPrimary && !canFallbackSearch() &&
                    (pendingCandidates.isEmpty() || attemptedAlternatives >= AGGREGATE_MAX_ATTEMPTED_CANDIDATES) &&
                    unverifiedPool.isEmpty() && failure.kind == FailureKind.UNAVAILABLE &&
                    timedOutPlatforms.isNotEmpty() && emptyVersions.size >= 2 &&
                    stalled.any { it.lookup.isActive && initial.priority(it.platform) <= 0 } &&
                    networkStatus?.value?.hasConnectivityIssue != true
                ) {
                    logger.playback(PERF_TAG, "[PlaybackPerf] event=RACE_STAGE $logFields stage=EARLY_TIMEOUT " +
                        "emptyVersions=${emptyVersions.size} timeouts=${timedOutPlatforms.size}")
                    commitRoundScore()
                    return@coroutineScope Resolution.Failed(
                        AppError.Timeout("查找音频超时"), FailureKind.GLOBAL, exhaustedAggregateRace = true
                    )
                }
            }
            val fallbackReady = pickBestUnverified()
            if (fallbackReady != null) {
                commitRoundScore(unverifiedWinner = fallbackReady.track.platform)
                return@coroutineScope fallbackReady
            }
            commitRoundScore()
            // 多平台均耗尽单路预算时，即使候选先于总时限耗尽也不能把超时当成歌曲不可用而连跳。
            if (adaptiveRace && initial?.valid == true && timedOutPlatforms.size >= 2 &&
                isAggregateNow() && failure.kind == FailureKind.UNAVAILABLE
            ) {
                Resolution.Failed(AppError.Timeout("查找音频超时"), FailureKind.GLOBAL, exhaustedAggregateRace = true)
            } else if (adaptiveRace && initial?.valid == true && isAggregateNow() &&
                (failure.kind == FailureKind.MISMATCH || failure.kind == FailureKind.UNAVAILABLE) &&
                (emptyVersions.size >= 2 || failure.kind == FailureKind.MISMATCH && exhaustedVersions.isNotEmpty())
            ) {
                // 只在当前点播的重试中去重，显式重新点播不继承任何失败记录。
                failure.copy(triedVersions = exhaustedVersions + emptyVersions)
            } else failure
        } finally {
            unsubscribe?.invoke()
            preSearchJob?.cancel()
            primaryGraceJob?.cancel()
            unverifiedDeadlineJob?.cancel()
            jobs.forEach { it.cancel() }
            replies.cancel()
        }
    }

    private suspend fun resolveLocalTrack(track: Track): Resolution {
        val uri = track.localUri
        if (track.isLocalMissing || uri.isNullOrBlank()) {
            return Resolution.Failed(
                error = AppError.PlaybackError("本地音频文件已失效或已被移除"),
                kind = FailureKind.UNAVAILABLE,
                retryAlternateQualities = false
            )
        }
        val readable = localUriReadable?.let { check ->
            runCatching { check(track) }.getOrDefault(false)
        } ?: true
        if (!readable) {
            return Resolution.Failed(
                error = AppError.PlaybackError("本地音频文件无法读取，请重新扫描"),
                kind = FailureKind.UNAVAILABLE,
                retryAlternateQualities = false
            )
        }
        return Resolution.Ready(
            track = track,
            target = EnginePlayTarget.Stream(
                ResolvedMusicUrl(
                    url = uri,
                    quality = AudioQuality.STANDARD_128K,
                    platform = MusicPlatform.LOCAL
                )
            ),
            duration = track.durationMs.takeIf { it > 0L },
            durationVerified = true
        )
    }

    private companion object {
        /** 健康原源延迟启动纯元数据预搜的时间（毫秒），不消耗自定义脚本额度。 */
        const val PRE_SEARCH_DELAY_MS = 800L
        /** 原源未熔断时的宽限等待时长（毫秒），超时未返回才开闸解析跨平台候选。 */
        const val PRIMARY_GRACE_MS = 2_500L
        /** 聚合脚本模式下健康原源宽限等待时长（毫秒），减少慢首源（如 tx 2.5~4s）被并发抢跑与对冲超时。 */
        const val AGGREGATE_PRIMARY_GRACE_MS = 4_000L
        /** 超过此实测时长的 MISMATCH 属于完整错版而非 VIP 试听切片，跳过同曲其他音质轮询。 */
        const val MAX_TRIAL_ALT_QUALITY_DURATION_MS = 90_000L
        /** 单平台搜源超时（毫秒），与仓库层 6s 含补搜预算对齐。 */
        const val SEARCH_CANDIDATE_TIMEOUT_MS = 6_500L
        /** 已有 L2 时长未知兜底时，继续等待其他平台寻找 L1 的最长预算（毫秒）。 */
        const val UNVERIFIED_FALLBACK_WAIT_MS = 7_000L
        /** 持久化异源映射前置查询超时（毫秒）。 */
        const val CACHED_CANDIDATE_LOOKUP_TIMEOUT_MS = 500L
        /** 开启自动换源时单候选直链解析总超时（毫秒）。 */
        const val ALTERNATIVE_RESOLVE_TIMEOUT_MS = 12_000L
        /** 未开启自动换源时单曲解析总超时（毫秒）。 */
        const val SINGLE_RESOLVE_TIMEOUT_MS = 15_000L
        /** 试听/失效后单档备选音质请求子超时（毫秒）。 */
        const val ALTERNATE_QUALITY_STEP_TIMEOUT_MS = 4_000L
        /** 启动下一档备选音质尝试所需的最小剩余总预算（毫秒）。 */
        const val MIN_ALTERNATE_QUALITY_BUDGET_MS = 1_200L
        /** 单次两段式流媒体预检与时长探测总超时（毫秒）。 */
        const val STREAM_PROBE_TIMEOUT_MS = 4_500L
        /** 跨平台候选同时解析直链的并发上限，保护脚本限流与时长探测线程池。 */
        const val MAX_CONCURRENT_ALTERNATIVE_RESOLVES = 3
        /** 聚合脚本模式下总在途解析并发上限（含主源，且同平台严格单并发）。 */
        const val AGGREGATE_MAX_TOTAL_CONCURRENT_RESOLVES = 3
        /** 慢备选保留原预算，额外一路仅限异平台。 */
        const val SLOW_ALTERNATIVE_MS = 1_500L
        const val TRUSTED_ALTERNATIVE_MS = 2_500L
        const val EARLY_ALTERNATIVE_MS = 1_800L
        const val RACE_DEADLINE_MS = 23_000L
        const val BUDGET_REVIEW_MS = 16_000L
        const val STALLED_LOOKUP_MS = 9_000L
        const val DUPLICATE_GRACE_MS = 2_000L
        /** 单轮最多尝试的备选候选数（不含原曲自身，跨平台轮转与单平台多版本动态浮动）。 */
        const val MAX_ATTEMPTED_CANDIDATES = 8
        /** 聚合脚本单轮最多尝试的备选候选数，避免同曲过度消耗冷却额度。 */
        const val AGGREGATE_MAX_ATTEMPTED_CANDIDATES = 5
        const val OFFLINE_PLAYBACK_MESSAGE = "当前无网络连接，仅可播放已缓存歌曲"
        const val CAPTIVE_PORTAL_PLAYBACK_MESSAGE = "当前 Wi-Fi 需要登录认证，请认证后重试"
        const val NO_INTERNET_PLAYBACK_MESSAGE = "网络已连接但无法访问互联网，请检查网络设置"
    }
}
