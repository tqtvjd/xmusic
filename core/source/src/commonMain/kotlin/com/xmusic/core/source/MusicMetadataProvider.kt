package com.xmusic.core.source

import com.xmusic.core.model.AppResult
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track

/**
 * 单平台音乐元数据适配器接口（仅负责公开搜索与歌词元数据，不包含音频直链解析）。
 */
interface MusicMetadataProvider {
    val platform: MusicPlatform

    suspend fun search(
        keyword: String,
        page: Int = 1,
        limit: Int = 20
    ): AppResult<SearchResult>

    suspend fun getLyric(track: Track): AppResult<LyricData>
}
