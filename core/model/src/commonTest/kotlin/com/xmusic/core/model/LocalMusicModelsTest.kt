package com.xmusic.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LocalMusicModelsTest {

    private fun entry(
        id: String,
        name: String,
        artist: String = "周杰伦",
        album: String = "叶惠美",
        folder: String = "/Music/Pop",
        durationMs: Long = 240_000L,
        sizeBytes: Long = 5_000_000L,
        addedAtSec: Long = 100L,
        sourceType: LocalSourceType = LocalSourceType.MEDIA_STORE,
        missing: Boolean = false
    ): LocalTrackEntry {
        val uri = "content://media/external/audio/media/$id"
        val track = Track(
            id = "local_$id",
            songMid = "local_$id",
            name = name,
            artist = artist,
            album = album,
            durationMs = durationMs,
            platform = MusicPlatform.LOCAL,
            availableQualities = listOf(AudioQuality.STANDARD_128K),
            extra = mapOf(
                LocalTrackExtras.EXTRA_LOCAL_URI to uri,
                LocalTrackExtras.EXTRA_LOCAL_SOURCE_TYPE to sourceType.name,
                LocalTrackExtras.EXTRA_LOCAL_FOLDER to folder,
                LocalTrackExtras.EXTRA_LOCAL_FILE_NAME to "$name.flac",
                LocalTrackExtras.EXTRA_LOCAL_FILE_SIZE to sizeBytes.toString(),
                LocalTrackExtras.EXTRA_LOCAL_FORMAT to "FLAC",
                LocalTrackExtras.EXTRA_LOCAL_MISSING to missing.toString()
            )
        )
        return LocalTrackEntry(
            track = track,
            uri = uri,
            sourceType = sourceType,
            folderPath = folder,
            fileName = "$name.flac",
            fileSizeBytes = sizeBytes,
            addedAtSec = addedAtSec,
            format = "FLAC",
            isMissing = missing
        )
    }

    @Test
    fun `isSystemAudioDirectory identifies system and recording folders`() {
        assertTrue(LocalMusicFilter.isSystemAudioDirectory("/Notifications"))
        assertTrue(LocalMusicFilter.isSystemAudioDirectory("/MIUI/sound_recorder/call_rec"))
        assertTrue(LocalMusicFilter.isSystemAudioDirectory("Android/data/com.example/files"))
        assertFalse(LocalMusicFilter.isSystemAudioDirectory("/Download/CloudMusic"))
        assertFalse(LocalMusicFilter.isSystemAudioDirectory("/Music/Lossless"))
    }

    @Test
    fun `filterAndSort preserves unknown duration tracks and filters short system audio`() {
        val entries = listOf(
            entry(id = "1", name = "晴天", durationMs = 269_000L, addedAtSec = 10),
            entry(id = "2", name = "未知时长音频", durationMs = 0L, addedAtSec = 20),
            entry(id = "3", name = "短提示音", durationMs = 12_000L, addedAtSec = 30),
            entry(id = "4", name = "通话录音", folder = "/Recordings/CallRecordings", durationMs = 120_000L, addedAtSec = 40),
            entry(id = "5", name = "排除目录", folder = "/Excluded/Dir", durationMs = 180_000L, addedAtSec = 50)
        )
        val settings = LocalScanSettings(
            mediaStoreEnabled = true,
            minDurationSec = 30,
            hideSystemDirs = true,
            excludedFolders = listOf("/Excluded/Dir")
        )
        val result = LocalMusicFilter.filterAndSort(entries, settings, "", LocalMusicSort.ADDED)
        assertEquals(listOf("未知时长音频", "晴天"), result.map { it.track.name })
    }

    @Test
    fun `filterAndSort supports search query and all four sort modes`() {
        val entries = listOf(
            entry(id = "1", name = "B歌", artist = "乙", sizeBytes = 1000L, addedAtSec = 10),
            entry(id = "2", name = "A歌", artist = "甲", sizeBytes = 3000L, addedAtSec = 30),
            entry(id = "3", name = "C歌", artist = "丙", sizeBytes = 2000L, addedAtSec = 20)
        )
        val settings = LocalScanSettings(minDurationSec = 0, hideSystemDirs = false)
        assertEquals(
            listOf("A歌", "C歌", "B歌"),
            LocalMusicFilter.filterAndSort(entries, settings, "", LocalMusicSort.ADDED).map { it.track.name }
        )
        assertEquals(
            listOf("A歌", "B歌", "C歌"),
            LocalMusicFilter.filterAndSort(entries, settings, "", LocalMusicSort.TITLE).map { it.track.name }
        )
        assertEquals(
            listOf("A歌", "C歌", "B歌"),
            LocalMusicFilter.filterAndSort(entries, settings, "", LocalMusicSort.SIZE).map { it.track.name }
        )
        assertEquals(
            listOf("A歌"),
            LocalMusicFilter.filterAndSort(entries, settings, "甲", LocalMusicSort.ADDED).map { it.track.name }
        )
    }

    @Test
    fun `dedupeKey and groupEntries work for dual-track and tabs`() {
        val key1 = LocalMusicFilter.dedupeKey("Song.FLAC", 123456L, 210_500L)
        val key2 = LocalMusicFilter.dedupeKey("song.flac", 123456L, 210_900L)
        assertEquals(key1, key2)

        val entries = listOf(
            entry(id = "1", name = "1", folder = "/Download/CloudMusic", sourceType = LocalSourceType.SAF),
            entry(id = "2", name = "2", folder = "/Music/Pop", sourceType = LocalSourceType.MEDIA_STORE)
        )
        val folders = LocalMusicFilter.groupEntries(entries, LocalMusicTab.FOLDERS)
        assertEquals(2, folders.size)
        assertEquals(LocalSourceType.SAF, folders[0].sourceType)
        assertEquals("CloudMusic", folders[0].title)
    }

    @Test
    fun `formatLocalFileSize formats bytes cleanly`() {
        assertEquals("未知", formatLocalFileSize(0L))
        assertEquals("512 KB", formatLocalFileSize(512 * 1024L))
        assertEquals("5.5 MB", formatLocalFileSize(5_500_000L + 267_264L))
    }
}
