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
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeMark
import kotlin.time.TimeSource

private const val TAG = "DefaultMusicSourceRepo"
private val URL_CACHE_TTL = 15.minutes

/**
 * 默认音源调度仓库：聚合平台元数据适配层与自定义 JS 脚本播放直链解析，并支持音质自动降级。
 */
class DefaultMusicSourceRepository(
    providers: List<MusicMetadataProvider>,
    private val scriptEngine: LxScriptEngine,
    private val logger: AppLogger = NoOpAppLogger
) : MusicSourceRepository {

    private val providerMap: Map<MusicPlatform, MusicMetadataProvider> =
        providers.associateBy { it.platform }

    private data class CachedMusicUrl(
        val data: ResolvedMusicUrl,
        val mark: TimeMark
    )

    private val urlCache = mutableMapOf<Pair<String, AudioQuality>, CachedMusicUrl>()

    private val qualityFallbackOrder = listOf(
        AudioQuality.FLAC_24BIT,
        AudioQuality.FLAC,
        AudioQuality.HIGH_320K,
        AudioQuality.STANDARD_128K
    )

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

    override suspend fun getLyric(track: Track): AppResult<LyricData> {
        val provider = providerMap[track.platform]
            ?: return AppResult.Failure(
                AppError.UnsupportedAction("暂不支持平台歌词：${track.platform.displayName}")
            )
        return provider.getLyric(track)
    }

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
    ): AppResult<ResolvedMusicUrl> {
        val cacheKey = track.id to preferredQuality
        val cached = urlCache[cacheKey]
        if (cached != null) {
            if (cached.mark.elapsedNow() < URL_CACHE_TTL) {
                logger.d(TAG, "命中直链缓存: ${track.name} (${preferredQuality.lxKey})")
                return AppResult.Success(cached.data)
            } else {
                urlCache.remove(cacheKey)
            }
        }

        val candidates = buildQualityCandidates(track, preferredQuality, allowFallback)
        var lastError: AppError = AppError.ScriptExecutionFailed("无法解析播放链接")
        val totalStartMark = TimeSource.Monotonic.markNow()

        for (quality in candidates) {
            val stepStartMark = TimeSource.Monotonic.markNow()
            when (val result = scriptEngine.resolveMusicUrl(track, quality)) {
                is AppResult.Success -> {
                    val stepMs = stepStartMark.elapsedNow().inWholeMilliseconds
                    val totalMs = totalStartMark.elapsedNow().inWholeMilliseconds
                    logger.d(
                        TAG,
                        "解析成功: ${track.name} (${quality.lxKey}), 本次耗时 ${stepMs}ms, 总耗时 ${totalMs}ms"
                    )
                    val nowMark = TimeSource.Monotonic.markNow()
                    urlCache[track.id to quality] = CachedMusicUrl(result.data, nowMark)
                    urlCache[cacheKey] = CachedMusicUrl(result.data, nowMark)
                    return result
                }
                is AppResult.Failure -> {
                    val stepMs = stepStartMark.elapsedNow().inWholeMilliseconds
                    lastError = result.error
                    logger.w(TAG, "解析音质 ${quality.lxKey} 失败 (${stepMs}ms): ${result.error.message}")
                    if (result.error is AppError.ScriptInitFailed ||
                        result.error is AppError.UnsupportedAction
                    ) {
                        return result
                    }
                }
            }
        }

        val totalMs = totalStartMark.elapsedNow().inWholeMilliseconds
        logger.w(TAG, "全部音质解析失败 (${track.name}), 总耗时 ${totalMs}ms")
        return AppResult.Failure(lastError)
    }

    override fun invalidatePlayUrlCache(track: Track, quality: AudioQuality?) {
        if (quality == null) {
            urlCache.keys.removeAll { it.first == track.id }
        } else {
            urlCache.remove(track.id to quality)
        }
    }

    private fun buildQualityCandidates(
        track: Track,
        preferredQuality: AudioQuality,
        allowFallback: Boolean
    ): List<AudioQuality> {
        if (!allowFallback) return listOf(preferredQuality)

        val startIndex = qualityFallbackOrder.indexOf(preferredQuality).coerceAtLeast(0)
        val fallbackChain = qualityFallbackOrder.subList(startIndex, qualityFallbackOrder.size)

        val declaredQualities = scriptEngine.currentInitResult
            ?.sources
            ?.get(track.platform.id)
            ?.qualities
            ?.mapNotNull { AudioQuality.fromLxKey(it) }
            ?.toSet()
            .orEmpty()

        if (declaredQualities.isEmpty()) return fallbackChain

        val filtered = fallbackChain.filter { it in declaredQualities }
        return filtered.ifEmpty { fallbackChain }
    }
}
