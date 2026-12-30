package com.xmusic.app.local

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.LocalMusicFilter
import com.xmusic.core.model.LocalSafFolder
import com.xmusic.core.model.LocalScanSettings
import com.xmusic.core.model.LocalSourceType
import com.xmusic.core.model.LocalTrackEntry
import com.xmusic.core.model.LocalTrackExtras
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import com.xmusic.core.model.formatLocalFileSize
import com.xmusic.core.model.localSidecarLyricUri
import com.xmusic.core.model.localUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.Charset
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

/**
 * Android 端本地音乐双轨扫描器：MediaStore + SAF，零外部依赖。
 */
class AndroidLocalMusicScanner(
    context: Context,
    private val logger: AppLogger
) : LocalMusicScanner {

    private val appContext = context.applicationContext
    private val contentResolver: ContentResolver = appContext.contentResolver
    private val coverCacheDir: File by lazy {
        File(appContext.cacheDir, "local_covers").apply { mkdirs() }
    }

    override suspend fun scan(
        settings: LocalScanSettings,
        hasMediaStorePermission: Boolean,
        previousEntries: List<LocalTrackEntry>
    ): LocalScanResult = withContext(Dispatchers.IO) {
        val previousByUri = previousEntries.associateBy { it.uri }
        val resultMap = LinkedHashMap<String, LocalTrackEntry>()
        val dedupeSet = HashSet<String>()
        var errorMsg: String? = null

        // 1. MediaStore 扫描
        if (settings.mediaStoreEnabled && hasMediaStorePermission) {
            runCatching {
                scanMediaStore(resultMap, dedupeSet)
            }.onFailure { error ->
                if (error is kotlinx.coroutines.CancellationException) throw error
                logger.w(TAG, "MediaStore 扫描失败: ${error.message}")
                errorMsg = "设备媒体库读取异常，已尝试保留可用目录"
            }
        }

        // 2. SAF 目录扫描
        val persistedUris = runCatching {
            contentResolver.persistedUriPermissions
                .filter { it.isReadPermission }
                .map { it.uri.toString() }
                .toSet()
        }.getOrDefault(emptySet())

        val updatedFolders = mutableListOf<LocalSafFolder>()
        for (folder in settings.safFolders) {
            coroutineContext.ensureActive()
            if (folder.uri !in persistedUris) {
                updatedFolders += folder.copy(trackCount = 0)
                continue
            }
            var folderCount = 0
            runCatching {
                folderCount = scanSafTree(
                    folder = folder,
                    previousByUri = previousByUri,
                    resultMap = resultMap,
                    dedupeSet = dedupeSet
                )
            }.onFailure { error ->
                if (error is kotlinx.coroutines.CancellationException) throw error
                logger.w(TAG, "SAF 目录扫描失败: ${error.message}")
            }
            updatedFolders += folder.copy(trackCount = folderCount)
        }

        // 3. 保留失效的历史条目（仅当其来源仍处于启用状态且 URI 已不可读时标记 isMissing = true）
        for (prev in previousEntries) {
            if (prev.uri in resultMap) continue
            val sourceStillEnabled = when (prev.sourceType) {
                LocalSourceType.MEDIA_STORE -> settings.mediaStoreEnabled && hasMediaStorePermission
                LocalSourceType.SAF -> settings.safFolders.any { it.uri == prev.treeUri && it.uri in persistedUris }
            }
            if (sourceStillEnabled) {
                val stillReadable = checkUriReadable(prev.uri)
                if (!stillReadable) {
                    val missingTrack = prev.track.copy(
                        extra = prev.track.extra + (LocalTrackExtras.EXTRA_LOCAL_MISSING to "true")
                    )
                    resultMap[prev.uri] = prev.copy(track = missingTrack, isMissing = true)
                }
            }
        }

        LocalScanResult(
            entries = resultMap.values.toList(),
            updatedSafFolders = updatedFolders,
            errorMessage = errorMsg
        )
    }

    private suspend fun scanMediaStore(
        resultMap: MutableMap<String, LocalTrackEntry>,
        dedupeSet: MutableSet<String>
    ) {
        val projection = mutableListOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.ALBUM_ID
        ).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Audio.Media.RELATIVE_PATH)
            } else {
                @Suppress("DEPRECATION")
                add(MediaStore.Audio.Media.DATA)
            }
        }.toTypedArray()

        val selection = "(${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.MIME_TYPE} LIKE 'audio/%')"
        val sortOrder = "${MediaStore.Audio.Media.DATE_ADDED} DESC"

        contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            projection,
            selection,
            null,
            sortOrder
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val durationIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
            val dateIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
            val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val mimeIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
            val albumIdIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val relPathIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
            } else -1
            @Suppress("DEPRECATION")
            val dataIdx = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
            } else -1

            while (cursor.moveToNext() && resultMap.size < MAX_LOCAL_TRACKS) {
                coroutineContext.ensureActive()
                val id = cursor.getLong(idIdx)
                val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id).toString()
                val displayName = cursor.getString(nameIdx).orEmpty().ifBlank { "audio_$id" }
                val mime = cursor.getString(mimeIdx).orEmpty()
                val sizeBytes = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                val durationMs = cursor.getLong(durationIdx).coerceAtLeast(0L)
                val rawTitle = cursor.getString(titleIdx).orEmpty().trim()
                val title = rawTitle.ifBlank { displayName.substringBeforeLast('.') }.ifBlank { displayName }
                val rawArtist = cursor.getString(artistIdx).orEmpty().trim()
                val artist = if (rawArtist.isBlank() || rawArtist == "<unknown>") "未知歌手" else rawArtist
                val rawAlbum = cursor.getString(albumIdx).orEmpty().trim()
                val album = if (rawAlbum.isBlank() || rawAlbum == "<unknown>") "未知专辑" else rawAlbum
                val addedAt = cursor.getLong(dateIdx).coerceAtLeast(0L)
                val albumId = cursor.getLong(albumIdIdx)
                val coverUri = if (albumId > 0L) {
                    ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId).toString()
                } else null

                val folderPath = when {
                    relPathIdx >= 0 -> "/" + cursor.getString(relPathIdx).orEmpty().trim('/')
                    dataIdx >= 0 -> {
                        val full = cursor.getString(dataIdx).orEmpty()
                        val parent = full.substringBeforeLast('/', "")
                        if (parent.isBlank()) "/Music" else parent
                    }
                    else -> "/Music"
                }.ifBlank { "/Music" }

                val format = resolveFormatLabel(displayName, mime)
                val dedupe = LocalMusicFilter.dedupeKey(displayName, sizeBytes, durationMs)
                if (!dedupeSet.add(dedupe)) continue

                val entry = buildLocalEntry(
                    uri = uri,
                    sourceType = LocalSourceType.MEDIA_STORE,
                    title = title,
                    artist = artist,
                    album = album,
                    durationMs = durationMs,
                    coverUrl = coverUri,
                    folderPath = folderPath,
                    fileName = displayName,
                    fileSizeBytes = sizeBytes,
                    addedAtSec = addedAt,
                    format = format,
                    mimeType = mime,
                    treeUri = null,
                    hasSidecarLyric = false,
                    hasEmbeddedLyric = false,
                    sidecarLyricUri = null
                )
                resultMap[uri] = entry
            }
        }
    }

    private suspend fun scanSafTree(
        folder: LocalSafFolder,
        previousByUri: Map<String, LocalTrackEntry>,
        resultMap: MutableMap<String, LocalTrackEntry>,
        dedupeSet: MutableSet<String>
    ): Int {
        val treeUri = Uri.parse(folder.uri)
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val queue = ArrayDeque<SafDirNode>()
        val visited = HashSet<String>()
        queue.addLast(SafDirNode(docId = rootDocId, path = folder.displayPath.ifBlank { "/${folder.displayName}" }, depth = 0))
        visited.add(rootDocId)

        var addedForFolder = 0
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )

        while (queue.isNotEmpty() && resultMap.size < MAX_LOCAL_TRACKS) {
            coroutineContext.ensureActive()
            val dir = queue.removeFirst()
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, dir.docId)
            val audioFiles = mutableListOf<SafFileRow>()
            val lrcMap = HashMap<String, String>()

            contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE)
                val modIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                while (cursor.moveToNext()) {
                    val docId = cursor.getString(idIdx) ?: continue
                    val name = cursor.getString(nameIdx) ?: continue
                    val mime = cursor.getString(mimeIdx).orEmpty()
                    val size = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                    val modifiedSec = (cursor.getLong(modIdx) / 1000L).coerceAtLeast(0L)

                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        if (dir.depth < MAX_SAF_DEPTH && visited.add(docId)) {
                            val subPath = dir.path.trimEnd('/') + "/" + name
                            queue.addLast(SafDirNode(docId = docId, path = subPath, depth = dir.depth + 1))
                        }
                    } else if (name.endsWith(".lrc", ignoreCase = true)) {
                        val lrcUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId).toString()
                        lrcMap[name.substringBeforeLast('.').lowercase()] = lrcUri
                    } else if (isSupportedAudioFile(name, mime)) {
                        audioFiles += SafFileRow(docId, name, mime, size, modifiedSec)
                    }
                }
            }

            for (file in audioFiles) {
                if (resultMap.size >= MAX_LOCAL_TRACKS) break
                coroutineContext.ensureActive()
                val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, file.docId).toString()
                val sidecarUri = lrcMap[file.name.substringBeforeLast('.').lowercase()]
                val hasSidecar = sidecarUri != null

                val cached = previousByUri[docUri]
                val entry = if (cached != null && !cached.isMissing && cached.fileSizeBytes == file.sizeBytes) {
                    val updatedTrack = cached.track.copy(
                        extra = cached.track.extra + buildMap {
                            put(LocalTrackExtras.EXTRA_LOCAL_HAS_SIDECAR_LYRIC, hasSidecar.toString())
                            if (sidecarUri != null) put(LocalTrackExtras.EXTRA_LOCAL_SIDECAR_LYRIC_URI, sidecarUri)
                        }
                    )
                    cached.copy(
                        track = updatedTrack,
                        hasSidecarLyric = hasSidecar,
                        sidecarLyricUri = sidecarUri
                    )
                } else {
                    val meta = extractSafMetadata(docUri, file.name)
                    buildLocalEntry(
                        uri = docUri,
                        sourceType = LocalSourceType.SAF,
                        title = meta.title,
                        artist = meta.artist,
                        album = meta.album,
                        durationMs = meta.durationMs,
                        coverUrl = null,
                        folderPath = dir.path,
                        fileName = file.name,
                        fileSizeBytes = file.sizeBytes,
                        addedAtSec = file.modifiedSec,
                        format = resolveFormatLabel(file.name, file.mime),
                        mimeType = file.mime,
                        treeUri = folder.uri,
                        hasSidecarLyric = hasSidecar,
                        hasEmbeddedLyric = false,
                        sidecarLyricUri = sidecarUri
                    )
                }

                val dedupe = LocalMusicFilter.dedupeKey(entry.fileName, entry.fileSizeBytes, entry.track.durationMs)
                if (dedupeSet.add(dedupe)) {
                    resultMap[docUri] = entry
                    addedForFolder++
                }
            }
        }
        return addedForFolder
    }

    override suspend fun isUriReadable(track: Track): Boolean = withContext(Dispatchers.IO) {
        val uri = track.localUri ?: return@withContext false
        checkUriReadable(uri)
    }

    override fun releaseSafPermission(uri: String) {
        runCatching {
            contentResolver.releasePersistableUriPermission(
                Uri.parse(uri),
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }.onFailure { error ->
            logger.w(TAG, "释放 SAF 持久化读权限失败: ${error.message}")
        }
    }

    private fun checkUriReadable(uriStr: String): Boolean {
        return runCatching {
            val uri = Uri.parse(uriStr)
            contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
        }.getOrDefault(false)
    }

    override suspend fun loadLocalLyric(track: Track): String? = withContext(Dispatchers.IO) {
        val sidecar = track.localSidecarLyricUri
        if (!sidecar.isNullOrBlank()) {
            readTextFileLimited(Uri.parse(sidecar), MAX_LYRIC_BYTES)?.let { return@withContext it }
        }
        // 对于 MediaStore 曲目，若无 SAF sidecar URI，尝试在可用 file 路径下查找同名 .lrc（如有权限）
        val uriStr = track.localUri ?: return@withContext null
        extractEmbeddedLyric(Uri.parse(uriStr))
    }

    override suspend fun loadOrExtractCoverUri(track: Track): String? = withContext(Dispatchers.IO) {
        val uriStr = track.localUri ?: return@withContext track.coverUrl
        val hash = sha256Hex(uriStr)
        val cachedFile = File(coverCacheDir, "$hash.jpg")
        if (cachedFile.isFile && cachedFile.length() > 0L) {
            return@withContext Uri.fromFile(cachedFile).toString()
        }

        // 先尝试提取内嵌封面
        val retriever = MediaMetadataRetriever()
        val bytes = try {
            retriever.setDataSource(appContext, Uri.parse(uriStr))
            retriever.embeddedPicture
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }

        if (bytes != null && bytes.size in 1..MAX_COVER_BYTES) {
            runCatching {
                trimCoverCacheIfNeeded()
                cachedFile.writeBytes(bytes)
                return@withContext Uri.fromFile(cachedFile).toString()
            }
        }

        // 回退 MediaStore 专辑封面 URI（需先校验可读性）
        val existingCover = track.coverUrl
        if (!existingCover.isNullOrBlank() && checkUriReadable(existingCover)) {
            return@withContext existingCover
        }
        null
    }

    private fun extractSafMetadata(uriStr: String, fileName: String): SafAudioMeta {
        val fallbackTitle = fileName.substringBeforeLast('.').ifBlank { fileName }
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(appContext, Uri.parse(uriStr))
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.trim()?.takeIf { it.isNotBlank() } ?: fallbackTitle
            val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?.trim()?.takeIf { it.isNotBlank() } ?: "未知歌手"
            val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                ?.trim()?.takeIf { it.isNotBlank() } ?: "未知专辑"
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            SafAudioMeta(title, artist, album, durationMs)
        } catch (_: Throwable) {
            SafAudioMeta(fallbackTitle, "未知歌手", "未知专辑", 0L)
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun readTextFileLimited(uri: Uri, maxBytes: Int): String? {
        return runCatching {
            contentResolver.openInputStream(uri)?.use { stream ->
                val buffer = ByteArray(4096)
                val out = java.io.ByteArrayOutputStream()
                var total = 0
                while (true) {
                    val n = stream.read(buffer)
                    if (n < 0) break
                    if (total + n > maxBytes) {
                        out.write(buffer, 0, maxBytes - total)
                        break
                    }
                    out.write(buffer, 0, n)
                    total += n
                }
                val raw = out.toByteArray()
                if (raw.isEmpty()) return@use null
                val utf8 = raw.toString(Charsets.UTF_8)
                if (!utf8.contains('\uFFFD')) utf8 else raw.toString(Charset.forName("GB18030"))
            }
        }.getOrNull()
    }

    /**
     * 轻量扫描音频头部标签中的内嵌歌词（支持常见 ID3v2 USLT UTF-8/UTF-16 与 FLAC Vorbis Comment `LYRICS=`）。
     */
    private fun extractEmbeddedLyric(uri: Uri): String? {
        return runCatching {
            contentResolver.openInputStream(uri)?.use { stream ->
                val header = ByteArray(MAX_TAG_SCAN_BYTES)
                val read = stream.read(header)
                if (read <= 16) return@use null
                val text = header.copyOf(read).toString(Charsets.ISO_8859_1)
                val lyricsKeyIdx = text.indexOf("LYRICS=", ignoreCase = true)
                if (lyricsKeyIdx >= 0) {
                    val slice = header.copyOfRange(lyricsKeyIdx + 7, read)
                    val end = slice.indexOfFirst { it == 0.toByte() }.takeIf { it > 0 } ?: slice.size
                    val candidate = slice.copyOf(end).toString(Charsets.UTF_8).trim()
                    if (candidate.contains('[') && candidate.contains(']')) return@use candidate
                }
                null
            }
        }.getOrNull()
    }

    private fun trimCoverCacheIfNeeded() {
        val files = coverCacheDir.listFiles() ?: return
        if (files.size < MAX_COVER_CACHE_FILES) return
        files.sortedBy { it.lastModified() }
            .take(files.size - MAX_COVER_CACHE_FILES + 20)
            .forEach { runCatching { it.delete() } }
    }

    private fun buildLocalEntry(
        uri: String,
        sourceType: LocalSourceType,
        title: String,
        artist: String,
        album: String,
        durationMs: Long,
        coverUrl: String?,
        folderPath: String,
        fileName: String,
        fileSizeBytes: Long,
        addedAtSec: Long,
        format: String,
        mimeType: String,
        treeUri: String?,
        hasSidecarLyric: Boolean,
        hasEmbeddedLyric: Boolean,
        sidecarLyricUri: String?
    ): LocalTrackEntry {
        val trackId = "local_${sha256Hex(uri).take(16)}"
        val extra = buildMap {
            put(LocalTrackExtras.EXTRA_LOCAL_URI, uri)
            put(LocalTrackExtras.EXTRA_LOCAL_SOURCE_TYPE, sourceType.name)
            put(LocalTrackExtras.EXTRA_LOCAL_FOLDER, folderPath)
            put(LocalTrackExtras.EXTRA_LOCAL_FILE_NAME, fileName)
            put(LocalTrackExtras.EXTRA_LOCAL_FILE_SIZE, fileSizeBytes.toString())
            put(LocalTrackExtras.EXTRA_LOCAL_FORMAT, format)
            put(LocalTrackExtras.EXTRA_LOCAL_MISSING, "false")
            put(LocalTrackExtras.EXTRA_LOCAL_HAS_SIDECAR_LYRIC, hasSidecarLyric.toString())
            put(LocalTrackExtras.EXTRA_LOCAL_HAS_EMBEDDED_LYRIC, hasEmbeddedLyric.toString())
            if (!treeUri.isNullOrBlank()) put(LocalTrackExtras.EXTRA_LOCAL_TREE_URI, treeUri)
            if (!sidecarLyricUri.isNullOrBlank()) put(LocalTrackExtras.EXTRA_LOCAL_SIDECAR_LYRIC_URI, sidecarLyricUri)
        }
        val track = Track(
            id = trackId,
            songMid = trackId,
            name = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            coverUrl = coverUrl,
            platform = MusicPlatform.LOCAL,
            availableQualities = listOf(AudioQuality.STANDARD_128K),
            extra = extra,
            coverResolvedByRepository = false
        )
        return LocalTrackEntry(
            track = track,
            uri = uri,
            sourceType = sourceType,
            folderPath = folderPath,
            fileName = fileName,
            fileSizeBytes = fileSizeBytes,
            addedAtSec = addedAtSec,
            format = format,
            mimeType = mimeType,
            treeUri = treeUri,
            isMissing = false,
            hasSidecarLyric = hasSidecarLyric,
            hasEmbeddedLyric = hasEmbeddedLyric,
            sidecarLyricUri = sidecarUriOrNull(sidecarLyricUri)
        )
    }

    private fun sidecarUriOrNull(value: String?): String? = value?.takeIf { it.isNotBlank() }

    private fun isSupportedAudioFile(name: String, mime: String): Boolean {
        if (mime.startsWith("audio/", ignoreCase = true)) return true
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in SUPPORTED_EXTENSIONS
    }

    private fun resolveFormatLabel(fileName: String, mime: String): String {
        val ext = fileName.substringAfterLast('.', "").uppercase()
        if (ext in SUPPORTED_FORMAT_LABELS) return ext
        return when {
            mime.contains("flac", ignoreCase = true) -> "FLAC"
            mime.contains("mpeg", ignoreCase = true) -> "MP3"
            mime.contains("mp4", ignoreCase = true) || mime.contains("aac", ignoreCase = true) -> "AAC"
            mime.contains("ogg", ignoreCase = true) -> "OGG"
            mime.contains("wav", ignoreCase = true) -> "WAV"
            else -> "AUDIO"
        }
    }

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private data class SafDirNode(val docId: String, val path: String, val depth: Int)
    private data class SafFileRow(
        val docId: String,
        val name: String,
        val mime: String,
        val sizeBytes: Long,
        val modifiedSec: Long
    )
    private data class SafAudioMeta(
        val title: String,
        val artist: String,
        val album: String,
        val durationMs: Long
    )

    private companion object {
        const val TAG = "AndroidLocalScanner"
        const val MAX_SAF_DEPTH = 8
        const val MAX_LOCAL_TRACKS = 5000
        const val MAX_LYRIC_BYTES = 512 * 1024
        const val MAX_COVER_BYTES = 2 * 1024 * 1024
        const val MAX_COVER_CACHE_FILES = 150
        const val MAX_TAG_SCAN_BYTES = 256 * 1024
        val SUPPORTED_EXTENSIONS = setOf("mp3", "flac", "wav", "m4a", "aac", "ogg", "opus", "ape", "alac", "wma")
        val SUPPORTED_FORMAT_LABELS = setOf("MP3", "FLAC", "WAV", "M4A", "AAC", "OGG", "OPUS", "APE", "ALAC", "WMA")
    }
}
