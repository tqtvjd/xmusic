package com.xmusic.core.source

import com.xmusic.core.model.AlbumDetail
import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.ArtistDetail
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.LeaderboardItem
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.LyricSearchCandidate
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.SearchHotKeyword
import com.xmusic.core.model.SongListDetail
import com.xmusic.core.model.SongListPage
import com.xmusic.core.model.SongListSort
import com.xmusic.core.model.SongListSortOption
import com.xmusic.core.model.SongListTags
import com.xmusic.core.model.SwitchSourceCandidate
import com.xmusic.core.model.Track

/**
 * 音源统一调度仓库接口，负责聚合元数据搜索、歌单、排行榜与自定义脚本播放链接解析。
 */
interface MusicSourceRepository {
    suspend fun trackById(platform: MusicPlatform, songMid: String): Track? = null

    fun supportedSearchPlatforms(): List<MusicPlatform>

    suspend fun search(
        platform: MusicPlatform,
        keyword: String,
        page: Int = 1,
        limit: Int = 20
    ): AppResult<SearchResult>

    /**
     * 聚合搜索：并发查询所有已注册平台并按相关性合并排序。
     */
    suspend fun searchAll(
        keyword: String,
        page: Int = 1,
        limit: Int = 20
    ): AppResult<SearchResult> {
        val fallbackPlatform = supportedSearchPlatforms().firstOrNull()
            ?: return AppResult.Failure(AppError.UnsupportedAction("暂无可用搜索平台"))
        return search(fallbackPlatform, keyword, page, limit)
    }

    suspend fun searchSongLists(
        platform: MusicPlatform,
        keyword: String,
        page: Int = 1,
        limit: Int = 20
    ): AppResult<SongListPage> =
        AppResult.Failure(AppError.UnsupportedAction("暂不支持平台歌单搜索：${platform.displayName}"))

    /**
     * 聚合歌单搜索：并发查询所有已注册平台并按相关性合并排序。
     */
    suspend fun searchSongListsAll(
        keyword: String,
        page: Int = 1,
        limit: Int = 20
    ): AppResult<SongListPage> {
        val fallbackPlatform = supportedSearchPlatforms().firstOrNull()
            ?: return AppResult.Failure(AppError.UnsupportedAction("暂无可用搜索平台"))
        return searchSongLists(fallbackPlatform, keyword, page, limit)
    }

    /**
     * 获取热门搜索词。`platform == null` 表示聚合多平台综合热搜。
     */
    suspend fun getHotSearchKeywords(
        platform: MusicPlatform? = null,
        forceRefresh: Boolean = false
    ): AppResult<List<SearchHotKeyword>> = AppResult.Success(emptyList())

    /**
     * 获取实时搜索联想词（Suggest）。`platform == null` 表示聚合多平台联想。
     */
    suspend fun getSearchSuggestions(
        keyword: String,
        platform: MusicPlatform? = null
    ): AppResult<List<String>> = AppResult.Success(emptyList())

    suspend fun getLyric(track: Track): AppResult<LyricData>

    /**
     * 同步读取已缓存的歌词，供播放页在请求前立即展示。
     */
    fun getCachedLyric(track: Track): LyricData? = null

    /** 过期歌词可先交给调用方展示，最终结果在本次刷新后返回。 */
    suspend fun getLyricWithCache(track: Track, onStale: (LyricData) -> Unit): AppResult<LyricData> =
        getCachedLyric(track)?.let { AppResult.Success(it) } ?: getLyric(track)

    /**
     * 跨平台（含原平台自身）搜索手动换歌词候选列表。
     * @param keyword 非空时按自定义关键词搜索并保留全部平台结果；为空时按 [track] 歌名与主歌手智能过滤排序。
     */
    suspend fun searchLyricCandidates(
        track: Track,
        keyword: String? = null,
        platforms: List<MusicPlatform>? = null,
        limitPerPlatform: Int = 8
    ): AppResult<List<LyricSearchCandidate>> =
        AppResult.Success(emptyList())

    /**
     * 直接从指定曲目所属平台拉取原始歌词，不触发跨平台逐字热升级或兜底（供手动选定歌词源使用）。
     */
    suspend fun getLyricDirect(track: Track): AppResult<LyricData> = getLyric(track)

    /**
     * 获取歌曲封面地址，默认返回列表阶段已有的封面。
     */
    suspend fun getCover(track: Track): AppResult<String> {
        val cover = track.coverUrl?.trim()?.takeIf { it.isNotEmpty() }
            ?: return AppResult.Failure(AppError.UnsupportedAction("暂不支持获取封面：${track.platform.displayName}"))
        return AppResult.Success(cover)
    }

