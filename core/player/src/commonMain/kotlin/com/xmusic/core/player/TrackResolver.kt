package com.xmusic.core.player

import com.xmusic.core.model.AppError
import com.xmusic.core.model.isSourceMaintenance
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.AutoSwitchSourceMode
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.Track
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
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
        val eligible: () -> Boolean = { true }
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
        position: () -> Long = { 0L }
    ): Resolution {
        val mode = runCatching(autoSwitchMode).getOrDefault(AutoSwitchSourceMode.DISABLED)
        val qualityFirst = auto && mode == AutoSwitchSourceMode.QUALITY_FIRST
        val primaryCacheQualities = if (qualityFirst) listOf(quality) else quality.fallbackOrder()
        val checked = if (!onlineOnly && !alternativesOnly && cache != null) {
            var rejection: Resolution.Failed? = null
            withTimeoutOrNull(2_000L) {
                checkCache(cache, selected, original, primaryCacheQualities, position) { rejection = it }
            } ?: rejection ?: unknown
        } else null
        if (checked is Resolution.Ready) return checked

        val result = if (qualityFirst) {
            // 音质优先：第一阶段跨平台严格查找偏好音质；若全部不可用，第二阶段再允许双向音质回退兜底。
            val strictResult = withTimeoutOrNull(12_000L) {
                race(original, selected, quality, auto = true, alternativesOnly, onlineOnly, position, allowFallback = false)
            } ?: Resolution.Failed(AppError.Timeout("查找音频超时"), FailureKind.GLOBAL)
            if (strictResult is Resolution.Ready ||
                (strictResult is Resolution.Failed && strictResult.kind == FailureKind.MAINTENANCE)
            ) {
                strictResult
            } else {
                val fallbackCacheQualities = quality.fallbackOrder().filterNot { it == quality }
                val fallbackCached = if (!onlineOnly && !alternativesOnly && cache != null && fallbackCacheQualities.isNotEmpty()) {
                    withTimeoutOrNull(1_500L) {
                        checkCache(cache, selected, original, fallbackCacheQualities, position) {}
                    }
                } else null
                if (fallbackCached is Resolution.Ready) {
                    fallbackCached
                } else {
                    val fallbackResult = withTimeoutOrNull(12_000L) {
                        race(original, selected, quality, auto = true, alternativesOnly, onlineOnly, position, allowFallback = true)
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
                race(original, selected, quality, auto, alternativesOnly, onlineOnly, position, allowFallback = true)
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
            if (measured == null || original.durationMs <= 0) {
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
            return Resolution.Ready(selected, EnginePlayTarget.Cached(q), measured)
        }
        return rejected ?: Resolution.Failed(AppError.PlaybackError("无完整缓存"))
    }

    private suspend fun validateStreamUrl(original: Track, candidate: Track, url: ResolvedMusicUrl): Resolution {
        if (url.url.isBlank()) return Resolution.Failed(AppError.PlaybackError("播放链接为空"))
        val actual = prober?.let {
            withTimeoutOrNull(7_200L) { duration { it.probeDurationMs(url.url, url.headers) } }
        }
        if (prober != null && (actual == null || original.durationMs <= 0)) return unknown
        if (actual != null && TrialClipDetector.isTrialClip(actual, original.durationMs)) return mismatch
        return Resolution.Ready(candidate, EnginePlayTarget.Stream(url), actual)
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
        // 拿到 30 秒试听片段时，在同平台继续尝试其他就近音质（最多额外 2 档），避免漏掉同平台完整版。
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
                    if (altChecked is Resolution.Ready) return altChecked
                }
            }
        }
        return firstChecked
    }

    private sealed interface Reply {
        data class Enabled(val owner: AutoSwitchPlugin.Round) : Reply
        data class Candidates(val tracks: List<Track>, val owner: AutoSwitchPlugin.Round, val failed: MusicPlatform? = null) : Reply
        data class Completed(val platform: MusicPlatform, val result: Resolution?, val owner: AutoSwitchPlugin.Round?) : Reply
    }

    private suspend fun race(
        original: Track, selected: Track, quality: AudioQuality, auto: Boolean, alternativesOnly: Boolean,
        refresh: Boolean, position: () -> Long, allowFallback: Boolean
    ): Resolution = coroutineScope {
        var round = if (auto) plugin.begin() else null
        val initial = round
        val replies = Channel<Reply>(Channel.UNLIMITED)
        val jobs = mutableListOf<kotlinx.coroutines.Job>()
        val failed = mutableSetOf<MusicPlatform>()
        var failure = Resolution.Failed(AppError.PlaybackError("没有可播放的资源"))
        var pending = 0
        fun start(track: Track, owner: AutoSwitchPlugin.Round? = null) {
            pending++
            val job = launch {
                val result = attempt {
                    if (refresh) invalidateUrl(track)
                    online(original, track, quality, if (round != null) 5_000L else 15_000L, allowFallback)
                }
                replies.send(Reply.Completed(track.platform, result, owner))
            }
            jobs += job
            if (track.platform != selected.platform) {
                job.invokeOnCompletion { cause ->
                    if (cause != null) replies.trySend(Reply.Completed(track.platform, null, owner))
                }
                owner?.attach(job)
            }
        }
        val attempted = mutableSetOf(selected.platform)
        var deferredPrimary = !alternativesOnly && round?.skip(selected.platform) == true
        if (!alternativesOnly && !deferredPrimary) start(selected)
        fun search(owner: AutoSwitchPlugin.Round) {
            if (!owner.valid) return
            val searches = runCatching { owner.searches(original) }.getOrDefault(emptyList())
            for (search in searches) {
                pending++
                val job = launch {
                    val reply = try {
                        val tracks = withTimeoutOrNull(3500L) { search.query() }
                        Reply.Candidates(tracks.orEmpty(), owner, search.platform.takeIf { tracks == null })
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
        val unsubscribe = if (auto) plugin.observeEnabled { replies.trySend(Reply.Enabled(it)) } else null
        val available = ArrayDeque<Reply>()
        round?.let(::search)
        try {
            while (pending > 0 || deferredPrimary) {
                // 熔断只影响请求顺序，候选耗尽时给原平台一次探测机会。
                if (pending == 0) {
                    deferredPrimary = false
                    start(selected)
                }
                if (available.isEmpty()) {
                    val batch = mutableListOf(replies.receive())
                    // 只比较此刻已经到达的同批回复，不等待慢平台。
                    while (true) batch.add(replies.tryReceive().getOrNull() ?: break)
                    val owner = round
                    available.addAll(batch.sortedByDescending { msg ->
                        when {
                            msg is Reply.Completed && msg.result is Resolution.Ready ->
                                owner?.priority(msg.platform) ?: 0
                            msg is Reply.Candidates -> msg.tracks.maxOfOrNull { msg.owner.priority(it.platform) } ?: 0
                            else -> Int.MAX_VALUE
                        }
                    })
                }
                val reply = available.removeFirst()
                if (reply !is Reply.Enabled) pending--
                currentCoroutineContext().ensureActive()
                when (reply) {
                    is Reply.Enabled -> if (reply.owner.valid) {
                        round = reply.owner
                        failed.clear()
                        search(reply.owner)
                    }
                    is Reply.Candidates -> if (reply.owner.valid) {
                        reply.failed?.let(failed::add)
                        reply.owner.order(reply.tracks).forEach {
                            if (attempted.size < 5 && attempted.add(it.platform)) start(it, reply.owner)
                        }
                    }
                    is Reply.Completed -> {
                        if (reply.owner?.valid == false) continue
                        when (val result = reply.result) {
                            null -> Unit
                            is Resolution.Ready -> {
                                val latest = position()
                                if (result.duration != null && latest >= result.duration) {
                                    // 无效断点不能归咎于提供音频的平台。
                                    if (latest < original.durationMs) failed += reply.platform
                                    if (failure.kind < unknown.kind) failure = unknown
                                    continue
                                }
                                val owner = reply.owner
                                if (owner != null || reply.platform == selected.platform && initial === round) {
                                    round?.finish(failed, reply.platform)
                                }
                                return@coroutineScope if (owner == null) result else result.copy(eligible = { owner.valid })
                            }
                            is Resolution.Failed -> {
                                // 整个脚本不可用，终止本轮并取消仍在路上的候选，不提交平台评分。
                                if (result.kind == FailureKind.MAINTENANCE) return@coroutineScope result
                                if (result.kind != FailureKind.GLOBAL) failed += reply.platform
                                if (result.kind >= failure.kind) failure = result
                            }
                        }
                    }
                }
            }
            round?.finish(failed)
            failure
        } finally {
            unsubscribe?.invoke()
            jobs.forEach { it.cancel() }
            replies.cancel()
        }
    }
}
