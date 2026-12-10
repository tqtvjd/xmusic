package com.xmusic.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.designsystem.component.XMusicCoverImage
import com.xmusic.core.designsystem.component.XMusicEmptyState
import com.xmusic.core.designsystem.component.XMusicTrackRow
import com.xmusic.core.designsystem.theme.XMusicRadius
import com.xmusic.core.designsystem.theme.XMusicSpacing
import com.xmusic.core.model.FavoriteCategory
import com.xmusic.core.model.SongListItem
import com.xmusic.core.model.Track

/**
 * 「我的收藏」全屏二级页面：支持自定义收藏分组切换、新建/重命名/删除分组、按分组播放与曲目分组管理。
 */
@Composable
fun FavoritesScreen(
    categories: List<FavoriteCategory>,
    favoriteSongLists: List<SongListItem> = emptyList(),
    currentPlayingTrackId: String?,
    bottomContentPadding: Dp = 84.dp,
    onBack: () -> Unit,
    onPlayAll: (List<Track>) -> Unit,
    onTrackClick: (Track, List<Track>) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onCreateCategory: (String) -> FavoriteCategory?,
    onRenameCategory: (String, String) -> Unit,
    onDeleteCategory: (String) -> Unit,
    onManageTrackCategories: (Track) -> Unit,
    onRemoveFromCategory: (Track, String) -> Unit,
    onOpenSongList: (SongListItem) -> Unit = {},
    onRemoveFavoriteSongList: (SongListItem) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showSongListTab by remember { mutableStateOf(false) }
    var selectedCategoryId by remember(categories) {
        mutableStateOf(
            categories.firstOrNull { it.id == FavoriteCategory.DEFAULT_ID }?.id
                ?: categories.firstOrNull()?.id
                ?: FavoriteCategory.DEFAULT_ID
        )
    }
    val activeCategory = categories.firstOrNull { it.id == selectedCategoryId }
        ?: categories.firstOrNull()
    val activeTracks = activeCategory?.tracks.orEmpty()

    var showCreateDialog by remember { mutableStateOf(false) }
    var createInput by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<FavoriteCategory?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<FavoriteCategory?>(null) }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .padding(horizontal = XMusicSpacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "返回我的"
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "返回我的",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                if (!showSongListTab && activeCategory != null && !activeCategory.isDefault) {
                    IconButton(
                        onClick = {
                            renameTarget = activeCategory
                            renameInput = activeCategory.name
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "重命名分组"
                        )
                    }
                    IconButton(onClick = { deleteTarget = activeCategory }) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "删除分组"
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = XMusicSpacing.lg,
                    end = XMusicSpacing.lg,
                    top = 4.dp,
                    bottom = bottomContentPadding
                ),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                item(key = "header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "我的收藏",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (!showSongListTab && activeTracks.isNotEmpty()) {
                            Button(
                                onClick = { onPlayAll(activeTracks) },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                                modifier = Modifier.height(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("播放全部", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                item(key = "type_switch") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CategoryChip(
                            label = "歌曲",
                            selected = !showSongListTab,
                            onClick = { showSongListTab = false }
                        )
                        CategoryChip(
                            label = "歌单 (${favoriteSongLists.size})",
                            selected = showSongListTab,
                            onClick = { showSongListTab = true }
                        )
                    }
                }

                if (showSongListTab) {
                    if (favoriteSongLists.isEmpty()) {
                        item(key = "empty_songlists") {
                            XMusicEmptyState(
                                icon = Icons.Rounded.LibraryMusic,
                                title = "暂无收藏歌单",
                                description = "进入任意歌单详情页点击右上角爱心即可收藏歌单"
                            )
                        }
                    } else {
                        itemsIndexed(
                            items = favoriteSongLists,
                            key = { idx, s -> "fav_pl_${s.platform.id}_${s.id}_$idx" }
                        ) { _, songList ->
                            FavoriteSongListRow(
                                item = songList,
                                onClick = { onOpenSongList(songList) },
                                onRemove = { onRemoveFavoriteSongList(songList) }
                            )
                        }
                    }
                } else {
                item(key = "category_chips") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(bottom = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        categories.forEach { category ->
                            val selected = category.id == activeCategory?.id
                            CategoryChip(
                                label = "${category.name} (${category.tracks.size})",
                                selected = selected,
                                onClick = { selectedCategoryId = category.id }
                            )
                        }
                        Row(
                            modifier = Modifier
                                .height(32.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .clickable {
                                    createInput = ""
                                    showCreateDialog = true
                                }
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = "新建",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                if (activeTracks.isEmpty()) {
                    item(key = "empty") {
                        XMusicEmptyState(
                            icon = Icons.Rounded.FavoriteBorder,
                            title = "该分组暂无歌曲",
                            description = "在全屏播放页单击爱心加入默认收藏，长按爱心可选择任意分组"
                        )
                    }
                } else {
                    itemsIndexed(
                        items = activeTracks,
                        key = { idx, t -> "${activeCategory?.id}_${t.platform.id}_${t.id}_$idx" }
                    ) { _, track ->
                        var menuExpanded by remember { mutableStateOf(false) }
                        XMusicTrackRow(
                            track = track,
                            showCover = true,
                            isPlaying = track.id == currentPlayingTrackId,
                            onClick = { onTrackClick(track, activeTracks) },
                            trailingContent = {
                                Box {
                                    IconButton(
                                        onClick = { menuExpanded = true },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.MoreVert,
                                            contentDescription = "更多操作",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = menuExpanded,
                                        onDismissRequest = { menuExpanded = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("加入播放队列") },
                                            onClick = {
                                                menuExpanded = false
                                                onAddToQueue(track)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("管理所属分组") },
                                            onClick = {
                                                menuExpanded = false
                                                onManageTrackCategories(track)
                                            }
                                        )
                                        if (activeCategory != null) {
                                            DropdownMenuItem(
                                                text = { Text("从当前分组移除") },
                                                onClick = {
                                                    menuExpanded = false
                                                    onRemoveFromCategory(track, activeCategory.id)
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        )
                    }
                }
                }
            }
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("新建收藏分组") },
            text = {
                OutlinedTextField(
                    value = createInput,
                    onValueChange = { createInput = it },
                    singleLine = true,
                    placeholder = { Text("输入分组名称，如：跑步歌单") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = createInput.isNotBlank(),
                    onClick = {
                        val created = onCreateCategory(createInput)
                        if (created != null) {
                            selectedCategoryId = created.id
                        }
                        showCreateDialog = false
                    }
                ) {
                    Text("创建")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text("取消")
                }
            }
        )
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("重命名分组") },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    singleLine = true,
                    placeholder = { Text("输入新的分组名称") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = renameInput.isNotBlank(),
                    onClick = {
                        onRenameCategory(target.id, renameInput)
                        renameTarget = null
                    }
                ) {
                    Text("保存")
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) {
                    Text("取消")
                }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除分组") },
            text = { Text("确定要删除「${target.name}」吗？该分组内的歌曲关联将被移除。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteCategory(target.id)
                        if (selectedCategoryId == target.id) {
                            selectedCategoryId = FavoriteCategory.DEFAULT_ID
                        }
                        deleteTarget = null
                    }
                ) {
                    Text("删除")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
private fun FavoriteSongListRow(
    item: SongListItem,
    onClick: () -> Unit,
    onRemove: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(XMusicRadius.sm))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        XMusicCoverImage(
            coverUrl = item.coverUrl,
            contentDescription = item.name,
            shape = RoundedCornerShape(XMusicRadius.sm),
            placeholderIconSize = 22.dp,
            borderWidth = 0.dp,
            modifier = Modifier.size(52.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.name,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(3.dp))
            val meta = listOfNotNull(
                item.platform.displayName,
                item.author?.takeIf { it.isNotBlank() },
                item.trackCount.takeIf { it > 0 }?.let { "${it}首" }
            ).joinToString(" · ")
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(
            onClick = onRemove,
            modifier = Modifier.size(36.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Favorite,
                contentDescription = "取消收藏歌单",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun CategoryChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .height(32.dp)
            .clip(CircleShape)
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                }
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) {
                MaterialTheme.colorScheme.onPrimary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            softWrap = false
        )
    }
}
