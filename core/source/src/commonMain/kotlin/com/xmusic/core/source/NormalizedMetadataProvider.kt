package com.xmusic.core.source

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.SongListPage
import com.xmusic.core.model.SongListSort
import com.xmusic.core.model.Track
import com.xmusic.core.model.map

/** 在仓库注册适配器时统一包装，聚合搜索、换源、详情和单平台搜索共用相同的出口。 */
internal class NormalizedMetadataProvider(
    private val delegate: MusicMetadataProvider
) : MusicMetadataProvider by delegate {
    private fun List<Track>.normalized() = MetadataNormalizer.tracks(this, platform)

    private fun AppResult<SongListPage>.checkedLists(): AppResult<SongListPage> {
        if (this is AppResult.Failure) return this
        val page = (this as AppResult.Success).data
        val items = MetadataNormalizer.songLists(page.items, platform)
        if (items.isEmpty() && (page.items.isNotEmpty() || page.expectsItems()) && !page.hasMore) {
            return invalidMetadataPage()
        }
        return AppResult.Success(page.copy(items = items))
    }

    private fun SongListPage.expectsItems() = total > (page.toLong() - 1) * pageSize

    private fun AppResult<SearchResult>.checkedTracks(): AppResult<SearchResult> {
        if (this is AppResult.Failure) return this
        val page = (this as AppResult.Success).data
        val tracks = page.tracks.normalized()
        // 有后续页时保留游标，交给分页加载器跳过异常页。
        val expected = page.total > (page.page.toLong() - 1) * page.pageSize
        if (tracks.isEmpty() && (page.tracks.isNotEmpty() || expected) && !page.hasMore) {
            return invalidMetadataPage()
        }
        return AppResult.Success(page.copy(tracks = tracks))
    }

    override suspend fun trackById(songMid: String) =
        delegate.trackById(songMid)?.let { MetadataNormalizer.track(it, platform) }

    override suspend fun search(keyword: String, page: Int, limit: Int) =
        delegate.search(keyword, page, limit).checkedTracks()

    override suspend fun searchSongLists(keyword: String, page: Int, limit: Int) =
        delegate.searchSongLists(keyword, page, limit).checkedLists()

    override suspend fun getSongLists(sort: SongListSort, page: Int, limit: Int, sortId: String?, tagId: String?) =
        delegate.getSongLists(sort, page, limit, sortId, tagId).checkedLists()

    override suspend fun getSongListDetail(listId: String, page: Int, limit: Int) =
        when (val result = delegate.getSongListDetail(listId, page, limit)) {
            is AppResult.Failure -> result
            is AppResult.Success -> {
                val detail = result.data
                val tracks = detail.tracks.normalized()
                if (tracks.isEmpty() && (detail.tracks.isNotEmpty() || detail.total > (page.toLong() - 1) * limit)) {
                    invalidMetadataPage()
                } else {
                    AppResult.Success(detail.copy(info = MetadataNormalizer.songList(detail.info), tracks = tracks))
                }
            }
        }

    override fun getLeaderboards() = delegate.getLeaderboards()
        .filter { it.platform == platform && it.bangId.isNotBlank() && it.name.isNotBlank() }
        .map { it.copy(bangId = it.bangId.trim(), name = MetadataNormalizer.text(it.name)) }

    override suspend fun getLeaderboardTracks(bangId: String, page: Int, limit: Int) =
        delegate.getLeaderboardTracks(bangId, page, limit).checkedTracks()

    override suspend fun getArtistDetail(artistId: String, artistName: String) =
        delegate.getArtistDetail(artistId, artistName).map { detail ->
            detail.copy(
                name = MetadataNormalizer.text(detail.name),
                avatarUrl = MetadataNormalizer.cover(detail.avatarUrl),
                hotTracks = detail.hotTracks.normalized(),
                albums = detail.albums.map {
                    it.copy(name = MetadataNormalizer.text(it.name), coverUrl = MetadataNormalizer.cover(it.coverUrl))
                }
            )
        }

    override suspend fun getAlbumDetail(albumId: String, albumName: String, artistName: String) =
        delegate.getAlbumDetail(albumId, albumName, artistName).map {
            it.copy(
                name = MetadataNormalizer.text(it.name),
                coverUrl = MetadataNormalizer.cover(it.coverUrl),
                tracks = it.tracks.normalized()
            )
        }

    override suspend fun getCover(track: Track): AppResult<String> =
        when (val result = delegate.getCover(track)) {
            is AppResult.Failure -> result
            is AppResult.Success -> MetadataNormalizer.cover(result.data)?.let { AppResult.Success(it) }
                ?: AppResult.Failure(AppError.ParseError("封面地址无效"))
        }
}
