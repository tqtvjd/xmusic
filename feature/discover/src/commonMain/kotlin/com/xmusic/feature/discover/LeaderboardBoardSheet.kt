package com.xmusic.feature.discover

import com.xmusic.core.designsystem.theme.LocalFestivalSkin
import com.xmusic.core.designsystem.component.festivalSelection
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.theme.XMusicSpacing
import com.xmusic.core.designsystem.theme.xmusicChoice
import com.xmusic.core.model.LeaderboardItem
import com.xmusic.core.model.MusicPlatform

/** 分组网格的列数：与原型 `repeat(3, minmax(0, 1fr))` 一致。 */
private const val BOARD_COLUMNS = 3

/**
 * 全部榜单抽屉：列出当前平台下的所有榜单，按分组 3 列排布，选中项高亮并自动滚入可见区。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LeaderboardBoardSheet(
    platform: MusicPlatform,
    boards: List<LeaderboardItem>,
    selectedBoardId: String?,
    onSelectBoard: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val listState = rememberLazyListState()
    // 平台接口未提供原型里演示用的分组字段，统一归入「综合」，保留原型的分组结构
    val groups = remember(boards) { listOf("综合" to boards) }
    val rowsByGroup = remember(groups) {
        groups.map { (name, items) -> name to items.chunked(BOARD_COLUMNS) }
    }

    // 打开时把选中项滚进可见区，避免榜单较多的平台每次都要从头翻
    LaunchedEffect(selectedBoardId, boards) {
        val selectedIndex = boards.indexOfFirst { it.bangId == selectedBoardId }
        if (selectedIndex >= 0) {
            val row = selectedIndex / BOARD_COLUMNS + 1
            if (row > 3) listState.scrollToItem(row)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = XMusicSpacing.lg)
                .padding(bottom = XMusicSpacing.lg)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "全部榜单",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${platform.displayName} · ${boards.size} 个",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = XMusicIcons.Close,
                        contentDescription = "关闭全部榜单",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
            ) {
                rowsByGroup.forEach { (name, rows) ->
                    item(key = "header_$name") {
                        Text(
                            text = name,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 16.dp, bottom = 9.dp)
                        )
                    }
                    itemsIndexed(
                        items = rows,
                        key = { index, _ -> "${name}_$index" }
                    ) { _, row ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            row.forEach { board ->
                                BoardChoice(
                                    name = board.name,
                                    selected = board.bangId == selectedBoardId,
                                    onClick = { onSelectBoard(board.bangId) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            // 末行不足三列时补位，避免选项被拉宽
                            repeat(BOARD_COLUMNS - row.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 榜单选项：最小高 42dp、12dp 圆角，选中时铺主题色。 */
@Composable
private fun BoardChoice(
    name: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .heightIn(min = 42.dp)
            .xmusicChoice(selected, RoundedCornerShape(12.dp), colors)
            .festivalSelection(selected, RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = name,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) LocalFestivalSkin.current?.color("categorySelector.selectedText") ?: colors.onPrimaryContainer else colors.onSurface,
            textAlign = TextAlign.Center
        )
    }
}
