package com.xmusic.core.designsystem.component

import com.xmusic.core.designsystem.theme.LocalFestivalSkin
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.designsystem.icon.XMusicIcons

/**
 * 全站统一的「播放全部 / 播放匹配」主色胶囊按钮（对齐排行榜与 H5 原型 `.play-all-pill` 规格）：
 * 36dp 视觉高度、16dp 水平内边距、16dp 播放图标与 13sp 粗体文案；大字号下自动撑高防裁切。
 */
@Composable
fun XMusicPlayAllButton(
    label: String = "播放全部",
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val skin = if (enabled) LocalFestivalSkin.current else null
    val headerBrush = skin?.brushOrNull("header")
    val headerOutline = skin?.colorOrNull("header.outline")
    val headerFg = skin?.colorOrNull("header.foreground")
    val finish = if (headerBrush == null) Modifier else Modifier
        .background(headerBrush, CircleShape)
        .let { if (headerOutline != null) it.border(1.dp, headerOutline, CircleShape) else it }
    Button(
        onClick = onClick,
        enabled = enabled,
        colors = if (headerBrush == null) ButtonDefaults.buttonColors() else ButtonDefaults.buttonColors(
            containerColor = Color.Transparent, contentColor = headerFg ?: MaterialTheme.colorScheme.onPrimary
        ),
        shape = CircleShape,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        modifier = modifier.heightIn(min = 36.dp).then(finish)
    ) {
        Icon(
            imageVector = XMusicIcons.PlayArrow,
            contentDescription = null,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false
        )
    }
}
