package com.xmusic.app.sync

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.DisplayPreferences
import com.xmusic.core.model.PlaybackPreferences
import com.xmusic.core.model.WebDavRestoreMode
import com.xmusic.core.model.XMusicBackupPayload
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/** 保留字段存在信息，旧备份未携带的字段不参加覆盖。 */
internal class WebDavRestorePayload private constructor(
    val data: XMusicBackupPayload,
    private val raw: JsonObject
) {
    fun includes(variable: String): Boolean = raw[variable]?.let { it != JsonNull } == true

    fun withLocalPreferences(
        mode: WebDavRestoreMode,
        localDisplay: DisplayPreferences,
        localPlayback: PlaybackPreferences
    ): XMusicBackupPayload = data.copy(
        displayPreferences = if (mode == WebDavRestoreMode.OVERWRITE) {
            json.patchObject(raw["displayPreferences"], localDisplay, DisplayPreferences.serializer())
        } else localDisplay,
        playbackPreferences = if (mode == WebDavRestoreMode.OVERWRITE) {
            json.patchObject(raw["playbackPreferences"], localPlayback, PlaybackPreferences.serializer())
        } else localPlayback
    )

    companion object {
        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        fun decode(
            rawBody: String,
            mode: WebDavRestoreMode,
            localDisplay: DisplayPreferences,
            localPlayback: PlaybackPreferences
        ): AppResult<WebDavRestorePayload> {
            return try {
                val root = json.parseToJsonElement(rawBody) as? JsonObject
                    ?: return invalid("备份文件必须是 JSON 对象")
                val version = root["schemaVersion"]?.let { value ->
                    (value as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull
                        ?: return invalid("备份版本格式不正确")
                } ?: 1
                if (version !in 1..XMusicBackupPayload.CURRENT_SCHEMA_VERSION) {
                    return invalid("当前应用不支持备份版本 v$version")
                }
                val supportedFields = setOf(
                    "displayPreferences", "playbackPreferences", "favoriteCategories", "favoriteSongLists",
                    "listeningHistory", "playbackSnapshot", "savedScripts"
                )
                if (root.keys.none(supportedFields::contains)) return invalid("备份文件缺少可恢复的数据")

                // 顶层与偏好内部均遵循字段存在性。合并恢复保留已有偏好。
                val normalized = if (root["savedScripts"] == JsonNull) JsonObject(root - "savedScripts") else root
                val parsed = json.decodeFromJsonElement(XMusicBackupPayload.serializer(), normalized)
                val display = if (mode == WebDavRestoreMode.OVERWRITE) {
                    json.patchObject(root["displayPreferences"], localDisplay, DisplayPreferences.serializer())
                } else localDisplay
                val playback = if (mode == WebDavRestoreMode.OVERWRITE) {
                    json.patchObject(root["playbackPreferences"], localPlayback, PlaybackPreferences.serializer())
                } else localPlayback
                val payload = parsed.copy(displayPreferences = display, playbackPreferences = playback)
                if (payload.savedScripts.any { it.id.isBlank() || it.rawScript.isBlank() } ||
                    payload.savedScripts.map { it.id }.distinct().size != payload.savedScripts.size
                ) {
                    return invalid("备份包含无效或重复的音源脚本")
                }
                val snapshot = payload.playbackSnapshot
                if (snapshot != null && snapshot.queue.isNotEmpty() &&
                    (snapshot.currentIndex !in snapshot.queue.indices || snapshot.positionMs < 0)
                ) {
                    return invalid("备份内的播放进度无效")
                }
                AppResult.Success(WebDavRestorePayload(payload, root))
            } catch (_: Exception) {
                invalid("备份文件结构无效")
            }
        }

        private fun invalid(message: String) = AppResult.Failure(AppError.ParseError(message))
    }
}

private fun <T> Json.patchObject(
    supplied: JsonElement?,
    current: T,
    serializer: KSerializer<T>
): T {
    if (supplied == null) return current
    val retained = encodeToJsonElement(serializer, current) as JsonObject
    return decodeFromJsonElement(serializer, JsonObject(retained + (supplied as JsonObject)))
}
