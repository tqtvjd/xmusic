package com.xmusic.core.player

import com.xmusic.core.model.AppError
import com.xmusic.core.model.isSourceMaintenance
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.AutoSwitchSourceMode
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.Track
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal sealed interface EnginePlayTarget {
    data class Stream(val resolvedUrl: ResolvedMusicUrl) : EnginePlayTarget
    data class Cached(val quality: AudioQuality) : EnginePlayTarget
}

internal enum class FailureKind { UNAVAILABLE, GLOBAL, UNKNOWN_DURATION, MISMATCH, MAINTENANCE }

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
    }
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

    suspend fun resolve(
        original: Track, quality: AudioQuality, auto: Boolean,
        selected: Track = original, onlineOnly: Boolean = false, alternativesOnly: Boolean = false,
        position: () -> Long = { 0L },
        excludedPlatforms: Set<MusicPlatform> = emptySet()
    ): Resolution {
        val mode = runCatching(autoSwitchMode).getOrDefault(AutoSwitchSourceMode.DISABLED)
        val qualityFirst = auto && mode == AutoSwitchSourceMode.QUALITY_FIRST
        val primaryCacheQualities = if (qualityFirst) listOf(quality) else quality.fallbackOrder()
        val checked = if (!onlineOnly && !alternativesOnly && selected.platform !in excludedPlatforms && cache != null) {
            var rejection: Resolution.Failed? = null
            withTimeoutOrNull(2_000L) {
                checkCache(cache, selected, original, primaryCacheQualities, position) { rejection = it }
            } ?: rejection ?: unknown
        } else null
        if (checked is Resolution.Ready) return checked

        val result = if (qualityFirst) {
            // 音质优先：第一阶段跨平台严格查找偏好音质；若全部不可用，第二阶段再允许双向音质回退兜底。
            val strictResult = withTimeoutOrNull(12_000L) {
                race(original, selected, quality, auto = true, alternativesOnly, onlineOnly, position,
                    allowFallback = false, excludedPlatforms = excludedPlatforms)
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
            withTimeoutOrNull(23_000L) {
                race(original, selected, quality, auto, alternativesOnly, onlineOnly, position,
                    allowFallback = true, excludedPlatforms = excludedPlatforms)
            } ?: Resolution.Failed(AppError.Timeout("查找音频超时"), FailureKind.GLOBAL)
        }
        val rejected = checked as? Resolution.Failed
        return if (result is Resolution.Failed && rejected != null && result.kind < rejected.kind) rejected else result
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
        val actual = prober?.let {
            withTimeoutOrNull(7_200L) { duration { it.probeDurationMs(url.url, url.headers) } }
        }
        if (actual != null) {
            if (TrialClipDetector.isTrialClip(actual, original.durationMs)) return mismatch
            // 实测时长合格（含无标称时长但实测 > 32s）均归为 L1 确定合格。
            return Resolution.Ready(candidate, EnginePlayTarget.Stream(url), actual, durationVerified = true)
        }
        // 未配置探测器视为无需探测；探测器未能确认时长时归为 L2 兜底候选，由 race 排在 L1 之后放行。
        return Resolution.Ready(
            candidate,
            EnginePlayTarget.Stream(url),
            duration = null,
            durationVerified = prober == null
        )
    }

    private suspend fun online(
        original: Track,
        candidate: Track,
        quality: AudioQuality,
        timeout: Long,
        allowFallback: Boolean
    ): Resolution {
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
        val firstChecked = validateStreamUrl(original, candidate, first)
        if (!allowFallback || firstChecked !is Resolution.Failed || firstChecked.kind != FailureKind.MISMATCH) {
            return firstChecked
        }
        // 拿到 30 秒试听片段时，在同平台继续尝试其他就近音质（最多额外 2 档），优先找 L1，L2 仅兜底。
        var unverifiedFallback: Resolution.Ready? = null
        val alternateQualities = quality.fallbackOrder()
            .filterNot { it == first.quality || it == quality }
            .ifEmpty { quality.fallbackOrder().filterNot { it == first.quality } }
            .take(2)
        for (altQuality in alternateQualities) {
            val altResult = withTimeoutOrNull(timeout) {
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
        excludedPlatforms: Set<MusicPlatform> = emptySet()
    ): Resolution = coroutineScope {
        var round = if (auto) plugin.begin() else null
        val initial = round
        val replies = Channel<Reply>(Channel.UNLIMITED)
        val jobs = mutableListOf<Job>()
        val failed = mutableSetOf<MusicPlatform>()
        var failure = Resolution.Failed(AppError.PlaybackError("没有可播放的资源"))
        var pending = 0
        var primaryRunning = false
        var searchedRound: AutoSwitchPlugin.Round? = null
        var primaryGraceJob: Job? = null
        var unverifiedDeadlineJob: Job? = null
        var activeAlternativeResolves = 0
        var unverifiedOrder = 0
        val pendingCandidates = ArrayDeque<Pair<Track, AutoSwitchPlugin.Round>>()
        val unverifiedPool = mutableListOf<UnverifiedCandidate>()

        fun startResolve(track: Track, owner: AutoSwitchPlugin.Round? = null, isPrimary: Boolean = false) {
            pending++
            if (isPrimary) {
                primaryRunning = true
            } else {
                activeAlternativeResolves++
            }
            val job = launch {
                val result = attempt {
                    if (refresh) invalidateUrl(track)
                    online(original, track, quality, if (round != null) 5_000L else 15_000L, allowFallback)
                }
                replies.send(Reply.Completed(track.platform, result, owner, isPrimary))
            }
            jobs += job
            if (!isPrimary) {
                job.invokeOnCompletion { cause ->
                    if (cause != null) replies.trySend(Reply.Completed(track.platform, null, owner, isPrimary = false))
                }
                owner?.attach(job)
            }
        }

        val attempted = mutableSetOf(selected.platform)
        attempted.addAll(excludedPlatforms)

        fun pumpCandidates() {
            while (activeAlternativeResolves < MAX_CONCURRENT_ALTERNATIVE_RESOLVES && pendingCandidates.isNotEmpty()) {
                val (candidate, owner) = pendingCandidates.removeFirst()
                if (!owner.valid) continue
                if (attempted.size < MAX_ATTEMPTED_PLATFORMS && attempted.add(candidate.platform)) {
                    startResolve(candidate, owner, isPrimary = false)
                }
            }
        }

        fun triggerSearch(owner: AutoSwitchPlugin.Round) {
            if (!owner.valid || searchedRound === owner) return
            searchedRound = owner
            primaryGraceJob?.cancel()
            primaryGraceJob = null
            val searches = runCatching { owner.searches(original) }.getOrDefault(emptyList())
            for (search in searches) {
                if (search.platform != null && search.platform in excludedPlatforms) continue
                pending++
                val job = launch {
                    val reply = try {
                        when (val result = withTimeoutOrNull(3500L) { search.query() }) {
                            null -> Reply.Candidates(emptyList(), owner, search.platform)
                            is CandidateSearchResult.Found -> Reply.Candidates(result.tracks, owner, null)
                            CandidateSearchResult.Failed -> Reply.Candidates(emptyList(), owner, search.platform)
                            CandidateSearchResult.Ignored -> Reply.Candidates(emptyList(), owner, null)
                        }
                    } catch (_: kotlinx.coroutines.CancellationException) {
                        currentCoroutineContext().ensureActive()
                        Reply.Candidates(emptyList(), owner)
                    } catch (_: Exception) {
                        Reply.Candidates(emptyList(), owner, search.platform)
                    }
                    replies.send(reply)
                }
                job.invokeOnCompletion { cause ->
                    if (cause != null) replies.trySend(Reply.Candidates(emptyList(), owner))
                }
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
                // 原平台健康分 < 0（刚失败过或半开恢复）时 0 延迟并行搜源；健康原平台先宽限 2.5s。
                if (owner.priority(selected.platform) < 0) {
                    triggerSearch(owner)
                } else {
                    schedulePrimaryGrace(owner)
                }
            }
        } else {
            round?.let(::triggerSearch)
        }

        val unsubscribe = if (auto) plugin.observeEnabled { replies.trySend(Reply.Enabled(it)) } else null
        val available = ArrayDeque<Reply>()
        try {
            while (pending > 0 || deferredPrimary) {
                // 熔断只影响请求顺序，候选耗尽且无 L2 兜底时给原平台一次探活机会。
                if (pending == 0) {
                    val fallbackReady = pickBestUnverified()
                    if (fallbackReady != null) {
                        round?.finish(failed)
                        return@coroutineScope fallbackReady
                    }
                    deferredPrimary = false
                    startResolve(selected, owner = null, isPrimary = true)
                }
                if (available.isEmpty()) {
                    val batch = mutableListOf(replies.receive())
                    // 只比较此刻已经到达的同批回复，不等待慢平台。
                    while (true) batch.add(replies.tryReceive().getOrNull() ?: break)
                    val owner = round
                    available.addAll(batch.sortedByDescending { msg ->
                        when {
                            msg is Reply.Completed && msg.result is Resolution.Ready && msg.result.durationVerified ->
                                (if (msg.isPrimary) 10_000 else 0) + (owner?.priority(msg.platform) ?: 0)
                            msg is Reply.Completed && msg.result is Resolution.Ready ->
                                -10_000 + (if (msg.isPrimary) 1_000 else 0) + (owner?.priority(msg.platform) ?: 0)
                            msg is Reply.Candidates -> msg.tracks.maxOfOrNull { msg.owner.priority(it.platform) } ?: 0
                            else -> Int.MAX_VALUE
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
                        triggerSearch(reply.owner)
                    }
                    is Reply.PrimaryGraceElapsed -> {
                        if (reply.owner.valid && round === reply.owner) {
                            triggerSearch(reply.owner)
                        }
                    }
                    Reply.UnverifiedDeadline -> {
                        val fallbackReady = pickBestUnverified()
                        if (fallbackReady != null) {
                            round?.finish(failed)
                            return@coroutineScope fallbackReady
                        }
                    }
                    is Reply.Candidates -> if (reply.owner.valid) {
                        reply.failed?.let(failed::add)
                        val ordered = reply.owner.order(reply.tracks)
                            .filterNot { it.platform in excludedPlatforms || it.platform in attempted }
                        ordered.forEach { candidate ->
                            if (pendingCandidates.none { it.first.platform == candidate.platform }) {
                                pendingCandidates.addLast(candidate to reply.owner)
                            }
                        }
                        pumpCandidates()
                    }
                    is Reply.Completed -> {
                        if (reply.isPrimary) {
                            primaryRunning = false
                        } else {
                            activeAlternativeResolves = (activeAlternativeResolves - 1).coerceAtLeast(0)
                            pumpCandidates()
                        }
                        if (reply.owner?.valid == false) continue
                        when (val result = reply.result) {
                            null -> {
                                if (reply.isPrimary) round?.let(::triggerSearch)
                            }
                            is Resolution.Ready -> {
                                val latest = position()
                                if (result.duration != null && latest >= result.duration) {
                                    // 无效断点不能归咎于提供音频的平台。
                                    if (latest < original.durationMs) failed += reply.platform
                                    if (failure.kind < unknown.kind) failure = unknown
                                    if (reply.isPrimary) round?.let(::triggerSearch)
                                    continue
                                }
                                if (result.durationVerified) {
                                    val owner = reply.owner
                                    if (owner != null || reply.platform == selected.platform && initial === round) {
                                        round?.finish(failed, reply.platform)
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
                                    round?.let(::triggerSearch)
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
                                    round?.let(::triggerSearch)
                                }
                            }
                        }
                    }
                }
            }
            val fallbackReady = pickBestUnverified()
            if (fallbackReady != null) {
                round?.finish(failed)
                return@coroutineScope fallbackReady
            }
            round?.finish(failed)
            failure
        } finally {
            unsubscribe?.invoke()
            primaryGraceJob?.cancel()
            unverifiedDeadlineJob?.cancel()
            jobs.forEach { it.cancel() }
            replies.cancel()
        }
    }

    private companion object {
        /** 原源未熔断时的宽限等待时长（毫秒），超时未返回才触发跨平台搜源。 */
        const val PRIMARY_GRACE_MS = 2_500L
        /** 已有 L2 时长未知兜底时，继续等待其他平台寻找 L1 的最长预算（毫秒）。 */
        const val UNVERIFIED_FALLBACK_WAIT_MS = 7_000L
        /** 跨平台候选同时解析直链的并发上限，保护脚本限流与时长探测线程池。 */
        const val MAX_CONCURRENT_ALTERNATIVE_RESOLVES = 2
        /** 单轮最多尝试的平台数（含原平台）。 */
        const val MAX_ATTEMPTED_PLATFORMS = 5
    }
}
