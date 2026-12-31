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
