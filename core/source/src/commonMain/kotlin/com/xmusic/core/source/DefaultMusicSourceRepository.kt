package com.xmusic.core.source

import com.xmusic.core.model.AlbumDetail
import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.ArtistAlbumItem
import com.xmusic.core.model.ArtistDetail
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.LeaderboardItem
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.LyricSearchCandidate
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.NoOpAppLogger
import com.xmusic.core.model.OtherSourceMapping
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.SearchHotKeyword
import com.xmusic.core.model.SongListDetail
import com.xmusic.core.model.SongListPage
import com.xmusic.core.model.SongListSort
import com.xmusic.core.model.SongListSortOption
import com.xmusic.core.model.SongListTags
import com.xmusic.core.model.SwitchSourceCandidate
import com.xmusic.core.model.Track
import com.xmusic.core.model.isLocalTrack
import com.xmusic.core.model.parseTrackArtistRefs
import com.xmusic.core.script.LxScriptEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.TimeSource

private const val TAG = "DefaultMusicSourceRepo"
private const val MAX_LYRIC_FALLBACK_TRIES = 3
private const val SCRIPT_METADATA_FALLBACK_TIMEOUT_MS = 5_000L
private const val KARAOKE_UPGRADE_TOTAL_TIMEOUT_MS = 3_200L
private const val MAX_KARAOKE_UPGRADE_TRIES = 3
private const val AGGREGATE_PLATFORM_TIMEOUT_MS = 6_000L
private const val HOT_SEARCH_TIMEOUT_MS = 3_500L
private const val SUGGEST_TIMEOUT_MS = 2_200L
private const val HOT_SEARCH_CACHE_TTL_MS = 30 * 60 * 1000L
private const val OTHER_SOURCE_CACHE_TTL_MS = 14L * 24 * 60 * 60 * 1000L
private const val OTHER_SOURCE_MEMORY_MAX_ENTRIES = 200
private const val OTHER_SOURCE_MAX_CANDIDATES = 24
private const val COVER_FALLBACK_TIMEOUT_MS = 3_000L

/**
 * 默认音源调度仓库：聚合平台元数据适配层与自定义 JS 脚本播放直链解析，并支持音质自动降级。
 */
