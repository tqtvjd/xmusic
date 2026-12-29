package com.xmusic.feature.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import com.xmusic.core.designsystem.component.XMusicEmptyState
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.theme.LocalFestivalSkin
import com.xmusic.core.designsystem.theme.XMusicSpacing
import com.xmusic.core.model.CommentItem
import com.xmusic.core.model.CommentSort

private val AVATAR_COLORS = listOf(
    Color(0xFFE05A47),
    Color(0xFF3B82F6),
    Color(0xFF10B981),
    Color(0xFF8B5CF6),
    Color(0xFFF59E0B),
    Color(0xFFEC4899)
)

private val REPLY_SHAPE_SINGLE = RoundedCornerShape(10.dp)
private val REPLY_SHAPE_TOP = RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp)
private val REPLY_SHAPE_BOTTOM = RoundedCornerShape(bottomStart = 10.dp, bottomEnd = 10.dp)
private val REPLY_SHAPE_MIDDLE = RoundedCornerShape(0.dp)

private class ThumbMetaHolder(
    var coordinates: LayoutCoordinates? = null,
    var intrinsicSize: Size? = null,
    var memoryCacheKey: String? = null
)

/**
 * 歌曲公开评论底部弹窗（76% 高度 + 热门/最新懒加载双 Tab + 预展平高性能多层盖楼）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommentBottomSheet(
    state: CommentSheetUiState,
    showOriginalPlatformName: Boolean,
    onDismiss: () -> Unit,
    onSelectSort: (CommentSort) -> Unit,
    onSyncCurrentTrack: () -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onToggleRepliesExpanded: (String) -> Unit,
    onCollapseReplies: (String) -> Unit = {},
    onShowMessage: (String) -> Unit = {}
) {
    val track = state.lockedTrack ?: return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val skin = LocalFestivalSkin.current
    val clipboard = LocalClipboardManager.current
    val sheetBg = MaterialTheme.colorScheme.surface
    val tab = state.currentTab
    val hotListState = remember(track.platform, track.id) { androidx.compose.foundation.lazy.LazyListState() }
    val newListState = remember(track.platform, track.id) { androidx.compose.foundation.lazy.LazyListState() }
    val activeListState = if (state.activeSort == CommentSort.HOT) hotListState else newListState
    val boundsResolver = rememberPhotoBoundsResolver()
    var previewTarget by remember(track.platform, track.id) { mutableStateOf<PhotoPreviewTarget?>(null) }

    val copyComment = remember(clipboard, onShowMessage) {
        { content: String ->
            if (content.isNotBlank()) {
                clipboard.setText(AnnotatedString(content))
                onShowMessage("已复制评论内容")
            }
        }
    }
    val openPhotoPreview = remember(track.platform, track.id) {
        { target: PhotoPreviewTarget -> previewTarget = target }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = sheetBg,
        tonalElevation = 0.dp,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = {
            BottomSheetDefaults.DragHandle(
                color = skin?.colorOrNull("player.accent") ?: MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.76f)
                .padding(horizontal = XMusicSpacing.lg)
        ) {
            // 1. 头部：歌名 + 平台徽章 + 关闭
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = track.name,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = track.platform.resolveDisplayName(showOriginalPlatformName),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = buildString {
                            append(track.artist)
                            if (track.album.isNotBlank()) {
                                append(" · ")
                                append(track.album)
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = XMusicIcons.Close,
                        contentDescription = "关闭评论"
                    )
                }
            }

            // 2. 切歌防打断提示条
            if (state.hasTrackChanged) {
                val playing = state.currentPlayingTrack
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "当前已切换播放：${playing?.name.orEmpty()}",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable(role = Role.Button, onClick = onSyncCurrentTrack)
                        ) {
                            Text(
                                text = "切换评论",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            // 3. 热门 / 最新 Tab + 刷新按钮
            if (state.isSupported) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CommentTabChip(
                            label = formatTabLabel("热门评论", state.hotTab.totalCount),
                            selected = state.activeSort == CommentSort.HOT,
                            onClick = { onSelectSort(CommentSort.HOT) }
                        )
                        CommentTabChip(
                            label = formatTabLabel("最新评论", state.newTab.totalCount),
                            selected = state.activeSort == CommentSort.NEW,
                            onClick = { onSelectSort(CommentSort.NEW) }
                        )
                    }
                    IconButton(
                        onClick = onRefresh,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = XMusicIcons.Refresh,
                            contentDescription = "刷新评论",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                HorizontalDivider(
                    modifier = Modifier.padding(top = 8.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )
            }

            // 4. 内容区
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                when {
                    !state.isSupported -> {
                        XMusicEmptyState(
                            icon = XMusicIcons.MusicNote,
                            title = "当前曲目暂不支持查看评论",
                            description = "本地音频或暂未开放公开评论接口的平台不支持评论展示。",
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                    tab.isLoading && tab.displayRows.isEmpty() -> {
                        CommentLoadingSkeleton()
                    }
                    tab.errorMessage != null && tab.displayRows.isEmpty() -> {
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "评论加载失败",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = tab.errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(onClick = onRefresh) {
                                Text("重新加载")
                            }
                        }
                    }
                    tab.displayRows.isEmpty() -> {
                        XMusicEmptyState(
                            icon = XMusicIcons.Comment,
                            title = "暂无公开评论",
                            description = "这首歌曲还没有可展示的公开评论内容。",
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                    else -> {
                        val latestTab by rememberUpdatedState(tab)
                        val latestOnLoadMore by rememberUpdatedState(onLoadMore)
                        LaunchedEffect(
                            activeListState,
                            state.activeSort,
                            track.platform,
                            track.id
                        ) {
                            snapshotFlow {
                                val info = activeListState.layoutInfo
                                val total = info.totalItemsCount
                                val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
                                val nearEnd = total > 1 && lastVisible >= total - 2
                                Triple(nearEnd, total, lastVisible)
                            }.collect { (nearEnd, _, _) ->
                                val t = latestTab
                                if (nearEnd && t.hasMore && !t.isLoading && !t.isLoadingMore && t.errorMessage == null) {
                                    latestOnLoadMore()
                                }
                            }
                        }

                        LazyColumn(
                            state = activeListState,
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp)
                        ) {
                            items(
                                items = tab.displayRows,
                                key = { it.rowKey },
                                contentType = { it.contentType }
                            ) { row ->
                                when (row) {
                                    is CommentDisplayRow.RootRow -> {
                                        CommentRootItemRow(
                                            item = row.item,
                                            hasReplies = row.hasReplies,
                                            boundsResolver = boundsResolver,
                                            onCopy = copyComment,
                                            onPreviewPhoto = openPhotoPreview
                                        )
                                    }
                                    is CommentDisplayRow.ReplyFloorRow -> {
                                        CommentReplyFloorItemRow(
                                            row = row,
                                            boundsResolver = boundsResolver,
                                            onCopy = copyComment,
                                            onPreviewPhoto = openPhotoPreview
                                        )
                                    }
                                    is CommentDisplayRow.ReplyToggleRow -> {
                                        CommentReplyToggleItemRow(
                                            row = row,
                                            onToggle = onToggleRepliesExpanded,
                                            onCollapse = onCollapseReplies
                                        )
                                    }
                                }
                            }

                            item(key = "comment_footer", contentType = 3) {
                                CommentListFooter(
                                    hasMore = tab.hasMore,
                                    isLoadingMore = tab.isLoadingMore,
                                    errorMessage = tab.errorMessage,
                                    onLoadMore = onLoadMore,
                                    onRefresh = onRefresh
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    CommentPhotoPreviewDialog(
        target = previewTarget,
        onDismiss = { previewTarget = null }
    )
}

@Composable
private fun CommentTabChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    val fg = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    val borderColor = if (selected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = bg,
        modifier = Modifier
            .defaultMinSize(minHeight = 32.dp)
            .border(1.dp, borderColor, RoundedCornerShape(999.dp))
            .clip(RoundedCornerShape(999.dp))
            .clickable(role = Role.Tab, onClick = onClick)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = fg
            )
        }
    }
}

@Composable
private fun CommentRootItemRow(
    item: CommentItem,
    hasReplies: Boolean,
    boundsResolver: PhotoBoundsResolver,
    onCopy: (String) -> Unit,
    onPreviewPhoto: (PhotoPreviewTarget) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = if (hasReplies) 6.dp else 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CommentAvatar(
                userName = item.userName,
                avatarUrl = item.avatarUrl,
                size = 34.dp,
                fontSizeSp = 13
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = item.userName,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val meta = buildMetaLine(item.timeText, item.location)
                        if (meta.isNotEmpty()) {
                            Text(
                                text = meta,
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                            )
                        }
                    }
                    CommentLikesBadge(item.likedCount)
                }

                if (item.content.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = item.content,
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onCopy(item.content) }
                            .padding(vertical = 2.dp)
                    )
                }
                if (item.images.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(7.dp))
                    CommentImageStrip(
                        images = item.images,
                        isReply = false,
                        boundsResolver = boundsResolver,
                        onPreviewPhoto = onPreviewPhoto
                    )
                }
            }
        }
        if (!hasReplies) {
            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.14f)
            )
        }
    }
}

@Composable
private fun CommentReplyFloorItemRow(
    row: CommentDisplayRow.ReplyFloorRow,
    boundsResolver: PhotoBoundsResolver,
    onCopy: (String) -> Unit,
    onPreviewPhoto: (PhotoPreviewTarget) -> Unit
) {
    val item = row.item
    val primary = MaterialTheme.colorScheme.primary
    val cardBg = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.035f)

    val topShape = when {
        row.isFirstInRoot && row.isLastInRoot -> REPLY_SHAPE_SINGLE
        row.isFirstInRoot -> REPLY_SHAPE_TOP
        row.isLastInRoot -> REPLY_SHAPE_BOTTOM
        else -> REPLY_SHAPE_MIDDLE
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 44.dp)
            .clip(topShape)
            .background(cardBg)
            .drawBehind {
                drawLine(
                    color = primary.copy(alpha = 0.42f),
                    start = Offset(1.25.dp.toPx(), 0f),
                    end = Offset(1.25.dp.toPx(), size.height),
                    strokeWidth = 2.5.dp.toPx()
                )
            }
            .padding(
                start = 10.dp,
                end = 10.dp,
                top = if (row.isFirstInRoot) 9.dp else 6.dp,
                bottom = if (row.isLastInRoot) 9.dp else 4.dp
            )
    ) {
        if (!row.isFirstInRoot) {
            HorizontalDivider(
                modifier = Modifier.padding(bottom = 6.dp),
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.12f)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f).padding(end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                CommentAvatar(
                    userName = item.userName,
                    avatarUrl = item.avatarUrl,
                    size = 18.dp,
                    fontSizeSp = 9
                )
                Text(
                    text = item.userName,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (row.isOp) {
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "楼主",
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }
            }
            CommentLikesBadge(item.likedCount, compact = true)
        }

        if (item.content.isNotBlank() || !item.replyToUser.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            val annotatedText = remember(item.replyToUser, item.content, primary) {
                buildAnnotatedString {
                    if (!item.replyToUser.isNullOrBlank()) {
                        withStyle(SpanStyle(color = primary, fontWeight = FontWeight.Medium)) {
                            append("回复 @${item.replyToUser} ")
                        }
                    }
                    append(item.content)
                }
            }
            Text(
                text = annotatedText,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(4.dp))
                    .then(
                        if (item.content.isNotBlank()) {
                            Modifier.clickable { onCopy(item.content) }
                        } else {
                            Modifier
                        }
                    )
            )
        }
        if (item.images.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            CommentImageStrip(
                images = item.images,
                isReply = true,
                boundsResolver = boundsResolver,
                onPreviewPhoto = onPreviewPhoto
            )
        }
        val meta = buildMetaLine(item.timeText, item.location)
        if (meta.isNotEmpty()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = meta,
                fontSize = 9.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
            )
        }
    }
    if (row.isLastInRoot) {
        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.14f)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CommentImageStrip(
    images: List<String>,
    isReply: Boolean,
    boundsResolver: PhotoBoundsResolver,
    onPreviewPhoto: (PhotoPreviewTarget) -> Unit
) {
    if (images.size == 1) {
        CommentThumbTile(
            url = images[0],
            index = 0,
            isReply = isReply,
            boundsResolver = boundsResolver,
            onPreviewPhoto = onPreviewPhoto
        )
    } else {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            images.forEachIndexed { idx, url ->
                CommentThumbTile(
                    url = url,
                    index = idx,
                    isReply = isReply,
                    boundsResolver = boundsResolver,
                    onPreviewPhoto = onPreviewPhoto
                )
            }
        }
    }
}

@Composable
private fun CommentThumbTile(
    url: String,
    index: Int,
    isReply: Boolean,
    boundsResolver: PhotoBoundsResolver,
    onPreviewPhoto: (PhotoPreviewTarget) -> Unit
) {
    val context = LocalPlatformContext.current
    val thumbSize = if (isReply) 84.dp else 112.dp
    val corner = if (isReply) 8.dp else 10.dp
    val holder = remember(url) { ThumbMetaHolder() }
    val request = remember(context, url) {
        ImageRequest.Builder(context)
            .data(url)
            .size(256)
            .build()
    }
    Box(
        modifier = Modifier
            .size(thumbSize)
            .onGloballyPositioned { holder.coordinates = it }
            .clip(RoundedCornerShape(corner))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(role = Role.Image) {
                onPreviewPhoto(
                    PhotoPreviewTarget(
                        imageUrl = url,
                        contentDescription = "评论附图 ${index + 1}",
                        sourceBoundsOnScreen = boundsResolver.resolveScreenBounds(holder.coordinates),
                        sourceIntrinsicSize = holder.intrinsicSize,
                        sourceCornerRadius = corner,
                        placeholderMemoryCacheKey = holder.memoryCacheKey
                    )
                )
            }
    ) {
        AsyncImage(
            model = request,
            contentDescription = "评论附图 ${index + 1}",
            contentScale = ContentScale.Crop,
            onSuccess = { state ->
                val s = state.painter.intrinsicSize
                if (s.width > 1f && s.height > 1f) {
                    holder.intrinsicSize = s
                }
                holder.memoryCacheKey = state.result.memoryCacheKey?.key
            },
            modifier = Modifier.matchParentSize()
        )
    }
}

@Composable
private fun CommentReplyToggleItemRow(
    row: CommentDisplayRow.ReplyToggleRow,
    onToggle: (String) -> Unit,
    onCollapse: (String) -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    val cardBg = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.035f)
    val showDualActions = !row.isLoading && row.isExpanded && (row.canLoadMoreRemote || row.errorMessage != null)
    val toggleShape = if (row.hasVisibleFloors) REPLY_SHAPE_BOTTOM else REPLY_SHAPE_SINGLE
    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 44.dp)
                .clip(toggleShape)
                .background(cardBg)
                .drawBehind {
                    drawLine(
                        color = primary.copy(alpha = 0.42f),
                        start = Offset(1.25.dp.toPx(), 0f),
                        end = Offset(1.25.dp.toPx(), size.height),
                        strokeWidth = 2.5.dp.toPx()
                    )
                }
                .then(
                    if (!showDualActions) {
                        Modifier
                            .clickable(role = Role.Button, enabled = !row.isLoading) { onToggle(row.rootId) }
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    } else {
                        Modifier.padding(horizontal = 10.dp)
                    }
                )
        ) {
            when {
                row.isLoading -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(13.dp),
                            strokeWidth = 1.8.dp,
                            color = primary
                        )
                        Text(
                            text = "正在加载回复…",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                showDualActions -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val actionLabel = if (row.errorMessage != null) {
                            "加载回复失败，点击重试"
                        } else {
                            "查看更多回复"
                        }
                        Text(
                            text = actionLabel,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (row.errorMessage != null) MaterialTheme.colorScheme.error else primary,
                            modifier = Modifier
                                .weight(1f)
                                .clickable(role = Role.Button) { onToggle(row.rootId) }
                                .padding(vertical = 8.dp)
                        )
                        Text(
                            text = "收起",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable(role = Role.Button) { onCollapse(row.rootId) }
                                .padding(horizontal = 8.dp, vertical = 8.dp)
                        )
                    }
                }
                row.errorMessage != null -> {
                    Text(
                        text = "加载回复失败，点击重试",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                row.canLoadMoreRemote -> {
                    Text(
                        text = if (row.hiddenCount > 0) "展开其余 ${row.hiddenCount} 条回复" else "查看更多回复",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = primary
                    )
                }
                row.isExpanded -> {
                    Text(
                        text = "收起回复",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = primary
                    )
                }
                else -> {
                    Text(
                        text = "展开其余 ${row.hiddenCount} 条回复",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = primary
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.14f)
        )
    }
}

@Composable
private fun CommentAvatar(
    userName: String,
    avatarUrl: String?,
    size: Dp,
    fontSizeSp: Int
) {
    var loadFailed by remember(avatarUrl) { mutableStateOf(false) }
    var loadSucceeded by remember(avatarUrl) { mutableStateOf(false) }
    val bg = remember(userName) {
        AVATAR_COLORS[(userName.hashCode() and 0x7FFFFFFF) % AVATAR_COLORS.size]
    }
    val initial = remember(userName) {
        userName.trim().take(1).uppercase().ifEmpty { "?" }
    }
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(bg),
        contentAlignment = Alignment.Center
    ) {
        if (!loadSucceeded || loadFailed) {
            Text(
                text = initial,
                fontSize = fontSizeSp.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }
        if (!avatarUrl.isNullOrBlank() && !loadFailed) {
            AsyncImage(
                model = avatarUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onSuccess = { loadSucceeded = true },
                onError = { loadFailed = true },
                modifier = Modifier.matchParentSize()
            )
        }
    }
}

@Composable
private fun CommentLikesBadge(
    likedCount: Int?,
    compact: Boolean = false
) {
    val label = formatLikesCount(likedCount)
    if (label.isEmpty()) return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(
            imageVector = XMusicIcons.ThumbUpOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(if (compact) 11.dp else 13.dp)
        )
        Text(
            text = label,
            fontSize = if (compact) 10.5.sp else 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun CommentListFooter(
    hasMore: Boolean,
    isLoadingMore: Boolean,
    errorMessage: String?,
    onLoadMore: () -> Unit,
    onRefresh: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        when {
            isLoadingMore -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp
                    )
                    Text(
                        text = "正在加载更多评论…",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            errorMessage != null -> {
                OutlinedButton(
                    onClick = if (hasMore) onLoadMore else onRefresh,
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = if (hasMore) "加载失败，点击重试" else "刷新失败，点击重试",
                        fontSize = 12.sp
                    )
                }
            }
            hasMore -> {
                Text(
                    text = "上滑自动加载更多…",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clickable(role = Role.Button, onClick = onLoadMore)
                )
            }
            else -> {
                Text(
                    text = "已显示全部评论（仅只读展示）",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun CommentLoadingSkeleton() {
    val boneColor = MaterialTheme.colorScheme.surfaceContainerHigh
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        repeat(4) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(boneColor)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.35f)
                            .height(12.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(boneColor)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.92f)
                            .height(14.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(boneColor)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.70f)
                            .height(14.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(boneColor)
                    )
                }
            }
        }
    }
}

private fun formatTabLabel(base: String, total: Int?): String {
    if (total == null) return base
    return "$base ($total)"
}

private fun buildMetaLine(timeText: String, location: String?): String = buildString {
    if (timeText.isNotBlank()) append(timeText)
    if (!location.isNullOrBlank()) {
        if (isNotEmpty()) append(" · ")
        append(location)
    }
}

private fun formatLikesCount(count: Int?): String {
    if (count == null || count <= 0) return ""
    return if (count >= 10_000) {
        val w = ((count.toLong() + 500L) / 1000L) / 10.0
        val text = w.toString().removeSuffix(".0")
        "${text}w"
    } else {
        count.toString()
    }
}
