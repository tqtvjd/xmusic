package com.xmusic.core.player

import com.xmusic.core.model.PlaybackMode
import com.xmusic.core.model.Track
import kotlinx.serialization.Serializable
import kotlin.random.Random

/**
 * 可序列化的播放队列快照，用于本地持久化与恢复。
 */
@Serializable
data class QueueSnapshot(
    val queue: List<Track> = emptyList(),
    val currentIndex: Int = -1,
    val playbackMode: PlaybackMode = PlaybackMode.REPEAT_ALL
)

/**
 * 跨平台播放队列与播放模式状态机。
 */
class PlaybackQueueManager(
    private val random: Random = Random.Default
) {
    private val playedHistory = mutableListOf<Long>()
    private val shuffleOrder = mutableListOf<Long>()
    private val ids = mutableListOf<Long>()
    private var nextId = 0L
    val currentId get() = ids.getOrNull(currentIndex)
    val entryIds get() = ids.toList()
    val hasPlayedPrevious get() = _queue.size > 1 && currentIndex in _queue.indices
    val playedIds get() = playedHistory.toList()
    fun idAt(index: Int) = ids.getOrNull(index)

    /** 在所有播放模式下记录当前队列内实际起播过的条目，切换播放模式时不清空。 */
    fun markPlaying() {
        val id = currentId ?: return
        if (playedHistory.lastOrNull() == id) return
        playedHistory.remove(id)
        playedHistory.add(id)
    }

    private fun ensureShuffleOrder() {
        if (ids.isEmpty()) {
            shuffleOrder.clear()
            return
        }
        if (shuffleOrder.size == ids.size && shuffleOrder.toSet() == ids.toSet()) return
        rebuildShuffleOrder(currentId)
    }

    private fun rebuildShuffleOrder(anchorId: Long?) {
        shuffleOrder.clear()
        if (ids.isEmpty()) return
        val idSet = ids.toSet()
        // 保留当前队列中已听过的播放顺序在前半段，当前曲目紧接其后，仅对未听曲目洗牌。
        for (id in playedHistory) {
            if (id in idSet && id != anchorId) {
                shuffleOrder.add(id)
            }
        }
        if (anchorId != null && anchorId in idSet) {
            shuffleOrder.add(anchorId)
        }
        val placed = shuffleOrder.toSet()
        val rest = ids.filter { it !in placed }.toMutableList()
        rest.shuffle(random)
        shuffleOrder.addAll(rest)
    }

    private val _queue = mutableListOf<Track>()
    val queue: List<Track> get() = _queue.toList()

    var currentIndex: Int = -1
        private set

    var playbackMode: PlaybackMode = PlaybackMode.REPEAT_ALL
        private set

    val currentTrack: Track?
        get() = _queue.getOrNull(currentIndex)

    fun setQueue(
        tracks: List<Track>, startIndex: Int = 0,
        restoredIds: List<Long> = emptyList(), played: List<Long> = emptyList()
    ): Track? {
        ids.clear()
        if (restoredIds.size == tracks.size && restoredIds.all { it > 0 && it < Long.MAX_VALUE / 2 } &&
            restoredIds.distinct().size == tracks.size
        ) {
            ids.addAll(restoredIds)
            nextId = maxOf(nextId, ids.maxOrNull() ?: 0L)
        } else repeat(tracks.size) { ids.add(++nextId) }
        playedHistory.clear()
        shuffleOrder.clear()
        _queue.clear()
        _queue.addAll(tracks)
        val idSet = ids.toSet()
        for (id in played) {
            if (id in idSet) {
                playedHistory.remove(id)
                playedHistory.add(id)
            }
        }
        currentIndex = if (_queue.isEmpty()) {
            -1
        } else {
            startIndex.coerceIn(0, _queue.lastIndex)
        }
        if (playbackMode == PlaybackMode.SHUFFLE) {
            rebuildShuffleOrder(currentId)
        }
        return currentTrack
    }

    fun addToQueue(track: Track) {
        val wasEmpty = _queue.isEmpty()
        val id = ++nextId
        _queue.add(track)
        ids.add(id)
        if (wasEmpty) {
            currentIndex = 0
        }
        if (playbackMode == PlaybackMode.SHUFFLE) {
            if (shuffleOrder.isEmpty()) {
                rebuildShuffleOrder(currentId)
            } else {
                shuffleOrder.add(id)
            }
        }
    }

    /**
     * 将曲目插入当前曲目的下一位（插队）。若该曲目正在播放则返回 false。
     */
    fun insertNext(track: Track): Boolean {
        if (_queue.isEmpty()) {
            addToQueue(track)
            return true
        }
        val safeCurrent = currentIndex.coerceIn(0, _queue.lastIndex)
        val existingIdx = _queue.indexOfFirst { it.platform == track.platform && it.id == track.id }
        if (existingIdx == safeCurrent) {
            return false
        }
        val id = if (existingIdx >= 0) ids.removeAt(existingIdx) else ++nextId
        if (existingIdx >= 0) {
            _queue.removeAt(existingIdx)
            if (existingIdx < currentIndex) {
                currentIndex -= 1
            }
        }
        val insertIndex = (currentIndex + 1).coerceIn(0, _queue.size)
        _queue.add(insertIndex, track)
        ids.add(insertIndex, id)
        if (playbackMode == PlaybackMode.SHUFFLE) {
            ensureShuffleOrder()
            shuffleOrder.remove(id)
            val curPos = shuffleOrder.indexOf(currentId)
            val targetPos = if (curPos >= 0) (curPos + 1).coerceIn(0, shuffleOrder.size) else shuffleOrder.size
            shuffleOrder.add(targetPos, id)
        }
        return true
    }

    /**
     * 将单曲插入当前队列并选中：
     * - 队列为空时直接入队并选中第 0 项；
     * - 若曲目已在队列中，保留原队列顺序，直接更新元数据并选中该项；
     * - 否则插入当前播放项的下一位并选中，不替换原有队列。
     */
    fun insertAndSelect(track: Track): Track {
        if (_queue.isEmpty()) {
            addToQueue(track)
            return track
        }
        val existingIdx = _queue.indexOfFirst { it.platform == track.platform && it.id == track.id }
        if (existingIdx >= 0) {
            _queue[existingIdx] = track
            currentIndex = existingIdx
            return track
        }
        val previousId = currentId
        val id = ++nextId
        val insertIndex = (currentIndex + 1).coerceIn(0, _queue.size)
        _queue.add(insertIndex, track)
        ids.add(insertIndex, id)
        currentIndex = insertIndex
        if (playbackMode == PlaybackMode.SHUFFLE) {
            if (shuffleOrder.isEmpty()) {
                rebuildShuffleOrder(id)
            } else {
                val prevPos = shuffleOrder.indexOf(previousId)
                val targetPos = if (prevPos >= 0) (prevPos + 1).coerceIn(0, shuffleOrder.size) else 0
                shuffleOrder.add(targetPos, id)
            }
        }
        return track
    }

    fun removeAt(index: Int): Track? {
        if (index !in _queue.indices) return currentTrack
        val removed = ids.removeAt(index)
        playedHistory.remove(removed)
        shuffleOrder.remove(removed)
        _queue.removeAt(index)
        currentIndex = when {
            _queue.isEmpty() -> -1
            index < currentIndex -> currentIndex - 1
            index == currentIndex -> currentIndex.coerceAtMost(_queue.lastIndex)
            else -> currentIndex
        }
        return currentTrack
    }

    fun clear() {
        ids.clear()
        playedHistory.clear()
        shuffleOrder.clear()
        _queue.clear()
        currentIndex = -1
    }

    fun selectIndex(index: Int): Track? {
        if (index !in _queue.indices) return null
        currentIndex = index
        return currentTrack
    }

    /**
     * 用同一首歌曲的新数据替换队列中的当前项（如补全封面）。
     */
    fun updateCurrentTrack(track: Track): Track? {
        if (currentIndex !in _queue.indices) return null
        _queue[currentIndex] = track
        return _queue[currentIndex]
    }

    fun setPlaybackMode(mode: PlaybackMode) {
        val wasShuffle = playbackMode == PlaybackMode.SHUFFLE
        playbackMode = mode
        if (mode == PlaybackMode.SHUFFLE) {
            if (!wasShuffle || shuffleOrder.size != ids.size) {
                rebuildShuffleOrder(currentId)
            }
        } else {
            shuffleOrder.clear()
        }
    }

    fun cyclePlaybackMode(): PlaybackMode {
        val nextMode = playbackMode.nextMode
        setPlaybackMode(nextMode)
        return nextMode
    }

    fun nextIndex(fromAutoEnd: Boolean): Int? {
        if (_queue.isEmpty()) return null
        val size = _queue.size
        val safeCurrent = currentIndex.coerceIn(0, size - 1)
        return when (playbackMode) {
            PlaybackMode.REPEAT_ONE -> {
                if (fromAutoEnd) safeCurrent else (safeCurrent + 1) % size
            }
            PlaybackMode.REPEAT_ALL -> (safeCurrent + 1) % size
            PlaybackMode.ORDER -> {
                if (safeCurrent + 1 < size) safeCurrent + 1 else null
            }
            PlaybackMode.SHUFFLE -> {
                if (size == 1) {
                    0
                } else {
                    ensureShuffleOrder()
                    val pos = shuffleOrder.indexOf(ids[safeCurrent]).takeIf { it >= 0 } ?: 0
                    val nextId = shuffleOrder[(pos + 1) % shuffleOrder.size]
                    ids.indexOf(nextId).takeIf { it >= 0 } ?: ((safeCurrent + 1) % size)
                }
            }
        }
    }

    fun nextAfterFailure(failed: Set<Long>, planned: Int?): Int? {
        val remaining = _queue.indices.filterNot { ids[it] in failed }
        if (remaining.isEmpty()) return null
        return when (playbackMode) {
            PlaybackMode.ORDER -> remaining.firstOrNull { it > currentIndex }
            PlaybackMode.SHUFFLE -> {
                planned?.takeIf { it in remaining } ?: run {
                    ensureShuffleOrder()
                    val curPos = shuffleOrder.indexOf(currentId).takeIf { it >= 0 } ?: 0
                    val size = shuffleOrder.size
                    (1 until size).firstNotNullOfOrNull { offset ->
                        val candidateId = shuffleOrder[(curPos + offset) % size]
                        ids.indexOf(candidateId).takeIf { it in remaining }
                    } ?: remaining.firstOrNull()
                }
            }
            else -> remaining.firstOrNull { it > currentIndex } ?: remaining.firstOrNull()
        }
    }

    fun selectPrevious(): Boolean {
        val index = previousIndex() ?: return false
        if (index !in ids.indices || index == currentIndex) return false
        selectIndex(index)
        return true
    }

    fun previousIndex(): Int? {
        if (_queue.isEmpty()) return null
        val size = _queue.size
        val safeCurrent = currentIndex.coerceIn(0, size - 1)
        return when (playbackMode) {
            PlaybackMode.ORDER -> if (safeCurrent > 0) safeCurrent - 1 else 0
            PlaybackMode.REPEAT_ALL,
            PlaybackMode.REPEAT_ONE -> (safeCurrent - 1 + size) % size
            PlaybackMode.SHUFFLE -> {
                if (size == 1) {
                    0
                } else {
                    ensureShuffleOrder()
                    val pos = shuffleOrder.indexOf(ids[safeCurrent]).takeIf { it >= 0 } ?: 0
                    val prevId = shuffleOrder[(pos - 1 + shuffleOrder.size) % shuffleOrder.size]
                    ids.indexOf(prevId).takeIf { it >= 0 } ?: ((safeCurrent - 1 + size) % size)
                }
            }
        }
    }

    fun toSnapshot(): QueueSnapshot {
        return QueueSnapshot(
            queue = queue,
            currentIndex = currentIndex,
            playbackMode = playbackMode
        )
    }

    fun restoreSnapshot(snapshot: QueueSnapshot) {
        playbackMode = snapshot.playbackMode
        setQueue(snapshot.queue, snapshot.currentIndex)
    }
}

/** 前台队列与未启动播放器时的快照共用同一轮换顺序。 */
val PlaybackMode.nextMode: PlaybackMode
    get() = when (this) {
        PlaybackMode.REPEAT_ALL -> PlaybackMode.REPEAT_ONE
        PlaybackMode.REPEAT_ONE -> PlaybackMode.SHUFFLE
        PlaybackMode.SHUFFLE -> PlaybackMode.ORDER
        PlaybackMode.ORDER -> PlaybackMode.REPEAT_ALL
    }
