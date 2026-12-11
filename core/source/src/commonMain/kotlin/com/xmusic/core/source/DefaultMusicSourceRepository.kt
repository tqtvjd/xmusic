package com.xmusic.core.source

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.LeaderboardItem
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.NoOpAppLogger
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.SongListDetail
import com.xmusic.core.model.SongListPage
import com.xmusic.core.model.SongListSort
import com.xmusic.core.model.SongListSortOption
import com.xmusic.core.model.SongListTags
import com.xmusic.core.model.Track
import com.xmusic.core.script.LxScriptEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlin.math.abs
import kotlin.time.TimeSource

private const val TAG = "DefaultMusicSourceRepo"
private const val MIN_LYRIC_MATCH_SCORE = 4
private const val MAX_LYRIC_FALLBACK_TRIES = 3

/**
 * 默认音源调度仓库：聚合平台元数据适配层与自定义 JS 脚本播放直链解析，并支持音质自动降级。
 */
class DefaultMusicSourceRepository(
    providers: List<MusicMetadataProvider>,
    private val scriptEngine: LxScriptEngine,
    private val logger: AppLogger = NoOpAppLogger,
    private val metadataCacheStorage: TrackMetadataCacheStorage = NoOpTrackMetadataCacheStorage,
    playUrlTimeSource: TimeSource = TimeSource.Monotonic
) : MusicSourceRepository {

    private val providerMap: Map<MusicPlatform, MusicMetadataProvider> =
        providers.associateBy { it.platform }

    private val playUrlResolver = ScriptPlayUrlResolver(scriptEngine, logger, playUrlTimeSource)

    override fun supportedSearchPlatforms(): List<MusicPlatform> {
        return providerMap.keys.toList()
    }

    override suspend fun search(
        platform: MusicPlatform,
        keyword: String,
        page: Int,
        limit: Int
    ): AppResult<SearchResult> {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) {
            return AppResult.Success(
                SearchResult(
                    tracks = emptyList(),
                    total = 0,
                    page = page,
                    pageSize = limit,
                    hasMore = false
                )
            )
        }
        val provider = providerMap[platform]
            ?: return AppResult.Failure(
                AppError.UnsupportedAction("暂不支持平台搜索：${platform.displayName}")
            )
        return provider.search(trimmed, page = page, limit = limit)
    }

    override suspend fun searchAll(
        keyword: String,
        page: Int,
        limit: Int
    ): AppResult<SearchResult> {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) {
            return AppResult.Success(
                SearchResult(
                    tracks = emptyList(),
                    total = 0,
                    page = page,
                    pageSize = limit,
                    hasMore = false
                )
            )
        }
        val providers = providerMap.values.toList()
        if (providers.isEmpty()) {
            return AppResult.Failure(AppError.UnsupportedAction("暂无可用搜索平台"))
        }

        val perPlatformLimit = limit.coerceIn(10, 15)
        val results = coroutineScope {
            providers.map { provider ->
                async {
                    val outcome = try {
                        provider.search(trimmed, page = page, limit = perPlatformLimit)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AppResult.Failure(AppError.Unknown("${provider.platform.displayName} 搜索异常", e))
                    }
                    provider.platform to outcome
                }
            }.awaitAll()
        }

        val successPairs = mutableListOf<Pair<MusicPlatform, List<Track>>>()
        val successResults = mutableListOf<SearchResult>()
        var firstFailure: AppResult.Failure? = null

        for ((platform, res) in results) {
            when (res) {
                is AppResult.Success -> {
                    successResults.add(res.data)
                    if (res.data.tracks.isNotEmpty()) {
                        successPairs.add(platform to res.data.tracks)
                    }
                }
                is AppResult.Failure -> {
                    logger.w(TAG, "聚合搜索单平台失败 (${platform.displayName}): ${res.error.message}")
                    if (firstFailure == null) {
                        firstFailure = res
                    }
                }
            }
        }

        if (successResults.isEmpty()) {
            return firstFailure ?: AppResult.Failure(AppError.Unknown("聚合搜索失败"))
        }

        val merged = AggregateSearchSorter.mergeAndSort(trimmed, successPairs)
        return AppResult.Success(
            SearchResult(
                tracks = merged,
                total = successResults.sumOf { it.total },
                page = page,
                pageSize = merged.size.coerceAtLeast(limit),
                hasMore = successResults.any { it.hasMore }
            )
        )
    }

    override fun getCachedLyric(track: Track): LyricData? =
        metadataCacheStorage.loadLyric(track.id)?.takeIf { it.lines.isNotEmpty() }

    override suspend fun getLyric(track: Track): AppResult<LyricData> {
        // 缓存优先：命中即返回，不再发起请求。
        getCachedLyric(track)?.let { return AppResult.Success(it) }
        val provider = providerMap[track.platform]
            ?: return AppResult.Failure(
                AppError.UnsupportedAction("暂不支持平台歌词：${track.platform.displayName}")
            )
        val primary = provider.getLyric(track)
        val result = if (primary is AppResult.Success && primary.data.lines.isNotEmpty()) {
            primary
        } else {
            // 原平台歌词为空或请求失败时，按歌名/歌手到其他平台匹配同名歌曲再取一次。
            findLyricFromOtherPlatforms(track) ?: primary
        }
        if (result is AppResult.Success && result.data.lines.isNotEmpty()) {
            metadataCacheStorage.saveLyric(track.id, result.data)
        }
        return result
    }

    override fun getCachedCover(track: Track): String? =
        track.coverUrl?.trim()?.takeIf { it.isNotEmpty() }
            ?: metadataCacheStorage.loadCover(track.id)?.trim()?.takeIf { it.isNotEmpty() }

    override suspend fun getCover(track: Track): AppResult<String> {
        // 缓存优先：列表已带封面或本地已有缓存时直接返回。
        getCachedCover(track)?.let { return AppResult.Success(it) }
        val provider = providerMap[track.platform]
            ?: return AppResult.Failure(
                AppError.UnsupportedAction("暂不支持平台封面：${track.platform.displayName}")
            )
        val result = provider.getCover(track)
        if (result is AppResult.Success) {
            val cover = result.data.trim()
            if (cover.isNotEmpty()) metadataCacheStorage.saveCover(track.id, cover)
        }
        return result
    }

    private suspend fun findLyricFromOtherPlatforms(track: Track): AppResult<LyricData>? {
        val otherProviders = providerMap.values.filter { it.platform != track.platform }
        if (otherProviders.isEmpty()) return null

        val keyword = listOf(track.name, track.artist)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .trim()
        if (keyword.isEmpty()) return null

        val matches = coroutineScope {
            otherProviders.map { provider ->
                async {
                    val result = try {
                        provider.search(keyword, page = 1, limit = 10)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        null
                    }
                    (result as? AppResult.Success<SearchResult>)?.data?.tracks.orEmpty().mapNotNull { candidate ->
                        val score = matchScore(track, candidate)
                        if (score >= MIN_LYRIC_MATCH_SCORE) Triple(provider, candidate, score) else null
                    }
                }
            }.awaitAll().flatten()
        }
        if (matches.isEmpty()) return null

        for ((provider, candidate, _) in matches.sortedByDescending { it.third }.take(MAX_LYRIC_FALLBACK_TRIES)) {
            when (val lyric = provider.getLyric(candidate)) {
                is AppResult.Success -> if (lyric.data.lines.isNotEmpty()) return lyric
                is AppResult.Failure -> Unit
            }
        }
        return null
    }

    private fun matchScore(target: Track, candidate: Track): Int {
        val targetName = normalizeForMatch(target.name)
        val candidateName = normalizeForMatch(candidate.name)
        if (targetName.isEmpty() || candidateName.isEmpty()) return -1
        val nameScore = when {
            targetName == candidateName -> 3
            targetName.contains(candidateName) || candidateName.contains(targetName) -> 1
            else -> return -1
        }

        val targetSingers = splitSingers(target.artist)
        val candidateSingers = splitSingers(candidate.artist)
        val singerScore = when {
            targetSingers.isEmpty() || candidateSingers.isEmpty() -> 1
            targetSingers.any { t -> candidateSingers.any { c -> c == t || c.contains(t) || t.contains(c) } } -> 2
            else -> 0
        }
        if (nameScore == 1 && singerScore == 0) return -1

        val albumScore = if (target.album.isNotBlank() &&
            normalizeForMatch(target.album) == normalizeForMatch(candidate.album)
        ) 1 else 0
        val durationScore = if (target.durationMs > 0 && candidate.durationMs > 0 &&
            abs(target.durationMs - candidate.durationMs) <= 5_000L
        ) 2 else 0
        return nameScore + singerScore + albumScore + durationScore
    }

    private fun normalizeForMatch(text: String): String =
        text.lowercase().filter { it.isLetterOrDigit() }

    private fun splitSingers(artist: String): List<String> =
        artist.split('/', '、', '&', ',', '，', ';', '；', '|')
            .map { normalizeForMatch(it) }
            .filter { it.isNotEmpty() }

    override fun getSongListSorts(platform: MusicPlatform): List<SongListSortOption> {
        return providerMap[platform]?.getSongListSorts() ?: super.getSongListSorts(platform)
    }

    override fun getSongListTags(platform: MusicPlatform): SongListTags {
        return providerMap[platform]?.getSongListTags() ?: SongListTags()
    }

    override suspend fun getSongLists(
        platform: MusicPlatform,
        sort: SongListSort,
        page: Int,
        limit: Int,
        sortId: String?,
        tagId: String?
    ): AppResult<SongListPage> {
        val provider = providerMap[platform]
            ?: return AppResult.Failure(
                AppError.UnsupportedAction("暂不支持平台歌单：${platform.displayName}")
            )
        return provider.getSongLists(sort = sort, page = page, limit = limit, sortId = sortId, tagId = tagId)
    }

    override suspend fun getSongListDetail(
        platform: MusicPlatform,
        listId: String,
        page: Int,
        limit: Int
    ): AppResult<SongListDetail> {
        val provider = providerMap[platform]
            ?: return AppResult.Failure(
                AppError.UnsupportedAction("暂不支持平台歌单详情：${platform.displayName}")
            )
        return provider.getSongListDetail(listId = listId, page = page, limit = limit)
    }

    override fun getLeaderboards(platform: MusicPlatform): List<LeaderboardItem> {
        return providerMap[platform]?.getLeaderboards().orEmpty()
    }

    override suspend fun getLeaderboardTracks(
        platform: MusicPlatform,
        bangId: String,
        page: Int,
        limit: Int
    ): AppResult<SearchResult> {
        val provider = providerMap[platform]
            ?: return AppResult.Failure(
                AppError.UnsupportedAction("暂不支持平台排行榜：${platform.displayName}")
            )
        return provider.getLeaderboardTracks(bangId = bangId, page = page, limit = limit)
    }

    override suspend fun resolvePlayUrl(
        track: Track,
        preferredQuality: AudioQuality,
        allowFallback: Boolean
    ): AppResult<ResolvedMusicUrl> = playUrlResolver.resolve(track, preferredQuality, allowFallback)

    override fun invalidatePlayUrlCache(track: Track, quality: AudioQuality?) {
        playUrlResolver.invalidate(track, quality)
    }
}
