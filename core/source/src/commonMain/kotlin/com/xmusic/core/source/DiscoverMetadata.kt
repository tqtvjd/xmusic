package com.xmusic.core.source

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.SongListPage
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.SongListDetail
import com.xmusic.core.model.SongListItem
import com.xmusic.core.model.Track
import com.xmusic.core.model.map

/** 发现页的平台选择策略，保留用户选择及已有的默认顺序。 */
fun MusicSourceRepository.discoverPlatforms(): List<MusicPlatform> =
    supportedSearchPlatforms().ifEmpty { MusicPlatform.defaultDiscoverPlatforms }

fun List<MusicPlatform>.initialDiscoverPlatform(preferred: MusicPlatform?): MusicPlatform =
    preferred?.takeIf { it in this } ?: MusicPlatform.defaultDiscoverPlatform.takeIf { it in this } ?: first()

/** 保留兼容的历史缓存键，字段发生不兼容变化时仅升级对应来源。 */
fun leaderboardCacheKey(platform: MusicPlatform, bangId: String): String = when (platform) {
    MusicPlatform.KW -> "kw_v3_$bangId"
    MusicPlatform.KG, MusicPlatform.TX, MusicPlatform.MG -> "${platform.id}_v2_$bangId"
    else -> "${platform.id}_$bangId"
}

internal fun invalidMetadataPage() = AppResult.Failure(AppError.ParseError("返回的列表数据异常，请稍后重试"))

private const val MAX_EMPTY_PAGES = 3
private const val MAX_BOARD_PAGES = 20

/** 有效空列表可正常展示，连续异常页不能无限请求或覆盖上一次成功缓存。 */
private suspend fun <T> nextAvailablePage(
    start: Int,
    fetch: suspend (Int) -> AppResult<T>,
    isEmpty: (T) -> Boolean,
    hasMore: (T) -> Boolean
): AppResult<T> {
    var page = start
    repeat(MAX_EMPTY_PAGES) {
        when (val result = fetch(page)) {
            is AppResult.Failure -> return result
            is AppResult.Success -> {
                if (!isEmpty(result.data)) return result
                if (!hasMore(result.data)) {
                    return if (page > start) invalidMetadataPage() else result
                }
            }
        }
        if (page == Int.MAX_VALUE) return invalidMetadataPage()
        page++
    }
    return invalidMetadataPage()
}

suspend fun loadTrackPage(page: Int, fetch: suspend (Int) -> AppResult<SearchResult>) =
    nextAvailablePage(page, fetch, isEmpty = { it.tracks.isEmpty() }, hasMore = { it.hasMore })

suspend fun loadSongListPage(page: Int, fetch: suspend (Int) -> AppResult<SongListPage>) =
    nextAvailablePage(page, fetch, isEmpty = { it.items.isEmpty() }, hasMore = { it.hasMore })

/** 小枸长榜按上游分页标记合并，过滤后的空页不能代表榜尾。 */
suspend fun MusicSourceRepository.loadLeaderboard(
    platform: MusicPlatform,
    bangId: String
): AppResult<List<Track>> {
    val tracks = mutableListOf<Track>()
    var emptyPages = 0
    for (page in 1..MAX_BOARD_PAGES) {
        val result = when (val res = getLeaderboardTracks(platform, bangId, page, 100)) {
            is AppResult.Failure -> return res
            is AppResult.Success -> res.data
        }
        tracks += result.tracks
        emptyPages = if (result.tracks.isEmpty()) emptyPages + 1 else 0
        if (emptyPages >= MAX_EMPTY_PAGES) return invalidMetadataPage()
        if (!result.hasMore || (platform != MusicPlatform.KG && tracks.isNotEmpty())) {
            if (tracks.isEmpty() && (result.total > 0 || page > 1)) return invalidMetadataPage()
            return AppResult.Success(tracks.distinctBy { it.id })
        }
    }
    return invalidMetadataPage()
}

/** 摘要决定歌单身份和封面，详情优先提供标题、作者及统计值。 */
suspend fun MusicSourceRepository.loadSongListDetail(item: SongListItem): AppResult<SongListDetail> {
    val summary = MetadataNormalizer.songList(item)
    return getSongListDetail(summary.platform, summary.id, page = 1, limit = 100).map { detail ->
        val info = detail.info
        detail.copy(
            info = info.copy(
                id = summary.id,
                platform = summary.platform,
                name = info.name.ifBlank { summary.name },
                coverUrl = summary.coverUrl ?: info.coverUrl,
                author = info.author.ifBlank { summary.author },
                playCount = info.playCount.takeIf { it > 0L } ?: summary.playCount,
                trackCount = info.trackCount.takeIf { it > 0 } ?: summary.trackCount,
                description = info.description.ifBlank { summary.description }
            )
        )
    }
}
