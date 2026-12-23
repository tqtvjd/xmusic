package com.xmusic.feature.settings

import kotlin.test.Test
import kotlin.test.assertEquals

class UpdateChangelogParserTest {

    @Test
    fun 空文本或纯符号行回退为暂无更新说明() {
        assertEquals(
            listOf(UpdateChangelogEntry("暂无更新说明", isBullet = false)),
            parseUpdateChangelogLines("   \r\n\t  ")
        )
        assertEquals(
            listOf(UpdateChangelogEntry("暂无更新说明", isBullet = false)),
            parseUpdateChangelogLines("•\n-   \n*")
        )
    }

    @Test
    fun 剥离常见圆点与列表前缀并保留普通段落() {
        val raw = """
            • 发现与全局搜索改版：底栏精简为三栏。
            •无空格圆点也能正常剥离
            - 修复跨模式切换后的上一首回退异常
            * 新增两条加速线路
            · 兼容间隔号前缀
            -10dB 均衡器默认值不误切为列表
            普通版本说明段落
        """.trimIndent()

        assertEquals(
            listOf(
                UpdateChangelogEntry("发现与全局搜索改版：底栏精简为三栏。", isBullet = true),
                UpdateChangelogEntry("无空格圆点也能正常剥离", isBullet = true),
                UpdateChangelogEntry("修复跨模式切换后的上一首回退异常", isBullet = true),
                UpdateChangelogEntry("新增两条加速线路", isBullet = true),
                UpdateChangelogEntry("兼容间隔号前缀", isBullet = true),
                UpdateChangelogEntry("-10dB 均衡器默认值不误切为列表", isBullet = false),
                UpdateChangelogEntry("普通版本说明段落", isBullet = false)
            ),
            parseUpdateChangelogLines(raw)
        )
    }
}
