package com.xmusic.core.source

import com.xmusic.core.model.AlbumDetail
import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.ArtistDetail
import com.xmusic.core.model.LeaderboardItem
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.SearchHotKeyword
import com.xmusic.core.model.SongListDetail
import com.xmusic.core.model.SongListPage
import com.xmusic.core.model.SongListSort
import com.xmusic.core.model.SongListSortOption
import com.xmusic.core.model.SongListTags
import com.xmusic.core.model.Track

/**
 * 单平台音乐元数据适配器接口（仅负责公开搜索、歌词、歌单与排行榜元数据，不包含音频直链解析）。
 */
interface MusicMetadataProvider {
    val platform: MusicPlatform

    /** 按平台原始歌曲标识读取公开元数据，不解析播放地址。 */
    suspend fun trackById(songMid: String): Track? = null

    suspend fun search(
        keyword: String,
        page: Int = 1,
        limit: Int = 20
    ): AppResult<SearchResult>

    suspend fun searchSongLists(
        keyword: String,
        page: Int = 1,
        limit: Int = 20
    ): AppResult<SongListPage> =
        AppResult.Failure(AppError.UnsupportedAction("${platform.displayName} 暂不支持歌单搜索"))

    suspend fun getLyric(track: Track): AppResult<LyricData>

    /**
     * 获取歌曲封面地址，默认回退到列表阶段已带上的封面。
     */
    suspend fun getCover(track: Track): AppResult<String> {
        val cover = track.coverUrl?.trim()?.takeIf { it.isNotEmpty() }
            ?: return AppResult.Failure(AppError.UnsupportedAction("${platform.displayName} 暂不支持获取封面"))
        return AppResult.Success(cover)
    }

    fun getSongListSorts(): List<SongListSortOption> = listOf(
        SongListSortOption(id = "hot", name = "最热"),
        SongListSortOption(id = "new", name = "最新")
    )

    fun getSongListTags(): SongListTags = SongListTags()

    suspend fun getSongLists(
        sort: SongListSort = SongListSort.HOT,
        page: Int = 1,
        limit: Int = 30,
        sortId: String? = null,
        tagId: String? = null
    ): AppResult<SongListPage> =
        AppResult.Failure(AppError.UnsupportedAction("${platform.displayName} 暂不支持歌单广场"))

    suspend fun getSongListDetail(
        listId: String,
        page: Int = 1,
        limit: Int = 50
    ): AppResult<SongListDetail> =
        AppResult.Failure(AppError.UnsupportedAction("${platform.displayName} 暂不支持歌单详情"))

    fun getLeaderboards(): List<LeaderboardItem> = emptyList()

    suspend fun getLeaderboardTracks(
        bangId: String,
        page: Int = 1,
        limit: Int = 50
    ): AppResult<SearchResult> =
        AppResult.Failure(AppError.UnsupportedAction("${platform.displayName} 暂不支持排行榜"))

    /**
     * 获取该平台公开热门搜索词列表。
     */
    suspend fun getHotSearchKeywords(): AppResult<List<SearchHotKeyword>> =
        AppResult.Failure(AppError.UnsupportedAction("${platform.displayName} 暂不支持热门搜索"))

    /**
     * 获取该平台公开实时搜索联想词（Suggest）。
     */
    suspend fun getSearchSuggestions(keyword: String): AppResult<List<String>> =
        AppResult.Failure(AppError.UnsupportedAction("${platform.displayName} 暂不支持搜索联想"))

    /**
     * 获取歌手详情（含热门歌曲与专辑列表）。
     */
    suspend fun getArtistDetail(
        artistId: String,
        artistName: String
    ): AppResult<ArtistDetail> =
        AppResult.Failure(AppError.UnsupportedAction("${platform.displayName} 暂不支持歌手详情"))

    /**
     * 获取专辑详情（含专辑信息与曲目列表）。
     */
    suspend fun getAlbumDetail(
        albumId: String,
        albumName: String,
        artistName: String
    ): AppResult<AlbumDetail> =
        AppResult.Failure(AppError.UnsupportedAction("${platform.displayName} 暂不支持专辑详情"))
}
