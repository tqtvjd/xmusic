package com.xmusic.app.storage

import com.xmusic.app.sync.RestorePlan
import com.xmusic.app.sync.WebDavRestorePayload
import com.xmusic.core.model.DisplayPreferences
import com.xmusic.core.model.CoverEffects
import com.xmusic.core.model.DesktopLyricPreferences
import com.xmusic.core.model.FavoriteCategory
import com.xmusic.core.model.FavoriteSortBy
import com.xmusic.core.model.FavoriteSortOrder
import com.xmusic.core.model.FavoriteTrackKey
import com.xmusic.core.model.LyricFontSize
import com.xmusic.core.model.LyricTextAlign
import com.xmusic.core.model.MiniPlayerTexture
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.PlaybackPreferences
import com.xmusic.core.model.PlaybackSnapshot
import com.xmusic.core.model.SongListItem
import com.xmusic.core.model.ThemeMode
import com.xmusic.core.model.ThemePreset
import com.xmusic.core.model.Track
import com.xmusic.core.model.WebDavConfig
import com.xmusic.core.model.WebDavRestoreMode
import com.xmusic.core.model.favoriteTrackKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class StoredWebDavConfig(
    val config: WebDavConfig = WebDavConfig(),
    val credentialsUnavailable: Boolean = false
)

data class ImportedFavoriteGroup(
    val name: String,
    val tracks: List<Track>,
    val targetIsDefault: Boolean = false,
    val isLxTrialList: Boolean = false
)

data class FavoriteImportSummary(
    val createdGroups: Int,
    val mergedGroups: Int,
    val addedTracks: Int,
    val duplicateTracks: Int
)

/**
 * 用户偏好、播放快照、收藏分组、试听记录与 WebDAV 配置跨平台持久化接口。
 */
interface UserPreferencesStorage {
    /** 避免从旧的内存状态开始修改与恢复事务共用的偏好。 */
    fun <T> withRestoreLock(block: () -> T): T = block()
    fun loadDisplayPreferences(): DisplayPreferences
    fun saveDisplayPreferences(preferences: DisplayPreferences)
    fun loadAcceptedAgreementVersion(): Int = 0
    fun saveAcceptedAgreementVersion(version: Int) {}
    fun hasSeenSkinInvite(id: String): Boolean = false
    fun markSkinInviteSeen(id: String) {}
    fun loadFavoriteTracks(): List<Track>
    fun saveFavoriteTracks(tracks: List<Track>)
    fun loadFavoriteCategories(): List<FavoriteCategory> = emptyList()
    fun saveFavoriteCategories(categories: List<FavoriteCategory>) {}
    /** 同时写入收藏分组、兼容曲目列表和可选的试听记录。 */
    fun saveFavoriteCollection(categories: List<FavoriteCategory>, tracks: List<Track>, history: List<Track>? = null): Boolean {
        saveFavoriteCategories(categories)
        saveFavoriteTracks(tracks)
        history?.let(::saveListeningHistory)
        return true
    }
    fun loadFavoriteSongLists(): List<SongListItem> = emptyList()
    fun saveFavoriteSongLists(lists: List<SongListItem>) {}
    fun loadListeningHistory(): List<Track>
    fun saveListeningHistory(tracks: List<Track>)
    fun loadPlaybackPreferences(): PlaybackPreferences = PlaybackPreferences()
    fun savePlaybackPreferences(preferences: PlaybackPreferences) {}
    fun loadPlaybackSnapshot(): PlaybackSnapshot? = null
    fun savePlaybackSnapshot(snapshot: PlaybackSnapshot) {}
    suspend fun loadWebDavConfig(): StoredWebDavConfig = StoredWebDavConfig()
    suspend fun saveWebDavConfig(config: WebDavConfig, recoverCredentials: Boolean = false): Boolean = false
}

/**
 * 用户显示偏好、播放偏好、收藏分组与试听记录状态管理（UDF 单向数据流）。
 */