    /**
     * 同步读取已缓存的封面地址。
     */
    fun getCachedCover(track: Track): String? =
        track.coverUrl?.trim()?.takeIf { !track.coverResolvedByRepository && it.isNotEmpty() }

    /** 过期封面可先交给调用方展示，最终结果在本次刷新后返回。 */
    suspend fun getCoverWithCache(track: Track, onStale: (String) -> Unit): AppResult<String> =
        getCachedCover(track)?.let { AppResult.Success(it) } ?: getCover(track)

    suspend fun resolvePlayUrl(
        track: Track,
        preferredQuality: AudioQuality = AudioQuality.STANDARD_128K,
        allowFallback: Boolean = true
    ): AppResult<ResolvedMusicUrl>

    /**
     * 跨平台搜索与指定曲目高度匹配的换源候选列表（默认排除原平台自身）。
     * @param forceRefresh 为 true 时忽略本地异源映射缓存，强制重新向目标平台发起搜索。
     */
    suspend fun findSwitchSourceCandidates(
        track: Track,
        platforms: List<MusicPlatform>? = null,
        limitPerPlatform: Int = 12,
        forceRefresh: Boolean = false
    ): AppResult<List<SwitchSourceCandidate>> =
        AppResult.Success(emptyList())

    /**
     * 读取已持久化的跨平台异源映射候选（不发起任何网络请求）。
     */
    suspend fun getCachedSwitchSourceCandidates(
        track: Track,
        platforms: List<MusicPlatform>? = null
    ): List<SwitchSourceCandidate> = emptyList()

    /**
     * 记录已验证可播或用户手动选定的替代源，用于后续播放免搜歌复用。
     */
    suspend fun rememberPreferredSwitchSource(
        original: Track,
        replacement: Track,
        isManual: Boolean = false
    ) {}

    /**
     * 清除指定歌曲的已缓存播放直链（如直链过期或播放出错时调用）。
     */
    fun invalidatePlayUrlCache(track: Track, quality: AudioQuality? = null) {}

    /**
     * 清空歌词/封面内存负缓存，配合设置页一键清缓存使用。
     */
    suspend fun clearMetadataMemoryCache() {}

    fun getSongListSorts(platform: MusicPlatform): List<SongListSortOption> = listOf(
        SongListSortOption(id = "hot", name = "最热"),
        SongListSortOption(id = "new", name = "最新")
    )

    fun getSongListTags(platform: MusicPlatform): SongListTags = SongListTags()

    suspend fun getSongLists(
        platform: MusicPlatform,
        sort: SongListSort = SongListSort.HOT,
        page: Int = 1,
        limit: Int = 30,
        sortId: String? = null,
        tagId: String? = null
    ): AppResult<SongListPage> =
        AppResult.Failure(AppError.UnsupportedAction("暂不支持平台歌单：${platform.displayName}"))

    suspend fun getSongListDetail(
        platform: MusicPlatform,
        listId: String,
        page: Int = 1,
        limit: Int = 50
    ): AppResult<SongListDetail> =
        AppResult.Failure(AppError.UnsupportedAction("暂不支持平台歌单详情：${platform.displayName}"))

    fun getLeaderboards(platform: MusicPlatform): List<LeaderboardItem> = emptyList()

    suspend fun getLeaderboardTracks(
        platform: MusicPlatform,
        bangId: String,
        page: Int = 1,
        limit: Int = 50
    ): AppResult<SearchResult> =
        AppResult.Failure(AppError.UnsupportedAction("暂不支持平台排行榜：${platform.displayName}"))

    /**
     * 获取歌手详情，缺失 ID 或平台受限时自动降级按歌手名聚合检索。
     */
    suspend fun getArtistDetail(
        platform: MusicPlatform,
        artistId: String?,
        artistName: String
    ): AppResult<ArtistDetail> =
        AppResult.Failure(AppError.UnsupportedAction("暂不支持歌手详情：${platform.displayName}"))

    /**
     * 获取专辑详情，缺失 ID 或平台受限时自动降级按专辑名检索。
     */
    suspend fun getAlbumDetail(
        platform: MusicPlatform,
        albumId: String?,
        albumName: String,
        artistName: String
    ): AppResult<AlbumDetail> =
        AppResult.Failure(AppError.UnsupportedAction("暂不支持专辑详情：${platform.displayName}"))

    /** 当前激活自定义源是否为多线路聚合脚本（支持静态识别与运行时自适应识别）。 */
    fun isAggregateScriptActive(): Boolean = false
}
