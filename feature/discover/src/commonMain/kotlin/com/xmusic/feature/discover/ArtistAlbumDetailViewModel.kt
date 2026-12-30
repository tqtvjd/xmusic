package com.xmusic.feature.discover

import androidx.compose.runtime.Immutable
import com.xmusic.core.model.AlbumDetail
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.ArtistDetail
import com.xmusic.core.model.ArtistRef
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import com.xmusic.core.model.TrackMetadataKeys
import com.xmusic.core.model.parseTrackArtistRefs
import com.xmusic.core.source.MusicSourceRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ArtistDetailTab {
    SONGS,
    ALBUMS
}

enum class DetailPageType {
    ARTIST,
    ALBUM
}

@Immutable
data class ArtistDetailContentState(
    val platform: MusicPlatform = MusicPlatform.WY,
    val artistId: String? = null,
    val artistName: String = "",
    val isLoading: Boolean = false,
    val detail: ArtistDetail? = null,
    val errorMessage: String? = null,
    val selectedTab: ArtistDetailTab = ArtistDetailTab.SONGS,
    val searchOpen: Boolean = false,
    val searchQuery: String = ""
)

@Immutable
data class AlbumDetailContentState(
    val platform: MusicPlatform = MusicPlatform.WY,
    val albumId: String? = null,
    val albumName: String = "",
    val artistName: String = "",
    val isLoading: Boolean = false,
    val detail: AlbumDetail? = null,
    val errorMessage: String? = null,
    val searchOpen: Boolean = false,
    val searchQuery: String = ""
)

@Immutable
data class ArtistAlbumDetailUiState(
    val activePage: DetailPageType? = null,
    val artistState: ArtistDetailContentState = ArtistDetailContentState(),
    val albumState: AlbumDetailContentState = AlbumDetailContentState(),
    val pendingArtistPickerTrack: Track? = null,
    val pendingArtistRefs: List<ArtistRef> = emptyList(),
    val canPopBack: Boolean = false
)

/**
 * 歌手详情页、专辑详情页与多歌手选择弹窗的状态管理 ViewModel（支持互跳返回栈）。
 */