@OptIn(ExperimentalTime::class)
class DefaultMusicSourceRepository(
    providers: List<MusicMetadataProvider>,
    private val scriptEngine: LxScriptEngine,
    private val logger: AppLogger = NoOpAppLogger,
    private val metadataCacheStorage: TrackMetadataCacheStorage = NoOpTrackMetadataCacheStorage,
    playUrlTimeSource: TimeSource = TimeSource.Monotonic,
    metadataNowEpochMs: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val isWeakOrOfflineNetwork: () -> Boolean = { false }
) : MusicSourceRepository {

    private val providerMap: Map<MusicPlatform, MusicMetadataProvider> =
        providers.associateBy({ it.platform }, { NormalizedMetadataProvider(it) })
    private val nowEpochMs: () -> Long = metadataNowEpochMs
    private val hotKeywordMutex = Mutex()
    private val hotKeywordCache = mutableMapOf<String, CachedHotKeywords>()
    private val otherSourceMutex = Mutex()
    private val otherSourceMemory = LinkedHashMap<String, TrackMetadataCacheEntry<OtherSourceMapping>>()

    private data class CachedHotKeywords(
        val items: List<SearchHotKeyword>,
        val savedAtMs: Long
    )

    private val playUrlResolver = ScriptPlayUrlResolver(scriptEngine, logger, playUrlTimeSource)
    private val lyricCache = TrackMetadataCache(
        freshMs = 7 * 24 * 60 * 60 * 1000L,
        maxNegativeEntries = 200,
        nowEpochMs = metadataNowEpochMs,
        read = metadataCacheStorage::loadLyric,
        write = metadataCacheStorage::saveLyric,
        hasValue = { it.lines.isNotEmpty() }
    )
    private val coverCache = TrackMetadataCache(
        freshMs = 24 * 60 * 60 * 1000L,
        maxNegativeEntries = 400,
        nowEpochMs = metadataNowEpochMs,
        read = { key, now ->
            metadataCacheStorage.loadCover(key, now)?.let { entry ->
                if (entry.value.isBlank()) {
                    entry
                } else {
                    MetadataNormalizer.cover(entry.value)?.let { entry.copy(value = it) }
                }
            }
        },
        write = metadataCacheStorage::saveCover,
        hasValue = String::isNotBlank
    )

    override suspend fun trackById(platform: MusicPlatform, songMid: String): Track? {
        if (!Regex("[a-zA-Z0-9_-]{1,128}").matches(songMid)) return null
        return providerMap[platform]?.trackById(songMid)?.takeIf {
            it.platform == platform && it.songMid == songMid && it.id == "${platform.id}_$songMid" && it.name.isNotBlank()
        }
    }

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
                        withTimeoutOrNull(AGGREGATE_PLATFORM_TIMEOUT_MS) {
                            provider.search(trimmed, page = page, limit = perPlatformLimit)
                        } ?: AppResult.Failure(AppError.Timeout("${provider.platform.displayName} 搜索超时"))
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

    override suspend fun searchSongLists(
        platform: MusicPlatform,
        keyword: String,
        page: Int,
        limit: Int
    ): AppResult<SongListPage> {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) {
            return AppResult.Success(
                SongListPage(
                    items = emptyList(),
                    total = 0,
                    page = page,
                    pageSize = limit,
                    hasMore = false
                )
            )
        }
        val provider = providerMap[platform]
            ?: return AppResult.Failure(
                AppError.UnsupportedAction("暂不支持平台歌单搜索：${platform.displayName}")
            )
        return provider.searchSongLists(trimmed, page = page, limit = limit)
    }

    override suspend fun searchSongListsAll(
        keyword: String,
        page: Int,
        limit: Int
    ): AppResult<SongListPage> {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) {
            return AppResult.Success(
                SongListPage(
                    items = emptyList(),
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
                        withTimeoutOrNull(AGGREGATE_PLATFORM_TIMEOUT_MS) {
                            provider.searchSongLists(trimmed, page = page, limit = perPlatformLimit)
                        } ?: AppResult.Failure(AppError.Timeout("${provider.platform.displayName} 歌单搜索超时"))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AppResult.Failure(AppError.Unknown("${provider.platform.displayName} 歌单搜索异常", e))
                    }
                    provider.platform to outcome
                }
            }.awaitAll()
        }

        val successPairs = mutableListOf<Pair<MusicPlatform, List<com.xmusic.core.model.SongListItem>>>()
        val successResults = mutableListOf<SongListPage>()
        var firstFailure: AppResult.Failure? = null

        for ((platform, res) in results) {
            when (res) {
                is AppResult.Success -> {
                    successResults.add(res.data)
                    if (res.data.items.isNotEmpty()) {
                        successPairs.add(platform to res.data.items)
                    }
                }
                is AppResult.Failure -> {
                    logger.w(TAG, "聚合歌单搜索单平台失败 (${platform.displayName}): ${res.error.message}")
                    if (firstFailure == null) {
                        firstFailure = res
                    }
                }
            }
        }

        if (successResults.isEmpty()) {
            return firstFailure ?: AppResult.Failure(AppError.Unknown("聚合歌单搜索失败"))
        }

        val merged = AggregateSearchSorter.mergeAndSortSongLists(trimmed, successPairs)
        return AppResult.Success(
            SongListPage(
                items = merged,
                total = successResults.sumOf { it.total },
                page = page,
                pageSize = merged.size.coerceAtLeast(limit),
                hasMore = successResults.any { it.hasMore }
            )
        )
    }

    override suspend fun getLyric(track: Track): AppResult<LyricData> = getLyricWithCache(track) {}

    override suspend fun getLyricWithCache(track: Track, onStale: (LyricData) -> Unit): AppResult<LyricData> =
        lyricCache.resolve(track.metadataCacheKey(), onStale) { fetchLyric(track, onStale) }

    override suspend fun getLyricDirect(track: Track): AppResult<LyricData> {
        val provider = providerMap[track.platform]
            ?: return AppResult.Failure(AppError.UnsupportedAction("暂不支持平台歌词：${track.platform.displayName}"))
        return provider.getLyric(track)
    }

    override suspend fun searchLyricCandidates(
        track: Track,
        keyword: String?,
        platforms: List<MusicPlatform>?,
        limitPerPlatform: Int
    ): AppResult<List<LyricSearchCandidate>> {
        val targetProviders = if (platforms.isNullOrEmpty()) {
            providerMap.values.toList()
        } else {
            platforms.mapNotNull { providerMap[it] }
        }
        if (targetProviders.isEmpty()) {
            return AppResult.Success(emptyList())
        }
        val customKeyword = keyword?.trim()?.takeIf { it.isNotEmpty() }
        val searchKeyword = customKeyword
            ?: TrackSourceMatcher.buildSearchKeywords(track).primary.ifBlank { track.name.trim() }
        if (searchKeyword.isEmpty()) {
            return AppResult.Success(emptyList())
        }

        val perPlatform = limitPerPlatform.coerceIn(4, 15)
        val searches = coroutineScope {
            targetProviders.map { provider ->
                async {
                    val outcome = try {
                        withTimeoutOrNull(AGGREGATE_PLATFORM_TIMEOUT_MS) {
                            provider.search(searchKeyword, page = 1, limit = perPlatform)
                        } ?: AppResult.Failure(AppError.Timeout("${provider.platform.displayName} 歌词搜索超时"))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AppResult.Failure(AppError.Unknown("${provider.platform.displayName} 歌词搜索异常", e))
                    }
                    provider.platform to outcome
                }
            }.awaitAll()
        }

        val allTracks = mutableListOf<Track>()
        var anySuccess = false
        var firstFailure: AppResult.Failure? = null
        for ((platform, res) in searches) {
            when (res) {
                is AppResult.Success -> {
                    anySuccess = true
                    allTracks.addAll(res.data.tracks)
                }
                is AppResult.Failure -> {
                    logger.w(TAG, "手动换歌词候选搜索失败 (${platform.displayName}): ${res.error.message}")
                    if (firstFailure == null) firstFailure = res
                }
            }
        }
        if (!anySuccess) {
            return firstFailure ?: AppResult.Failure(AppError.Unknown("跨平台歌词候选搜索失败"))
        }

        val deduplicated = allTracks.distinctBy { it.platform to it.id }
        val scored = if (customKeyword != null) {
            deduplicated.map { candidate ->
                val rawScore = TrackSourceMatcher.matchScore(
                    target = track,
                    candidate = candidate,
                    strictDurationFilter = false,
                    allowSingerMismatch = false
                )
                val normalizedScore = if (rawScore >= 0) rawScore else 0
                LyricSearchCandidate(
                    track = candidate,
                    score = normalizedScore,
                    matchLabel = if (rawScore >= TrackSourceMatcher.MIN_LYRIC_MATCH_SCORE) {
                        TrackSourceMatcher.matchLabel(rawScore)
                    } else {
                        "关键词匹配"
                    }
                )
            }
        } else {
            deduplicated.mapNotNull { candidate ->
                val score = TrackSourceMatcher.matchScore(
                    target = track,
                    candidate = candidate,
                    strictDurationFilter = false,
                    allowSingerMismatch = false
                )
                if (score >= TrackSourceMatcher.MIN_LYRIC_MATCH_SCORE) {
                    LyricSearchCandidate(
                        track = candidate,
                        score = score,
                        matchLabel = TrackSourceMatcher.matchLabel(score)
                    )
                } else {
                    null
                }
            }
        }

        val sorted = scored.sortedWith(
            compareByDescending<LyricSearchCandidate> { it.score }
                .thenByDescending { if (it.track.platform in KaraokeLyricUpgradeMatcher.KARAOKE_PLATFORMS) 1 else 0 }
                .thenBy { candidate ->
                    if (track.durationMs > 0L && candidate.track.durationMs > 0L) {
                        abs(track.durationMs - candidate.track.durationMs)
                    } else {
                        Long.MAX_VALUE
                    }
                }
        )
        val perPlatformCount = mutableMapOf<MusicPlatform, Int>()
        val limited = sorted.filter { item ->
            val current = perPlatformCount[item.track.platform] ?: 0
            if (current < perPlatform) {
                perPlatformCount[item.track.platform] = current + 1
                true
            } else {
                false
            }
        }
        return AppResult.Success(limited)
    }

    private suspend fun fetchLyric(
        track: Track,
        onPreliminary: (LyricData) -> Unit = {}
    ): MetadataFetch<LyricData> {
        val provider = providerMap[track.platform]
            ?: return MetadataFetch(
                AppResult.Failure(AppError.UnsupportedAction("暂不支持平台歌词：${track.platform.displayName}"))
            )
        val primary = provider.getLyric(track)
        if (primary is AppResult.Success && primary.data.lines.isNotEmpty()) {
            return resolveLyricUpgrades(track, primary, onPreliminary)
        }
        val scriptLyric = tryFetchLyricFromScript(track)
        if (scriptLyric.value != null) {
            return resolveLyricUpgrades(track, scriptLyric.value, onPreliminary)
        }
        // 只有原平台、脚本兜底与参与兜底的平台均正常返回时，才能把空结果作为短期缓存。
        val fallback = findLyricFromOtherPlatforms(track)
        return MetadataFetch(
            result = fallback.result ?: primary,
            confirmedMissing = primary is AppResult.Success &&
                scriptLyric.completed &&
                fallback.completed &&
                fallback.result == null
        )
    }

    private suspend fun resolveLyricUpgrades(
        track: Track,
        primary: AppResult.Success<LyricData>,
        onPreliminary: (LyricData) -> Unit
    ): MetadataFetch<LyricData> {
        if (primary.data.isWordByWord) {
            return MetadataFetch(primary)
        }
        if (isWeakOrOfflineNetwork()) {
            // 弱网或离线时跳过跨平台并发搜词/拉词热升级，优先保障当前音频流带宽；
            // 落盘原词但标记过期，待网络恢复后下次播放既可秒出原词又能静默完成逐字升级。
            return MetadataFetch(primary, markStale = true)
        }
        // 原平台仅返回逐行 LRC：先通过回调秒出原词，再在受控预算内静默尝试升级跨平台逐字歌词。
        onPreliminary(primary.data)
        val upgraded = tryUpgradeToKaraokeLyric(track, primary.data)
        return MetadataFetch(upgraded ?: primary)
    }

    private data class ScriptFallbackAttempt<T>(
        val value: T? = null,
        val completed: Boolean = true
    )

    private suspend fun tryFetchLyricFromScript(track: Track): ScriptFallbackAttempt<AppResult.Success<LyricData>> {
        val capability = scriptEngine.currentInitResult?.sources?.get(track.platform.id)
            ?: return ScriptFallbackAttempt()
        if (!capability.actions.contains("lyric")) return ScriptFallbackAttempt()
        val res = try {
            scriptEngine.resolveLyric(track, timeoutMs = SCRIPT_METADATA_FALLBACK_TIMEOUT_MS)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return ScriptFallbackAttempt(completed = false)
        }
        if (res !is AppResult.Success) {
            return ScriptFallbackAttempt(completed = false)
        }
        val raw = res.data
        val trans = raw.tlyric.takeIf { it.isNotBlank() }
        val romaji = raw.rlyric.takeIf { it.isNotBlank() }
        val parsed = if (raw.lxlyric.isNotBlank()) {
            val fromLx = KaraokeLyricParser.parseKrc(raw.lxlyric)
                ?: KaraokeLyricParser.parseYrc(raw.lxlyric, rawTranslation = trans, rawRomaji = romaji)
                ?: KaraokeLyricParser.parseQrcText(raw.lxlyric, rawTranslation = trans, rawRomaji = romaji)
                ?: LrcParser.parse(raw.lxlyric, trans, romaji)
            if (fromLx.lines.isEmpty() && raw.lyric.isNotBlank()) {
                LrcParser.parse(raw.lyric, trans, romaji)
            } else {
                fromLx
            }
        } else {
            LrcParser.parse(raw.lyric, trans, romaji)
        }
        return if (parsed.lines.isNotEmpty()) {
            logger.d(TAG, "歌词已通过自定义脚本兜底获取：${track.platform.id} (${track.name})")
            ScriptFallbackAttempt(value = AppResult.Success(parsed), completed = true)
        } else {
            ScriptFallbackAttempt(completed = true)
        }
    }

    private suspend fun tryFetchPicFromScript(track: Track): ScriptFallbackAttempt<String> {
        val capability = scriptEngine.currentInitResult?.sources?.get(track.platform.id)
            ?: return ScriptFallbackAttempt()
        if (!capability.actions.contains("pic")) return ScriptFallbackAttempt()
        val res = try {
            scriptEngine.resolvePic(track, timeoutMs = SCRIPT_METADATA_FALLBACK_TIMEOUT_MS)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return ScriptFallbackAttempt(completed = false)
        }
        if (res !is AppResult.Success) {
            return ScriptFallbackAttempt(completed = false)
        }
        val url = res.data.trim().takeIf { it.isNotEmpty() }
        return ScriptFallbackAttempt(value = url, completed = true)
    }

    /**
     * 跨平台逐字歌词静默热升级：并发搜索支持逐字的其他平台（WY / KG），
     * 经过同曲版本、时长差与时间轴一致性校验后返回逐字歌词；任何失败或超时均安全回退 null。
     */
    private suspend fun tryUpgradeToKaraokeLyric(
        track: Track,
        primaryLyric: LyricData
    ): AppResult.Success<LyricData>? {
        val karaokeProviders = KaraokeLyricUpgradeMatcher.KARAOKE_PLATFORMS
            .filter { it != track.platform }
            .mapNotNull { providerMap[it] }
        if (karaokeProviders.isEmpty()) return null

        val keywords = TrackSourceMatcher.buildSearchKeywords(track)
        if (keywords.primary.isEmpty()) return null

        return withTimeoutOrNull(KARAOKE_UPGRADE_TOTAL_TIMEOUT_MS) {
            val searches = coroutineScope {
                karaokeProviders.map { provider ->
                    async {
                        val res = try {
                            provider.search(keywords.primary, page = 1, limit = 6)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            null
                        }
                        provider to (res as? AppResult.Success<SearchResult>)?.data
                    }
                }.awaitAll()
            }

            // 按平台各优先挑出最高分候选轮转入列，避免单一平台霸占配额；随后并发拉词缩短耗时。
            val perPlatformRanked = searches.map { (provider, searchResult) ->
                searchResult?.tracks.orEmpty().mapNotNull { candidate ->
                    val score = TrackSourceMatcher.matchScore(track, candidate, strictDurationFilter = true)
                    if (score >= TrackSourceMatcher.MIN_LYRIC_MATCH_SCORE) {
                        Triple(provider, candidate, score)
                    } else {
                        null
                    }
                }.sortedByDescending { it.third }
            }
            val selected = mutableListOf<Triple<MusicMetadataProvider, Track, Int>>()
            var round = 0
            while (selected.size < MAX_KARAOKE_UPGRADE_TRIES) {
                var addedInRound = false
                for (list in perPlatformRanked) {
                    val item = list.getOrNull(round) ?: continue
                    selected.add(item)
                    addedInRound = true
                    if (selected.size >= MAX_KARAOKE_UPGRADE_TRIES) break
                }
                if (!addedInRound) break
                round += 1
            }
            if (selected.isEmpty()) return@withTimeoutOrNull null

            val fetched = coroutineScope {
                selected.map { (provider, candidate, score) ->
                    async {
                        val lyricResult = try {
                            provider.getLyric(candidate)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            null
                        }
                        Triple(provider, candidate, score) to lyricResult
                    }
                }.awaitAll()
            }

            for ((meta, lyricResult) in fetched.sortedByDescending { it.first.third }) {
                val (provider, candidate, _) = meta
                if (lyricResult is AppResult.Success) {
                    val aligned = KaraokeLyricUpgradeMatcher.alignKaraokeUpgrade(
                        targetTrack = track,
                        primaryLyric = primaryLyric,
                        candidateTrack = candidate,
                        candidateLyric = lyricResult.data
                    )
                    if (aligned != null) {
                        logger.d(TAG, "歌词已静默升级为逐字卡拉 OK：${track.platform.id} -> ${provider.platform.id} (${track.name})")
                        return@withTimeoutOrNull AppResult.Success(aligned)
                    }
                }
            }
            null
        }
    }

    override suspend fun getCover(track: Track): AppResult<String> = getCoverWithCache(track) {}

    override suspend fun clearMetadataMemoryCache() {
        lyricCache.clearMemory()
        coverCache.clearMemory()
        otherSourceMutex.withLock {
            otherSourceMemory.clear()
        }
    }

    override suspend fun getCoverWithCache(track: Track, onStale: (String) -> Unit): AppResult<String> {
        getCachedCover(track)?.let { return AppResult.Success(it) }
        val result = coverCache.resolve(track.metadataCacheKey(), onStale) {
            val provider = providerMap[track.platform]
            if (provider == null) {
                MetadataFetch(AppResult.Failure(AppError.UnsupportedAction("暂不支持平台封面：${track.platform.displayName}")))
            } else {
                val result = provider.getCover(track)
                val primaryCover = (result as? AppResult.Success)?.data?.trim().orEmpty()
                if (primaryCover.isNotEmpty()) {
                    MetadataFetch(AppResult.Success(primaryCover))
                } else {
                    val scriptCover = tryFetchPicFromScript(track)
                    if (scriptCover.value != null) {
                        logger.d(TAG, "封面已通过自定义脚本兜底获取：${track.platform.id} (${track.name})")
                        MetadataFetch(AppResult.Success(scriptCover.value))
                    } else {
                        val fallbackCover = tryFetchCoverFromOtherSources(track)
                        if (fallbackCover != null) {
                            logger.d(TAG, "封面已通过异源映射兜底获取：${track.platform.id} (${track.name})")
                            MetadataFetch(AppResult.Success(fallbackCover))
                        } else if (result is AppResult.Success) {
                            MetadataFetch(AppResult.Success(""), confirmedMissing = scriptCover.completed)
                        } else {
                            MetadataFetch(result)
                        }
                    }
                }
            }
        }
        val hasCover = result is AppResult.Success && result.data.isNotBlank()
        val previousCover = track.coverUrl?.trim()?.takeIf(String::isNotEmpty)
        return if (!hasCover && previousCover != null) AppResult.Success(previousCover) else result
    }

    private suspend fun tryFetchCoverFromOtherSources(track: Track): String? {
        if (track.isLocalTrack) return null
        val cached = try {
            getCachedSwitchSourceCandidates(track)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        if (cached.isEmpty()) return null
        val strictMatches = cached.filter { candidate ->
            TrackSourceMatcher.matchScore(
                target = track,
                candidate = candidate.track,
                strictDurationFilter = true,
                allowSingerMismatch = false
            ) >= TrackSourceMatcher.MIN_SWITCH_MATCH_SCORE
        }
        if (strictMatches.isEmpty()) return null
        strictMatches.firstNotNullOfOrNull { item ->
            item.track.coverUrl?.trim()?.takeIf(String::isNotEmpty)
        }?.let { return it }

        if (isWeakOrOfflineNetwork()) return null
        val best = strictMatches.first().track
        val provider = providerMap[best.platform] ?: return null
        val fetched = try {
            withTimeoutOrNull(COVER_FALLBACK_TIMEOUT_MS) {
                provider.getCover(best)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        return (fetched as? AppResult.Success)?.data?.trim()?.takeIf(String::isNotEmpty)
    }

    private data class LyricFallback(
        val result: AppResult.Success<LyricData>? = null,
        val completed: Boolean = true
    )

    private suspend fun findLyricFromOtherPlatforms(track: Track): LyricFallback {
        if (isWeakOrOfflineNetwork()) {
            // 弱网或离线时跳过多平台并发歌词兜底，避免雪崩抢占带宽，同时不写入负缓存。
            return LyricFallback(completed = false)
        }
        val triedKeys = mutableSetOf<Pair<MusicPlatform, String>>()
        val cachedCandidates = try {
            getCachedSwitchSourceCandidates(track)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        val cachedPrioritized = cachedCandidates.mapNotNull { candidate ->
            val provider = providerMap[candidate.track.platform] ?: return@mapNotNull null
            val score = TrackSourceMatcher.matchScore(
                target = track,
                candidate = candidate.track,
                strictDurationFilter = true,
                allowSingerMismatch = false
            )
            if (score >= TrackSourceMatcher.MIN_LYRIC_MATCH_SCORE) {
                Triple(provider, candidate.track, score)
            } else {
                null
            }
        }.sortedWith(
            compareByDescending<Triple<MusicMetadataProvider, Track, Int>> { (_, _, score) -> score }
                .thenByDescending { (provider, _, _) ->
                    if (provider.platform in KaraokeLyricUpgradeMatcher.KARAOKE_PLATFORMS) 1 else 0
                }
                .thenBy { (_, candidate, _) ->
                    if (track.durationMs > 0L && candidate.durationMs > 0L) {
                        abs(track.durationMs - candidate.durationMs)
                    } else {
                        Long.MAX_VALUE
                    }
                }
        )
        for ((provider, candidate, _) in cachedPrioritized.take(MAX_LYRIC_FALLBACK_TRIES)) {
            triedKeys += candidate.platform to candidate.id
            val lyric = try {
                withTimeoutOrNull(AGGREGATE_PLATFORM_TIMEOUT_MS) {
                    provider.getLyric(candidate)
                } ?: AppResult.Failure(AppError.Timeout("歌词兜底请求超时"))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                AppResult.Failure(AppError.Unknown("歌词兜底请求异常"))
            }
            if (lyric is AppResult.Success && lyric.data.lines.isNotEmpty()) {
                return LyricFallback(result = lyric)
            }
        }

        val otherProviders = providerMap.values.filter { it.platform != track.platform }
        if (otherProviders.isEmpty()) return LyricFallback()

        val keyword = listOf(track.name, track.artist)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .trim()
        if (keyword.isEmpty()) return LyricFallback()

        val searches = coroutineScope {
            otherProviders.map { provider ->
                async {
                    val result = try {
                        withTimeoutOrNull(AGGREGATE_PLATFORM_TIMEOUT_MS) {
                            provider.search(keyword, page = 1, limit = 10)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        null
                    }
                    provider to (result as? AppResult.Success<SearchResult>)?.data
                }
            }.awaitAll()
        }
        var completed = searches.all { it.second != null }
        val matches = searches.flatMap { (provider, result) ->
            result?.tracks.orEmpty().mapNotNull { candidate ->
                if ((candidate.platform to candidate.id) in triedKeys) return@mapNotNull null
                val score = TrackSourceMatcher.matchScore(
                    target = track,
                    candidate = candidate,
                    strictDurationFilter = true,
                    allowSingerMismatch = false
                )
                if (score >= TrackSourceMatcher.MIN_LYRIC_MATCH_SCORE) Triple(provider, candidate, score) else null
            }
        }

        // 同曲匹配分永远优先于逐字平台加成：仅在匹配分相同时再向支持逐字歌词的平台（WY/KG）倾斜，
        // 其次按时长差升序排列，防止低分异版本压过真正同曲。
        val prioritized = matches.sortedWith(
            compareByDescending<Triple<MusicMetadataProvider, Track, Int>> { (_, _, score) -> score }
                .thenByDescending { (provider, _, _) ->
                    if (provider.platform in KaraokeLyricUpgradeMatcher.KARAOKE_PLATFORMS) 1 else 0
                }
                .thenBy { (_, candidate, _) ->
                    if (track.durationMs > 0L && candidate.durationMs > 0L) {
                        abs(track.durationMs - candidate.durationMs)
                    } else {
                        Long.MAX_VALUE
                    }
                }
        )
        for ((provider, candidate, _) in prioritized.take(MAX_LYRIC_FALLBACK_TRIES)) {
            val lyric = try {
                withTimeoutOrNull(AGGREGATE_PLATFORM_TIMEOUT_MS) {
                    provider.getLyric(candidate)
                } ?: AppResult.Failure(AppError.Timeout("歌词兜底请求超时"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppResult.Failure(AppError.Unknown("歌词兜底请求异常", e))
            }
            when (lyric) {
                is AppResult.Success -> if (lyric.data.lines.isNotEmpty()) return LyricFallback(result = lyric)
                is AppResult.Failure -> completed = false
            }
        }
        return LyricFallback(completed = completed && matches.size <= MAX_LYRIC_FALLBACK_TRIES)
    }

    private fun isFreshTimestamp(writtenAt: Long?, now: Long, ttl: Long): Boolean =
        writtenAt != null && writtenAt in 0L..now && now - writtenAt < ttl

    private suspend fun loadOtherSourceEntry(trackKey: String): TrackMetadataCacheEntry<OtherSourceMapping>? {
        otherSourceMutex.withLock {
            otherSourceMemory[trackKey]
        }?.let { return it }

        val now = nowEpochMs()
        val loaded = try {
            metadataCacheStorage.loadOtherSources(trackKey, now)?.validatedMapping()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.w(TAG, "读取异源映射缓存失败: $trackKey", e)
            null
        } ?: return null

        return otherSourceMutex.withLock {
            otherSourceMemory[trackKey]?.let { return@withLock it }
            otherSourceMemory[trackKey] = loaded
            while (otherSourceMemory.size > OTHER_SOURCE_MEMORY_MAX_ENTRIES) {
                otherSourceMemory.remove(otherSourceMemory.keys.first())
            }
            loaded
        }
    }

    private suspend fun updateOtherSourceEntry(
        trackKey: String,
        transform: (TrackMetadataCacheEntry<OtherSourceMapping>?, Long) -> TrackMetadataCacheEntry<OtherSourceMapping>
    ): TrackMetadataCacheEntry<OtherSourceMapping> {
        return otherSourceMutex.withLock {
            val now = nowEpochMs()
            val current = otherSourceMemory[trackKey] ?: try {
                metadataCacheStorage.loadOtherSources(trackKey, now)?.validatedMapping()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.w(TAG, "读取异源映射缓存失败: $trackKey", e)
                null
            }
            val nextEntry = transform(current, now).validatedMapping()
            otherSourceMemory.remove(trackKey)
            otherSourceMemory[trackKey] = nextEntry
            while (otherSourceMemory.size > OTHER_SOURCE_MEMORY_MAX_ENTRIES) {
                otherSourceMemory.remove(otherSourceMemory.keys.first())
            }
            try {
                metadataCacheStorage.saveOtherSources(trackKey, nextEntry)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.w(TAG, "保存异源映射缓存失败: $trackKey", e)
            }
            nextEntry
        }
    }

    private fun buildEffectiveCandidates(
        original: Track,
        mapping: OtherSourceMapping,
        allowedPlatforms: Set<MusicPlatform>,
        isFresh: Boolean
    ): List<SwitchSourceCandidate> {
        val base = if (isFresh) {
            mapping.candidates
                .filter { it.track.platform in allowedPlatforms }
                .filterNot { it.track.platform == original.platform && it.track.id == original.id }
                .distinctBy { it.track.platform to it.track.id }
        } else {
            emptyList()
        }
        val preferred = mapping.preferred?.takeIf { pref ->
            (isFresh || mapping.isManualPreferred) &&
                pref.platform in allowedPlatforms &&
                !(pref.platform == original.platform && pref.id == original.id)
        } ?: return base

        val existing = base.firstOrNull { it.track.platform == preferred.platform && it.track.id == preferred.id }
        val preferredCandidate = existing ?: run {
            val rawScore = TrackSourceMatcher.matchScore(
                target = original,
                candidate = preferred,
                strictDurationFilter = false,
                allowSingerMismatch = true
            )
            val safeScore = rawScore.coerceAtLeast(TrackSourceMatcher.MIN_SWITCH_MATCH_SCORE)
            SwitchSourceCandidate(
                track = preferred,
                score = safeScore,
                matchLabel = TrackSourceMatcher.matchLabel(safeScore)
            )
        }
        return listOf(preferredCandidate) + base.filterNot {
            it.track.platform == preferred.platform && it.track.id == preferred.id
        }
    }

    override suspend fun getCachedSwitchSourceCandidates(
        track: Track,
        platforms: List<MusicPlatform>?
    ): List<SwitchSourceCandidate> {
        if (track.isLocalTrack) return emptyList()
        val allowedPlatforms = if (platforms.isNullOrEmpty()) {
            providerMap.keys.filter { it != track.platform }.toSet()
        } else {
            platforms.filter { it != MusicPlatform.LOCAL && it in providerMap }.toSet()
        }
        if (allowedPlatforms.isEmpty()) return emptyList()
        val entry = loadOtherSourceEntry(track.metadataCacheKey()) ?: return emptyList()
        val isFresh = isFreshTimestamp(entry.writtenAtEpochMs, nowEpochMs(), OTHER_SOURCE_CACHE_TTL_MS)
        return buildEffectiveCandidates(track, entry.value, allowedPlatforms, isFresh)
    }

    override suspend fun rememberPreferredSwitchSource(
        original: Track,
        replacement: Track,
        isManual: Boolean
    ) {
        if (original.isLocalTrack || replacement.isLocalTrack) return
        val normalized = MetadataNormalizer.track(replacement, replacement.platform) ?: return
        if (original.platform == normalized.platform && original.id == normalized.id) return
        val key = original.metadataCacheKey()
        val score = TrackSourceMatcher.matchScore(
            target = original,
            candidate = normalized,
            strictDurationFilter = false,
            allowSingerMismatch = true
        ).coerceAtLeast(TrackSourceMatcher.MIN_SWITCH_MATCH_SCORE)
        val replacementCandidate = SwitchSourceCandidate(
            track = normalized,
            score = score,
            matchLabel = TrackSourceMatcher.matchLabel(score)
        )
        updateOtherSourceEntry(key) { old, now ->
            val oldFresh = old != null && isFreshTimestamp(old.writtenAtEpochMs, now, OTHER_SOURCE_CACHE_TTL_MS)
            val oldMapping = old?.value
            val preserveManual = !isManual && oldMapping?.isManualPreferred == true && oldMapping.preferred != null
            val existingCandidates = if (oldFresh) oldMapping?.candidates.orEmpty() else emptyList()
            val mergedCandidates = (listOf(replacementCandidate) + existingCandidates)
                .distinctBy { it.track.platform to it.track.id }
                .take(OTHER_SOURCE_MAX_CANDIDATES)
            val mergedSearched = if (oldFresh) oldMapping?.searchedPlatformIds.orEmpty() else emptySet()
            val nextMapping = if (preserveManual) {
                oldMapping.copy(
                    candidates = mergedCandidates,
                    searchedPlatformIds = mergedSearched
                )
            } else {
                OtherSourceMapping(
                    candidates = mergedCandidates,
                    searchedPlatformIds = mergedSearched,
                    preferred = normalized,
                    isManualPreferred = isManual
                )
            }
            val writtenAt = if (oldFresh && old?.writtenAtEpochMs != null) old.writtenAtEpochMs else now
            TrackMetadataCacheEntry(value = nextMapping, writtenAtEpochMs = writtenAt, accessedAtEpochMs = now)
        }
    }

    override suspend fun findSwitchSourceCandidates(
        track: Track,
        platforms: List<MusicPlatform>?,
        limitPerPlatform: Int,
        forceRefresh: Boolean
    ): AppResult<List<SwitchSourceCandidate>> {
        val targetProviders = if (platforms.isNullOrEmpty()) {
            providerMap.values.filter { it.platform != track.platform }
        } else {
            platforms.mapNotNull { providerMap[it] }
        }
        if (targetProviders.isEmpty()) {
            return AppResult.Success(emptyList())
        }
        val targetPlatformSet = targetProviders.map { it.platform }.toSet()
        val trackKey = track.metadataCacheKey()
        val oldEntry = if (!track.isLocalTrack) loadOtherSourceEntry(trackKey) else null
        val now = nowEpochMs()
        val oldFresh = oldEntry != null && isFreshTimestamp(oldEntry.writtenAtEpochMs, now, OTHER_SOURCE_CACHE_TTL_MS)
        val coveredPlatformIds = if (!forceRefresh && oldFresh) {
            oldEntry.value.searchedPlatformIds
        } else {
            emptySet()
        }
        val missingProviders = if (forceRefresh) {
            targetProviders
        } else {
            targetProviders.filter { it.platform.id !in coveredPlatformIds }
        }
        if (missingProviders.isEmpty() && oldEntry != null) {
            return AppResult.Success(buildEffectiveCandidates(track, oldEntry.value, targetPlatformSet, isFresh = true))
        }

        val keywords = TrackSourceMatcher.buildSearchKeywords(track)
        if (keywords.primary.isEmpty()) {
            return AppResult.Success(emptyList())
        }

        val perPlatform = limitPerPlatform.coerceIn(4, 15)
        val searches = coroutineScope {
            missingProviders.map { provider ->
                async {
                    val outcome = try {
                        withTimeoutOrNull(AGGREGATE_PLATFORM_TIMEOUT_MS) {
                            val startMark = TimeSource.Monotonic.markNow()
                            val first = provider.search(keywords.primary, page = 1, limit = perPlatform)
                            val fallbackKeyword = keywords.fallbackNameOnly
                            if (first is AppResult.Success &&
                                first.data.tracks.isEmpty() &&
                                fallbackKeyword != null &&
                                startMark.elapsedNow().inWholeMilliseconds < 3_000L
                            ) {
                                logger.d(TAG, "换源首搜为空(${provider.platform.displayName})，降级纯歌名补搜: $fallbackKeyword")
                                provider.search(fallbackKeyword, page = 1, limit = perPlatform)
                            } else {
                                first
                            }
                        } ?: AppResult.Failure(AppError.Timeout("${provider.platform.displayName} 换源搜索超时"))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AppResult.Failure(AppError.Unknown("${provider.platform.displayName} 换源搜索异常", e))
                    }
                    provider.platform to outcome
                }
            }.awaitAll()
        }

        val allTracks = mutableListOf<Track>()
        val succeededPlatforms = mutableSetOf<MusicPlatform>()
        var anySuccess = false
        var firstFailure: AppResult.Failure? = null
        for ((platform, res) in searches) {
            when (res) {
                is AppResult.Success -> {
                    anySuccess = true
                    succeededPlatforms += platform
                    allTracks.addAll(res.data.tracks)
                    logger.d(
                        TAG,
                        "[DiscoverPerf] event=DISCOVER_API api=switch_search platform=${platform.id} ms=-1 ok=true count=${res.data.tracks.size} error=NONE"
                    )
                }
                is AppResult.Failure -> {
                    logger.w(TAG, "换源候选搜索失败 (${platform.displayName}): ${res.error.message}")
                    val safeMsg = res.error.message.replace('\n', ' ').replace('\r', ' ').replace('=', ':').replace(' ', '_').take(64)
                    logger.w(
                        TAG,
                        "[DiscoverPerf] event=DISCOVER_API api=switch_search platform=${platform.id} ms=-1 ok=false count=0 error=$safeMsg"
                    )
                    if (firstFailure == null) firstFailure = res
                }
            }
        }

        if (!anySuccess) {
            val cachedFallback = oldEntry?.let {
                buildEffectiveCandidates(track, it.value, targetPlatformSet, oldFresh)
            }.orEmpty()
            if (cachedFallback.isNotEmpty()) {
                return AppResult.Success(cachedFallback)
            }
            return firstFailure ?: AppResult.Failure(AppError.Unknown("跨平台换源搜索失败"))
        }

        val rankedNew = TrackSourceMatcher.rankCandidates(track, allTracks)
        if (!track.isLocalTrack) {
            val saved = updateOtherSourceEntry(trackKey) { latestEntry, saveNow ->
                val latestFresh = latestEntry != null &&
                    isFreshTimestamp(latestEntry.writtenAtEpochMs, saveNow, OTHER_SOURCE_CACHE_TTL_MS)
                val latestMapping = latestEntry?.value
                val retainedOldCandidates = if (latestFresh) {
                    latestMapping?.candidates.orEmpty().filter { it.track.platform !in succeededPlatforms }
                } else {
                    emptyList()
                }
                val mergedCandidates = (rankedNew + retainedOldCandidates)
                    .distinctBy { it.track.platform to it.track.id }
                    .sortedWith(
                        compareByDescending<SwitchSourceCandidate> { it.score }
                            .thenBy { candidate ->
                                if (track.durationMs > 0L && candidate.track.durationMs > 0L) {
                                    abs(track.durationMs - candidate.track.durationMs)
                                } else {
                                    Long.MAX_VALUE
                                }
                            }
                    )
                    .take(OTHER_SOURCE_MAX_CANDIDATES)
                val oldSearched = if (latestFresh) latestMapping?.searchedPlatformIds.orEmpty() else emptySet()
                val mergedSearched = oldSearched + succeededPlatforms.map { it.id }
                val keepPreferred = latestFresh || latestMapping?.isManualPreferred == true
                val nextMapping = OtherSourceMapping(
                    candidates = mergedCandidates,
                    searchedPlatformIds = mergedSearched,
                    preferred = if (keepPreferred) latestMapping?.preferred else null,
                    isManualPreferred = if (keepPreferred) latestMapping?.isManualPreferred == true else false
                )
                TrackMetadataCacheEntry(value = nextMapping, writtenAtEpochMs = saveNow, accessedAtEpochMs = saveNow)
            }
            return AppResult.Success(buildEffectiveCandidates(track, saved.value, targetPlatformSet, isFresh = true))
        }

        return AppResult.Success(rankedNew)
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
        val mark = TimeSource.Monotonic.markNow()
        val res = provider.getSongLists(sort = sort, page = page, limit = limit, sortId = sortId, tagId = tagId)
        val ms = mark.elapsedNow().inWholeMilliseconds
        when (res) {
            is AppResult.Success -> logger.d(
                TAG,
                "[DiscoverPerf] event=DISCOVER_API api=song_lists platform=${platform.id} ms=$ms ok=true count=${res.data.items.size} error=NONE"
            )
            is AppResult.Failure -> {
                val safeMsg = res.error.message.replace('\n', ' ').replace('\r', ' ').replace('=', ':').replace(' ', '_').take(64)
                logger.w(
                    TAG,
                    "[DiscoverPerf] event=DISCOVER_API api=song_lists platform=${platform.id} ms=$ms ok=false count=0 error=$safeMsg"
                )
            }
        }
        return res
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
        val mark = TimeSource.Monotonic.markNow()
        val res = provider.getSongListDetail(listId = listId, page = page, limit = limit)
        val ms = mark.elapsedNow().inWholeMilliseconds
        when (res) {
            is AppResult.Success -> logger.d(
                TAG,
                "[DiscoverPerf] event=DISCOVER_API api=song_list_detail platform=${platform.id} ms=$ms ok=true count=${res.data.tracks.size} error=NONE"
            )
            is AppResult.Failure -> {
                val safeMsg = res.error.message.replace('\n', ' ').replace('\r', ' ').replace('=', ':').replace(' ', '_').take(64)
                logger.w(
                    TAG,
                    "[DiscoverPerf] event=DISCOVER_API api=song_list_detail platform=${platform.id} ms=$ms ok=false count=0 error=$safeMsg"
                )
            }
        }
        return res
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
        val mark = TimeSource.Monotonic.markNow()
        val res = provider.getLeaderboardTracks(bangId = bangId, page = page, limit = limit)
        val ms = mark.elapsedNow().inWholeMilliseconds
        when (res) {
            is AppResult.Success -> logger.d(
                TAG,
                "[DiscoverPerf] event=DISCOVER_API api=leaderboard_tracks platform=${platform.id} ms=$ms ok=true count=${res.data.tracks.size} error=NONE"
            )
            is AppResult.Failure -> {
                val safeMsg = res.error.message.replace('\n', ' ').replace('\r', ' ').replace('=', ':').replace(' ', '_').take(64)
                logger.w(
                    TAG,
                    "[DiscoverPerf] event=DISCOVER_API api=leaderboard_tracks platform=${platform.id} ms=$ms ok=false count=0 error=$safeMsg"
                )
            }
        }
        return res
    }

    override suspend fun resolvePlayUrl(
        track: Track,
        preferredQuality: AudioQuality,
        allowFallback: Boolean
    ): AppResult<ResolvedMusicUrl> = playUrlResolver.resolve(track, preferredQuality, allowFallback)

    override fun invalidatePlayUrlCache(track: Track, quality: AudioQuality?) {
        playUrlResolver.invalidate(track, quality)
    }

    override fun isAggregateScriptActive(): Boolean =
        playUrlResolver.isCurrentScriptAggregate()

    override suspend fun getHotSearchKeywords(
        platform: MusicPlatform?,
        forceRefresh: Boolean
    ): AppResult<List<SearchHotKeyword>> {
        val cacheKey = platform?.id ?: "all"
        if (!forceRefresh) {
            val cached = hotKeywordMutex.withLock { hotKeywordCache[cacheKey] }
            if (cached != null && nowEpochMs() - cached.savedAtMs < HOT_SEARCH_CACHE_TTL_MS) {
                return AppResult.Success(cached.items)
            }
        }

        val result = if (platform != null) {
            fetchSinglePlatformHotKeywords(platform)
        } else {
            fetchAggregateHotKeywords()
        }

        if (result is AppResult.Success && result.data.isNotEmpty()) {
            hotKeywordMutex.withLock {
                hotKeywordCache[cacheKey] = CachedHotKeywords(result.data, nowEpochMs())
            }
        }
        return result
    }

    override suspend fun getSearchSuggestions(
        keyword: String,
        platform: MusicPlatform?
    ): AppResult<List<String>> {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) return AppResult.Success(emptyList())

        if (platform != null) {
            val provider = providerMap[platform]
            if (provider != null) {
                val res = safeFetchSuggestions(provider, trimmed)
                if (res is AppResult.Success && res.data.isNotEmpty()) {
                    return res
                }
                if (res is AppResult.Failure && res.error !is AppError.UnsupportedAction) {
                    return res
                }
            }
            // 若该平台暂不支持联想（如部分平台无公开联想接口），回退至首个支持联想的平台
            return fetchAggregateSuggestions(trimmed)
        }

        return fetchAggregateSuggestions(trimmed)
    }

    private suspend fun fetchSinglePlatformHotKeywords(
        platform: MusicPlatform
    ): AppResult<List<SearchHotKeyword>> {
        val provider = providerMap[platform]
            ?: return fetchAggregateHotKeywords()
        val outcome = safeFetchHotKeywords(provider)
        if (outcome is AppResult.Success && outcome.data.isNotEmpty()) {
            return outcome
        }
        if (outcome is AppResult.Failure && outcome.error is AppError.UnsupportedAction) {
            return fetchAggregateHotKeywords()
        }
        return outcome
    }

    private suspend fun fetchAggregateHotKeywords(): AppResult<List<SearchHotKeyword>> {
        val providers = providerMap.values.toList()
        if (providers.isEmpty()) return AppResult.Success(emptyList())

        val results = coroutineScope {
            providers.map { provider ->
                async { provider.platform to safeFetchHotKeywords(provider) }
            }.awaitAll()
        }

        val lists = mutableListOf<List<SearchHotKeyword>>()
        var firstFailure: AppResult.Failure? = null
        for ((platform, res) in results) {
            when (res) {
                is AppResult.Success -> if (res.data.isNotEmpty()) lists.add(res.data)
                is AppResult.Failure -> {
                    if (res.error !is AppError.UnsupportedAction) {
                        logger.w(TAG, "热搜请求失败 (${platform.displayName}): ${res.error.message}")
                        if (firstFailure == null) firstFailure = res
                    }
                }
            }
        }

        if (lists.isEmpty()) {
            return firstFailure ?: AppResult.Success(emptyList())
        }
        return AppResult.Success(SearchDiscoveryParser.mergeHotKeywords(lists, maxCount = 12))
    }

    private suspend fun fetchAggregateSuggestions(keyword: String): AppResult<List<String>> {
        val providers = providerMap.values.toList()
        if (providers.isEmpty()) return AppResult.Success(emptyList())

        val results = coroutineScope {
            providers.map { provider ->
                async { provider.platform to safeFetchSuggestions(provider, keyword) }
            }.awaitAll()
        }

        val lists = mutableListOf<List<String>>()
        for ((platform, res) in results) {
            when (res) {
                is AppResult.Success -> if (res.data.isNotEmpty()) lists.add(res.data)
                is AppResult.Failure -> {
                    if (res.error !is AppError.UnsupportedAction) {
                        logger.w(TAG, "联想请求失败 (${platform.displayName}): ${res.error.message}")
                    }
                }
            }
        }
        return AppResult.Success(SearchDiscoveryParser.mergeSuggestions(lists, query = keyword, maxCount = 8))
    }

    private suspend fun safeFetchHotKeywords(
        provider: MusicMetadataProvider
    ): AppResult<List<SearchHotKeyword>> {
        return try {
            withTimeoutOrNull(HOT_SEARCH_TIMEOUT_MS) {
                provider.getHotSearchKeywords()
            } ?: AppResult.Failure(AppError.Timeout("${provider.platform.displayName} 热搜超时"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppResult.Failure(AppError.Unknown("${provider.platform.displayName} 热搜异常", e))
        }
    }

    override suspend fun getArtistDetail(
        platform: MusicPlatform,
        artistId: String?,
        artistName: String
    ): AppResult<ArtistDetail> {
        val cleanName = artistName.trim()
        val cleanId = artistId?.trim()?.takeIf { it.isNotEmpty() && !it.startsWith("fallback_") }
        val provider = providerMap[platform]
        if (cleanId != null && provider != null) {
            val nativeRes = try {
                provider.getArtistDetail(cleanId, cleanName)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppResult.Failure(AppError.Unknown("歌手详情请求异常", e))
            }
            if (nativeRes is AppResult.Success &&
                (nativeRes.data.hotTracks.isNotEmpty() || nativeRes.data.albums.isNotEmpty())
            ) {
                return nativeRes
            }
        }
        if (cleanName.isEmpty()) {
            return AppResult.Failure(AppError.ParseError("缺少歌手名称"))
        }
        val searchRes = searchWithFallback(platform, cleanName, limit = 30)
        if (searchRes is AppResult.Failure) return searchRes
        val allTracks = (searchRes as AppResult.Success).data.tracks
        val matchedTracks = allTracks.filter { track ->
            parseTrackArtistRefs(track).any { it.name.equals(cleanName, ignoreCase = true) }
        }.ifEmpty {
            allTracks.filter { it.artist.contains(cleanName, ignoreCase = true) }
        }
        val aggregatedAlbums = matchedTracks
            .filter { it.album.isNotBlank() }
            .groupBy { it.album.trim() }
            .entries
            .map { (albumTitle, tracks) ->
                val sample = tracks.first()
                ArtistAlbumItem(
                    id = sample.albumId.orEmpty(),
                    name = albumTitle,
                    artist = cleanName,
                    coverUrl = sample.coverUrl,
                    trackCount = tracks.size,
                    platform = sample.platform
                )
            }
        return AppResult.Success(
            ArtistDetail(
                id = cleanId ?: "fallback_artist_$cleanName",
                name = cleanName,
                avatarUrl = matchedTracks.firstOrNull { !it.coverUrl.isNullOrBlank() }?.coverUrl,
                platform = platform,
                songCount = matchedTracks.size,
                albumCount = aggregatedAlbums.size,
                hotTracks = matchedTracks,
                albums = aggregatedAlbums,
                isFallbackSearch = true
            )
        )
    }

    override suspend fun getAlbumDetail(
        platform: MusicPlatform,
        albumId: String?,
        albumName: String,
        artistName: String
    ): AppResult<AlbumDetail> {
        val cleanAlbum = albumName.trim()
        val cleanArtist = artistName.trim()
        val cleanId = albumId?.trim()?.takeIf { it.isNotEmpty() && !it.startsWith("fallback_") }
        val provider = providerMap[platform]
        if (cleanId != null && provider != null) {
            val nativeRes = try {
                provider.getAlbumDetail(cleanId, cleanAlbum, cleanArtist)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppResult.Failure(AppError.Unknown("专辑详情请求异常", e))
            }
            if (nativeRes is AppResult.Success && nativeRes.data.tracks.isNotEmpty()) {
                return nativeRes
            }
        }
        val query = listOf(cleanAlbum, cleanArtist).filter { it.isNotEmpty() }.joinToString(" ")
        if (query.isEmpty()) {
            return AppResult.Failure(AppError.ParseError("缺少专辑名称"))
        }
        val searchRes = searchWithFallback(platform, query, limit = 30)
        if (searchRes is AppResult.Failure) return searchRes
        val allTracks = (searchRes as AppResult.Success).data.tracks
        val matchedTracks = if (cleanAlbum.isNotEmpty()) {
            allTracks.filter { it.album.equals(cleanAlbum, ignoreCase = true) }
                .ifEmpty { allTracks.filter { it.album.contains(cleanAlbum, ignoreCase = true) } }
        } else {
            allTracks
        }
        val sample = matchedTracks.firstOrNull()
        return AppResult.Success(
            AlbumDetail(
                id = cleanId ?: "fallback_album_$cleanAlbum",
                name = cleanAlbum.ifEmpty { sample?.album.orEmpty() },
                artist = cleanArtist.ifEmpty { sample?.artist.orEmpty() },
                artistIds = sample?.artistIds.orEmpty().map { it.orEmpty() },
                coverUrl = sample?.coverUrl,
                platform = sample?.platform ?: platform,
                tracks = matchedTracks,
                isFallbackSearch = true
            )
        )
    }

    private suspend fun searchWithFallback(
        platform: MusicPlatform,
        keyword: String,
        limit: Int
    ): AppResult<SearchResult> {
        val primary = search(platform, keyword, page = 1, limit = limit)
        if (primary is AppResult.Success && primary.data.tracks.isNotEmpty()) {
            return primary
        }
        val fallback = searchAll(keyword, page = 1, limit = limit)
        return when {
            fallback is AppResult.Success && fallback.data.tracks.isNotEmpty() -> fallback
            primary is AppResult.Success -> primary
            else -> fallback
        }
    }

    private suspend fun safeFetchSuggestions(
        provider: MusicMetadataProvider,
        keyword: String
    ): AppResult<List<String>> {
        return try {
            withTimeoutOrNull(SUGGEST_TIMEOUT_MS) {
                provider.getSearchSuggestions(keyword)
            } ?: AppResult.Failure(AppError.Timeout("${provider.platform.displayName} 联想超时"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppResult.Failure(AppError.Unknown("${provider.platform.displayName} 联想异常", e))
        }
    }
}
