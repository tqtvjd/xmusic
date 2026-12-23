package com.xmusic.feature.settings

/**
 * 升级弹窗更新日志条目模型。
 *
 * @property text 去除列表前缀后的展示正文。
 * @property isBullet 是否以圆点列表项形式悬挂缩进展示。
 */
data class UpdateChangelogEntry(
    val text: String,
    val isBullet: Boolean
)

/**
 * 将发版说明文本解析为结构化更新条目，便于升级弹窗按圆点悬挂缩进排版。
 *
 * 支持 `•`、`·` 以及后跟空白的 `-`、`*`、`–`、`—` 列表前缀；空文本回退为默认占位说明。
 */
fun parseUpdateChangelogLines(changelog: String): List<UpdateChangelogEntry> {
    if (changelog.isBlank()) {
        return listOf(UpdateChangelogEntry(text = "暂无更新说明", isBullet = false))
    }
    val entries = changelog
        .replace("\r\n", "\n")
        .replace('\r', '\n')
        .lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .mapNotNull { line -> parseSingleChangelogLine(line) }
        .toList()
    return entries.ifEmpty {
        listOf(UpdateChangelogEntry(text = "暂无更新说明", isBullet = false))
    }
}

private fun parseSingleChangelogLine(line: String): UpdateChangelogEntry? {
    val first = line.first()
    val bulletContent = when {
        first == '•' || first == '·' -> line.drop(1).trimStart()
        (first == '-' || first == '*' || first == '–' || first == '—') &&
            (line.length == 1 || line[1].isWhitespace()) -> line.drop(1).trimStart()
        else -> null
    }
    if (bulletContent != null) {
        return bulletContent.takeIf { it.isNotEmpty() }?.let {
            UpdateChangelogEntry(text = it, isBullet = true)
        }
    }
    return UpdateChangelogEntry(text = line, isBullet = false)
}
