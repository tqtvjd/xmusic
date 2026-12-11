package com.xmusic.core.source

import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.ResolvedMusicUrl
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeMark
import kotlin.time.TimeSource

private val PLAY_URL_TTL = 15.minutes
private const val MAX_PLAY_URLS = 256

/** 通过原子快照协调同步失效、并发解析和最近使用顺序。 */
internal class PlayUrlCache(private val timeSource: TimeSource) {
    data class Key(
        val generation: Long,
        val platform: MusicPlatform,
        val trackId: String,
        val quality: AudioQuality,
        val allowFallback: Boolean
    )

    data class Lookup(val revision: Long, val url: ResolvedMusicUrl?)

    private data class Entry(val url: ResolvedMusicUrl, val createdAt: TimeMark) {
        fun isFresh(): Boolean = createdAt.elapsedNow() < PLAY_URL_TTL
    }

    // 用普通类保持快照的引用相等语义，Map 的相等比较不考虑 LRU 顺序。
    private class Snapshot(
        val generation: Long? = null,
        val revision: Long = 0,
        val entries: Map<Key, Entry> = emptyMap()
    )

    private val state = MutableStateFlow(Snapshot())

    fun lookup(key: Key): Lookup {
        while (true) {
            val previous = state.value
            val generation = previous.generation
            if (generation == null || key.generation > generation) {
                val next = Snapshot(key.generation, previous.revision)
                if (state.compareAndSet(previous, next)) return Lookup(next.revision, null)
                continue
            }
            if (key.generation < generation) return Lookup(previous.revision, null)
            val entry = previous.entries[key] ?: return Lookup(previous.revision, null)
            val entries = LinkedHashMap(previous.entries)
            entries.remove(key)
            val hit = entry.takeIf { it.isFresh() }
            if (hit != null) entries[key] = hit
            val next = Snapshot(generation, previous.revision, entries)
            if (state.compareAndSet(previous, next)) return Lookup(next.revision, hit?.url)
        }
    }

    fun store(key: Key, revision: Long, url: ResolvedMusicUrl) {
        val entry = Entry(url, timeSource.markNow())
        state.update { previous ->
            if (key.generation != previous.generation || revision != previous.revision) {
                return@update previous
            }
            val entries = LinkedHashMap(previous.entries.filterValues { it.isFresh() })
            entries.remove(key)
            entries[key] = entry
            if (entries.size > MAX_PLAY_URLS) entries.remove(entries.keys.first())
            Snapshot(previous.generation, previous.revision, entries)
        }
    }

    fun invalidate(platform: MusicPlatform, trackId: String, quality: AudioQuality?) {
        state.update { previous ->
            val entries = previous.entries.filterNot { (key, entry) ->
                key.platform == platform && key.trackId == trackId &&
                    (quality == null || key.quality == quality || entry.url.quality == quality)
            }
            Snapshot(previous.generation, previous.revision + 1, entries)
        }
    }

    fun discardGeneration(generation: Long?) {
        state.update { previous ->
            if (generation == null || previous.generation != generation) previous
            else Snapshot(generation, previous.revision + 1)
        }
    }
}
