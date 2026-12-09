package com.xmusic.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.xmusic.core.designsystem.theme.XMusicRadius
import com.xmusic.core.designsystem.theme.XMusicSpacing
import com.xmusic.core.model.DisplayPreferences

/**
 * 「我的」主页（第 4 Tab）：包含「我的收藏」「试听记录」与「设置」入口卡片。
 */
@Composable
fun MineScreen(
    favoriteCount: Int,
    historyCount: Int,
    displayPreferences: DisplayPreferences,
    bottomContentPadding: Dp = 140.dp,
    onOpenFavorites: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val themeSummary = if (displayPreferences.dynamicColorEnabled) {
        "动态取色"
    } else {
        displayPreferences.themePreset.displayName
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = XMusicSpacing.lg),
        contentPadding = PaddingValues(bottom = bottomContentPadding)
    ) {
        item(key = "header") {
            Text(
                text = "我的",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 8.dp, bottom = 14.dp)
            )
        }

        item(key = "menu_card") {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(XMusicRadius.md),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    MineMenuRow(
                        icon = Icons.Rounded.Favorite,
                        iconTint = MaterialTheme.colorScheme.primary,
                        title = "我的收藏",
                        subtitle = if (favoriteCount > 0) "已收藏 $favoriteCount 首歌曲" else "暂无收藏歌曲",
                        onClick = onOpenFavorites
                    )
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(horizontal = XMusicSpacing.lg)
                    )
                    MineMenuRow(
                        icon = Icons.Rounded.History,
                        iconTint = MaterialTheme.colorScheme.onSurface,
                        title = "试听记录",
                        subtitle = if (historyCount > 0) "最近试听 $historyCount 首歌曲" else "暂无试听记录",
                        onClick = onOpenHistory
                    )
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(horizontal = XMusicSpacing.lg)
                    )
                    MineMenuRow(
                        icon = Icons.Rounded.Settings,
                        iconTint = MaterialTheme.colorScheme.onSurface,
                        title = "设置",
                        subtitle = "歌单 ${displayPreferences.playlistColumns} 列 · $themeSummary · 音源与音质",
                        onClick = onOpenSettings
                    )
                }
            }
        }
    }
}

@Composable
private fun MineMenuRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(26.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}
