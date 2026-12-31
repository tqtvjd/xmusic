package com.xmusic.core.player

import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update

/** 每次关闭都作废旧轮次。原平台任务始终归基础解析器所有。 */
internal class AutoSwitchPlugin(
    private val provider: TrackSourceFallbackProvider?,
    private val scores: PlatformPriorityTracker,
    private val enabled: () -> Boolean
) {
    // Job 完成回调可能来自其他线程。注销与关闭共享同一份原子快照。
    private data class Registry(
        val revision: Long = 0L,
        val tasks: Set<Job> = emptySet(),
        val waiting: Set<(Round) -> Unit> = emptySet()
    )
    private val registry = MutableStateFlow(Registry())

    fun observeEnabled(callback: (Round) -> Unit): () -> Unit {
        registry.update { it.copy(waiting = it.waiting + callback) }
        return { registry.update { it.copy(waiting = it.waiting - callback) } }
    }

    fun enable() {
        val previous = registry.getAndUpdate { it.copy(revision = it.revision + 1) }
        previous.waiting.forEach { callback -> begin()?.let(callback) }
    }

    fun disable() {
        val previous = registry.getAndUpdate { it.copy(revision = it.revision + 1, tasks = emptySet()) }
        previous.tasks.forEach { it.cancel() }
    }

    fun begin(): Round? = if (provider != null && runCatching(enabled).getOrDefault(false)) Round(registry.value.revision) else null

    inner class Round(private val version: Long) {
        val valid get() = version == registry.value.revision && runCatching(enabled).getOrDefault(false)
        fun skip(platform: MusicPlatform) = valid && scores.isCircuitBroken(platform)
        fun attach(job: Job) {
            registry.update {
                if (it.revision == version) it.copy(tasks = it.tasks + job) else it
            }
            job.invokeOnCompletion { registry.update { it.copy(tasks = it.tasks - job) } }
            if (!valid) job.cancel()
        }

        fun searches(original: Track, requiredQuality: AudioQuality? = null): List<CandidateSearch> =
            provider?.searches(original, requiredQuality).orEmpty()

        suspend fun cachedCandidates(original: Track, requiredQuality: AudioQuality? = null): List<Track> =
            provider?.cachedCandidates(original, requiredQuality).orEmpty()

        fun priority(platform: MusicPlatform) = scores.scoreOf(platform)
        fun order(tracks: List<Track>) = scores.sortCandidatesByPriority(tracks.distinctBy { it.platform to it.id })

        fun finish(failed: Set<MusicPlatform>, winner: MusicPlatform? = null) {
            if (!valid) return
            failed.filterNot { it == winner }.forEach(scores::recordFailure)
            if (winner != null) scores.recordSuccess(winner)
        }
    }
}

/** 各平台独立返回，慢平台不会阻塞已有的匹配结果。 */
class PlatformSearches private constructor(
    private val query: PlatformCandidateQuery,
    private val supportedPlatforms: () -> Set<MusicPlatform> = { emptySet() },
    private val includeOriginalPlatform: Boolean = false,
    private val supportedQualities: (MusicPlatform) -> Set<AudioQuality>? = { null },
    private val cachedLookup: (suspend (Track, Set<MusicPlatform>) -> List<Track>)? = null
) : TrackSourceFallbackProvider {
    private fun interface PlatformCandidateQuery {
        suspend fun search(original: Track, platform: MusicPlatform): CandidateSearchResult
    }

    constructor(search: suspend (Track, MusicPlatform) -> List<Track>) : this(
        query = PlatformCandidateQuery { original, platform -> CandidateSearchResult.Found(search(original, platform)) }
    )

    private fun targetPlatformsFor(original: Track, requiredQuality: AudioQuality?): List<MusicPlatform> {
        val declared = runCatching(supportedPlatforms).getOrDefault(emptySet())
            .filter { it != MusicPlatform.LOCAL }
            .toSet()
        val base = if (declared.isNotEmpty()) {
            MusicPlatform.entries.filter { it in declared }
        } else {
            MusicPlatform.entries.filter { it != MusicPlatform.LOCAL }
        }
        val byOrigin = if (includeOriginalPlatform) {
            base
        } else {
            base.filter { it != original.platform }
        }
        if (requiredQuality == null) return byOrigin
        return byOrigin.filter { platform ->
            val qualities = runCatching { supportedQualities(platform) }.getOrNull()
            qualities == null || requiredQuality in qualities
        }
    }

    override fun searches(original: Track): List<CandidateSearch> =
        searches(original, requiredQuality = null)

    override fun searches(original: Track, requiredQuality: AudioQuality?): List<CandidateSearch> {
        return targetPlatformsFor(original, requiredQuality)
            .map { platform -> CandidateSearch(platform) { query.search(original, platform) } }
    }

    override suspend fun cachedCandidates(
        original: Track,
        requiredQuality: AudioQuality?
    ): List<Track> {
        val lookup = cachedLookup ?: return emptyList()
        val allowed = targetPlatformsFor(original, requiredQuality).toSet()
        if (allowed.isEmpty()) return emptyList()
        return lookup(original, allowed).filter { it.platform in allowed }
    }

    override suspend fun findFallbackCandidates(track: Track): List<Track> =
        searches(track).flatMap { (it.query() as? CandidateSearchResult.Found)?.tracks.orEmpty() }

    companion object {
        /** 显式返回 [CandidateSearchResult]，避免使用异常控制流通知平台失败计分。 */
        fun withResult(
            supportedPlatforms: () -> Set<MusicPlatform> = { emptySet() },
            includeOriginalPlatform: Boolean = false,
            supportedQualities: (MusicPlatform) -> Set<AudioQuality>? = { null },
            cachedLookup: (suspend (Track, Set<MusicPlatform>) -> List<Track>)? = null,
            search: suspend (Track, MusicPlatform) -> CandidateSearchResult
        ): PlatformSearches = PlatformSearches(
            query = PlatformCandidateQuery { original, platform -> search(original, platform) },
            supportedPlatforms = supportedPlatforms,
            includeOriginalPlatform = includeOriginalPlatform,
            supportedQualities = supportedQualities,
            cachedLookup = cachedLookup
        )
    }
}

internal fun interface DurationSkipPolicy {
    fun acceptsMismatch(): Boolean
}

internal class SmartSkipPlugin(private val enabled: () -> Boolean) : DurationSkipPolicy {
    override fun acceptsMismatch() = runCatching(enabled).getOrDefault(false)
}
