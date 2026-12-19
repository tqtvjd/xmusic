package com.xmusic.core.player

import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import kotlinx.coroutines.Job

/** 每次关闭都作废旧轮次。原平台任务始终归基础解析器所有。 */
internal class AutoSwitchPlugin(
    private val provider: TrackSourceFallbackProvider?,
    private val scores: PlatformPriorityTracker,
    private val enabled: () -> Boolean
) {
    private val tasks = mutableSetOf<Job>()
    private var revision = 0L

    fun disable() {
        revision++
        tasks.toList().forEach { it.cancel() }
        tasks.clear()
    }

    fun begin(): Round? = if (provider != null && runCatching(enabled).getOrDefault(false)) Round(revision) else null

    inner class Round(private val version: Long) {
        val valid get() = version == revision && runCatching(enabled).getOrDefault(false)
        fun skip(platform: MusicPlatform) = valid && scores.isCircuitBroken(platform)
        fun attach(job: Job) {
            if (!valid) job.cancel() else {
                tasks += job
                job.invokeOnCompletion { tasks.remove(job) }
            }
        }

        fun searches(original: Track): List<suspend () -> List<Track>> =
            (provider as? PlatformSearches)?.searches(original)
                ?: listOf<suspend () -> List<Track>>({ provider?.findFallbackCandidates(original).orEmpty() })

        fun order(tracks: List<Track>) = scores.sortCandidatesByPriority(tracks.distinctBy { it.platform })

        fun finish(failed: Set<MusicPlatform>, winner: MusicPlatform? = null) {
            if (!valid) return
            failed.filterNot { it == winner }.forEach(scores::recordFailure)
            if (winner != null) scores.recordSuccess(winner)
        }
    }
}

/** 各平台独立返回，慢平台不会阻塞已有的匹配结果。 */
class PlatformSearches(
    private val search: suspend (Track, MusicPlatform) -> List<Track>
) : TrackSourceFallbackProvider {
    internal fun searches(original: Track): List<suspend () -> List<Track>> =
        MusicPlatform.entries.filter { it != MusicPlatform.LOCAL && it != original.platform }
            .map { platform -> suspend { search(original, platform) } }

    override suspend fun findFallbackCandidates(track: Track) = searches(track).flatMap { it() }
}

internal class SmartSkipPlugin(private val enabled: () -> Boolean) {
    fun accepts(kind: FailureKind) = when (kind) {
        FailureKind.UNAVAILABLE -> true
        FailureKind.MISMATCH -> runCatching(enabled).getOrDefault(false)
        else -> false
    }
}
