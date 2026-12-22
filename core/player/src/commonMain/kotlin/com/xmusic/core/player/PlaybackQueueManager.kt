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
    /** 当前曲目在 [playedHistory] 中的游标位置；-1 表示尚未入史。 */
    private var historyCursor: Int = -1
    private val shuffleOrder = mutableListOf<Long>()
    private val ids = mutableListOf<Long>()
    private var nextId = 0L
    val currentId get() = ids.getOrNull(currentIndex)
    val entryIds get() = ids.toList()
    /**
     * 当前队列是否可回退上一首：
     * - 存在历史回退路径时，任何模式（含 ORDER 第 0 首）均可回退；
     * - 无历史时，非 ORDER 模式多曲队列可循环回退，ORDER 模式需 currentIndex > 0。
     */
    val hasPlayedPrevious: Boolean
        get() = _queue.size > 1 && currentIndex in _queue.indices && (
            hasHistoryPrevious || playbackMode != PlaybackMode.ORDER || currentIndex > 0
        )
    /** 是否存在可沿真实播放历史回退的上一首。 */
    val hasHistoryPrevious: Boolean
        get() = historyPreviousIndex() != null
    val playedIds: List<Long>
        get() {
            val curId = currentId
            return when {
                historyCursor in playedHistory.indices && playedHistory[historyCursor] == curId ->
                    playedHistory.subList(0, historyCursor + 1).toList()
                curId != null && curId in playedHistory ->
                    playedHistory.subList(0, playedHistory.indexOf(curId) + 1).toList()
                else -> playedHistory.toList()
            }
        }
    fun idAt(index: Int) = ids.getOrNull(index)

    /**
     * 在所有播放模式下记录当前队列内实际起播过的条目，切换播放模式时不清空。
     * 若当前曲目正是通过上一首回退到达的游标位置，则保持历史顺序不被破坏。
     */
    fun markPlaying() {
        val id = currentId ?: return
        if (historyCursor in playedHistory.indices && playedHistory[historyCursor] == id) return
        // 若正好沿着既有历史前进一步（例如先上一首再下一首），直接推进游标。
        if (historyCursor + 1 in playedHistory.indices && playedHistory[historyCursor + 1] == id) {
            historyCursor++
            return
        }
        // 从历史中间切向新分支时，截断游标之后的旧未来路径。
        if (historyCursor in 0 until playedHistory.lastIndex) {
            while (playedHistory.lastIndex > historyCursor) {
                playedHistory.removeAt(playedHistory.lastIndex)
            }
        }
        val existingIdx = playedHistory.indexOf(id)
        if (existingIdx >= 0) {
            playedHistory.removeAt(existingIdx)
        }
        playedHistory.add(id)
        historyCursor = playedHistory.lastIndex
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
        // 仅保留截至当前游标的已听历史在前半段，当前曲目紧接其后，未听曲目随机洗牌在后半段。
        val activeHistory = if (historyCursor in playedHistory.indices) {
            playedHistory.subList(0, historyCursor + 1)
        } else {
            playedHistory
        }
        for (id in activeHistory) {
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
        historyCursor = -1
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
        val curId = currentId
        historyCursor = when {
            playedHistory.isEmpty() -> -1
            curId != null && curId in playedHistory -> playedHistory.indexOf(curId)
            else -> playedHistory.lastIndex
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
        val removedHistoryIdx = playedHistory.indexOf(removed)
        if (removedHistoryIdx >= 0) {
            playedHistory.removeAt(removedHistoryIdx)
            historyCursor = when {
                playedHistory.isEmpty() -> -1
                removedHistoryIdx < historyCursor -> historyCursor - 1
                removedHistoryIdx == historyCursor -> (historyCursor - 1).coerceAtMost(playedHistory.lastIndex)
                else -> historyCursor.coerceAtMost(playedHistory.lastIndex)
            }
        }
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
        historyCursor = -1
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

    private fun historyPreviousIndex(): Int? {
        if (playedHistory.isEmpty() || _queue.size <= 1) return null
        val curId = currentId
        if (historyCursor in playedHistory.indices && playedHistory[historyCursor] == curId) {
            if (historyCursor <= 0) return null
            val prevId = playedHistory[historyCursor - 1]
            return ids.indexOf(prevId).takeIf { it >= 0 && it != currentIndex }
        }
        // 当前曲目尚未触发 markPlaying()（如加载中即点上一首），回退到历史游标指向的上一首。
        if (historyCursor in playedHistory.indices) {
            val prevId = playedHistory[historyCursor]
            return ids.indexOf(prevId).takeIf { it >= 0 && it != currentIndex }
        }
        return null
    }

    fun selectPrevious(): Boolean {
        val curId = currentId
        val fromHistory = historyPreviousIndex()
        if (fromHistory != null) {
            if (historyCursor in playedHistory.indices && playedHistory[historyCursor] == curId) {
                historyCursor--
            }
            selectIndex(fromHistory)
            return true
        }
        val index = previousIndex() ?: return false
        if (index !in ids.indices || index == currentIndex) return false
        // 历史已退到起点后按模式默认规则继续往回翻：将目标插至历史头部并置游标为 0，
        // 避免起播 markPlaying() 将其追加到末尾导致下一轮上一首乒乓死循环。
        val targetId = ids[index]
        playedHistory.remove(targetId)
        playedHistory.add(0, targetId)
        historyCursor = 0
        selectIndex(index)
        return true
    }

    fun previousIndex(): Int? {
        if (_queue.isEmpty()) return null
        historyPreviousIndex()?.let { return it }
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
