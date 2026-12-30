package com.xmusic.app.skin

import com.xmusic.core.model.SkinSchemaConstants
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AndroidSkinExtractorTest {
    private lateinit var tempRoot: File

    @BeforeTest
    fun setup() {
        tempRoot = Files.createTempDirectory("xmusic-skin-test").toFile()
    }

    @AfterTest
    fun teardown() {
        tempRoot.deleteRecursively()
    }

    // 完整合法的 1x1 透明 PNG（含 IHDR + IDAT + IEND 与正确 CRC）
    private fun validPng1x1(): ByteArray = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
        0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01,
        0x08, 0x06, 0x00, 0x00, 0x00, 0x1F, 0x15, 0xC4.toByte(), 0x89.toByte(),
        0x00, 0x00, 0x00, 0x0A, 0x49, 0x44, 0x41, 0x54,
        0x78, 0x9C.toByte(), 0x63, 0x00, 0x01, 0x00, 0x00, 0x05, 0x00, 0x01,
        0x0D, 0x0A, 0x2D, 0xB4.toByte(),
        0x00, 0x00, 0x00, 0x00, 0x49, 0x45, 0x4E, 0x44,
        0xAE.toByte(), 0x42, 0x60, 0x82.toByte()
    )

    private fun pngWithDimensions(width: Int, height: Int): ByteArray {
        val bytes = validPng1x1()
        bytes[16] = ((width ushr 24) and 0xFF).toByte()
        bytes[17] = ((width ushr 16) and 0xFF).toByte()
        bytes[18] = ((width ushr 8) and 0xFF).toByte()
        bytes[19] = (width and 0xFF).toByte()
        bytes[20] = ((height ushr 24) and 0xFF).toByte()
        bytes[21] = ((height ushr 16) and 0xFF).toByte()
        bytes[22] = ((height ushr 8) and 0xFF).toByte()
        bytes[23] = (height and 0xFF).toByte()
        return bytes
    }

    private fun buildZip(entries: List<Pair<String, ByteArray?>>): Pair<File, String> {
        val zipFile = File(tempRoot, "pkg-${System.nanoTime()}.zip")
        ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
            for ((name, content) in entries) {
                zos.putNextEntry(ZipEntry(name))
                if (content != null) zos.write(content)
                zos.closeEntry()
            }
        }
        return zipFile to SkinSecurityGuards.computeSha256Hex(zipFile)
    }

    private fun validManifest(id: String = "spring-2027", version: Int = 5): ByteArray = """
        {
          "schemaVersion": 1,
          "id": "$id",
          "version": $version,
          "name": "新春版",
          "assets": { "preview": "assets/preview.png" }
        }
    """.trimIndent().toByteArray(Charsets.UTF_8)

    @Test
    fun 共享新春包通过真实解压校验且每个场景引用都可解析() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { it.resolve("docs/ui-prototype/public/skins/spring-2027") }
            .first { it.isDirectory }
        val entries = root.walkTopDown().filter { it.isFile }.map {
            it.relativeTo(root).invariantSeparatorsPath to it.readBytes()
        }.toList()
        val (zip, sha) = buildZip(entries)
        val staging = tempRoot.resolve("spring")
        val manifest = AndroidSkinExtractor.extractAndVerify(zip, "spring-2027", 7, sha, staging)
        assertEquals("spring", manifest.components.scenes?.secondaryHeader?.preset)
        val layers = requireNotNull(manifest.components.scenes).layers
        assertEquals(10, layers.getValue("discover").single { it.type == "repeater" }.points.size)
        assertEquals(3, layers.getValue("chart").sumOf { it.ropes.size })
        layers.values.flatten().mapNotNull { it.asset }.forEach {
            assertTrue(staging.resolve(manifest.assets.getValue(it)).isFile, it)
        }
    }

    @Test
    fun 合法皮肤ZIP包通过全部校验并正确解压() {
        val (zip, sha) = buildZip(
            listOf(
                "assets/" to null,
                "manifest.json" to validManifest(),
                "assets/preview.png" to validPng1x1()
            )
        )
        val staging = File(tempRoot, "staging-ok")
        val manifest = AndroidSkinExtractor.extractAndVerify(zip, "spring-2027", 5, sha, staging)
        assertEquals("spring-2027", manifest.id)
        assertEquals(5, manifest.version)
        assertTrue(File(staging, "manifest.json").isFile)
        assertTrue(File(staging, "assets/preview.png").isFile)
    }

    @Test
    fun SHA256不匹配时直接拒绝且不创建staging目录() {
        val (zip, _) = buildZip(listOf("manifest.json" to validManifest()))
        val staging = File(tempRoot, "staging-sha")
        assertFailsWith<SkinInstallException> {
            AndroidSkinExtractor.extractAndVerify(zip, "spring-2027", 5, "0".repeat(64), staging)
        }
        assertFalse(staging.exists())
    }

    @Test
    fun 拦截ZipSlip路径穿越与伪目录条目并清理staging() {
        for (evilPath in listOf("../../evil.txt", "/etc/passwd", "manifest.json/", "assets/hack.js", "assets/Upper.png")) {
            val (zip, sha) = buildZip(
                listOf(
                    "manifest.json" to validManifest(),
                    evilPath to if (evilPath.endsWith("/")) null else "evil".toByteArray()
                )
            )
            val staging = File(tempRoot, "staging-slip-${evilPath.hashCode()}")
            assertFailsWith<SkinInstallException> {
                AndroidSkinExtractor.extractAndVerify(zip, "spring-2027", 5, sha, staging)
            }
            assertFalse(staging.exists(), "失败后应清理 staging: $evilPath")
        }
    }

    @Test
    fun 拦截单文件超限与总解压体积超限压缩炸弹() {
        val hugeSingle = ByteArray(SkinSchemaConstants.MAX_ENTRY_BYTES.toInt() + 1024)
        val (zip1, sha1) = buildZip(
            listOf(
                "manifest.json" to validManifest(),
                "assets/preview.png" to hugeSingle
            )
        )
        val staging1 = File(tempRoot, "staging-bomb1")
        assertFailsWith<SkinInstallException> {
            AndroidSkinExtractor.extractAndVerify(zip1, "spring-2027", 5, sha1, staging1)
        }
        assertFalse(staging1.exists())

        // 构造 9 个接近 2 MB 的文件，总计 > 15 MB
        val chunk = ByteArray(1_900_000)
        val entries = mutableListOf<Pair<String, ByteArray?>>("manifest.json" to validManifest())
        for (i in 1..9) {
            entries += "assets/img_$i.png" to chunk
        }
        val (zip2, sha2) = buildZip(entries)
        val staging2 = File(tempRoot, "staging-bomb2")
        assertFailsWith<SkinInstallException> {
            AndroidSkinExtractor.extractAndVerify(zip2, "spring-2027", 5, sha2, staging2)
        }
        assertFalse(staging2.exists())
    }

    @Test
    fun 拦截超过50个条目的ZIP包() {
        val entries = mutableListOf<Pair<String, ByteArray?>>("manifest.json" to validManifest())
        for (i in 1..52) {
            entries += "assets/p_$i.png" to validPng1x1()
        }
        val (zip, sha) = buildZip(entries)
        val staging = File(tempRoot, "staging-count")
        assertFailsWith<SkinInstallException> {
            AndroidSkinExtractor.extractAndVerify(zip, "spring-2027", 5, sha, staging)
        }
        assertFalse(staging.exists())
    }

    @Test
    fun 拦截伪装图片魔数与WebP动图与超大分辨率像素炸弹() {
        val fakePng = "not a png image".toByteArray()
        val (zip1, sha1) = buildZip(listOf("manifest.json" to validManifest(), "assets/preview.png" to fakePng))
        val staging1 = File(tempRoot, "staging-fake")
        assertFailsWith<SkinInstallException> {
            AndroidSkinExtractor.extractAndVerify(zip1, "spring-2027", 5, sha1, staging1)
        }
        assertFalse(staging1.exists())

        // WebP VP8X ANIM (flags bit 1 = 0x02)
        val animWebp = "RIFF\u0000\u0000\u0000\u0000WEBPVP8X\u000A\u0000\u0000\u0000\u0002\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000".toByteArray()
        val (zip2, sha2) = buildZip(listOf("manifest.json" to validManifest(), "assets/preview.webp" to animWebp))
        val staging2 = File(tempRoot, "staging-anim")
        assertFailsWith<SkinInstallException> {
            AndroidSkinExtractor.extractAndVerify(zip2, "spring-2027", 5, sha2, staging2)
        }
        assertFalse(staging2.exists())

        // 4096x4096 超大像素炸弹
        val hugeDimsPng = pngWithDimensions(4096, 4096)
        val (zip3, sha3) = buildZip(listOf("manifest.json" to validManifest(), "assets/preview.png" to hugeDimsPng))
        val staging3 = File(tempRoot, "staging-dim")
        assertFailsWith<SkinInstallException> {
            AndroidSkinExtractor.extractAndVerify(zip3, "spring-2027", 5, sha3, staging3)
        }
        assertFalse(staging3.exists())
    }

    @Test
    fun 拦截清单版本错配与非法playerPalette() {
        val (zip1, sha1) = buildZip(listOf("manifest.json" to validManifest(version = 4)))
        assertFailsWith<SkinInstallException> {
            AndroidSkinExtractor.extractAndVerify(zip1, "spring-2027", 5, sha1, File(tempRoot, "staging-ver"))
        }

        val badPalette = """
            {
              "schemaVersion": 1,
              "id": "spring-2027",
              "version": 5,
              "playerPalette": { "mode": "blended" }
            }
        """.trimIndent().toByteArray()
        val (zip2, sha2) = buildZip(listOf("manifest.json" to badPalette))
        assertFailsWith<SkinInstallException> {
            AndroidSkinExtractor.extractAndVerify(zip2, "spring-2027", 5, sha2, File(tempRoot, "staging-pal"))
        }

        // 未在 manifest.assets 引用的孤儿垃圾图片也必须被拦截
        val (zip3, sha3) = buildZip(
            listOf(
                "manifest.json" to validManifest(),
                "assets/preview.png" to validPng1x1(),
                "assets/orphan.png" to validPng1x1()
            )
        )
        val stagingOrphan = File(tempRoot, "staging-orphan")
        assertFailsWith<SkinInstallException> {
            AndroidSkinExtractor.extractAndVerify(zip3, "spring-2027", 5, sha3, stagingOrphan)
        }
        assertFalse(stagingOrphan.exists())
    }
}
