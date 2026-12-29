package com.xmusic.app.skin

import android.graphics.BitmapFactory
import com.xmusic.core.model.SkinImageHeaderValidator
import com.xmusic.core.model.SkinManifest
import com.xmusic.core.model.SkinManifestValidator
import com.xmusic.core.model.SkinSchemaConstants
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.ZipInputStream

/**
 * 皮肤包下载、校验或解压失败异常。
 */
class SkinInstallException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * 安全流式 ZIP 解压与全量白名单校验器。
 */
internal object AndroidSkinExtractor {
    private val manifestJson = Json { ignoreUnknownKeys = true }

    /**
     * 校验 [zipFile] 完整性并安全流式解压至 [stagingDir]，任一校验失败将清空 [stagingDir] 并抛出 [SkinInstallException]。
     */
    fun extractAndVerify(
        zipFile: File,
        expectedId: String,
        expectedVersion: Int,
        expectedSha256: String,
        stagingDir: File
    ): SkinManifest {
        if (!zipFile.isFile || zipFile.length() !in 1..SkinSchemaConstants.MAX_ZIP_BYTES) {
            throw SkinInstallException("皮肤压缩包体积无效或超出上限")
        }
        val actualSha256 = SkinSecurityGuards.computeSha256Hex(zipFile)
        if (!actualSha256.equals(expectedSha256, ignoreCase = true)) {
            throw SkinInstallException("皮肤包 SHA-256 校验失败")
        }

        if (stagingDir.exists()) stagingDir.deleteRecursively()
        if (!stagingDir.mkdirs()) {
            throw SkinInstallException("无法创建皮肤解压临时目录")
        }

        try {
            val stagingRoot = stagingDir.canonicalPath + File.separator
            val seenEntries = HashSet<String>()
            var entryCount = 0
            var totalUncompressed = 0L
            val extractedImages = mutableListOf<Pair<File, String>>()

            ZipInputStream(FileInputStream(zipFile).buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    entryCount++
                    if (entryCount > SkinSchemaConstants.MAX_ZIP_ENTRIES) {
                        throw SkinInstallException("皮肤包内文件数量超出上限")
                    }
                    val name = entry.name
                    if (name.isEmpty() || name.startsWith("/") || name.startsWith("\\") ||
                        name.contains("..") || name.contains("\\") || name.any { it.code < 0x20 }
                    ) {
                        throw SkinInstallException("皮肤包包含非法路径: $name")
                    }
                    if (!seenEntries.add(name)) {
                        throw SkinInstallException("皮肤包包含重复条目: $name")
                    }

                    if (entry.isDirectory) {
                        if (name != "assets/") {
                            throw SkinInstallException("皮肤包包含非法目录: $name")
                        }
                        val dirTarget = File(stagingDir, "assets")
                        if (!dirTarget.canonicalPath.startsWith(stagingRoot)) {
                            throw SkinInstallException("皮肤包目录路径越界: $name")
                        }
                        dirTarget.mkdirs()
                        zip.closeEntry()
                        continue
                    }

                    val isManifest = name == "manifest.json"
                    val isAsset = SkinSchemaConstants.ASSET_PATH_REGEX.matches(name)
                    if (!isManifest && !isAsset) {
                        throw SkinInstallException("皮肤包包含非白名单文件: $name")
                    }

                    val target = File(stagingDir, name)
                    if (!target.canonicalPath.startsWith(stagingRoot) || target.isDirectory) {
                        throw SkinInstallException("皮肤包写入路径越界或目标为目录: $name")
                    }
                    target.parentFile?.mkdirs()

                    val entryLimit = if (isManifest) SkinSchemaConstants.MAX_MANIFEST_BYTES else SkinSchemaConstants.MAX_ENTRY_BYTES
                    var entryBytes = 0L
                    val buffer = ByteArray(8192)
                    FileOutputStream(target).use { out ->
                        while (true) {
                            val read = zip.read(buffer)
                            if (read < 0) break
                            entryBytes += read
                            totalUncompressed += read
                            if (entryBytes > entryLimit || totalUncompressed > SkinSchemaConstants.MAX_TOTAL_UNCOMPRESSED_BYTES) {
                                throw SkinInstallException("皮肤包解压体积超出安全上限")
                            }
                            out.write(buffer, 0, read)
                        }
                    }
                    if (isAsset) {
                        extractedImages += target to name.substringAfterLast('.', "")
                    }
                    zip.closeEntry()
                }
            }

            val manifestFile = File(stagingDir, "manifest.json")
            if (!manifestFile.isFile) {
                throw SkinInstallException("皮肤包根目录缺少 manifest.json")
            }
            val manifest = runCatching {
                manifestJson.decodeFromString<SkinManifest>(manifestFile.readText(Charsets.UTF_8))
            }.getOrElse { e ->
                throw SkinInstallException("manifest.json 解析失败", e)
            }
            SkinManifestValidator.validate(manifest, expectedId = expectedId, expectedVersion = expectedVersion)
                .getOrElse { e ->
                    throw SkinInstallException(e.message ?: "清单白名单校验失败", e)
                }

            val declaredAssets = manifest.assets.values.toSet()
            for ((imgFile, ext) in extractedImages) {
                val relPath = "assets/${imgFile.name}"
                if (relPath !in declaredAssets) {
                    throw SkinInstallException("皮肤包包含未在清单声明的孤儿图片: $relPath")
                }
                verifyStaticImage(imgFile, ext)
            }
            return manifest
        } catch (e: Throwable) {
            stagingDir.deleteRecursively()
            if (e is SkinInstallException) throw e
            throw SkinInstallException(e.message ?: "皮肤解压校验失败", e)
        }
    }

    private fun verifyStaticImage(file: File, ext: String) {
        val header = ByteArray(32)
        val read = FileInputStream(file).use { it.read(header) }
        if (read <= 0 || !SkinImageHeaderValidator.isValidStaticImage(header.copyOf(read), ext)) {
            throw SkinInstallException("图片魔数非法或包含不支持的动图: ${file.name}")
        }
        val (w, h) = readImageDimensions(file, header.copyOf(read), ext)
            ?: throw SkinInstallException("无法解析图片尺寸: ${file.name}")
        if (w !in 1..SkinSchemaConstants.MAX_IMAGE_DIMENSION ||
            h !in 1..SkinSchemaConstants.MAX_IMAGE_DIMENSION ||
            w.toLong() * h > SkinSchemaConstants.MAX_IMAGE_PIXELS
        ) {
            throw SkinInstallException("图片尺寸超出安全上限 (${w}x${h}): ${file.name}")
        }
    }

    private fun readImageDimensions(file: File, header: ByteArray, ext: String): Pair<Int, Int>? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val decodedByPlatform = try {
            BitmapFactory.decodeFile(file.absolutePath, options)
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        } catch (_: RuntimeException) {
            false
        }
        if (decodedByPlatform) {
            return if (options.outWidth > 0 && options.outHeight > 0) {
                options.outWidth to options.outHeight
            } else {
                null
            }
        }
        // 仅在无 Android Framework 的纯 JVM 单元测试环境下回退解析 PNG IHDR / WebP 头部尺寸。
        return when (ext.lowercase()) {
            "png" -> parsePngDimensions(header)
            "webp" -> parseWebpDimensions(header)
            else -> null
        }
    }

    private fun parsePngDimensions(header: ByteArray): Pair<Int, Int>? {
        if (header.size < 24) return null
        val isIhdr = header[12] == 'I'.code.toByte() && header[13] == 'H'.code.toByte() &&
            header[14] == 'D'.code.toByte() && header[15] == 'R'.code.toByte()
        if (!isIhdr) return null
        val w = ((header[16].toInt() and 0xFF) shl 24) or
            ((header[17].toInt() and 0xFF) shl 16) or
            ((header[18].toInt() and 0xFF) shl 8) or
            (header[19].toInt() and 0xFF)
        val h = ((header[20].toInt() and 0xFF) shl 24) or
            ((header[21].toInt() and 0xFF) shl 16) or
            ((header[22].toInt() and 0xFF) shl 8) or
            (header[23].toInt() and 0xFF)
        return w to h
    }

    private fun parseWebpDimensions(header: ByteArray): Pair<Int, Int>? {
        if (header.size < 25) return null
        val chunk = String(header, 12, 4, Charsets.US_ASCII)
        return when (chunk) {
            "VP8X" -> {
                if (header.size < 30) return null
                val w = 1 + ((header[24].toInt() and 0xFF) or
                    ((header[25].toInt() and 0xFF) shl 8) or
                    ((header[26].toInt() and 0xFF) shl 16))
                val h = 1 + ((header[27].toInt() and 0xFF) or
                    ((header[28].toInt() and 0xFF) shl 8) or
                    ((header[29].toInt() and 0xFF) shl 16))
                w to h
            }
            "VP8 " -> {
                if (header.size < 30) return null
                val isKeyframe = (header[20].toInt() and 0x01) == 0
                val hasStartCode = header[23] == 0x9D.toByte() &&
                    header[24] == 0x01.toByte() &&
                    header[25] == 0x2A.toByte()
                if (!isKeyframe || !hasStartCode) return null
                val w = ((header[26].toInt() and 0xFF) or ((header[27].toInt() and 0x3F) shl 8))
                val h = ((header[28].toInt() and 0xFF) or ((header[29].toInt() and 0x3F) shl 8))
                w to h
            }
            "VP8L" -> {
                if (header[20] != 0x2F.toByte()) return null
                val b0 = header[21].toInt() and 0xFF
                val b1 = header[22].toInt() and 0xFF
                val b2 = header[23].toInt() and 0xFF
                val b3 = header[24].toInt() and 0xFF
                val bits = b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
                val w = (bits and 0x3FFF) + 1
                val h = ((bits ushr 14) and 0x3FFF) + 1
                w to h
            }
            else -> null
        }
    }
}
