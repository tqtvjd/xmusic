package com.xmusic.core.model

import kotlinx.serialization.Serializable

/**
 * 本地音乐扫描授权来源类型。
 */
@Serializable
enum class LocalSourceType {
    MEDIA_STORE,
    SAF
}

/**
 * 本地音乐库当前的授权与可访问状态。
 */
@Serializable
enum class LocalAuthMode {
    NONE,
    DENIED,
    PERMANENTLY_DENIED,
    MEDIA_STORE,
    SAF,
    BOTH;

    val hasLibraryAccess: Boolean
        get() = this == MEDIA_STORE || this == SAF || this == BOTH
}

/**
 * 本地音乐页面分段视图 Tab。
 */
enum class LocalMusicTab(val label: String) {
    TRACKS("全部歌曲"),
    FOLDERS("文件夹"),
    ARTISTS("歌手"),
    ALBUMS("专辑")
}

/**
 * 本地歌曲排序方式。
 */
@Serializable
enum class LocalMusicSort(val label: String) {
    ADDED("最近添加"),
    TITLE("歌曲名称"),
    ARTIST("歌手名称"),
    SIZE("文件大小")
}

/**
 * 用户通过 SAF 持久化授权的本地目录。
 */
@Serializable
data class LocalSafFolder(
    val uri: String,
    val displayName: String,
    val displayPath: String,
    val trackCount: Int = 0
)

/**
 * 本地音乐扫描与过滤配置。
 */
@Serializable
data class LocalScanSettings(
    val mediaStoreEnabled: Boolean = false,
    val safFolders: List<LocalSafFolder> = emptyList(),
    val minDurationSec: Int = 30,
    val hideSystemDirs: Boolean = true,
    val excludedFolders: List<String> = emptyList()
)

/**
 * 扫描到的单首本地音频条目及其扩展元数据。
 */
@Serializable
data class LocalTrackEntry(
    val track: Track,
    val uri: String,
    val sourceType: LocalSourceType,
    val folderPath: String,
    val fileName: String,
    val fileSizeBytes: Long,
    val addedAtSec: Long,
    val format: String,
    val mimeType: String = "",
    val treeUri: String? = null,
    val isMissing: Boolean = false,
    val hasSidecarLyric: Boolean = false,
    val hasEmbeddedLyric: Boolean = false,
    val sidecarLyricUri: String? = null
)

/**
 * 本地曲目写入 [Track.extra] 的键常量集合。
 */
object LocalTrackExtras {
    const val EXTRA_LOCAL_URI = "local_uri"
    const val EXTRA_LOCAL_SOURCE_TYPE = "local_source_type"
    const val EXTRA_LOCAL_FOLDER = "local_folder"
    const val EXTRA_LOCAL_FILE_NAME = "local_file_name"
    const val EXTRA_LOCAL_FILE_SIZE = "local_file_size"
    const val EXTRA_LOCAL_FORMAT = "local_format"
    const val EXTRA_LOCAL_TREE_URI = "local_tree_uri"
    const val EXTRA_LOCAL_MISSING = "local_missing"
    const val EXTRA_LOCAL_HAS_SIDECAR_LYRIC = "local_has_sidecar_lyric"
    const val EXTRA_LOCAL_HAS_EMBEDDED_LYRIC = "local_has_embedded_lyric"
    const val EXTRA_LOCAL_SIDECAR_LYRIC_URI = "local_sidecar_lyric_uri"
}

val Track.isLocalTrack: Boolean
    get() = platform == MusicPlatform.LOCAL

val Track.localUri: String?
    get() = extra[LocalTrackExtras.EXTRA_LOCAL_URI]?.takeIf { it.isNotBlank() }

val Track.isLocalMissing: Boolean
    get() = extra[LocalTrackExtras.EXTRA_LOCAL_MISSING] == "true"

val Track.localSourceType: LocalSourceType
    get() = if (extra[LocalTrackExtras.EXTRA_LOCAL_SOURCE_TYPE] == LocalSourceType.SAF.name) {
        LocalSourceType.SAF
    } else {
        LocalSourceType.MEDIA_STORE
    }

val Track.localFormatLabel: String
    get() = extra[LocalTrackExtras.EXTRA_LOCAL_FORMAT]?.takeIf { it.isNotBlank() } ?: "AUDIO"

val Track.localFolderPath: String
    get() = extra[LocalTrackExtras.EXTRA_LOCAL_FOLDER]?.takeIf { it.isNotBlank() } ?: "/Music"

val Track.localFileName: String
    get() = extra[LocalTrackExtras.EXTRA_LOCAL_FILE_NAME]?.takeIf { it.isNotBlank() } ?: name

val Track.localFileSizeBytes: Long
    get() = extra[LocalTrackExtras.EXTRA_LOCAL_FILE_SIZE]?.toLongOrNull() ?: 0L

val Track.localHasSidecarLyric: Boolean
    get() = extra[LocalTrackExtras.EXTRA_LOCAL_HAS_SIDECAR_LYRIC] == "true"

val Track.localHasEmbeddedLyric: Boolean
    get() = extra[LocalTrackExtras.EXTRA_LOCAL_HAS_EMBEDDED_LYRIC] == "true"

val Track.localSidecarLyricUri: String?
    get() = extra[LocalTrackExtras.EXTRA_LOCAL_SIDECAR_LYRIC_URI]?.takeIf { it.isNotBlank() }

