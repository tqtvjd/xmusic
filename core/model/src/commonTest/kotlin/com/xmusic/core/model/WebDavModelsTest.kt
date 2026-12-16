package com.xmusic.core.model

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WebDavModelsTest {

    @Test
    fun `WebDavConfig 的 toString 不得泄露明文密码`() {
        val config = WebDavConfig(
            serverUrl = "https://dav.example.com",
            username = "alice",
            password = "SuperSecretPassword123!"
        )
        val rendered = config.toString()
        assertFalse(rendered.contains("SuperSecretPassword123!"))
        assertTrue(rendered.contains("password=***"))
    }

    @Test
    fun `PlaybackMode 支持序列化与反序列化`() {
        PlaybackMode.entries.forEach { mode ->
            val encoded = Json.encodeToString(mode)
            assertEquals(mode, Json.decodeFromString<PlaybackMode>(encoded))
        }
    }
}
