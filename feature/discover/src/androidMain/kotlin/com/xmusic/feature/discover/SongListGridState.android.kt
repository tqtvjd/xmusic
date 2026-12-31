package com.xmusic.feature.discover

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp

/** 在视口后方保留约两行双列卡片，快速反向时复用组合与封面，前方仅预取临近行。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
actual fun rememberSongListGridState(): LazyGridState {
    val window = remember { LazyLayoutCacheWindow(ahead = 240.dp, behind = 520.dp) }
    return rememberLazyGridState(cacheWindow = window)
}
