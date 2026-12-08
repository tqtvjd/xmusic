package com.xmusic.core.model

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DomainModelsTest {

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
}
