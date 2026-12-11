package com.xmusic.app.sync

import com.xmusic.core.model.AppResult
import com.xmusic.core.model.DisplayPreferences
import com.xmusic.core.model.PlaybackPreferences
import com.xmusic.core.model.WebDavRestoreMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class WebDavRestorePayloadTest {
    private val localDisplay = DisplayPreferences(playlistColumns = 4, dynamicColorEnabled = false)
    private val localPlayback = PlaybackPreferences(autoPlayOnLaunch = true)

    @Test
    fun `覆盖模式保持旧备份缺省的顶层与嵌套设置`() {
        val restored = parse("""{"displayPreferences":{"playlistColumns":3},"listeningHistory":[],"savedScripts":null}""")

        assertEquals(localDisplay.copy(playlistColumns = 3), restored.data.displayPreferences)
        assertEquals(localPlayback, restored.data.playbackPreferences)
        assertFalse(restored.includes("favoriteCategories"))
        assertTrue(restored.includes("listeningHistory"))
        assertTrue(restored.data.savedScripts.isEmpty())
    }

    @Test
    fun `合并恢复保留线上备份之外的本地偏好`() {
        val restored = parse(
            """{"schemaVersion":1,"displayPreferences":{"playlistColumns":2},"playbackPreferences":{"autoPlayOnLaunch":false}}""",
            WebDavRestoreMode.MERGE
        )

        assertEquals(localDisplay, restored.data.displayPreferences)
        assertEquals(localPlayback, restored.data.playbackPreferences)
    }

    @Test
    fun `拒绝未知版本 错误结构及重复脚本且不暴露备份正文`() {
        val invalid = listOf(
            """{"schemaVersion":2,"savedScripts":[]}""",
            """{"schemaVersion":0,"savedScripts":[]}""",
            """{"schemaVersion":"1","savedScripts":[]}""",
            """{"unrecognized":"样本正文"}""",
            """{"listeningHistory":"样本正文"}""",
            """{"savedScripts":[{"id":"same","name":"样本正文","rawScript":"// A"},{"id":"same","name":"B","rawScript":"// B"}]}"""
        )
        invalid.forEach { raw ->
            val result = assertIs<AppResult.Failure>(
                WebDavRestorePayload.decode(raw, WebDavRestoreMode.OVERWRITE, localDisplay, localPlayback)
            )
            assertFalse(result.error.message.contains("样本正文"))
        }
    }

    private fun parse(raw: String, mode: WebDavRestoreMode = WebDavRestoreMode.OVERWRITE) =
        assertIs<AppResult.Success<WebDavRestorePayload>>(
            WebDavRestorePayload.decode(raw, mode, localDisplay, localPlayback)
        ).data
}
