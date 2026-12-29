package com.xmusic.core.source.comment

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/**
 * 评论适配器共享 JSON 解析器与安全取值扩展，避免上游字段返回 `JsonNull` 或类型漂移时抛 `IllegalArgumentException`。
 */
internal val CommentJson: Json = Json {
    ignoreUnknownKeys = true
    isLenient = true
}

internal fun JsonObject.objOrNull(key: String): JsonObject? = this[key] as? JsonObject

internal fun JsonObject.arrOrNull(key: String): JsonArray? = this[key] as? JsonArray

internal fun JsonObject.primOrNull(key: String): JsonPrimitive? = this[key] as? JsonPrimitive

internal fun JsonObject.strOrNull(key: String): String? = primOrNull(key)?.contentOrNull

internal fun JsonObject.intOrNull(key: String): Int? = primOrNull(key)?.intOrNull

internal fun JsonObject.longOrNull(key: String): Long? = primOrNull(key)?.longOrNull

internal fun JsonObject.boolOrNull(key: String): Boolean? = primOrNull(key)?.booleanOrNull

internal fun computePageHasMore(
    page: Int,
    limit: Int,
    total: Int?,
    itemCount: Int
): Boolean = if (total != null) {
    page * limit < total && itemCount > 0
} else {
    itemCount >= limit
}
