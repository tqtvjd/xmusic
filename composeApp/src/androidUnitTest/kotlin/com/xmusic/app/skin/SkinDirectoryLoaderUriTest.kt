package com.xmusic.app.skin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.URI

class SkinDirectoryLoaderUriTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `toSkinFileUri 输出规范三斜杠并可无损还原原文件`() {
        val dir = tempFolder.newFolder("spring 2027")
        val target = dir.resolve("scene_discover.webp").apply { writeText("stub") }

        val uri = target.toSkinFileUri()

        assertTrue("URI 应以 file:/// 开头，实际为: $uri", uri.startsWith("file:///"))
        assertEquals(target.canonicalPath, File(URI(uri)).canonicalPath)
    }
}
