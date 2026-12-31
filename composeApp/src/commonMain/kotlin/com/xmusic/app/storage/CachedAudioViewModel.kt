package com.xmusic.app.storage

import com.xmusic.core.model.PlaybackPreferences
import com.xmusic.core.model.Track
import com.xmusic.core.player.AudioCacheManager
import com.xmusic.core.player.CachedAudioEntry
import com.xmusic.core.player.AudioCacheInventory
import com.xmusic.core.player.MissingAudio
import com.xmusic.feature.mine.CachedAudioState
import com.xmusic.feature.mine.CachedFragmentItem
import com.xmusic.feature.mine.CachedSong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource

/** 串行处理读取与清理，避免旧快照覆盖删除结果。 */
class CachedAudioViewModel(
    private val audio: AudioCacheManager,
    private val coordinator: AppCacheCoordinator,
    private val knownTracks: () -> List<Track> = { emptyList() }
) {
    private val lock = Mutex()
    private val mutableState = MutableStateFlow(CachedAudioState())
    val state = mutableState.asStateFlow()

    private val repairLock = Mutex()
    private val failedAt = mutableMapOf<MissingAudio, TimeSource.Monotonic.ValueTimeMark>()

    suspend fun refresh(includeOther: Boolean, recover: Boolean = false) {
        val snapshot = lock.withLock { read(includeOther) } ?: return
        if (!recover || snapshot.missing.isEmpty() || !repairLock.tryLock()) return
        try {
            // 先发布已有列表，补全期间不占用清理、删除和调整上限使用的锁。
            withContext(Dispatchers.Default) {
                val known = snapshot.entries.associateBy { it.entry.track.id }
                failedAt.keys.retainAll(snapshot.missing.toSet())
                val pending = snapshot.missing.filter { file ->
                    known.containsKey(file.trackId) || failedAt[file]?.elapsedNow()?.let { it < 2.minutes } != true
                }
                var changed = false
                val batches = pending.chunked(2)
                for ((index, batch) in batches.withIndex()) {
                    val results = coroutineScope {
                        batch.map { file ->
                            async { file to recoverOne(file, known[file.trackId]?.entry?.track) }
                        }.awaitAll()
                    }
                    for ((file, ok) in results) {
                        if (ok) failedAt.remove(file) else failedAt[file] = TimeSource.Monotonic.markNow()
                    }
                    changed = changed || results.any { it.second }
                    // 首批及时刷新；大曲库按倍增间隔合并重扫，避免每补两首就遍历整个索引。
                    val done = index + 1
                    if (changed && (done == batches.size || (done and (done - 1)) == 0)) {
                        lock.withLock { read(false) }
                        changed = false
                    }
                }
            }
        } finally {
            repairLock.unlock()
        }
    }

    private suspend fun recoverOne(file: MissingAudio, known: Track?): Boolean = try {
        val local = known?.takeIf(file::matches) ?: audio.embeddedTrack(file)?.takeIf(file::matches)
        val track = if (local != null && local.artist.isNotBlank()) local else {
            val remote = try {
                withTimeoutOrNull(5000L) { coordinator.findTrack(file.platform, file.songMid) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            remote?.takeIf(file::matches) ?: local
        }
        track != null && audio.restoreMetadata(file, track)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        // 单个文件损坏、接口异常或清理竞争不影响其他条目。
        false
    }

    private suspend fun read(includeOther: Boolean): AudioCacheInventory? {
        return try {
            val other = if (includeOther) coordinator.getCacheUsage().otherBytes else mutableState.value.otherBytes
            withContext(Dispatchers.Default) {
                val snapshot = audio.inventory(knownTracks())
                mutableState.value = CachedAudioState(
                    songs = snapshot.entries.map { CachedSong(it.entry.track, it.entry.quality, it.bytes, it.lastTouchMs) },
                    audioBytes = snapshot.audioBytes,
                    fragmentBytes = snapshot.incompleteBytes,
                    otherBytes = other,
                    loading = false,
                    fragments = snapshot.fragments
                        .sortedByDescending { it.lastTouchMs }
                        .map {
                            CachedFragmentItem(
                                track = it.entry.track,
                                quality = it.entry.quality,
                                cachedBytes = it.cachedBytes,
                                totalBytes = it.totalBytes,
                                touchedMs = it.lastTouchMs
                            )
                        }
                )
                snapshot
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            mutableState.value = mutableState.value.copy(loading = false, failed = true, busy = false)
            null
        }
    }

    private suspend fun change(action: suspend () -> Unit): Boolean = lock.withLock {
        mutableState.value = mutableState.value.copy(busy = true)
        val success = try {
            action()
            true
        } catch (cancelled: CancellationException) {
            mutableState.value = mutableState.value.copy(busy = false)
            throw cancelled
        } catch (_: Exception) {
            false
        }
        try {
            read(true)
        } finally {
            if (mutableState.value.busy) mutableState.value = mutableState.value.copy(busy = false)
        }
        success
    }

    suspend fun setLimit(bytes: Long): Boolean = lock.withLock {
        val current = mutableState.value
        try {
            coordinator.updateMaxAudioCacheSizeBytes(bytes)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return@withLock false
        }
        val actualAudioBytes = runCatching { audio.getCacheSizeBytes() }.getOrDefault(current.audioBytes)
        // 仅在关闭、上限小于当前占用或后台磁盘占用已变化时静默重扫索引；不切换 busy 以避免顶部进度条闪烁与整页跳动。
        val needsRescan = bytes == PlaybackPreferences.CACHE_DISABLED ||
            (bytes > 0L && bytes < current.audioBytes) ||
            actualAudioBytes != current.audioBytes ||
            current.loading ||
            current.failed
        if (needsRescan) {
            read(includeOther = false)
        }
        true
    }

    suspend fun deleteFragment(fragment: CachedFragmentItem): Boolean = lock.withLock {
        try {
            audio.evictTrackCache(fragment.track.id, fragment.track.platform.id, fragment.quality.lxKey)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return@withLock false
        }
        read(includeOther = false)
        true
    }

    suspend fun clearFragments(): Boolean = lock.withLock {
        try {
            audio.clearIncomplete()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return@withLock false
        }
        read(includeOther = false)
        true
    }

    suspend fun clearOther() = change { coordinator.clearOtherCaches() }
    suspend fun clearAll() = change { coordinator.clearAllCaches() }
    suspend fun delete(songs: List<CachedSong>) = change {
        audio.deleteCachedSongs(songs.map { CachedAudioEntry(it.track, it.quality, it.track.durationMs) })
    }
}
