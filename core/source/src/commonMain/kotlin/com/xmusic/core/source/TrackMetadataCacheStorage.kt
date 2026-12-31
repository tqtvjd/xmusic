package com.xmusic.core.source

import com.xmusic.core.model.LyricData
import com.xmusic.core.model.OtherSourceMapping
import com.xmusic.core.model.Track
import kotlinx.serialization.Serializable

/** 写入时间缺失的条目来自旧版本，可展示并等待刷新。 */
@Serializable
data class TrackMetadataCacheEntry<T>(
    val value: T,
    val writtenAtEpochMs: Long? = null,
    val accessedAtEpochMs: Long? = null
)

fun Track.metadataCacheKey(): String = "${platform.id}:$id"

/** 旧候选损坏时允许重新搜索对应平台，不改变手动优选的有效期。 */
internal fun TrackMetadataCacheEntry<OtherSourceMapping>.validatedMapping(): TrackMetadataCacheEntry<OtherSourceMapping> {
    val rejected = mutableSetOf<String>()
    fun clean(track: Track): Track? = MetadataNormalizer.track(track, track.platform)
        .also { if (it == null) rejected += track.platform.id }
    val candidates = value.candidates.mapNotNull { candidate ->
        clean(candidate.track)?.let { candidate.copy(track = it) }
    }.distinctBy { it.track.platform to it.track.id }
    val preferred = value.preferred?.let(::clean)
    return copy(value = value.copy(
        candidates = candidates,
        preferred = preferred,
        isManualPreferred = preferred != null && value.isManualPreferred,
        searchedPlatformIds = value.searchedPlatformIds - rejected
    ))
}

/**
 * 歌词与封面的本地缓存持久化接口，供元数据层按「缓存优先」策略复用。
 */
interface TrackMetadataCacheStorage {
    suspend fun loadLyric(trackKey: String, nowEpochMs: Long): TrackMetadataCacheEntry<LyricData>? = null
    suspend fun saveLyric(trackKey: String, entry: TrackMetadataCacheEntry<LyricData>) {}
    suspend fun loadCover(trackKey: String, nowEpochMs: Long): TrackMetadataCacheEntry<String>? = null
    suspend fun saveCover(trackKey: String, entry: TrackMetadataCacheEntry<String>) {}
    suspend fun loadOtherSources(trackKey: String, nowEpochMs: Long): TrackMetadataCacheEntry<OtherSourceMapping>? = null
    suspend fun saveOtherSources(trackKey: String, entry: TrackMetadataCacheEntry<OtherSourceMapping>) {}
    suspend fun removeOtherSources(trackKey: String) {}
}

/**
 * 默认空实现（用于单元测试或未接入持久化场景）。
 */
object NoOpTrackMetadataCacheStorage : TrackMetadataCacheStorage
