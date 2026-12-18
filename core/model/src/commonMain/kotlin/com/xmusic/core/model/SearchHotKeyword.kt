package com.xmusic.core.model

/**
 * 热门搜索词条。
 *
 * @property keyword 搜索关键词
 * @property badge 可选角标（如「热」「新」），为空时不展示角标
 */
data class SearchHotKeyword(
    val keyword: String,
    val badge: String? = null
)
