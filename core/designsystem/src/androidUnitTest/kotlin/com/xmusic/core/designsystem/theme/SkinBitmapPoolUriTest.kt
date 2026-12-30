package com.xmusic.core.designsystem.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SkinBitmapPoolUriTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `resolveLocalSkinFile 同时兼容单斜杠和三斜杠及带空格编码路径`() {
        val dir = tempFolder.newFolder("spring 2027")
        val target = dir.resolve("scene_bg.webp").apply { writeText("stub") }

        val singleSlashUri = target.toURI().toString()
        val tripleSlashUri = if (singleSlashUri.startsWith("file:/") && !singleSlashUri.startsWith("file:///")) {
            "file:///" + singleSlashUri.removePrefix("file:/")
        } else {
            singleSlashUri
        }

        val resolvedSingle = resolveLocalSkinFile(singleSlashUri)
        val resolvedTriple = resolveLocalSkinFile(tripleSlashUri)

        assertNotNull(resolvedSingle)
        assertNotNull(resolvedTriple)
        assertEquals(target.canonicalPath, resolvedSingle!!.canonicalPath)
        assertEquals(target.canonicalPath, resolvedTriple!!.canonicalPath)
    }

    @Test
    fun `resolveLocalSkinFile 排除内置 asset 与非 file 协议`() {
        assertNull(resolveLocalSkinFile("file:///android_asset/spring-2027/assets/scene_bg.webp"))
        assertNull(resolveLocalSkinFile("https://example.com/scene_bg.webp"))
        assertNull(resolveLocalSkinFile(""))
    }
}