class ArtistAlbumDetailViewModel(
    private val sourceRepository: MusicSourceRepository,
    private val scope: CoroutineScope
) {
    private sealed interface BackEntry {
        data class Artist(val state: ArtistDetailContentState) : BackEntry
        data class Album(val state: AlbumDetailContentState) : BackEntry
    }

    private val backStack = ArrayDeque<BackEntry>()
    private fun ArtistDetailContentState.route() = "artist:${platform.id}:" +
        (artistId?.takeIf { it.isNotBlank() }?.let { "id:$it" } ?: "name:${artistName.trim()}")

    private fun AlbumDetailContentState.route() = "album:${platform.id}:" +
        (albumId?.takeIf { it.isNotBlank() }?.let { "id:$it" } ?: "name:${albumName.trim()}:${artistName.trim()}")

    private fun BackEntry.route() = when (this) {
        is BackEntry.Artist -> state.route()
        is BackEntry.Album -> state.route()
    }

    private fun currentEntry(): BackEntry? {
        val current = _uiState.value
        return when (current.activePage) {
            DetailPageType.ARTIST -> BackEntry.Artist(current.artistState)
            DetailPageType.ALBUM -> BackEntry.Album(current.albumState)
            null -> null
        }
    }

    // 最后一项是当前页。界面只为仍在历史中的页面保留滚动与简介状态。
    val routes: List<String>
        get() = backStack.map { it.route() } + listOfNotNull(currentEntry()?.route())

    private var loadJob: Job? = null
    private var requestToken: Long = 0L

    private val _uiState = MutableStateFlow(ArtistAlbumDetailUiState())
    val uiState: StateFlow<ArtistAlbumDetailUiState> = _uiState.asStateFlow()

    fun openArtistFromTrack(track: Track) {
        val refs = parseTrackArtistRefs(track)
        if (refs.isEmpty()) return
        val push = _uiState.value.activePage != null
        if (refs.size == 1) {
            val single = refs[0]
            openArtist(
                platform = track.platform,
                artistId = single.id,
                artistName = single.name,
                pushToBackStack = push
            )
        } else {
            _uiState.update {
                it.copy(
                    pendingArtistPickerTrack = track,
                    pendingArtistRefs = refs
                )
            }
        }
    }

    fun selectArtistFromPicker(ref: ArtistRef) {
        val track = _uiState.value.pendingArtistPickerTrack ?: return
        val push = _uiState.value.activePage != null
        _uiState.update {
            it.copy(pendingArtistPickerTrack = null, pendingArtistRefs = emptyList())
        }
        openArtist(
            platform = track.platform,
            artistId = ref.id,
            artistName = ref.name,
            pushToBackStack = push
        )
    }

    fun dismissArtistPicker() {
        _uiState.update {
            it.copy(pendingArtistPickerTrack = null, pendingArtistRefs = emptyList())
        }
    }

    fun openAlbumFromTrack(track: Track) {
        if (track.album.isBlank()) return
        val push = _uiState.value.activePage != null
        openAlbum(
            platform = track.platform,
            albumId = track.extra[TrackMetadataKeys.ALBUM_ID],
            albumName = track.album,
            artistName = track.artist,
            pushToBackStack = push
        )
    }

    fun openArtist(
        platform: MusicPlatform,
        artistId: String?,
        artistName: String,
        pushToBackStack: Boolean = false
    ) {
        val nextArtist = ArtistDetailContentState(
            platform = platform,
            artistId = artistId,
            artistName = artistName,
            isLoading = true
        )
        if (reuseOrPush(BackEntry.Artist(nextArtist), pushToBackStack)) return
        _uiState.update {
            it.copy(
                activePage = DetailPageType.ARTIST,
                artistState = nextArtist,
                pendingArtistPickerTrack = null,
                pendingArtistRefs = emptyList(),
                canPopBack = backStack.isNotEmpty()
            )
        }
        fetchArtist(platform, artistId, artistName)
    }

    fun openAlbum(
        platform: MusicPlatform,
        albumId: String?,
        albumName: String,
        artistName: String,
        pushToBackStack: Boolean = false
    ) {
        val nextAlbum = AlbumDetailContentState(
            platform = platform,
            albumId = albumId,
            albumName = albumName,
            artistName = artistName,
            isLoading = true
        )
        if (reuseOrPush(BackEntry.Album(nextAlbum), pushToBackStack)) return
        _uiState.update {
            it.copy(
                activePage = DetailPageType.ALBUM,
                albumState = nextAlbum,
                pendingArtistPickerTrack = null,
                pendingArtistRefs = emptyList(),
                canPopBack = backStack.isNotEmpty()
            )
        }
        fetchAlbum(platform, albumId, albumName, artistName)
    }

    fun openArtistFromCurrentAlbum() {
        val current = _uiState.value
        if (current.activePage != DetailPageType.ALBUM) return
        val detail = current.albumState.detail
        val name = detail?.artist?.takeIf { it.isNotBlank() } ?: current.albumState.artistName
        if (name.isBlank()) return
        val syntheticTrack = Track(
            id = "album_artist_${detail?.id ?: current.albumState.albumId.orEmpty()}",
            songMid = "",
            name = "",
            artist = name,
            platform = detail?.platform ?: current.albumState.platform,
            extra = if (detail != null && detail.artistIds.isNotEmpty()) {
                mapOf(TrackMetadataKeys.ARTIST_IDS to detail.artistIds.joinToString(","))
            } else {
                emptyMap()
            }
        )
        val refs = parseTrackArtistRefs(syntheticTrack)
        if (refs.size > 1) {
            _uiState.update {
                it.copy(
                    pendingArtistPickerTrack = syntheticTrack,
                    pendingArtistRefs = refs
                )
            }
        } else {
            val first = refs.firstOrNull()
            openArtist(
                platform = syntheticTrack.platform,
                artistId = first?.id,
                artistName = first?.name ?: name,
                pushToBackStack = true
            )
        }
    }

    fun switchArtistTab(tab: ArtistDetailTab) {
        _uiState.update { current ->
            val resetSearch = tab != ArtistDetailTab.SONGS
            current.copy(
                artistState = current.artistState.copy(
                    selectedTab = tab,
                    searchOpen = if (resetSearch) false else current.artistState.searchOpen,
                    searchQuery = if (resetSearch) "" else current.artistState.searchQuery
                )
            )
        }
    }

    fun setArtistSearchOpen(open: Boolean) {
        _uiState.update { current ->
            current.copy(
                artistState = current.artistState.copy(
                    searchOpen = open,
                    searchQuery = if (!open) "" else current.artistState.searchQuery
                )
            )
        }
    }

    fun updateArtistSearchQuery(query: String) {
        _uiState.update { current ->
            current.copy(artistState = current.artistState.copy(searchQuery = query))
        }
    }

    fun setAlbumSearchOpen(open: Boolean) {
        _uiState.update { current ->
            current.copy(
                albumState = current.albumState.copy(
                    searchOpen = open,
                    searchQuery = if (!open) "" else current.albumState.searchQuery
                )
            )
        }
    }

    fun updateAlbumSearchQuery(query: String) {
        _uiState.update { current ->
            current.copy(albumState = current.albumState.copy(searchQuery = query))
        }
    }

    fun retry() {
        val current = _uiState.value
        when (current.activePage) {
            DetailPageType.ARTIST -> {
                val st = current.artistState
                _uiState.update { it.copy(artistState = st.copy(isLoading = true, errorMessage = null)) }
                fetchArtist(st.platform, st.artistId, st.artistName)
            }
            DetailPageType.ALBUM -> {
                val st = current.albumState
                _uiState.update { it.copy(albumState = st.copy(isLoading = true, errorMessage = null)) }
                fetchAlbum(st.platform, st.albumId, st.albumName, st.artistName)
            }
            null -> Unit
        }
    }

    fun handleBack(): Boolean {
        val current = _uiState.value
        if (current.pendingArtistPickerTrack != null) {
            dismissArtistPicker()
            return true
        }
        if (current.activePage == DetailPageType.ARTIST && current.artistState.searchOpen) {
            setArtistSearchOpen(false)
            return true
        }
        if (current.activePage == DetailPageType.ALBUM && current.albumState.searchOpen) {
            setAlbumSearchOpen(false)
            return true
        }
        if (current.activePage == null) return false
        return popPage()
    }

    private fun popPage(): Boolean {
        loadJob?.cancel()
        requestToken++
        val prev = backStack.removeLastOrNull()
        if (prev == null) {
            _uiState.update {
                it.copy(
                    activePage = null,
                    canPopBack = false
                )
            }
            return true
        }
        when (prev) {
            is BackEntry.Artist -> {
                _uiState.update {
                    it.copy(
                        activePage = DetailPageType.ARTIST,
                        artistState = prev.state,
                        canPopBack = backStack.isNotEmpty()
                    )
                }
                if (prev.state.detail == null && prev.state.errorMessage == null) {
                    fetchArtist(prev.state.platform, prev.state.artistId, prev.state.artistName)
                }
            }
            is BackEntry.Album -> {
                _uiState.update {
                    it.copy(
                        activePage = DetailPageType.ALBUM,
                        albumState = prev.state,
                        canPopBack = backStack.isNotEmpty()
                    )
                }
                if (prev.state.detail == null && prev.state.errorMessage == null) {
                    fetchAlbum(prev.state.platform, prev.state.albumId, prev.state.albumName, prev.state.artistName)
                }
            }
        }
        return true
    }

    fun closeAll() {
        loadJob?.cancel()
        requestToken++
        backStack.clear()
        _uiState.value = ArtistAlbumDetailUiState()
    }

    // 通过名称进入时，接口可能补全 ID。后续按 ID 回跳仍复用首次进入时的界面键。
    private fun BackEntry.matches(target: BackEntry): Boolean {
        if (route() == target.route()) return true
        return when {
            this is BackEntry.Artist && target is BackEntry.Artist -> {
                val previous = state.artistId?.takeIf { it.isNotBlank() }
                    ?: state.detail?.takeUnless { it.isFallbackSearch }?.id
                val next = target.state.artistId
                state.platform == target.state.platform &&
                    if (!previous.isNullOrBlank() && !next.isNullOrBlank()) previous == next
                    else state.artistName.trim() == target.state.artistName.trim()
            }
            this is BackEntry.Album && target is BackEntry.Album -> {
                val previous = state.albumId?.takeIf { it.isNotBlank() }
                    ?: state.detail?.takeUnless { it.isFallbackSearch }?.id
                val next = target.state.albumId
                state.platform == target.state.platform &&
                    if (!previous.isNullOrBlank() && !next.isNullOrBlank()) previous == next
                    else state.albumName.trim() == target.state.albumName.trim() &&
                        state.artistName.trim() == target.state.artistName.trim()
            }
            else -> false
        }
    }

    private fun reuseOrPush(target: BackEntry, push: Boolean): Boolean {
        if (!push) {
            backStack.clear()
            return false
        }
        val current = currentEntry() ?: return false
        if (current.matches(target)) return true
        val index = backStack.indexOfFirst { it.matches(target) }
        if (index >= 0) {
            while (backStack.lastIndex > index) backStack.removeLast()
            return popPage()
        }
        // 总计四页，保留入口和离当前最近的两项历史。
        if (backStack.size == 3) backStack.removeAt(1)
        backStack.addLast(current)
        return false
    }

    private fun fetchArtist(platform: MusicPlatform, artistId: String?, artistName: String) {
        loadJob?.cancel()
        val token = ++requestToken
        loadJob = scope.launch {
            when (val res = sourceRepository.getArtistDetail(platform, artistId, artistName)) {
                is AppResult.Success -> {
                    if (token != requestToken) return@launch
                    _uiState.update { current ->
                        current.copy(
                            artistState = current.artistState.copy(
                                isLoading = false,
                                detail = res.data,
                                errorMessage = null
                            )
                        )
                    }
                }
                is AppResult.Failure -> {
                    if (token != requestToken) return@launch
                    _uiState.update { current ->
                        current.copy(
                            artistState = current.artistState.copy(
                                isLoading = false,
                                errorMessage = res.error.message
                            )
                        )
                    }
                }
            }
        }
    }

    private fun fetchAlbum(
        platform: MusicPlatform,
        albumId: String?,
        albumName: String,
        artistName: String
    ) {
        loadJob?.cancel()
        val token = ++requestToken
        loadJob = scope.launch {
            when (val res = sourceRepository.getAlbumDetail(platform, albumId, albumName, artistName)) {
                is AppResult.Success -> {
                    if (token != requestToken) return@launch
                    _uiState.update { current ->
                        current.copy(
                            albumState = current.albumState.copy(
                                isLoading = false,
                                detail = res.data,
                                errorMessage = null
                            )
                        )
                    }
                }
                is AppResult.Failure -> {
                    if (token != requestToken) return@launch
                    _uiState.update { current ->
                        current.copy(
                            albumState = current.albumState.copy(
                                isLoading = false,
                                errorMessage = res.error.message
                            )
                        )
                    }
                }
            }
        }
    }
}
