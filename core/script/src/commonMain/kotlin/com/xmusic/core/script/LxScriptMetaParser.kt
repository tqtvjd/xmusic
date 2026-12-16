package com.xmusic.core.script

import com.xmusic.core.model.ScriptMeta

/**
 * 解析 LX 自定义音源脚本头部 JSDoc 注释中的元信息。
 */
object LxScriptMetaParser {

    private val tagRegex = Regex("""^\s*\*?\s*@(\w+)\s+(.+)$""")

    fun parse(
        rawScript: String,
        scriptId: String = "default",
        defaultName: String = "未命名音源"
    ): ScriptMeta {
        val header = extractHeaderComment(rawScript)
        val tags = mutableMapOf<String, String>()
        if (header != null) {
            header.lineSequence().forEach { line ->
                val match = tagRegex.find(line) ?: return@forEach
                val key = match.groupValues[1].trim().lowercase()
                val value = match.groupValues[2].trim()
                if (key.isNotEmpty() && value.isNotEmpty() && !tags.containsKey(key)) {
                    tags[key] = value
                }
            }
        }
        return ScriptMeta(
            id = scriptId,
            name = tags["name"] ?: defaultName,
            description = tags["description"] ?: "",
            version = tags["version"] ?: "",
            author = tags["author"] ?: "",
            homepage = tags["homepage"] ?: "",
            rawScript = rawScript
        )
    }

    private fun extractHeaderComment(rawScript: String): String? {
        val trimmed = rawScript.trimStart('\uFEFF', ' ', '\t', '\r', '\n')
        if (!trimmed.startsWith("/*")) return null
        val end = trimmed.indexOf("*/", startIndex = 2)
        if (end < 0) return null
        return trimmed.substring(2, end)
    }
}