class UserPreferencesViewModel(
    private val storage: UserPreferencesStorage
) {
    private val _displayPreferences = MutableStateFlow(storage.loadDisplayPreferences().normalized())
    val displayPreferences: StateFlow<DisplayPreferences> = _displayPreferences.asStateFlow()

    private val _playbackPreferences = MutableStateFlow(storage.loadPlaybackPreferences())
    val playbackPreferences: StateFlow<PlaybackPreferences> = _playbackPreferences.asStateFlow()

    private val _favoriteCategories = MutableStateFlow(loadInitialCategories())
    val favoriteCategories: StateFlow<List<FavoriteCategory>> = _favoriteCategories.asStateFlow()

    private val _favoriteTracks = MutableStateFlow(flattenDistinctTracks(_favoriteCategories.value))
    val favoriteTracks: StateFlow<List<Track>> = _favoriteTracks.asStateFlow()

    private val _favoriteSongLists = MutableStateFlow(storage.loadFavoriteSongLists())
    val favoriteSongLists: StateFlow<List<SongListItem>> = _favoriteSongLists.asStateFlow()

    private val _listeningHistory = MutableStateFlow(storage.loadListeningHistory())
    val listeningHistory: StateFlow<List<Track>> = _listeningHistory.asStateFlow()

    private fun loadInitialCategories(): List<FavoriteCategory> {
        val stored = storage.loadFavoriteCategories()
        if (stored.isNotEmpty()) {
            return ensureDefaultCategory(stored)
        }
        val legacyTracks = storage.loadFavoriteTracks()
        val migrated = listOf(
            FavoriteCategory(
                id = FavoriteCategory.DEFAULT_ID,
                name = FavoriteCategory.DEFAULT_NAME,
                tracks = legacyTracks,
                isDefault = true,
                createdAtEpochMs = currentEpochMillis()
            )
        )
        storage.saveFavoriteCategories(migrated)
        return migrated
    }

    fun setPlaylistColumns(columns: Int) {
        updateDisplay { it.copy(playlistColumns = columns).normalized() }
    }

    fun setSkinId(id: String) {
        updateDisplay { it.copy(skinId = id) }
    }

    fun setThemePreset(preset: ThemePreset) {
        updateDisplay { it.copy(themePreset = preset, dynamicColorEnabled = false) }
    }

    fun setDynamicColorEnabled(enabled: Boolean) {
        updateDisplay { it.copy(dynamicColorEnabled = enabled) }
    }

    fun setCompactNavigationBar(compact: Boolean) {
        updateDisplay { it.copy(compactNavigationBar = compact) }
    }

    fun setShowOriginalPlatformName(showOriginal: Boolean) {
        updateDisplay { it.copy(showOriginalPlatformName = showOriginal) }
    }

    fun setShowCommentEntry(show: Boolean) {
        updateDisplay { it.copy(showCommentEntry = show) }
    }

    fun setMiniPlayerTexture(texture: MiniPlayerTexture) {
        updateDisplay { it.copy(miniPlayerTexture = texture) }
    }

    fun setMiniFloatingNotes(enabled: Boolean) {
        updateDisplay { it.copy(miniFloatingNotes = enabled) }
    }

    fun setLastSongListPlatform(platform: MusicPlatform) {
        updateDisplay { it.copy(lastSongListPlatform = platform) }
    }

    fun setLastLeaderboardPlatform(platform: MusicPlatform) {
        updateDisplay { it.copy(lastLeaderboardPlatform = platform) }
    }

    fun setLastSearchPlatform(platform: MusicPlatform?) {
        updateDisplay { it.copy(lastSearchPlatform = platform) }
    }

    fun setCoverEffects(effects: CoverEffects) {
        updateDisplay { it.copy(coverEffects = effects) }
    }

    fun setLyricTextAlign(align: LyricTextAlign) {
        updateDisplay { it.copy(lyricTextAlign = align) }
    }

    fun setShowLyricRomaji(show: Boolean) {
        updateDisplay { it.copy(showLyricRomaji = show) }
    }

    fun setBluetoothLyricEnabled(enabled: Boolean) {
        updateDisplay { it.copy(bluetoothLyricEnabled = enabled) }
    }

    /** 原子更新桌面悬浮歌词偏好设置（自动钳制位置与字号边界）。 */
    fun updateDesktopLyric(transform: (DesktopLyricPreferences) -> DesktopLyricPreferences) {
        updateDisplay { current ->
            current.copy(desktopLyric = transform(current.desktopLyric).normalized())
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        updateDisplay { it.copy(themeMode = mode) }
    }

    fun setLyricFontSize(size: LyricFontSize) {
        updateDisplay { it.copy(lyricFontSize = size) }
    }

    fun setShowLyricTranslation(show: Boolean) {
        updateDisplay { it.copy(showLyricTranslation = show) }
    }

    fun setFavoriteSort(sortBy: FavoriteSortBy, sortOrder: FavoriteSortOrder) {
        val normalizedOrder = if (sortBy == FavoriteSortBy.MANUAL) FavoriteSortOrder.ASC else sortOrder
        updateDisplay {
            if (it.favoriteSortBy == sortBy && it.favoriteSortOrder == normalizedOrder) {
                it
            } else {
                it.copy(favoriteSortBy = sortBy, favoriteSortOrder = normalizedOrder)
            }
        }
    }

    fun setAudioOffload(enabled: Boolean) {
        updatePlaybackPrefs { it.copy(audioOffload = enabled) }
    }

    fun updateAudioEffects(
        transform: (com.xmusic.core.model.AudioEffectPreferences) -> com.xmusic.core.model.AudioEffectPreferences
    ) {
        updatePlaybackPrefs { current ->
            val updated = transform(current.audioEffects)
            current.copy(
                audioEffects = updated.copy(
                    bandLevelsDb = updated.normalizedBandLevelsDb(),
                    crossfadeSeconds = updated.normalizedCrossfadeSeconds
                )
            )
        }
    }

    fun setAutoPlayOnLaunch(enabled: Boolean) {
        updatePlaybackPrefs { it.copy(autoPlayOnLaunch = enabled) }
    }

    fun setAutoSwitchSource(enabled: Boolean) {
        setAutoSwitchSourceMode(
            if (enabled) com.xmusic.core.model.AutoSwitchSourceMode.PLAYABLE_FIRST
            else com.xmusic.core.model.AutoSwitchSourceMode.DISABLED
        )
    }

    fun setAutoSwitchSourceMode(mode: com.xmusic.core.model.AutoSwitchSourceMode) {
        updatePlaybackPrefs {
            it.copy(
                autoSwitchSource = mode != com.xmusic.core.model.AutoSwitchSourceMode.DISABLED,
                autoSwitchSourceMode = mode
            )
        }
    }

    fun setSmartSkipDurationMismatch(enabled: Boolean) {
        updatePlaybackPrefs { it.copy(smartSkipDurationMismatch = enabled) }
    }

    fun setMaxCacheSizeBytes(maxBytes: Long) {
        updatePlaybackPrefs { it.copy(maxCacheSizeBytes = maxBytes) }
    }

    fun setMobileNetworkQuality(quality: com.xmusic.core.model.MobileNetworkQuality) {
        updatePlaybackPrefs { it.copy(mobileNetworkQuality = quality) }
    }

    fun isFavorite(trackId: String?): Boolean {
        if (trackId == null) return false
        return _favoriteTracks.value.any { it.id == trackId }
    }

    fun isFavoriteSongList(item: SongListItem?): Boolean {
        if (item == null) return false
        return _favoriteSongLists.value.any { it.platform == item.platform && it.id == item.id }
    }

    fun toggleFavoriteSongList(item: SongListItem) = storage.withRestoreLock {
        _favoriteSongLists.update { current ->
            val exists = current.any { it.platform == item.platform && it.id == item.id }
            val updated = if (exists) {
                current.filterNot { it.platform == item.platform && it.id == item.id }
            } else {
                listOf(item) + current
            }
            storage.saveFavoriteSongLists(updated)
            updated
        }
    }

    fun getTrackCategoryIds(track: Track): Set<String> {
        return _favoriteCategories.value
            .filter { category -> category.tracks.any { sameTrack(it, track) } }
            .map { it.id }
            .toSet()
    }

    /**
     * 在默认收藏分组中快速切换收藏状态。
     */
    fun toggleFavorite(track: Track) {
        updateCategories { categories ->
            categories.map { category ->
                if (!category.isDefault && category.id != FavoriteCategory.DEFAULT_ID) {
                    category
                } else {
                    val exists = category.tracks.any { sameTrack(it, track) }
                    val updatedTracks = if (exists) {
                        category.tracks.filterNot { sameTrack(it, track) }
                    } else {
                        listOf(track) + category.tracks
                    }
                    category.copy(tracks = updatedTracks)
                }
            }
        }
    }

    fun createFavoriteCategory(name: String): FavoriteCategory? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return null
        if (_favoriteCategories.value.any { it.name.equals(trimmed, ignoreCase = true) }) {
            return null
        }
        val now = currentEpochMillis()
        val created = FavoriteCategory(
            id = "cat_${now}_${_favoriteCategories.value.size}",
            name = trimmed,
            tracks = emptyList(),
            isDefault = false,
            createdAtEpochMs = now
        )
        updateCategories { it + created }
        return created
    }

    fun renameFavoriteCategory(categoryId: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        updateCategories { categories ->
            categories.map { category ->
                if (category.id == categoryId && !category.isDefault) {
                    category.copy(name = trimmed, lxTrialList = category.isLxTrialList)
                } else {
                    category
                }
            }
        }
    }

    fun deleteFavoriteCategory(categoryId: String) {
        updateCategories { categories ->
            categories.filterNot { it.id == categoryId && !it.isDefault }
        }
    }

    fun setTrackFavoriteCategories(track: Track, categoryIds: Set<String>) {
        updateCategories { categories ->
            categories.map { category ->
                val shouldInclude = category.id in categoryIds
                val alreadyIn = category.tracks.any { sameTrack(it, track) }
                when {
                    shouldInclude && !alreadyIn -> category.copy(tracks = listOf(track) + category.tracks)
                    !shouldInclude && alreadyIn -> category.copy(
                        tracks = category.tracks.filterNot { sameTrack(it, track) }
                    )
                    else -> category
                }
            }
        }
    }

    fun removeTrackFromCategory(track: Track, categoryId: String) {
        removeTracksFromCategory(categoryId, setOf(track.favoriteTrackKey()))
    }

    internal fun removeTracksFromCategory(categoryId: String, keys: Set<FavoriteTrackKey>): Boolean =
        updateCategoryTracks(categoryId) { current ->
            current.filterNot { it.favoriteTrackKey() in keys }
        }

    fun removeTracksFromAllCategories(keys: Set<FavoriteTrackKey>): Boolean {
        if (keys.isEmpty()) return false
        var anyChanged = false
        val saved = updateCategories { categories ->
            categories.map { category ->
                val filtered = category.tracks.filterNot { it.favoriteTrackKey() in keys }
                if (filtered.size == category.tracks.size) {
                    category
                } else {
                    anyChanged = true
                    category.copy(tracks = filtered)
                }
            }
        }
        return saved && anyChanged
    }

    fun restoreTracksToCategories(restorations: Map<String, List<Pair<Int, Track>>>): Boolean {
        if (restorations.isEmpty()) return false
        var anyInserted = false
        val saved = updateCategories { categories ->
            categories.map { category ->
                val items = restorations[category.id].orEmpty()
                if (items.isEmpty()) return@map category
                val updated = category.tracks.toMutableList()
                val existingKeys = updated.mapTo(HashSet()) { it.favoriteTrackKey() }
                var catChanged = false
                items.sortedBy { it.first }.forEach { (index, track) ->
                    val key = track.favoriteTrackKey()
                    if (existingKeys.add(key)) {
                        updated.add(index.coerceIn(0, updated.size), track)
                        catChanged = true
                        anyInserted = true
                    }
                }
                if (catChanged) category.copy(tracks = updated) else category
            }
        }
        return saved && anyInserted
    }

    internal fun reorderCategoryTracks(categoryId: String, orderedTracks: List<Track>): Boolean {
        val rank = orderedTracks.map(Track::favoriteTrackKey).distinct().withIndex()
            .associate { (index, key) -> key to index }
        return updateCategoryTracks(categoryId) { current ->
            // 使用保存时的曲目和元数据，只调整草稿中仍存在的曲目，保留其余曲目的位置。
            val ordered = current.filter { it.favoriteTrackKey() in rank }
                .sortedBy { rank.getValue(it.favoriteTrackKey()) }
                .iterator()
            current.map { if (it.favoriteTrackKey() in rank) ordered.next() else it }
        }
    }

    private fun updateCategoryTracks(
        categoryId: String,
        transform: (List<Track>) -> List<Track>
    ): Boolean = updateCategories { categories ->
        categories.map { category ->
            if (category.id == categoryId) category.copy(tracks = transform(category.tracks)) else category
        }
    }

    fun recordListeningHistory(track: Track) = storage.withRestoreLock {
        _listeningHistory.update { current ->
            val updated = (listOf(track) + current.filterNot {
                sameTrack(it, track)
            }).take(MAX_HISTORY_SIZE)
            storage.saveListeningHistory(updated)
            updated
        }
    }

    fun clearListeningHistory() = storage.withRestoreLock {
        _listeningHistory.value = emptyList()
        storage.saveListeningHistory(emptyList())
    }

    /**
     * 安全合并外部导入的歌单分组：
     * - 洛雪试听列表按原顺序合并到试听记录头部，不参与收藏分组匹配；
     * - `targetIsDefault == true` 合并入默认收藏；
     * - 否则按分组名（忽略大小写）匹配已有分组去重追加，无同名则新建分组。
     */
    fun mergeImportedFavoriteGroups(
        groups: List<ImportedFavoriteGroup>
    ): FavoriteImportSummary? = storage.withRestoreLock {
        val current = _favoriteCategories.value.toMutableList()
        var createdGroups = 0
        var mergedGroups = 0
        var addedTracks = 0
        var duplicateTracks = 0
        val now = currentEpochMillis()

        val imported = groups.filter { it.isLxTrialList }.flatMap { it.tracks }
        val history = if (imported.isEmpty()) null else {
            val previous = _listeningHistory.value
            val keys = previous.mapTo(HashSet()) { it.favoriteTrackKey() }
            val distinct = imported.distinctBy { it.favoriteTrackKey() }
            val incoming = distinct.take(MAX_HISTORY_SIZE)
            val duplicates = incoming.count { it.favoriteTrackKey() in keys }
            addedTracks += incoming.size - duplicates
            duplicateTracks += imported.size - distinct.size + duplicates
            // 仅迁移完整命中的旧试听分组。改过曲目、排序或无法全部容纳时保留原分组。
            if (incoming.size == imported.size) {
                current.removeAll { !it.isDefault && it.isLxTrialList && it.tracks == incoming }
            }
            (incoming + previous).distinctBy { it.favoriteTrackKey() }.take(MAX_HISTORY_SIZE)
        }

        for ((idx, group) in groups.withIndex()) {
            if (group.isLxTrialList) continue
            val cleanName = group.name.trim().ifEmpty { "导入歌单 ${idx + 1}" }
            val incoming = group.tracks.distinctBy { it.favoriteTrackKey() }
            if (incoming.isEmpty()) continue

            val existingIndex = if (group.targetIsDefault) {
                current.indexOfFirst { it.isDefault || it.id == FavoriteCategory.DEFAULT_ID }
            } else {
                current.indexOfFirst { !it.isDefault && !it.isLxTrialList && it.name.equals(cleanName, ignoreCase = true) }
            }

            if (existingIndex >= 0) {
                val existing = current[existingIndex]
                val existingKeys = existing.tracks.mapTo(HashSet()) { it.favoriteTrackKey() }
                val newTracks = incoming.filter { it.favoriteTrackKey() !in existingKeys }
                duplicateTracks += incoming.size - newTracks.size
                addedTracks += newTracks.size
                mergedGroups++
                if (newTracks.isNotEmpty()) {
                    current[existingIndex] = existing.copy(tracks = existing.tracks + newTracks)
                }
            } else {
                val created = FavoriteCategory(
                    id = "cat_${now}_${current.size}_$idx",
                    name = cleanName,
                    tracks = incoming,
                    lxTrialList = false,
                    isDefault = false,
                    createdAtEpochMs = now
                )
                current.add(created)
                createdGroups++
                addedTracks += incoming.size
            }
        }

        val normalized = ensureDefaultCategory(current)
        val flattened = flattenDistinctTracks(normalized)
        if (!storage.saveFavoriteCollection(normalized, flattened, history)) {
            return@withRestoreLock null
        }
        _favoriteCategories.value = normalized
        _favoriteTracks.value = flattened
        history?.let { _listeningHistory.value = it }
        FavoriteImportSummary(
            createdGroups = createdGroups,
            mergedGroups = mergedGroups,
            addedTracks = addedTracks,
            duplicateTracks = duplicateTracks
        )
    }

    internal fun planRestore(
        decoded: WebDavRestorePayload,
        mode: WebDavRestoreMode,
        replaceSnapshot: Boolean,
        completedAtEpochMs: Long
    ): RestorePlan {
        val payload = decoded.withLocalPreferences(mode, _displayPreferences.value, _playbackPreferences.value)
        val overwrite = mode == WebDavRestoreMode.OVERWRITE
        val categories = payload.favoriteCategories.takeIf { decoded.includes("favoriteCategories") }?.let {
            if (overwrite) ensureDefaultCategory(it) else mergeFavoriteCategories(_favoriteCategories.value, it)
        }
        val history = payload.listeningHistory.takeIf { decoded.includes("listeningHistory") }?.let {
            (if (overwrite) it else _listeningHistory.value + it)
                .distinctBy { track -> track.platform to track.id }
                .take(MAX_HISTORY_SIZE)
        }
        val songLists = payload.favoriteSongLists.takeIf { decoded.includes("favoriteSongLists") }?.let {
            (if (overwrite) it else _favoriteSongLists.value + it)
                .distinctBy { item -> item.platform to item.id }
        }
        return RestorePlan(
            display = payload.displayPreferences.normalized().takeIf { overwrite && decoded.includes("displayPreferences") },
            playback = payload.playbackPreferences.takeIf { overwrite && decoded.includes("playbackPreferences") },
            categories = categories,
            favoriteTracks = categories?.let(::flattenDistinctTracks),
            songLists = songLists,
            history = history,
            snapshot = payload.playbackSnapshot?.takeIf { replaceSnapshot && it.queue.isNotEmpty() },
            scripts = payload.savedScripts,
            activeScriptId = payload.activeScriptId,
            overwriteScripts = overwrite,
            completedAtEpochMs = completedAtEpochMs
        )
    }

    internal fun publishRestore(plan: RestorePlan) {
        plan.display?.let { _displayPreferences.value = it }
        plan.playback?.let { _playbackPreferences.value = it }
        plan.categories?.let { _favoriteCategories.value = it }
        plan.favoriteTracks?.let { _favoriteTracks.value = it }
        plan.songLists?.let { _favoriteSongLists.value = it }
        plan.history?.let { _listeningHistory.value = it }
    }

    private fun mergeFavoriteCategories(
        local: List<FavoriteCategory>,
        remote: List<FavoriteCategory>
    ): List<FavoriteCategory> {
        val result = local.toMutableList()
        for (remoteCat in remote) {
            val localIdx = result.indexOfFirst {
                it.id == remoteCat.id || (it.isDefault && remoteCat.isDefault)
            }
            if (localIdx >= 0) {
                val existing = result[localIdx]
                val mergedTracks = (existing.tracks + remoteCat.tracks)
                    .distinctBy { "${it.platform.id}_${it.id}" }
                result[localIdx] = existing.copy(tracks = mergedTracks)
            } else {
                result.add(remoteCat)
            }
        }
        return ensureDefaultCategory(result)
    }

    private fun ensureDefaultCategory(list: List<FavoriteCategory>): List<FavoriteCategory> {
        val hasDefault = list.any { it.isDefault || it.id == FavoriteCategory.DEFAULT_ID }
        if (hasDefault) {
            return list.map {
                if (it.id == FavoriteCategory.DEFAULT_ID) it.copy(isDefault = true) else it
            }
        }
        return listOf(
            FavoriteCategory(
                id = FavoriteCategory.DEFAULT_ID,
                name = FavoriteCategory.DEFAULT_NAME,
                tracks = emptyList(),
                isDefault = true,
                createdAtEpochMs = currentEpochMillis()
            )
        ) + list
    }

    private fun flattenDistinctTracks(categories: List<FavoriteCategory>): List<Track> {
        return categories.flatMap { it.tracks }
            .distinctBy { "${it.platform.id}_${it.id}" }
    }

    private fun sameTrack(a: Track, b: Track): Boolean {
        return a.platform == b.platform && a.id == b.id
    }

    private fun updateCategories(transform: (List<FavoriteCategory>) -> List<FavoriteCategory>): Boolean =
        storage.withRestoreLock {
            val current = _favoriteCategories.value
            val updated = ensureDefaultCategory(transform(current))
            if (updated == current) return@withRestoreLock true
            val flattened = flattenDistinctTracks(updated)
            if (!storage.saveFavoriteCollection(updated, flattened)) return@withRestoreLock false
            _favoriteCategories.value = updated
            _favoriteTracks.value = flattened
            true
        }

    private fun updateDisplay(transform: (DisplayPreferences) -> DisplayPreferences) = storage.withRestoreLock {
        _displayPreferences.update { current ->
            val updated = transform(current).normalized()
            if (updated == current) return@update current
            storage.saveDisplayPreferences(updated)
            updated
        }
    }

    private fun updatePlaybackPrefs(transform: (PlaybackPreferences) -> PlaybackPreferences) = storage.withRestoreLock {
        _playbackPreferences.update { current ->
            val updated = transform(current)
            storage.savePlaybackPreferences(updated)
            updated
        }
    }

    private companion object {
        const val MAX_HISTORY_SIZE = 500
    }
}
