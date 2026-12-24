package com.xmusic.core.source

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.SearchHotKeyword
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 各平台公开热搜词与实时搜索联想词（Suggest）响应解析器。
 */
internal object SearchDiscoveryParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    /**
     * 解析酷我热搜词响应（支持 `tagvalue` 数组或 `data` 字符串数组）。
     */
    fun parseKwHotKeywords(body: String, maxCount: Int = 12): AppResult<List<SearchHotKeyword>> {
        return parseJsonObject(body, "酷我热搜") { root ->
            val items = mutableListOf<SearchHotKeyword>()
            val tagValues = root["tagvalue"] as? JsonArray
            if (tagValues != null) {
                tagValues.forEach { element ->
                    val obj = element as? JsonObject ?: return@forEach
                    val kw = obj["key"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    if (kw.isNotEmpty()) {
                        items.add(SearchHotKeyword(keyword = kw))
                    }
                }
            } else {
                val dataArr = root["data"] as? JsonArray
                dataArr?.forEach { element ->
                    val kw = element.jsonPrimitive.contentOrNull?.trim().orEmpty()
                    if (kw.isNotEmpty()) {
                        items.add(SearchHotKeyword(keyword = kw))
                    }
                }
            }
            dedupeHotKeywords(items, maxCount)
        }
    }

    /**
     * 解析酷我搜索联想响应：优先解析 JSON 的 `WORDITEMS[].RELWORD`，兼容旧版逐行 `RELWORD=...` 文本。
     */
    fun parseKwSuggestions(body: String, query: String, maxCount: Int = 8): AppResult<List<String>> {
        val trimmed = body.trim()
        if (trimmed.startsWith("{")) {
            return parseJsonObject(trimmed, "酷我联想") { root ->
                val items = (root["WORDITEMS"] as? JsonArray).orEmpty().mapNotNull { element ->
                    (element as? JsonObject)?.get("RELWORD")?.jsonPrimitive?.contentOrNull
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }
                }
                cleanSuggestions(items, query, maxCount)
            }
        }
        val raw = body.lines().mapNotNull { line ->
            val lineTrimmed = line.trim()
            if (!lineTrimmed.startsWith("RELWORD=")) return@mapNotNull null
            lineTrimmed.removePrefix("RELWORD=").substringBefore('\t').trim().takeIf { it.isNotEmpty() }
        }
        return AppResult.Success(cleanSuggestions(raw, query, maxCount))
    }

    /**
     * 解析网易云公开热搜响应（`result.hots[].first`）。
     */
    fun parseWyHotKeywords(body: String, maxCount: Int = 12): AppResult<List<SearchHotKeyword>> {
        return parseJsonObject(body, "网易云热搜") { root ->
            val hots = root["result"]?.jsonObject?.get("hots") as? JsonArray
                ?: return@parseJsonObject emptyList()
            val items = hots.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val kw = obj["first"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (kw.isEmpty()) return@mapNotNull null
                val iconType = obj["iconType"]?.jsonPrimitive?.intOrNull ?: 0
                val badge = when (iconType) {
                    1 -> "热"
                    2 -> "新"
                    else -> null
                }
                SearchHotKeyword(keyword = kw, badge = badge)
            }
            dedupeHotKeywords(items, maxCount)
        }
    }

    /**
     * 解析网易云搜索联想响应（合并 songs / artists / albums）。
     */
    fun parseWySuggestions(body: String, query: String, maxCount: Int = 8): AppResult<List<String>> {
        return parseJsonObject(body, "网易云联想") { root ->
            val result = root["result"] as? JsonObject ?: return@parseJsonObject emptyList()
            val raw = mutableListOf<String>()
            (result["songs"] as? JsonArray)?.forEach { el ->
                val obj = el as? JsonObject ?: return@forEach
                val name = obj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val artist = (obj["artists"] as? JsonArray)?.firstOrNull()
                    ?.let { (it as? JsonObject)?.get("name")?.jsonPrimitive?.contentOrNull?.trim() }
                    .orEmpty()
                if (name.isNotEmpty()) {
                    raw.add(if (artist.isNotEmpty()) "$name $artist" else name)
                }
            }
            (result["artists"] as? JsonArray)?.forEach { el ->
                val name = (el as? JsonObject)?.get("name")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (name.isNotEmpty()) raw.add(name)
            }
            (result["albums"] as? JsonArray)?.forEach { el ->
                val name = (el as? JsonObject)?.get("name")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (name.isNotEmpty()) raw.add(name)
            }
            cleanSuggestions(raw, query, maxCount)
        }
    }

    /**
     * 解析 QQ 音乐热搜响应（`data.hotkey[].k`）。
     */
    fun parseTxHotKeywords(body: String, maxCount: Int = 12): AppResult<List<SearchHotKeyword>> {
        return parseJsonObject(body, "QQ音乐热搜") { root ->
            val hotkeys = root["data"]?.jsonObject?.get("hotkey") as? JsonArray
                ?: return@parseJsonObject emptyList()
            val items = hotkeys.mapNotNull { el ->
                val kw = (el as? JsonObject)?.get("k")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (kw.isEmpty()) null else SearchHotKeyword(keyword = kw)
            }
            dedupeHotKeywords(items, maxCount)
        }
    }

    /**
     * 解析 QQ 音乐搜索联想响应（`data.song / singer / album.itemlist`）。
     */
    fun parseTxSuggestions(body: String, query: String, maxCount: Int = 8): AppResult<List<String>> {
        return parseJsonObject(body, "QQ音乐联想") { root ->
            val data = root["data"] as? JsonObject ?: return@parseJsonObject emptyList()
            val raw = mutableListOf<String>()
            (data["song"]?.jsonObject?.get("itemlist") as? JsonArray)?.forEach { el ->
                val obj = el as? JsonObject ?: return@forEach
                val name = obj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val singer = obj["singer"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (name.isNotEmpty()) {
                    raw.add(if (singer.isNotEmpty()) "$name $singer" else name)
                }
            }
            (data["singer"]?.jsonObject?.get("itemlist") as? JsonArray)?.forEach { el ->
                val name = (el as? JsonObject)?.get("name")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (name.isNotEmpty()) raw.add(name)
            }
            (data["album"]?.jsonObject?.get("itemlist") as? JsonArray)?.forEach { el ->
                val name = (el as? JsonObject)?.get("name")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (name.isNotEmpty()) raw.add(name)
            }
            cleanSuggestions(raw, query, maxCount)
        }
    }

    /**
     * 解析酷狗热搜响应（`data.info[].keyword`）。
     */
    fun parseKgHotKeywords(body: String, maxCount: Int = 12): AppResult<List<SearchHotKeyword>> {
        return parseJsonObject(body, "酷狗热搜") { root ->
            val info = root["data"]?.jsonObject?.get("info") as? JsonArray
                ?: return@parseJsonObject emptyList()
            val items = info.mapNotNull { el ->
                val kw = (el as? JsonObject)?.get("keyword")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (kw.isEmpty()) null else SearchHotKeyword(keyword = kw)
            }
            dedupeHotKeywords(items, maxCount)
        }
    }

    /**
     * 解析酷狗搜索联想响应（`data[].RecordDatas[].HintInfo`）。
     */
    fun parseKgSuggestions(body: String, query: String, maxCount: Int = 8): AppResult<List<String>> {
        return parseJsonObject(body, "酷狗联想") { root ->
            val groups = root["data"] as? JsonArray ?: return@parseJsonObject emptyList()
            val raw = mutableListOf<String>()
            groups.forEach { groupEl ->
                val records = (groupEl as? JsonObject)?.get("RecordDatas") as? JsonArray ?: return@forEach
                records.forEach { rec ->
                    val hint = (rec as? JsonObject)?.get("HintInfo")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    if (hint.isNotEmpty()) raw.add(hint)
                }
            }
            cleanSuggestions(raw, query, maxCount)
        }
    }

    /**
     * 将多平台热搜按轮询交错合并去重，并为前两位默认补充「热」角标。
     */
    fun mergeHotKeywords(
        platformLists: List<List<SearchHotKeyword>>,
        maxCount: Int = 12
    ): List<SearchHotKeyword> {
        val merged = mutableListOf<SearchHotKeyword>()
        val seen = HashSet<String>()
        val maxLen = platformLists.maxOfOrNull { it.size } ?: 0
        for (index in 0 until maxLen) {
            for (list in platformLists) {
                val item = list.getOrNull(index) ?: continue
                val key = item.keyword.trim().lowercase()
                if (key.isEmpty() || !seen.add(key)) continue
                merged.add(item.copy(keyword = item.keyword.trim()))
                if (merged.size >= maxCount) break
            }
            if (merged.size >= maxCount) break
        }
        return merged.mapIndexed { idx, item ->
            if (idx < 2 && item.badge == null) item.copy(badge = "热") else item
        }
    }

    /**
     * 合并多平台联想词：去重、排除与原输入完全一致的词，并将前缀命中的条目优先排前。
     */
    fun mergeSuggestions(
        platformLists: List<List<String>>,
        query: String,
        maxCount: Int = 8
    ): List<String> {
        val interleaved = mutableListOf<String>()
        val maxLen = platformLists.maxOfOrNull { it.size } ?: 0
        for (index in 0 until maxLen) {
            for (list in platformLists) {
                val item = list.getOrNull(index) ?: continue
                interleaved.add(item)
            }
        }
        return cleanSuggestions(interleaved, query, maxCount)
    }

    private fun dedupeHotKeywords(
        items: List<SearchHotKeyword>,
        maxCount: Int
    ): List<SearchHotKeyword> {
        val seen = HashSet<String>()
        val result = mutableListOf<SearchHotKeyword>()
        for (item in items) {
            val cleaned = item.keyword.trim()
            if (cleaned.isEmpty()) continue
            if (!seen.add(cleaned.lowercase())) continue
            result.add(item.copy(keyword = cleaned))
            if (result.size >= maxCount) break
        }
        return result.mapIndexed { idx, item ->
            if (idx < 2 && item.badge == null) item.copy(badge = "热") else item
        }
    }

    private fun cleanSuggestions(
        raw: List<String>,
        query: String,
        maxCount: Int
    ): List<String> {
        val normalizedQuery = query.trim().lowercase()
        val seen = HashSet<String>()
        val deduped = mutableListOf<String>()
        for (candidate in raw) {
            val cleaned = candidate.trim().replace(Regex("\\s+"), " ")
            if (cleaned.isEmpty()) continue
            val lower = cleaned.lowercase()
            if (lower == normalizedQuery) continue
            if (!seen.add(lower)) continue
            deduped.add(cleaned)
        }
        if (normalizedQuery.isEmpty()) return deduped.take(maxCount)
        val (startsWith, others) = deduped.partition { it.lowercase().startsWith(normalizedQuery) }
        return (startsWith + others).take(maxCount)
    }

    private fun <T> parseJsonObject(
        body: String,
        label: String,
        block: (JsonObject) -> T
    ): AppResult<T> {
        return try {
            val trimmed = body.trim()
            if (trimmed.isEmpty()) {
                return AppResult.Failure(AppError.ParseError("$label 响应为空"))
            }
            val root = json.parseToJsonElement(trimmed).jsonObject
            AppResult.Success(block(root))
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("$label 解析失败：${e.message}", e))
        }
    }
}
