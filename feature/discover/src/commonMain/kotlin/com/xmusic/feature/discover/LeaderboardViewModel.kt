package com.xmusic.feature.discover

import com.xmusic.core.model.AppResult
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import com.xmusic.core.player.AudioPlayerController
import com.xmusic.core.source.MusicSourceRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 排行榜 ViewModel。
 */
class LeaderboardViewModel(
    private val sourceRepository: MusicSourceRepository,
    private val playerController: AudioPlayerController,
    private val scope: CoroutineScope,
    initialPlatform: MusicPlatform? = null,
    private val cacheStorage: LeaderboardCacheStorage = NoOpLeaderboardCacheStorage,
    private val clock: () -> Long = ::currentEpochMillis
) {
    private val _state = MutableStateFlow(
        run {
            val platforms = sourceRepository.supportedSearchPlatforms()
                .ifEmpty { listOf(MusicPlatform.WY, MusicPlatform.KW) }
            val defaultPlatform = initialPlatform?.takeIf { it in platforms }
                ?: MusicPlatform.WY.takeIf { it in platforms }
                ?: platforms.first()
            LeaderboardUiState(
                selectedPlatform = defaultPlatform,
                availablePlatforms = platforms
            )
        }
    )
    val state: StateFlow<LeaderboardUiState> = _state.asStateFlow()

    private var loadJob: Job? = null

    /** 按缓存键记录在途首屏请求，保证同一榜单只刷新一次。 */
    private val loadJobs = mutableMapOf<String, Job>()

    fun ensureLoaded() {
        val current = _state.value
        if (!current.hasLoadedOnce && !current.isLoading) {
            loadPlatformBoards(current.selectedPlatform)
        }
    }

    fun selectPlatform(platform: MusicPlatform) {
        if (_state.value.selectedPlatform == platform && _state.value.boards.isNotEmpty()) return
        loadPlatformBoards(platform)
    }

    fun selectBoard(bangId: String) {
        if (_state.value.selectedBoardId == bangId && _state.value.tracks.isNotEmpty()) return
        _state.update { it.copy(selectedBoardId = bangId) }
        loadBoardTracks(_state.value.selectedPlatform, bangId)
    }

    fun refresh() {
        val current = _state.value
        val bangId = current.selectedBoardId ?: return
        loadBoardTracks(current.selectedPlatform, bangId, forceRefresh = true)
    }

    fun playAll() {
        val tracks = _state.value.tracks
        if (tracks.isNotEmpty()) {
            playerController.playQueue(tracks, startIndex = 0)
        }
    }

    fun playTrack(track: Track) {
        playerController.playTrack(track, _state.value.tracks)
    }

    fun addToQueue(track: Track) {
        playerController.addToQueue(track)
    }

    private fun loadPlatformBoards(platform: MusicPlatform) {
        loadJob?.cancel()
        val boards = sourceRepository.getLeaderboards(platform)
        val firstBangId = boards.firstOrNull()?.bangId
        _state.update {
            it.copy(
                selectedPlatform = platform,
                boards = boards,
                selectedBoardId = firstBangId,
                tracks = emptyList(),
                isLoading = firstBangId != null,
                hasLoadedOnce = firstBangId == null,
                errorMessage = null
            )
        }
        if (firstBangId != null) {
            loadBoardTracks(platform, firstBangId)
        }
    }

    private fun loadBoardTracks(
        platform: MusicPlatform,
        bangId: String,
        forceRefresh: Boolean = false
    ) {
        val cacheKey = DiscoverCachePolicy.leaderboardKey(platform, bangId)
        val cached = cacheStorage.loadEntry(cacheKey)
        val useFreshCache = !forceRefresh &&
            cached != null &&
            DiscoverCachePolicy.isFresh(
                entry = cached,
                nowEpochMs = clock(),
                freshnessMs = DiscoverCachePolicy.LEADERBOARD_FRESHNESS_MS
            )
        _state.update {
            it.copy(
                tracks = cached?.items.orEmpty(),
                isLoading = !useFreshCache,
                hasLoadedOnce = useFreshCache || it.hasLoadedOnce,
                errorMessage = null
            )
        }
        // 新鲜命中时先取消旧在途请求再返回，避免旧榜单结果覆盖新榜单。
        if (useFreshCache) {
            loadJob?.cancel()
            loadJob = null
            return
        }
        // 同一榜单已有在途刷新时不再重复请求。
        val existingJob = loadJobs[cacheKey]
        if (existingJob?.isActive == true && loadJob === existingJob) return

        loadJob?.cancel()
        val job = scope.launch {
            val res = fetchBoardTracks(platform, bangId)
            ensureActive()
            when (res) {
                is AppResult.Success -> {
                    val freshTracks = res.data
                    cacheStorage.saveEntry(cacheKey, freshTracks, clock())
                    val latest = _state.value
                    if (latest.selectedPlatform == platform && latest.selectedBoardId == bangId) {
                        _state.update {
                            it.copy(
                                tracks = freshTracks,
                                isLoading = false,
                                hasLoadedOnce = true,
                                errorMessage = null
                            )
                        }
                    }
                }
                is AppResult.Failure -> {
                    val latest = _state.value
                    if (latest.selectedPlatform == platform && latest.selectedBoardId == bangId) {
                        // 刷新失败时仅保留本次榜单已展示的旧数据。
                        _state.update {
                            it.copy(
                                isLoading = false,
                                hasLoadedOnce = true,
                                errorMessage = res.error.message
                            )
                        }
                    }
                }
            }
        }
        loadJob = job
        loadJobs[cacheKey] = job
        job.invokeOnCompletion {
            if (loadJobs[cacheKey] === job) loadJobs.remove(cacheKey)
        }
    }

    private suspend fun fetchBoardTracks(platform: MusicPlatform, bangId: String): AppResult<List<Track>> {
        val pageSize = 100
        val first = when (val result = sourceRepository.getLeaderboardTracks(platform, bangId, 1, pageSize)) {
            is AppResult.Failure -> return result
            is AppResult.Success -> result.data
        }
        if (platform != MusicPlatform.KG || !first.hasMore) return AppResult.Success(first.tracks)

        // 酷狗 TOP500、网络红歌榜等榜单需要继续取后续页，整榜可直接播放。
        val tracks = first.tracks.toMutableList()
        val lastPage = (first.total - 1) / pageSize + 1
        for (page in 2..lastPage) {
            when (val result = sourceRepository.getLeaderboardTracks(platform, bangId, page, pageSize)) {
                is AppResult.Failure -> return result
                is AppResult.Success -> {
                    tracks += result.data.tracks
                    if (!result.data.hasMore) break
                }
            }
        }
        return AppResult.Success(tracks.distinctBy { it.id })
    }
}
