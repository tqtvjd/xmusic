package com.xmusic.feature.search

import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.FilledTonalButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.component.XMusicEmptyState
import com.xmusic.core.designsystem.component.XMusicRequestErrorState
import com.xmusic.core.designsystem.component.XMusicPlatformPopupGrid
import com.xmusic.core.designsystem.component.XMusicTrackRow
import com.xmusic.core.designsystem.component.TrackRowPlayback
import com.xmusic.core.designsystem.component.XMusicTrackSkeletonList
import com.xmusic.core.designsystem.theme.XMusicShadows
import com.xmusic.core.designsystem.theme.XMusicSpacing
import com.xmusic.core.designsystem.theme.localizedName
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track

/**
 * 音乐搜索页，输入框聚焦时以主题色描边标示搜索范围。
 */
@Composable
fun SearchScreen(
    state: SearchUiState,
    rowPlayback: TrackRowPlayback?,
    bottomContentPadding: Dp = 84.dp,
    onKeywordChange: (String) -> Unit,
    onSearchFocused: () -> Unit,
    onClearHistory: () -> Unit,
    onRemoveHistoryEntry: (SearchHistoryEntry) -> Unit,
    onSearchHistoryEntry: (SearchHistoryEntry) -> Unit,
    onSelectPlatform: (MusicPlatform?) -> Unit,
    onSearch: () -> Unit,
    onRetrySearch: () -> Unit,
    onLoadMore: () -> Unit,
    onTrackClick: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current
    val submit = {
        if (state.keyword.isNotBlank()) focusManager.clearFocus()
        onSearch()
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = XMusicSpacing.lg)
    ) {
        Text(
            text = "搜索",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 8.dp, bottom = 12.dp)
        )

        var inputFocused by remember { mutableStateOf(false) }
        val focusAlpha by animateFloatAsState(
            targetValue = if (inputFocused) 1f else 0f,
            animationSpec = tween(160),
            label = "搜索框焦点描边"
        )
        var platformMenuExpanded by remember { mutableStateOf(false) }
        val transitionState = remember { MutableTransitionState(false) }
        transitionState.targetState = platformMenuExpanded
        val chevronRotation by animateFloatAsState(
            targetValue = if (platformMenuExpanded) 180f else 0f,
            animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
            label = "searchPlatformChevron"
        )
        val density = LocalDensity.current
        var searchWidthPx by remember { mutableIntStateOf(0) }
        val popupOffsetY = with(density) { 42.dp.roundToPx() }
        val popupInsetPx = with(density) { (XMusicSpacing.lg + 6.dp).roundToPx() }
        // Popup 窗口按内容裁切，内容里要留出阴影空间；锚点偏移回补同样的距离，卡片位置保持不变
        val shadowRoomPx = with(density) { XMusicShadows.room.roundToPx() }
        val selectedLabel = state.selectedPlatform?.localizedName()?.removeSuffix("音乐") ?: "聚合"
        val popupItems: List<Pair<MusicPlatform?, String>> = buildList {
            add(null to "聚合搜索")
            state.availablePlatforms.forEach { platform ->
                add(platform to platform.localizedName())
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .onSizeChanged { searchWidthPx = it.width }
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surface)
                .border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = focusAlpha), CircleShape)
                .padding(start = 6.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                Row(
                    modifier = Modifier
                        .height(34.dp)
                        .clip(CircleShape)
                        .clickable { platformMenuExpanded = !platformMenuExpanded }
                        .padding(start = 10.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = selectedLabel,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Icon(
                        imageVector = XMusicIcons.KeyboardArrowDown,
                        contentDescription = "切换搜索平台",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(14.dp)
                            .graphicsLayer { rotationZ = chevronRotation }
                    )
                }

                if (transitionState.currentState || transitionState.targetState) {
                    Popup(
                        alignment = Alignment.TopStart,
                        // 补偿入口内边距和阴影留白，卡片两端与搜索框对齐。
                        offset = IntOffset(-popupInsetPx, popupOffsetY - shadowRoomPx),
                        onDismissRequest = { platformMenuExpanded = false },
                        properties = PopupProperties(focusable = true)
                    ) {
                        Box(modifier = Modifier.padding(horizontal = XMusicSpacing.lg, vertical = XMusicShadows.room)) {
                            androidx.compose.animation.AnimatedVisibility(
                                visibleState = transitionState,
                                enter = fadeIn(tween(140)) + scaleIn(
                                    initialScale = 0.72f,
                                    transformOrigin = TransformOrigin(0.10f, 0f),
                                    animationSpec = spring(
                                        dampingRatio = 0.68f,
                                        stiffness = 520f
                                    )
                                ),
                                exit = fadeOut(tween(140)) + scaleOut(
                                    targetScale = 0.72f,
                                    transformOrigin = TransformOrigin(0.10f, 0f),
                                    animationSpec = tween(160, easing = FastOutLinearInEasing)
                                )
                            ) {
                                XMusicPlatformPopupGrid(
                                    title = "选择搜索平台",
                                    items = popupItems,
                                    selectedId = state.selectedPlatform,
                                    caretAlignment = Alignment.Start,
                                    caretOffset = 29.dp,
                                    onSelect = { platform ->
                                        platformMenuExpanded = false
                                        onSelectPlatform(platform)
                                    },
                                    modifier = Modifier.width(with(density) { searchWidthPx.toDp() })
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (state.keyword.isEmpty()) {
                    Text(
                        text = "搜索歌曲、歌手或专辑",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                BasicTextField(
                    value = state.keyword,
                    onValueChange = onKeywordChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { submit() }),
                    modifier = Modifier.fillMaxWidth().onFocusChanged {
                        inputFocused = it.isFocused
                        if (it.isFocused) onSearchFocused()
                    }
                )
            }
            if (state.keyword.isNotEmpty()) {
                Spacer(modifier = Modifier.width(8.dp))
                IconButton(
                    onClick = { onKeywordChange("") },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        imageVector = XMusicIcons.Close,
                        contentDescription = "清空关键词",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            IconButton(
                onClick = submit,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = XMusicIcons.Search,
                    contentDescription = "搜索",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        state.keywordError?.let { message ->
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 8.dp)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        when {
            state.showHistory && state.history.isNotEmpty() -> {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = bottomContentPadding)
                ) {
                    item(key = "history_header") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "搜索历史",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            FilledTonalButton(onClick = onClearHistory) { Text("清除") }
                        }
                    }
                    itemsIndexed(state.history) { _, entry ->
                        val platform = entry.platform?.localizedName() ?: "聚合搜索"
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Row(
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                    .clickable(role = Role.Button) {
                                        focusManager.clearFocus()
                                        onSearchHistoryEntry(entry)
                                    }
                                    .padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = XMusicIcons.History,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = entry.keyword,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(platform, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { onRemoveHistoryEntry(entry) }) {
                                Icon(
                                    XMusicIcons.Close,
                                    contentDescription = "删除搜索记录 ${entry.keyword}（$platform）",
                                    modifier = Modifier.size(17.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
            state.showHistory -> {
                XMusicEmptyState(
                    icon = XMusicIcons.Search,
                    title = "探索想听的音乐",
                    description = "输入歌名、歌手或专辑名，选择平台后点击搜索"
                )
            }
            state.isLoading -> {
                XMusicTrackSkeletonList(count = 6)
            }
            state.errorMessage != null -> {
                XMusicRequestErrorState(title = "搜索请求失败", onRetry = onRetrySearch)
            }
            state.tracks.isEmpty() -> {
                XMusicEmptyState(
                    icon = XMusicIcons.Search,
                    title = "未找到相关结果",
                    description = "试试其他关键词或切换搜索平台。"
                )
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = bottomContentPadding),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    itemsIndexed(
                        items = state.tracks,
                        key = { idx, t -> "${t.platform.id}_${t.id}_$idx" }
                    ) { _, track ->
                        XMusicTrackRow(
                            track = track,
                            showCover = true,
                            playback = rowPlayback,
                            onClick = { onTrackClick(track) },
                            onAddToQueue = { onAddToQueue(track) }
                        )
                    }

                    if (state.hasMore) {
                        item(key = "load_more") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (state.isLoadingMore) {
                                    CircularProgressIndicator(modifier = Modifier.size(22.dp))
                                } else {
                                    OutlinedButton(
                                        onClick = onLoadMore,
                                        shape = CircleShape
                                    ) {
                                        Text(if (state.loadMoreError != null) "重试加载更多" else "加载更多")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
