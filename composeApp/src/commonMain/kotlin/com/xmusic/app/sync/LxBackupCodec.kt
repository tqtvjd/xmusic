package com.xmusic.app.sync

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.FavoriteCategory
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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
    fun parseLxBackup(rawText: String): AppResult<LxBackupImportPreview> {
        return runCatching {
            val root = (json.parseToJsonElement(rawText) as? JsonObject)
                ?: return AppResult.Failure(AppError.ParseError("文件内容不是有效的 JSON"))

            val type = root.text("type")?.trim().orEmpty()
            val data = root["data"] as? JsonObject
                ?: return AppResult.Failure(AppError.ParseError("缺少洛雪备份 data 字段"))

            when (type) {
                "allData_v2", "allData" -> {
                    val playList = data["playList"] as? JsonObject
                        ?: return AppResult.Failure(AppError.ParseError("全量备份中不包含歌单数据"))
                    parsePlayListObject(playList, "洛雪全量备份")
                }
                "playList_v2", "playList" -> {
                    parsePlayListObject(data, "洛雪全部列表")
                }
                "playListPart_v2", "playListPart" -> {
                    val listName = data.text("name")?.trim()
                        .takeUnless { it.isNullOrBlank() } ?: "导入歌单"
                    val listId = data.text("id")?.trim()
                        .takeUnless { it.isNullOrBlank() } ?: "lx_part"
                    val rawList = data["list"] as? JsonArray ?: JsonArray(emptyList())
                    val (tracks, skipped) = parseTrackArray(rawList)
                    val isLove = listId == "love"
                    val isDefaultTrial = listId == "default"
                    AppResult.Success(
                        LxBackupImportPreview(
                            backupTypeLabel = "洛雪单个歌单",
                            lists = listOf(
                                LxImportListItem(
                                    id = listId,
                                    name = if (isLove) FavoriteCategory.DEFAULT_NAME else listName,
                                    targetIsDefault = isLove,
                                    defaultSelected = !isDefaultTrial,
                                    tracks = tracks
                                )
                            ),
                            skippedTrackCount = skipped
                        )
                    )
                }
                else -> AppResult.Failure(AppError.ParseError("不支持的洛雪导出类型：$type"))
            }
        }.getOrElse { error ->
            AppResult.Failure(AppError.ParseError("文件内容不是有效的洛雪备份 JSON", error))
        }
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
        var exportedListCount = 0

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

        val defaultListJson = encodeTracks(defaultTracks)
        if (defaultTracks.isNotEmpty()) exportedListCount++
        val loveListJson = encodeTracks(loveTracks)
        if (loveTracks.isNotEmpty()) exportedListCount++
        val userListJson = buildJsonArray {
            userCategories.filterNot { it.isDefault }.forEach { category ->
                exportedListCount++
                add(
                    buildJsonObject {
                        put("id", "userlist_${category.id}")
                        put("name", category.name)
                        put("list", encodeTracks(category.tracks))
                    }
                )
            }
        }

        val root = buildJsonObject {
            put("type", "playList_v2")
            put(
                "data",
                buildJsonObject {
                    put("defaultList", defaultListJson)
                    put("loveList", loveListJson)
                    put("userList", userListJson)
                }
            )
        }

        return LxExportPayload(
            jsonText = json.encodeToString(JsonObject.serializer(), root),
            exportedListCount = exportedListCount,
            exportedTrackCount = exportedTrackCount,
            skippedTrackCount = skippedCount
        )
    }

    private fun parsePlayListObject(
        playListObj: JsonObject,
        backupTypeLabel: String
    ): AppResult<LxBackupImportPreview> {
        val items = mutableListOf<LxImportListItem>()
        var totalSkipped = 0

        // 1. 我喜欢 -> 默认收藏
        playListObj["loveList"]?.takeIf { it is JsonArray }?.jsonArray?.let { arr ->
            val (tracks, skipped) = parseTrackArray(arr)
            totalSkipped += skipped
            if (tracks.isNotEmpty()) {
                items += LxImportListItem(
                    id = "love",
                    name = "${FavoriteCategory.DEFAULT_NAME}（我喜欢）",
                    targetIsDefault = true,
                    defaultSelected = true,
                    tracks = tracks
                )
            }
        }

        // 2. 用户自建歌单 -> 自定义收藏分组
        (playListObj["userList"] as? JsonArray)?.forEachIndexed { idx, elem ->
            val obj = elem as? JsonObject ?: return@forEachIndexed
            val listName = obj.text("name")?.trim()
                .takeUnless { it.isNullOrBlank() } ?: "歌单 ${idx + 1}"
            val listId = obj.text("id")?.trim()
                .takeUnless { it.isNullOrBlank() } ?: "userlist_$idx"
            val arr = obj["list"] as? JsonArray ?: JsonArray(emptyList())
            val (tracks, skipped) = parseTrackArray(arr)
            totalSkipped += skipped
            if (tracks.isNotEmpty()) {
                items += LxImportListItem(
                    id = listId,
                    name = listName,
                    targetIsDefault = false,
                    defaultSelected = true,
                    tracks = tracks
                )
            }
        }

        // 3. 试听列表 -> 默认不勾选的自定义分组
        (playListObj["defaultList"] as? JsonArray)?.let { arr ->
            val (tracks, skipped) = parseTrackArray(arr)
            totalSkipped += skipped
            if (tracks.isNotEmpty()) {
                items += LxImportListItem(
                    id = "default",
                    name = "试听列表 (LX)",
                    targetIsDefault = false,
                    defaultSelected = false,
                    tracks = tracks
                )
            }
        }

        return AppResult.Success(
            LxBackupImportPreview(
                backupTypeLabel = backupTypeLabel,
                lists = items,
                skippedTrackCount = totalSkipped
            )
        )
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
    internal fun parseLxTrack(obj: JsonObject): Track? {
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

    internal fun parseIntervalToMs(interval: String?): Long {
        if (interval.isNullOrBlank()) return 0L
        val parts = interval.trim().split(":").mapNotNull { it.toLongOrNull() }
        return when (parts.size) {
            2 -> (parts[0] * 60L + parts[1]).coerceAtLeast(0L) * 1000L
            3 -> (parts[0] * 3600L + parts[1] * 60L + parts[2]).coerceAtLeast(0L) * 1000L
            else -> 0L
        }
    }

    internal fun formatMsToInterval(durationMs: Long): String {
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
