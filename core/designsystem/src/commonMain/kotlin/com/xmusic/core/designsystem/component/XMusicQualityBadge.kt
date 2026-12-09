package com.xmusic.core.designsystem.component

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.model.AudioQuality

/**
 * 镂空同色外边框音质徽标（SQ / 24bit / HQ），无实心底色。
 */
@Composable
fun XMusicQualityBadge(
    label: String,
    highlighted: Boolean = true,
    modifier: Modifier = Modifier
) {
    val contentColor = if (highlighted) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val shape = RoundedCornerShape(5.dp)

    Box(
        modifier = modifier
            .height(17.dp)
            .border(width = 1.dp, color = contentColor, shape = shape)
            .padding(horizontal = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            lineHeight = 12.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.2.sp,
            color = contentColor,
            maxLines = 1,
            softWrap = false
        )
    }
}

/**
 * 从音质列表提炼单枚最高音质徽标（24bit > SQ > HQ）。
 */
@Composable
fun XMusicTrackQualityBadge(
    qualities: List<AudioQuality>,
    modifier: Modifier = Modifier
) {
    val label = when {
        qualities.contains(AudioQuality.FLAC_24BIT) -> "24bit" to true
        qualities.contains(AudioQuality.FLAC) -> "SQ" to true
        qualities.contains(AudioQuality.HIGH_320K) -> "HQ" to false
        else -> return
    }
    XMusicQualityBadge(
        label = label.first,
        highlighted = label.second,
        modifier = modifier
    )
}
