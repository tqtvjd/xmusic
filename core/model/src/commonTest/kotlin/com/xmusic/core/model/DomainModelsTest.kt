package com.xmusic.core.model

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DomainModelsTest {

    @Test
    fun `旧版显示设置默认使用原主题且换肤后仍能恢复配色偏好`() {
        val old = Json.decodeFromString<DisplayPreferences>("""{"dynamicColorEnabled":false,"themeMode":"AMOLED"}""")
        assertEquals("default", old.skinId)
        val updated = old.copy(skinId = "spring-2027")
        val restored = Json.decodeFromString<DisplayPreferences>(Json.encodeToString(updated)).normalized()
        assertEquals(updated, restored)
        assertEquals(old, restored.copy(skinId = "default"))
    }

    @Test
    fun `旧播放偏好默认关闭省电播放且开关可以持久化`() {
        val old = Json.decodeFromString<PlaybackPreferences>("""{"autoPlayOnLaunch":true}""")
        assertEquals(false, old.audioOffload)
        val enabled = old.copy(audioOffload = true)
        assertEquals(enabled, Json.decodeFromString<PlaybackPreferences>(Json.encodeToString(enabled)))
    }

    @Test
    fun `旧显示偏好缺省收藏排序字段默认回退手动升序且可持久化`() {
        val old = Json.decodeFromString<DisplayPreferences>("""{"playlistColumns":3}""")
        assertEquals(FavoriteSortBy.MANUAL, old.favoriteSortBy)
        assertEquals(FavoriteSortOrder.ASC, old.favoriteSortOrder)
        val updated = old.copy(
            favoriteSortBy = FavoriteSortBy.ARTIST,
            favoriteSortOrder = FavoriteSortOrder.DESC
        )
        assertEquals(updated, Json.decodeFromString<DisplayPreferences>(Json.encodeToString(updated)))
        // 手动排序遇到异常 DESC 时 normalized 必须归一回 ASC
        val abnormalManual = DisplayPreferences(
            favoriteSortBy = FavoriteSortBy.MANUAL,
            favoriteSortOrder = FavoriteSortOrder.DESC
        ).normalized()
        assertEquals(FavoriteSortOrder.ASC, abnormalManual.favoriteSortOrder)
    }

    @Test
    fun `音乐平台与音质枚举解析`() {
        assertEquals(MusicPlatform.KW, MusicPlatform.fromId("KW"))
        assertEquals(MusicPlatform.WY, MusicPlatform.fromId(" wy "))
        assertNull(MusicPlatform.fromId("unknown"))

        assertEquals(AudioQuality.STANDARD_128K, AudioQuality.fromLxKey("128k"))
        assertEquals(AudioQuality.FLAC_24BIT, AudioQuality.fromLxKey("FLAC24BIT"))
        assertNull(AudioQuality.fromLxKey("aac"))
    }

    @Test
    fun `歌曲领域模型序列化与反序列化`() {
        val track = Track(
            id = "kw_1001",
            songMid = "1001",
            name = "测试歌曲",
            artist = "测试歌手",
            album = "测试专辑",
            durationMs = 215_000L,
            coverUrl = "https://example.com/cover.jpg",
            platform = MusicPlatform.KW,
            availableQualities = listOf(AudioQuality.STANDARD_128K, AudioQuality.HIGH_320K),
            extra = mapOf("hash" to "abc")
        )

        val encoded = Json.encodeToString(track)
        val decoded = Json.decodeFromString<Track>(encoded)

        assertEquals(track, decoded)
    }

    @Test
    fun `AppResult 链式映射与回调`() {
        val success: AppResult<Int> = AppResult.Success(10)
        val mapped = success.map { it * 2 }

        assertEquals(20, mapped.getOrNull())

        var capturedSuccess = 0
        mapped.onSuccess { capturedSuccess = it }
        assertEquals(20, capturedSuccess)

        val failure: AppResult<Int> = AppResult.Failure(AppError.Network("网络异常", 502))
        assertNull(failure.getOrNull())

        var capturedMessage = ""
        failure.onFailure { capturedMessage = it.message }
        assertTrue(capturedMessage.contains("网络异常"))
    }

    @Test
    fun `播放偏好快照收藏分组与备份载荷序列化`() {
        val track = Track("wy_1", "1", "晴天", "周杰伦", platform = MusicPlatform.WY)
        val payload = XMusicBackupPayload(
            exportedAtEpochMs = 1_700_000_000_000L,
            displayPreferences = DisplayPreferences(playlistColumns = 3),
            playbackPreferences = PlaybackPreferences(
                autoPlayOnLaunch = true,
                maxCacheSizeBytes = 1024L * 1024L * 1024L
            ),
            favoriteCategories = listOf(
                FavoriteCategory(
                    id = FavoriteCategory.DEFAULT_ID,
                    name = FavoriteCategory.DEFAULT_NAME,
                    tracks = listOf(track),
                    isDefault = true
                ),
                FavoriteCategory(
                    id = "cat_1",
                    name = "跑步",
                    tracks = listOf(track)
                )
            ),
            listeningHistory = listOf(track),
            playbackSnapshot = PlaybackSnapshot(
                queue = listOf(track),
                currentIndex = 0,
                positionMs = 42_000L,
                playbackMode = PlaybackMode.REPEAT_ONE,
                preferredQuality = AudioQuality.FLAC
            )
        )

        val encoded = Json.encodeToString(payload)
        val decoded = Json.decodeFromString<XMusicBackupPayload>(encoded)

        assertEquals(payload, decoded)
        assertEquals("1 GB", PlaybackPreferences.formatCacheLimit(decoded.playbackPreferences.maxCacheSizeBytes))
    }
}
