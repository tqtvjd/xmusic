package com.xmusic.core.script

import com.xmusic.core.model.ScriptMeta

/**
 * 解析 LX 自定义音源脚本头部 JSDoc 注释中的元信息。
 */
object LxScriptMetaParser {

    private val tagRegex = Regex("""@(\w+)\s+([^\r\n*]+)""")

    fun parse(
        rawScript: String,
        scriptId: String = "default",
        defaultName: String = "未命名音源"
    ): ScriptMeta {
        val header = extractHeaderComment(rawScript)
        val tags = mutableMapOf<String, String>()
        if (header != null) {
            tagRegex.findAll(header).forEach { match ->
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
        val start = rawScript.indexOf("/*")
        if (start < 0) return null
        val end = rawScript.indexOf("*/", start + 2)
        if (end < 0) return null
        return rawScript.substring(start + 2, end)
    }
}
