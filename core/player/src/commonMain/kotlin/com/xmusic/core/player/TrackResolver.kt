package com.xmusic.core.player

import com.xmusic.core.model.AppError
import com.xmusic.core.model.isSourceMaintenance
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.AutoSwitchSourceMode
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.NetworkAvailability
import com.xmusic.core.model.NetworkStatus
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.Track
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

internal sealed interface EnginePlayTarget {
    data class Stream(val resolvedUrl: ResolvedMusicUrl) : EnginePlayTarget
    data class Cached(val quality: AudioQuality) : EnginePlayTarget
}

internal enum class FailureKind { UNAVAILABLE, GLOBAL, NETWORK_OFFLINE, UNKNOWN_DURATION, MISMATCH, MAINTENANCE }

internal sealed interface Resolution {
    data class Ready(
        val track: Track, val target: EnginePlayTarget, val duration: Long?,
        val eligible: () -> Boolean = { true },
        /** true 表示已通过起播前时长校验（L1）或无需探测；false 表示时长未知兜底放行（L2）。 */
        val durationVerified: Boolean = true
    ) : Resolution
    data class Failed(val error: AppError, val kind: FailureKind = FailureKind.UNAVAILABLE) : Resolution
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
    private val ensureScriptReady: suspend () -> Boolean = { true }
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
        onLoadingStatus: (String) -> Unit = {},
        onScriptReadyGeneration: (Long?) -> Unit = {}
    ): Resolution {
        if (strictQualityCandidates != null) {
            return resolveStrictCandidates(
                original, selected, strictQualityCandidates, onlineOnly, position,
                onLoadingStatus, onScriptReadyGeneration
            )
        }
        val mode = runCatching(autoSwitchMode).getOrDefault(AutoSwitchSourceMode.DISABLED)
        // 临时降级后的重试仍可换源，但不能通过缓存或脚本的双向回退再次升至无损。
        val qualityFirst = allowQualityFallback && auto && mode == AutoSwitchSourceMode.QUALITY_FIRST
        val primaryCacheQualities = if (qualityFirst || !allowQualityFallback) listOf(quality) else quality.fallbackOrder()
        val checked = if (!onlineOnly && !alternativesOnly && selected.platform !in excludedPlatforms && cache != null) {
            var rejection: Resolution.Failed? = null
            withTimeoutOrNull(2_000L) {
                checkCache(cache, selected, original, primaryCacheQualities, position) { rejection = it }
            } ?: rejection ?: unknown
        } else null
        if (checked is Resolution.Ready) return checked

        // 明确离线时：若音质优先未命中偏好音质缓存，仍尝试其他本地完整缓存；全部未命中则直接短路返回，不触发多源竞速与健康分扣减。
        if (networkStatus?.value?.isOffline == true) {
            if (qualityFirst && !onlineOnly && !alternativesOnly && selected.platform !in excludedPlatforms && cache != null) {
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
                val fallbackCacheQualities = quality.fallbackOrder().filterNot { it == quality }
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
            withTimeoutOrNull(23_000L) {
                race(original, selected, quality, auto, alternativesOnly, onlineOnly, position,
                    allowFallback = allowQualityFallback, excludedPlatforms = excludedPlatforms)
            } ?: Resolution.Failed(AppError.Timeout("查找音频超时"), FailureKind.GLOBAL)
        }
        val rejected = checked as? Resolution.Failed
        val merged = if (result is Resolution.Failed && rejected != null && result.kind < rejected.kind) rejected else result
        return refineFailureWithNetwork(merged)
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
        if (resolution.kind == FailureKind.MAINTENANCE || resolution.kind == FailureKind.MISMATCH) return resolution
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

    private suspend fun validateStreamUrl(original: Track, candidate: Track, url: ResolvedMusicUrl): Resolution {
        if (url.url.isBlank()) return Resolution.Failed(AppError.PlaybackError("播放链接为空"))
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

        return when (probe) {
            is StreamProbeResult.Duration -> {
                if (TrialClipDetector.isTrialClip(probe.durationMs, original.durationMs)) {
                    mismatch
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
        allowFallback: Boolean
    ): Resolution {
        val startMark = TimeSource.Monotonic.markNow()
        val totalBudgetMs = timeout + STREAM_PROBE_TIMEOUT_MS
        fun remainingBudgetMs(): Long = totalBudgetMs - startMark.elapsedNow().inWholeMilliseconds

        val first = when (val result = withTimeoutOrNull(timeout) { urls.resolve(candidate, quality, allowFallback) }
            ?: return Resolution.Failed(AppError.Timeout("解析超时"))) {
            is AppResult.Failure -> {
                val e = result.error
                if (e.isSourceMaintenance()) return Resolution.Failed(e, FailureKind.MAINTENANCE)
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
            val stepTimeout = remaining.coerceAtMost(ALTERNATE_QUALITY_STEP_TIMEOUT_MS)
            val altResult = withTimeoutOrNull(stepTimeout) {
                urls.resolve(candidate, altQuality, allowFallback = false)
            } ?: continue
            when (altResult) {
                is AppResult.Failure -> {
                    if (altResult.error.isSourceMaintenance()) {
                        return Resolution.Failed(altResult.error, FailureKind.MAINTENANCE)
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
        data object UnverifiedDeadline : Reply
        data class Candidates(val tracks: List<Track>, val owner: AutoSwitchPlugin.Round, val failed: MusicPlatform? = null) : Reply
        data class Completed(
            val platform: MusicPlatform,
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
        val arrivalOrder: Int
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
        recordFailuresOnMiss: Boolean = true
    ): Resolution = coroutineScope {
        var round = if (auto) plugin.begin() else null
        val initial = round
        val replies = Channel<Reply>(Channel.UNLIMITED)
        val jobs = mutableListOf<Job>()
        val failed = mutableSetOf<MusicPlatform>()
        val activeResolveCounts = mutableMapOf<MusicPlatform, Int>()
        var failure = Resolution.Failed(AppError.PlaybackError("没有可播放的资源"))
        var pending = 0
        var searchedRound: AutoSwitchPlugin.Round? = null
        var preSearchJob: Job? = null
        var primaryGraceJob: Job? = null
        var unverifiedDeadlineJob: Job? = null
        var resolveGateOpen = false
        var activeAlternativeResolves = 0
        var attemptedAlternatives = 0
        var candidateArrivalOrder = 0
        var unverifiedOrder = 0
        val pendingCandidates = mutableListOf<QueuedCandidate>()
        val queuedTrackKeys = mutableSetOf<Pair<MusicPlatform, String>>()
        val platformRankCounters = mutableMapOf<MusicPlatform, Int>()
        val unverifiedPool = mutableListOf<UnverifiedCandidate>()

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
            activeResolveCounts[track.platform] = (activeResolveCounts[track.platform] ?: 0) + 1
            if (!isPrimary) {
                activeAlternativeResolves++
            }
            val job = launch {
                var result: Resolution? = null
                try {
                    result = attempt {
                        if (refresh) invalidateUrl(track)
                        val resolveTimeout = if (round != null) ALTERNATIVE_RESOLVE_TIMEOUT_MS else SINGLE_RESOLVE_TIMEOUT_MS
                        online(original, track, quality, resolveTimeout, allowFallback)
                    }
                } finally {
                    // finally 保证无论正常完成还是取消均有且仅有一次投递，杜绝 pending 双减竞态。
                    replies.trySend(Reply.Completed(track.platform, result, owner, isPrimary))
                }
            }
            jobs += job
            if (!isPrimary) {
                owner?.attach(job)
            }
        }

        val attemptedTracks = mutableSetOf(selected.platform to selected.id)

        fun pumpCandidates() {
            if (!resolveGateOpen) return
            while (
                activeAlternativeResolves < MAX_CONCURRENT_ALTERNATIVE_RESOLVES &&
                attemptedAlternatives < MAX_ATTEMPTED_CANDIDATES &&
                pendingCandidates.isNotEmpty()
            ) {
                // 按“平台内顺位 rank 升序 -> 平台健康分降序 -> 同分原平台第 2 版优先 -> 匹配顺序”轮转出队：
                // 多平台时均匀轮转各平台 Top 1 再轮 Top 2；单平台独占多版本时自动吃满总配额。
                val bestIndex = pendingCandidates.indices.minWithOrNull(
                    compareBy<Int> { pendingCandidates[it].rankInPlatform }
                        .thenByDescending { pendingCandidates[it].owner.priority(pendingCandidates[it].track.platform) }
                        .thenByDescending { pendingCandidates[it].isOriginalPlatform }
                        .thenBy { pendingCandidates[it].arrivalOrder }
                ) ?: break
                val next = pendingCandidates.removeAt(bestIndex)
                if (!next.owner.valid) continue
                if (next.track.platform in excludedPlatforms) continue
                val key = next.track.platform to next.track.id
                if (attemptedTracks.add(key)) {
                    attemptedAlternatives++
                    startResolve(next.track, next.owner, isPrimary = false)
                }
            }
        }

        fun triggerSearch(owner: AutoSwitchPlugin.Round) {
            if (!owner.valid || searchedRound === owner) return
            searchedRound = owner
            preSearchJob?.cancel()
            preSearchJob = null
            val searches = runCatching { owner.searches(original) }.getOrDefault(emptyList())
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

        fun openResolveGate(owner: AutoSwitchPlugin.Round?) {
            primaryGraceJob?.cancel()
            primaryGraceJob = null
            resolveGateOpen = true
            owner?.let(::triggerSearch)
            pumpCandidates()
        }

        fun schedulePreSearch(owner: AutoSwitchPlugin.Round) {
            preSearchJob?.cancel()
            preSearchJob = launch {
                delay(PRE_SEARCH_DELAY_MS)
                replies.send(Reply.PreSearchElapsed(owner))
            }.also { job ->
                jobs += job
                owner.attach(job)
            }
        }

        fun schedulePrimaryGrace(owner: AutoSwitchPlugin.Round) {
            primaryGraceJob?.cancel()
            primaryGraceJob = launch {
                delay(PRIMARY_GRACE_MS)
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
        val available = ArrayDeque<Reply>()
        try {
            while (pending > 0 || deferredPrimary) {
                // 熔断只影响请求顺序，候选耗尽且无 L2 兜底时给原平台一次探活机会。
                if (pending == 0) {
                    if (!resolveGateOpen && pendingCandidates.isNotEmpty()) {
                        openResolveGate(round)
                        if (pending > 0) continue
                    }
                    val fallbackReady = pickBestUnverified()
                    if (fallbackReady != null) {
                        commitRoundScore(unverifiedWinner = fallbackReady.track.platform)
                        return@coroutineScope fallbackReady
                    }
                    deferredPrimary = false
                    startResolve(selected, owner = null, isPrimary = true)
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
                            msg is Reply.Candidates ->
                                10_000 + (msg.tracks.maxOfOrNull { msg.owner.priority(it.platform) } ?: 0)
                            msg is Reply.Completed && msg.result is Resolution.Ready ->
                                -10_000 + (if (msg.isPrimary) 1_000 else 0) + (owner?.priority(msg.platform) ?: 0)
                            msg is Reply.UnverifiedDeadline ->
                                -20_000
                            else -> 0
                        }
                    })
                }
                val reply = available.removeFirst()
                if (reply is Reply.Candidates || reply is Reply.Completed) pending--
                currentCoroutineContext().ensureActive()
                when (reply) {
                    is Reply.Enabled -> if (reply.owner.valid) {
                        round = reply.owner
                        failed.clear()
                        openResolveGate(reply.owner)
                    }
                    is Reply.PreSearchElapsed -> {
                        if (reply.owner.valid && round === reply.owner) {
                            triggerSearch(reply.owner)
                        }
                    }
                    is Reply.PrimaryGraceElapsed -> {
                        if (reply.owner.valid && round === reply.owner) {
                            openResolveGate(reply.owner)
                        }
                    }
                    Reply.UnverifiedDeadline -> {
                        val fallbackReady = pickBestUnverified()
                        if (fallbackReady != null) {
                            commitRoundScore(unverifiedWinner = fallbackReady.track.platform)
                            return@coroutineScope fallbackReady
                        }
                    }
                    is Reply.Candidates -> if (reply.owner.valid) {
                        reply.failed?.let(failed::add)
                        val ordered = reply.owner.order(reply.tracks)
                            .filterNot { it.platform in excludedPlatforms }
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
                        if (!reply.isPrimary) {
                            activeAlternativeResolves = (activeAlternativeResolves - 1).coerceAtLeast(0)
                            pumpCandidates()
                        }
                        if (reply.owner?.valid == false) continue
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
                                if (result.kind != FailureKind.GLOBAL) failed += reply.platform
                                if (result.kind >= failure.kind) failure = result
                                if (reply.isPrimary) {
                                    openResolveGate(round)
                                }
                            }
                        }
                    }
                }
            }
            val fallbackReady = pickBestUnverified()
            if (fallbackReady != null) {
                commitRoundScore(unverifiedWinner = fallbackReady.track.platform)
                return@coroutineScope fallbackReady
            }
            commitRoundScore()
            failure
        } finally {
            unsubscribe?.invoke()
            preSearchJob?.cancel()
            primaryGraceJob?.cancel()
            unverifiedDeadlineJob?.cancel()
            jobs.forEach { it.cancel() }
            replies.cancel()
        }
    }

    private companion object {
        /** 健康原源延迟启动纯元数据预搜的时间（毫秒），不消耗自定义脚本额度。 */
        const val PRE_SEARCH_DELAY_MS = 800L
        /** 原源未熔断时的宽限等待时长（毫秒），超时未返回才开闸解析跨平台候选。 */
        const val PRIMARY_GRACE_MS = 2_500L
        /** 单平台搜源超时（毫秒），与仓库层 6s 含补搜预算对齐。 */
        const val SEARCH_CANDIDATE_TIMEOUT_MS = 6_500L
        /** 已有 L2 时长未知兜底时，继续等待其他平台寻找 L1 的最长预算（毫秒）。 */
        const val UNVERIFIED_FALLBACK_WAIT_MS = 7_000L
        /** 开启自动换源时单候选直链解析总超时（毫秒）。 */
        const val ALTERNATIVE_RESOLVE_TIMEOUT_MS = 9_500L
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
        /** 单轮最多尝试的备选候选数（不含原曲自身，跨平台轮转与单平台多版本动态浮动）。 */
        const val MAX_ATTEMPTED_CANDIDATES = 8
        const val OFFLINE_PLAYBACK_MESSAGE = "当前无网络连接，仅可播放已缓存歌曲"
        const val CAPTIVE_PORTAL_PLAYBACK_MESSAGE = "当前 Wi-Fi 需要登录认证，请认证后重试"
        const val NO_INTERNET_PLAYBACK_MESSAGE = "网络已连接但无法访问互联网，请检查网络设置"
    }
}
