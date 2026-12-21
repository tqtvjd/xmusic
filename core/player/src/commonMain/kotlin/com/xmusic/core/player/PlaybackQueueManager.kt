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
    private val history = ArrayDeque<Long>()
    private val ids = mutableListOf<Long>()
    private var nextId = 0L
    val currentId get() = ids.getOrNull(currentIndex)
    val entryIds get() = ids.toList()
    val hasPlayedPrevious get() = history.any { it != currentId }
    val playedIds get() = history.toList()
    fun idAt(index: Int) = ids.getOrNull(index)

    fun markPlaying() {
        val id = currentId ?: return
        if (playbackMode != PlaybackMode.SHUFFLE || history.lastOrNull() == id) return
        history.addLast(id)
        if (history.size > ids.size + 1) history.removeFirst()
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
        history.clear()
        _queue.clear()
        _queue.addAll(tracks)
        history.addAll(played.takeLast(tracks.size + 1).filter { it in ids })
        currentIndex = if (_queue.isEmpty()) {
            -1
        } else {
            startIndex.coerceIn(0, _queue.lastIndex)
        }
        return currentTrack
    }

    fun addToQueue(track: Track) {
        val wasEmpty = _queue.isEmpty()
        _queue.add(track)
        ids.add(++nextId)
        if (wasEmpty) {
            currentIndex = 0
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
        val insertIndex = (currentIndex + 1).coerceIn(0, _queue.size)
        _queue.add(insertIndex, track)
        ids.add(insertIndex, ++nextId)
        currentIndex = insertIndex
        return track
    }

    fun removeAt(index: Int): Track? {
        if (index !in _queue.indices) return currentTrack
        val removed = ids.removeAt(index)
        history.removeAll { it == removed }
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
        history.clear()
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
        history.clear()
        playbackMode = mode
    }

    fun cyclePlaybackMode(): PlaybackMode {
        val nextMode = playbackMode.nextMode
        playbackMode = nextMode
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
                    var candidate = random.nextInt(size)
                    while (candidate == safeCurrent) {
                        candidate = random.nextInt(size)
                    }
                    candidate
                }
            }
        }
    }

    fun nextAfterFailure(failed: Set<Long>, planned: Int?): Int? {
        val remaining = _queue.indices.filterNot { ids[it] in failed }
        return when (playbackMode) {
            PlaybackMode.ORDER -> remaining.firstOrNull { it > currentIndex }
            PlaybackMode.SHUFFLE -> planned?.takeIf { it in remaining } ?: remaining.randomOrNull(random)
            else -> remaining.firstOrNull { it > currentIndex } ?: remaining.firstOrNull()
        }
    }

    fun selectPrevious(): Boolean {
        val index = if (playbackMode == PlaybackMode.SHUFFLE) {
            while (history.isNotEmpty() && history.last() == currentId) history.removeLast()
            ids.indexOf(history.lastOrNull() ?: return false)
        } else previousIndex() ?: return false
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
            PlaybackMode.REPEAT_ONE,
            PlaybackMode.SHUFFLE -> (safeCurrent - 1 + size) % size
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
