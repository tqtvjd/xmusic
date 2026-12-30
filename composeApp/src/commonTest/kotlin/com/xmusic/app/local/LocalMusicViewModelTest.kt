package com.xmusic.app.local

import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.LocalAuthMode
import com.xmusic.core.model.LocalSafFolder
import com.xmusic.core.model.LocalScanSettings
import com.xmusic.core.model.LocalSourceType
import com.xmusic.core.model.LocalTrackEntry
import com.xmusic.core.model.LocalTrackExtras
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class LocalMusicViewModelTest {

    private class FakeLocalMusicStorage : LocalMusicStorage {
        var settings = LocalScanSettings()
        var entries = emptyList<LocalTrackEntry>()
        var lastScan = 0L
        var asked = false

        override fun loadSettings(): LocalScanSettings = settings
        override fun saveSettings(settings: LocalScanSettings) { this.settings = settings }
        override fun loadCachedEntries(): List<LocalTrackEntry> = entries
        override fun saveCachedEntries(entries: List<LocalTrackEntry>) { this.entries = entries }
        override fun loadLastScanEpochMs(): Long = lastScan
        override fun saveLastScanEpochMs(epochMs: Long) { this.lastScan = epochMs }
        override fun loadPermissionAskedBefore(): Boolean = asked
        override fun savePermissionAskedBefore(asked: Boolean) { this.asked = asked }
    }

    private class FakeLocalMusicScanner : LocalMusicScanner {
        var mediaStoreEntries: List<LocalTrackEntry> = emptyList()
        var safEntriesByTree: Map<String, List<LocalTrackEntry>> = emptyMap()
        val releasedUris = mutableListOf<String>()
        var scanCalls = 0

        override suspend fun scan(
            settings: LocalScanSettings,
            hasMediaStorePermission: Boolean,
            previousEntries: List<LocalTrackEntry>
        ): LocalScanResult {
            scanCalls++
            val list = mutableListOf<LocalTrackEntry>()
            if (settings.mediaStoreEnabled && hasMediaStorePermission) {
                list += mediaStoreEntries
            }
            val updatedFolders = settings.safFolders.map { folder ->
                val items = safEntriesByTree[folder.uri].orEmpty()
                list += items
                folder.copy(trackCount = items.size)
            }
            return LocalScanResult(entries = list, updatedSafFolders = updatedFolders)
        }

        override suspend fun isUriReadable(track: Track): Boolean = true
        override suspend fun loadLocalLyric(track: Track): String? = null
        override suspend fun loadOrExtractCoverUri(track: Track): String? = null
        override fun releaseSafPermission(uri: String) {
            releasedUris += uri
        }
    }

    private fun entry(
        id: String,
        sourceType: LocalSourceType,
        treeUri: String? = null,
        missing: Boolean = false
    ): LocalTrackEntry {
        val uri = "content://local/$id"
        val track = Track(
            id = "local_$id",
            songMid = "local_$id",
            name = "Song_$id",
            artist = "Artist",
            album = "Album",
            durationMs = 180_000L,
            platform = MusicPlatform.LOCAL,
            availableQualities = listOf(AudioQuality.STANDARD_128K),
            extra = mapOf(
                LocalTrackExtras.EXTRA_LOCAL_URI to uri,
                LocalTrackExtras.EXTRA_LOCAL_SOURCE_TYPE to sourceType.name,
                LocalTrackExtras.EXTRA_LOCAL_MISSING to missing.toString()
            )
        )
        return LocalTrackEntry(
            track = track,
            uri = uri,
            sourceType = sourceType,
            folderPath = if (sourceType == LocalSourceType.SAF) "/Download/CloudMusic" else "/Music",
            fileName = "Song_$id.mp3",
            fileSizeBytes = 3_000_000L,
            addedAtSec = 100L,
            format = "MP3",
            treeUri = treeUri,
            isMissing = missing
        )
    }

    @Test
    fun `首页封面不随搜索变化且移除目录后立即丢弃旧缓存`() = runTest {
        val folder = LocalSafFolder("content://saf/1", "音乐", "/Music")
        val other = folder.copy(uri = "content://saf/2")
        val first = entry("a", LocalSourceType.SAF, folder.uri)
        val storage = FakeLocalMusicStorage().apply {
            settings = LocalScanSettings(safFolders = listOf(folder, other))
            entries = listOf(
                first.copy(track = first.track.copy(coverUrl = "content://art/a"), addedAtSec = 300L),
                entry("b", LocalSourceType.SAF, other.uri).copy(addedAtSec = 200L),
                entry("c", LocalSourceType.SAF, other.uri),
                entry("missing", LocalSourceType.SAF, folder.uri, missing = true).copy(addedAtSec = 400L)
            )
        }
        val vm = LocalMusicViewModel(FakeLocalMusicScanner(), storage, backgroundScope)
        val expected = listOf("content://art/a", null)
        assertEquals(expected, vm.state.value.libraryCoverUrls)
        vm.setSearchQuery("不存在的歌曲")
        assertTrue(vm.state.value.filteredEntries.isEmpty())
        assertEquals(expected, vm.state.value.libraryCoverUrls)
        vm.removeSafFolder(folder.uri)
        assertEquals(2, vm.state.value.libraryEntriesCount)
        assertEquals(listOf<String?>(null, null), vm.state.value.libraryCoverUrls)
        assertEquals(0, vm.state.value.missingCount)
        vm.removeSafFolder(other.uri)
        assertTrue(vm.state.value.libraryCoverUrls.isEmpty())
    }

    @Test
    fun `permission denial transitions and preserves existing SAF library`() = runTest {
        val storage = FakeLocalMusicStorage()
        val scanner = FakeLocalMusicScanner().apply {
            mediaStoreEntries = listOf(entry("ms1", LocalSourceType.MEDIA_STORE))
            safEntriesByTree = mapOf("content://saf/1" to listOf(entry("saf1", LocalSourceType.SAF, "content://saf/1")))
        }
        val vm = LocalMusicViewModel(scanner, storage, backgroundScope)

        assertEquals(LocalAuthMode.NONE, vm.state.value.authMode)

        // 首次请求先弹出权限用途说明弹窗
        val immediate = vm.requestMediaStoreScan(currentlyGranted = false, shouldShowRationale = false)
        assertFalse(immediate)
        assertTrue(vm.state.value.showPermissionRationaleDialog)

        // 拒绝一次（shouldShowRationale = true -> DENIED）
        vm.onMediaStorePermissionResult(granted = false, shouldShowRationale = true)
        assertEquals(LocalAuthMode.DENIED, vm.state.value.authMode)

        // 第二次被系统永久拒绝（shouldShowRationale = false -> PERMANENTLY_DENIED）
        vm.onMediaStorePermissionResult(granted = false, shouldShowRationale = false)
        assertEquals(LocalAuthMode.PERMANENTLY_DENIED, vm.state.value.authMode)
        assertTrue(vm.state.value.showPermanentlyDeniedDialog)

        // 用户改用 SAF 授权文件夹
        vm.onSafFolderSelected(LocalSafFolder("content://saf/1", "CloudMusic", "/Download/CloudMusic"))
        runCurrent()
        assertEquals(LocalAuthMode.SAF, vm.state.value.authMode)
        assertEquals(1, vm.state.value.entries.size)

        // 已有 SAF 时再拒绝 MediaStore，仍保留 SAF 模式与歌曲
        vm.onMediaStorePermissionResult(granted = false, shouldShowRationale = false)
        assertEquals(LocalAuthMode.SAF, vm.state.value.authMode)
        assertEquals(1, vm.state.value.entries.size)
        assertFalse(vm.state.value.showPermanentlyDeniedDialog)

        // 最终授予 MediaStore 权限后变为 BOTH 双轨模式
        vm.onMediaStorePermissionResult(granted = true, shouldShowRationale = false)
        runCurrent()
        assertEquals(LocalAuthMode.BOTH, vm.state.value.authMode)
        assertEquals(2, vm.state.value.entries.size)
    }

    @Test
    fun `removing SAF folder releases permission and cleans missing tracks`() = runTest {
        val storage = FakeLocalMusicStorage().apply {
            entries = listOf(
                entry("saf1", LocalSourceType.SAF, "content://saf/1", missing = false),
                entry("saf_missing", LocalSourceType.SAF, "content://saf/1", missing = true)
            )
            settings = LocalScanSettings(
                safFolders = listOf(LocalSafFolder("content://saf/1", "CloudMusic", "/Download/CloudMusic"))
            )
        }
        val scanner = FakeLocalMusicScanner()
        val vm = LocalMusicViewModel(scanner, storage, backgroundScope)

        assertEquals(1, vm.state.value.missingCount)
        vm.cleanupMissingTracks()
        assertEquals(0, vm.state.value.missingCount)
        assertEquals(1, vm.state.value.entries.size)

        vm.removeSafFolder("content://saf/1")
        assertEquals(listOf("content://saf/1"), scanner.releasedUris)
        assertEquals(LocalAuthMode.NONE, vm.state.value.authMode)
        assertTrue(vm.state.value.entries.isEmpty())
    }

    @Test
    fun `syncPermissionState handles grant from system settings and revocation`() = runTest {
        val storage = FakeLocalMusicStorage().apply {
            asked = true
        }
        val scanner = FakeLocalMusicScanner().apply {
            mediaStoreEntries = listOf(entry("ms1", LocalSourceType.MEDIA_STORE))
            safEntriesByTree = mapOf("content://saf/1" to listOf(entry("saf1", LocalSourceType.SAF, "content://saf/1")))
        }
        val vm = LocalMusicViewModel(scanner, storage, backgroundScope)

        // 先进入永久拒绝态
        vm.onMediaStorePermissionResult(granted = false, shouldShowRationale = false)
        assertEquals(LocalAuthMode.PERMANENTLY_DENIED, vm.state.value.authMode)

        // 模拟用户在系统设置开启权限并回到前台 onResume
        vm.syncPermissionState(granted = true, isPermanentlyDenied = false, autoRescanIfNewlyGranted = true)
        runCurrent()
        assertEquals(LocalAuthMode.MEDIA_STORE, vm.state.value.authMode)
        assertEquals(1, vm.state.value.entries.size)

        // 添加 SAF 目录变为 BOTH
        vm.onSafFolderSelected(LocalSafFolder("content://saf/1", "CloudMusic", "/Download/CloudMusic"))
        runCurrent()
        assertEquals(LocalAuthMode.BOTH, vm.state.value.authMode)
        assertEquals(2, vm.state.value.entries.size)

        // 模拟用户在系统设置撤销音频权限并回到前台 onResume：保留 SAF 曲目并剔除失权的 MediaStore 曲目
        vm.syncPermissionState(granted = false, isPermanentlyDenied = true, autoRescanIfNewlyGranted = true)
        runCurrent()
        assertEquals(LocalAuthMode.SAF, vm.state.value.authMode)
        assertEquals(1, vm.state.value.entries.size)
        assertEquals(LocalSourceType.SAF, vm.state.value.entries.first().sourceType)
    }
}
