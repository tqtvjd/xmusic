package com.xmusic.core.source

import com.xmusic.core.model.LyricData

/**
 * 歌词与封面的本地缓存持久化接口，供元数据层按「缓存优先」策略复用。
 */
interface TrackMetadataCacheStorage {
    fun loadLyric(trackKey: String): LyricData?
    fun saveLyric(trackKey: String, lyric: LyricData)
    fun loadCover(trackKey: String): String?
    fun saveCover(trackKey: String, url: String)
}

/**
 * 默认空实现（用于单元测试或未接入持久化场景）。
 */
object NoOpTrackMetadataCacheStorage : TrackMetadataCacheStorage {
    override fun loadLyric(trackKey: String): LyricData? = null
    override fun saveLyric(trackKey: String, lyric: LyricData) = Unit
    override fun loadCover(trackKey: String): String? = null
    override fun saveCover(trackKey: String, url: String) = Unit
}
