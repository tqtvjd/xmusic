package com.xmusic.core.source

import com.xmusic.core.model.Track

/**
 * 分页搜索结果模型。
 */
data class SearchResult(
    val tracks: List<Track>,
    val total: Int,
    val page: Int,
    val pageSize: Int,
    val hasMore: Boolean
)
