package com.xmusic.feature.sync

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.FavoriteCategory
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import com.xmusic.core.model.favoriteTrackKey
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/**
 * 洛雪音乐（LX Music）导入预览中的单个可勾选歌单。
 */
data class LxImportListItem(
    val id: String,
    val name: String,
    val targetIsDefault: Boolean,
    val defaultSelected: Boolean,
    val tracks: List<Track>
)

/**
 * 解析后的洛雪音乐导出文件预览结果。
 */
data class LxBackupImportPreview(
    val backupTypeLabel: String,
    val lists: List<LxImportListItem>,
    val skippedTrackCount: Int
)

/**
 * 导出的洛雪音乐兼容数据载荷（playList_v2）。
 */
data class LxExportPayload(
    val jsonText: String,
    val exportedListCount: Int,
    val exportedTrackCount: Int,
    val skippedTrackCount: Int
)

/**
 * 洛雪音乐（LX Music）v1 / v2 导出文件双向编解码器（纯 Kotlin，跨平台）。
 */
object LxBackupCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    /** 洛雪音乐支持的在线音乐平台（不含汽水音乐 qs 与本地 local）。 */
    val supportedLxPlatforms: Set<MusicPlatform> = setOf(
        MusicPlatform.KW,
        MusicPlatform.WY,
        MusicPlatform.TX,
        MusicPlatform.KG,
        MusicPlatform.MG
    )

    private val extraFieldKeys = listOf(
        "hash",
        "copyrightId",
        "strMediaMid",
        "albumMid",
        "albumId",
        "songId",
        "lrcUrl",
        "mrcUrl",
        "trcUrl"
    )

    /**
     * 尝试按洛雪音乐导出格式解析 JSON 文本。
     * 支持 `allData_v2`/`allData`、`playList_v2`/`playList`、`playListPart_v2`/`playListPart`。
     */
    fun parseLxBackup(rawText: String): AppResult<LxBackupImportPreview> =
        parseIfRecognized(rawText) ?: invalid("无法识别洛雪备份类型")

    /** 未识别时交给其他备份解码器，已识别的洛雪格式保留具体错误。 */
    fun parseIfRecognized(rawText: String): AppResult<LxBackupImportPreview>? {
        val root = runCatching { json.parseToJsonElement(rawText) as? JsonObject }.getOrNull() ?: return null
        val data = root["data"]
        return runCatching {
            when (root.text("type")?.trim()) {
                "allData_v2", "allData" -> {
                    val lists = root["playList"] ?: (data as? JsonObject)?.get("playList")
                        ?: root.takeIf { "defaultList" in it }
                        ?: return invalid("全量备份中不包含歌单数据")
                    parseLists(lists, "洛雪全量备份")
                }
                "playList_v2", "playList" -> parseLists(data, "洛雪全部列表")
                "playListPart_v2", "playListPart" -> {
                    if (data !is JsonObject) return invalid("洛雪单个歌单缺少有效的 data 对象")
                    parseLists(JsonArray(listOf(data)), "洛雪单个歌单", single = true)
                }
                else -> null
            }
        }.getOrElse { error ->
            AppResult.Failure(AppError.ParseError("文件内容不是有效的洛雪备份 JSON", error))
        }
    }

    private fun invalid(message: String) = AppResult.Failure(AppError.ParseError(message))

    private fun listEntry(id: String, name: String, tracks: JsonArray) = buildJsonObject {
        put("id", id)
        put("name", name)
        put("list", tracks)
    }

    /**
     * 将 XMusic 收藏与试听记录编码为标准 LX Music `playList_v2` JSON。
     */
    fun encodeLxPlayListV2(
        loveTracks: List<Track>,
        userCategories: List<FavoriteCategory>,
        defaultTracks: List<Track> = emptyList()
    ): LxExportPayload {
        var skippedCount = 0
        var exportedTrackCount = 0
        fun encodeTracks(tracks: List<Track>): JsonArray {
            return buildJsonArray {
                tracks.forEach { track ->
                    if (track.platform !in supportedLxPlatforms) {
                        skippedCount++
                    } else {
                        exportedTrackCount++
                        add(track.toLxMusicInfoV2())
                    }
                }
            }
        }

        // 移动版按 ID 覆盖已有列表，省略未选中或过滤后为空的内置列表。
        val lists = buildJsonArray {
            fun addList(id: String, name: String, tracks: List<Track>) {
                val songs = encodeTracks(tracks)
                if (songs.isNotEmpty()) add(listEntry(id, name, songs))
            }
            // 洛雪只有一个内置试听列表，保留导入顺序，再追加用户选择的本机试听记录。
            val (trial, custom) = userCategories.filterNot { it.isDefault }.partition { it.isLxTrialList }
            val trialTracks = (trial.flatMap { it.tracks } + defaultTracks).distinctBy { it.favoriteTrackKey() }
            addList("default", "试听列表", trialTracks)
            addList("love", "我的收藏", loveTracks)
            custom.forEach { category ->
                addList("userlist_${category.id}", category.name, category.tracks)
            }
        }
        val root = buildJsonObject {
            put("type", "playList_v2")
            put("data", lists)
        }

        return LxExportPayload(
            jsonText = json.encodeToString(JsonObject.serializer(), root),
            exportedListCount = lists.size,
            exportedTrackCount = exportedTrackCount,
            skippedTrackCount = skippedCount
        )
    }

    // 旧版 XMusic 将内置列表和自建列表分开存储，统一转换为移动版的歌单数组。
    private fun legacyLists(data: JsonObject): JsonArray? {
        if (listOf("loveList", "defaultList", "userList").none { it in data }) return null
        fun songs(key: String): JsonArray? = when (val value = data[key]) {
            is JsonArray -> value
            is JsonObject -> value["list"] as? JsonArray
            null -> JsonArray(emptyList())
            else -> null
        }
        val love = songs("loveList") ?: return null
        val trial = songs("defaultList") ?: return null
        val users = data["userList"] ?: JsonArray(emptyList())
        if (users !is JsonArray) return null
        return buildJsonArray {
            add(listEntry("love", "我的收藏", love))
            users.forEach { add(it) }
            add(listEntry("default", "试听列表", trial))
        }
    }

    private fun parseLists(
        data: JsonElement?,
        label: String,
        single: Boolean = false
    ): AppResult<LxBackupImportPreview> {
        val lists = when (data) {
            is JsonArray -> data
            is JsonObject -> legacyLists(data) ?: return invalid("洛雪旧版歌单结构无效")
            else -> return invalid("洛雪备份缺少有效的歌单数组")
        }
        val items = mutableListOf<LxImportListItem>()
        var skipped = 0
        lists.forEachIndexed { index, element ->
            val entry = element as? JsonObject ?: return invalid("第 ${index + 1} 个歌单不是有效对象")
            val songs = entry["list"] as? JsonArray ?: return invalid("第 ${index + 1} 个歌单缺少曲目数组")
            val (tracks, ignored) = parseTrackArray(songs)
            skipped += ignored
            if (tracks.isEmpty()) return@forEachIndexed
            val id = entry.text("id")?.trim().orEmpty().ifBlank { if (single) "lx_part" else "userlist_$index" }
            val name = when (id) {
                "love" -> "${FavoriteCategory.DEFAULT_NAME}（我喜欢）"
                "default" -> "试听记录"
                else -> entry.text("name")?.trim().orEmpty().ifBlank {
                    if (single) "导入歌单" else "歌单 ${index + 1}"
                }
            }
            items += LxImportListItem(
                id = id,
                name = name,
                targetIsDefault = id == "love",
                defaultSelected = id != "default",
                tracks = tracks
            )
        }
        return AppResult.Success(LxBackupImportPreview(label, items, skipped))
    }

    private fun parseTrackArray(array: JsonArray): Pair<List<Track>, Int> {
        val tracks = mutableListOf<Track>()
        var skipped = 0
        for (element in array) {
            val obj = element as? JsonObject
            val parsed = obj?.let(::parseLxTrack)
            if (parsed != null) {
                tracks += parsed
            } else {
                skipped++
            }
        }
        return tracks to skipped
    }

    /**
     * 解析单条 LX 曲目对象（同时兼容 v2 `meta` 嵌套结构与 v1 扁平结构）。
     */
    fun parseLxTrack(obj: JsonObject): Track? {
        val sourceRaw = obj.text("source")?.trim().orEmpty()
        val platform = MusicPlatform.fromId(sourceRaw)
        if (platform == null || platform !in supportedLxPlatforms) return null

        val meta = obj["meta"] as? JsonObject
        val name = obj.text("name")?.trim().orEmpty()
        if (name.isEmpty()) return null
        val artist = obj.text("singer")?.trim().orEmpty()

        val rawSongId = meta?.text("songId")
            ?: obj.text("songmid")
            ?: obj.text("id")?.removePrefix("${platform.id}_")
            ?: return null
        val songMid = rawSongId.ifBlank { return null }
        val trackId = obj.text("id")?.takeIf { it.isNotBlank() } ?: "${platform.id}_$songMid"

        val album = meta?.text("albumName") ?: obj.text("albumName").orEmpty()
        val coverUrl = (meta?.text("picUrl") ?: obj.text("img"))?.takeIf { it.isNotBlank() }
        val durationMs = parseIntervalToMs(obj.text("interval"))
        val qualities = parseQualities(meta, obj)

        val extra = buildMap<String, String> {
            extraFieldKeys.forEach { key ->
                val value = meta?.text(key) ?: obj.text(key)
                if (!value.isNullOrBlank()) put(key, value)
            }
            // 兼容酷狗 v1/v2 的 hash 与 QQ 的 strMediaMid
            if (platform == MusicPlatform.KG && "hash" !in this) {
                put("hash", songMid)
            }
            if (platform == MusicPlatform.MG && "copyrightId" !in this) {
                put("copyrightId", songMid)
            }
        }

        return Track(
            id = trackId,
            songMid = songMid,
            name = name,
            artist = artist,
            album = album,
            durationMs = durationMs,
            coverUrl = coverUrl,
            platform = platform,
            availableQualities = qualities,
            extra = extra
        )
    }

    private fun Track.toLxMusicInfoV2(): JsonObject {
        val rawSongId = extra["songId"]?.takeIf { it.isNotBlank() }
            ?: songMid.takeIf { it.isNotBlank() }
            ?: id.removePrefix("${platform.id}_")
        val lxId = if (id.startsWith("${platform.id}_")) id else "${platform.id}_$rawSongId"
        val qualities = availableQualities.ifEmpty { listOf(AudioQuality.STANDARD_128K) }

        return buildJsonObject {
            put("id", lxId)
            put("name", name)
            put("singer", artist)
            put("source", platform.id)
            put("interval", formatMsToInterval(durationMs))
            put(
                "meta",
                buildJsonObject {
                    put("songId", rawSongId)
                    put("albumName", album)
                    coverUrl?.takeIf { it.isNotBlank() }?.let { put("picUrl", it) }
                    put(
                        "qualitys",
                        buildJsonArray {
                            qualities.forEach { q ->
                                add(
                                    buildJsonObject {
                                        put("type", q.lxKey)
                                        put("size", "")
                                    }
                                )
                            }
                        }
                    )
                    put(
                        "_qualitys",
                        buildJsonObject {
                            qualities.forEach { q ->
                                put(q.lxKey, buildJsonObject {})
                            }
                        }
                    )
                    extraFieldKeys.forEach { key ->
                        if (key != "songId") {
                            extra[key]?.takeIf { it.isNotBlank() }?.let { put(key, it) }
                        }
                    }
                }
            )
        }
    }

    private fun parseQualities(meta: JsonObject?, root: JsonObject): List<AudioQuality> {
        val keys = linkedSetOf<String>()
        val qualityArray = (meta?.get("qualitys") ?: root["types"]) as? JsonArray
        qualityArray?.forEach { elem ->
            val type = (elem as? JsonObject)?.text("type")
            if (!type.isNullOrBlank()) keys += type
        }
        val qualityMap = (meta?.get("_qualitys") ?: root["_types"]) as? JsonObject
        qualityMap?.keys?.forEach { keys += it }
        return keys.mapNotNull(AudioQuality::fromLxKey).distinct()
    }

    fun parseIntervalToMs(interval: String?): Long {
        if (interval.isNullOrBlank()) return 0L
        val parts = interval.trim().split(":").mapNotNull { it.toLongOrNull() }
        return when (parts.size) {
            2 -> (parts[0] * 60L + parts[1]).coerceAtLeast(0L) * 1000L
            3 -> (parts[0] * 3600L + parts[1] * 60L + parts[2]).coerceAtLeast(0L) * 1000L
            else -> 0L
        }
    }

    fun formatMsToInterval(durationMs: Long): String {
        if (durationMs <= 0L) return ""
        val totalSec = durationMs / 1000L
        val min = (totalSec / 60L).toString().padStart(2, '0')
        val sec = (totalSec % 60L).toString().padStart(2, '0')
        return "$min:$sec"
    }

    private fun JsonObject.text(key: String): String? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        return primitive.contentOrNull
    }
}
