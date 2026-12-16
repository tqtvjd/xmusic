package com.xmusic.feature.player

import com.xmusic.core.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 用户级歌词偏移本地持久化接口。
 *
 * 实现约定：读取失败或数据损坏时返回空表，不得抛出异常；
 * 0 值是否落库、容量上限、步进与范围钳制由 [LyricOffsetStore] 负责。
 */
interface LyricOffsetStorage {
    fun load(): Map<String, Long>
    fun save(offsets: Map<String, Long>)
}

/** 默认空实现（用于单元测试或未接入持久化场景）。 */
object NoOpLyricOffsetStorage : LyricOffsetStorage {
    override fun load(): Map<String, Long> = emptyMap()
    override fun save(offsets: Map<String, Long>) = Unit
}

/**
 * 用户级歌词偏移仓储：按「平台 + 曲目标识」保存，0 值不落库。
 *
 * - 容量上限 [MAX_ENTRIES]，超限按写入顺序淘汰最久未更新的记录；
 * - 值未变化时短路，不重复写盘；
 * - 传入 [persistScope] 时，整表序列化与写盘切到该作用域（生产环境为后台调度器）。
 */
class LyricOffsetStore(
    private val storage: LyricOffsetStorage,
    private val persistScope: CoroutineScope? = null
) {

    private var offsets: Map<String, Long> = sanitize(
        runCatching { storage.load() }.getOrElse { emptyMap() }
    )

    /** 待落盘版本号，用于让后台写盘只保留最新全量快照。 */
    private var persistRevision: Int = 0
    private val persistMutex = Mutex()

    /** 读取某首歌的用户偏移，没有记录时返回 0。 */
    fun offsetFor(track: Track): Long = offsets[track.lyricOffsetKey()] ?: 0L

    /** 写入某首歌的偏移并返回实际生效值（已吸附步进与 ±10 秒钳制）；0 值会删除记录。 */
    fun set(
        track: Track,
        requestedMs: Long
    ): Long = set(track.lyricOffsetKey(), requestedMs)

    fun set(
        key: String,
        requestedMs: Long
    ): Long {
        val applied = normalizeLyricOffset(requestedMs)
        val previous = offsets[key]
        // 等值短路：包括「本来就没有记录且目标依旧是 0」的情况，避免无意义写盘
        if (previous == applied || (previous == null && applied == 0L)) return applied

        offsets = if (applied == 0L) {
            offsets - key
        } else {
            withRecentEntry(key, applied)
        }
        persist()
        return applied
    }

    /** 当前全部偏移记录（按最近写入排序），主要用于测试与调试。 */
    fun all(): Map<String, Long> = offsets

    private fun withRecentEntry(key: String, value: Long): Map<String, Long> {
        val updated = LinkedHashMap<String, Long>(offsets)
        updated.remove(key)
        updated[key] = value
        while (updated.size > MAX_ENTRIES) {
            val oldestKey = updated.keys.firstOrNull() ?: break
            updated.remove(oldestKey)
        }
        return updated
    }

    private fun persist() {
        val snapshot = offsets
        val scope = persistScope
        if (scope == null) {
            runCatching { storage.save(snapshot) }
            return
        }
        // 快照是全量的：通过 Mutex 串行化并仅让最新一次修改真正落盘，避免旧快照后写覆盖新值
        val revision = ++persistRevision
        scope.launch {
            persistMutex.withLock {
                if (revision != persistRevision) return@withLock
                runCatching { storage.save(snapshot) }
            }
        }
    }

    private fun sanitize(raw: Map<String, Long>): Map<String, Long> {
        val cleaned = LinkedHashMap<String, Long>()
        raw.forEach { (key, value) ->
            val applied = normalizeLyricOffset(value)
            if (applied != 0L) cleaned[key] = applied
        }
        while (cleaned.size > MAX_ENTRIES) {
            val oldestKey = cleaned.keys.firstOrNull() ?: break
            cleaned.remove(oldestKey)
        }
        return cleaned
    }

    companion object {
        /** 偏移记录容量上限：超出后按写入顺序淘汰最久未更新的曲目。 */
        const val MAX_ENTRIES: Int = 200
    }
}
