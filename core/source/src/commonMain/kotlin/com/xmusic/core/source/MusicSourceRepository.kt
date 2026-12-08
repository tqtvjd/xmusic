package com.xmusic.core.source

import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.Track

/**
 * 音源统一调度仓库接口，负责聚合元数据搜索与自定义脚本播放链接解析。
 */
interface MusicSourceRepository {
    fun supportedSearchPlatforms(): List<MusicPlatform>

    suspend fun search(
        platform: MusicPlatform,
        keyword: String,
        page: Int = 1,
        limit: Int = 20
    ): AppResult<SearchResult>

    suspend fun getLyric(track: Track): AppResult<LyricData>

    suspend fun resolvePlayUrl(
        track: Track,
        preferredQuality: AudioQuality = AudioQuality.HIGH_320K,
        allowFallback: Boolean = true
    ): AppResult<ResolvedMusicUrl>
}