fun formatLocalFileSize(bytes: Long): String {
    if (bytes <= 0L) return "未知"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return "${kb.toInt().coerceAtLeast(1)} KB"
    val mb = kb / 1024.0
    val tenths = ((mb * 10.0).toInt())
    return "${tenths / 10}.${tenths % 10} MB"
}

/**
 * 本地音乐分组展示模型（用于文件夹 / 歌手 / 专辑分组视图）。
 */
data class LocalMusicGroup(
    val key: String,
    val title: String,
    val subtitle: String,
    val sourceType: LocalSourceType,
    val entries: List<LocalTrackEntry>
)

/**
 * 纯 Kotlin 本地音乐过滤、去重、排序与分组工具。
 */
object LocalMusicFilter {
    private val SYSTEM_DIR_MARKERS = listOf(
        "/notifications",
        "/alarms",
        "/ringtones",
        "/recordings",
        "/callrecordings",
        "/call_recordings",
        "/android/data",
        "/android/obb",
        "/miui/sound_recorder",
        "/sounds/callrecord",
        "/sound_recorder"
    )

    fun isSystemAudioDirectory(path: String): Boolean {
        if (path.isBlank()) return false
        val normalized = "/" + path.replace('\\', '/').trim('/').lowercase()
        return SYSTEM_DIR_MARKERS.any { marker ->
            normalized == marker || normalized.startsWith("$marker/") || normalized.contains("$marker/")
        }
    }

    /**
     * MediaStore + SAF 双轨去重键：按规范化文件名 + 文件大小 + 秒级时长去重。
     */
    fun dedupeKey(fileName: String, fileSizeBytes: Long, durationMs: Long): String {
        val cleanName = fileName.trim().lowercase()
        val durationSec = if (durationMs > 0L) durationMs / 1000L else 0L
        return "$cleanName|$fileSizeBytes|$durationSec"
    }

    fun filterAndSort(
        entries: List<LocalTrackEntry>,
        settings: LocalScanSettings,
        query: String,
        sort: LocalMusicSort
    ): List<LocalTrackEntry> {
        val normalizedQuery = query.trim().lowercase()
        val excludedSet = settings.excludedFolders.map { it.trim().lowercase() }.toSet()
        val filtered = entries.filter { entry ->
            if (settings.hideSystemDirs && isSystemAudioDirectory(entry.folderPath)) return@filter false
            if (entry.folderPath.trim().lowercase() in excludedSet) return@filter false
            // 时长未知（<= 0）的正常音频不因最小时长过滤误杀
            if (settings.minDurationSec > 0 && entry.track.durationMs > 0L &&
                entry.track.durationMs < settings.minDurationSec * 1000L
            ) {
                return@filter false
            }
            if (normalizedQuery.isEmpty()) return@filter true
            entry.track.name.lowercase().contains(normalizedQuery) ||
                entry.track.artist.lowercase().contains(normalizedQuery) ||
                entry.track.album.lowercase().contains(normalizedQuery) ||
                entry.folderPath.lowercase().contains(normalizedQuery) ||
                entry.fileName.lowercase().contains(normalizedQuery)
        }
        return when (sort) {
            LocalMusicSort.ADDED -> filtered.sortedWith(
                compareByDescending<LocalTrackEntry> { it.addedAtSec }
                    .thenBy { it.track.name.lowercase() }
            )
            LocalMusicSort.TITLE -> filtered.sortedBy { it.track.name.lowercase() }
            LocalMusicSort.ARTIST -> filtered.sortedWith(
                compareBy<LocalTrackEntry> { it.track.artist.lowercase() }
                    .thenBy { it.track.name.lowercase() }
            )
            LocalMusicSort.SIZE -> filtered.sortedWith(
                compareByDescending<LocalTrackEntry> { it.fileSizeBytes }
                    .thenBy { it.track.name.lowercase() }
            )
        }
    }

    fun groupEntries(entries: List<LocalTrackEntry>, tab: LocalMusicTab): List<LocalMusicGroup> {
        if (tab == LocalMusicTab.TRACKS) return emptyList()
        val map = LinkedHashMap<String, MutableList<LocalTrackEntry>>()
        for (entry in entries) {
            val key = when (tab) {
                LocalMusicTab.FOLDERS -> entry.folderPath.ifBlank { "/Music" }
                LocalMusicTab.ARTISTS -> entry.track.artist.ifBlank { "未知歌手" }
                LocalMusicTab.ALBUMS -> entry.track.album.ifBlank { "未知专辑" }
                LocalMusicTab.TRACKS -> ""
            }
            map.getOrPut(key) { mutableListOf() }.add(entry)
        }
        return map.entries.map { (key, groupEntries) ->
            val first = groupEntries.first()
            when (tab) {
                LocalMusicTab.FOLDERS -> {
                    val title = key.trimEnd('/').substringAfterLast('/').ifBlank { key }
                    LocalMusicGroup(
                        key = key,
                        title = title,
                        subtitle = key,
                        sourceType = first.sourceType,
                        entries = groupEntries
                    )
                }
                LocalMusicTab.ARTISTS -> LocalMusicGroup(
                    key = key,
                    title = key,
                    subtitle = "本地歌手",
                    sourceType = first.sourceType,
                    entries = groupEntries
                )
                LocalMusicTab.ALBUMS -> LocalMusicGroup(
                    key = key,
                    title = key,
                    subtitle = first.track.artist.ifBlank { "未知歌手" },
                    sourceType = first.sourceType,
                    entries = groupEntries
                )
                LocalMusicTab.TRACKS -> error("TRACKS tab does not support grouping")
            }
        }
    }
}
