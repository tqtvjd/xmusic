package com.xmusic.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.xmusic.core.designsystem.icon.XMusicIcons

/**
 * 统一封面图片组件：自带圆角裁剪、无图音符占位与 1.dp 防融底微描边。
 *
 * 默认开启 300ms 交叉淡入；共享元素转场场景可关闭 crossfade 并复用源图内存缓存键实现 0ms 瞬时出图。
 */
@Composable
fun XMusicCoverImage(
    coverUrl: String?,
    contentDescription: String?,
    shape: Shape,
    modifier: Modifier = Modifier,
    placeholderIconSize: Dp = 24.dp,
    borderWidth: Dp = 1.dp,
    enableCrossfade: Boolean = true,
    memoryCacheKey: String? = null,
    placeholderMemoryCacheKey: String? = null
) {
    val platformContext = LocalPlatformContext.current
    val borderModifier = if (borderWidth > 0.dp) {
        Modifier.border(
            width = borderWidth,
            color = MaterialTheme.colorScheme.outlineVariant,
            shape = shape
        )
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .then(borderModifier),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = XMusicIcons.MusicNote,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
            modifier = Modifier.size(placeholderIconSize)
        )
        if (!coverUrl.isNullOrBlank()) {
            val imageRequest = remember(coverUrl, platformContext, enableCrossfade, memoryCacheKey, placeholderMemoryCacheKey) {
                ImageRequest.Builder(platformContext)
                    .data(coverUrl)
                    .apply {
                        if (enableCrossfade) crossfade(300) else crossfade(false)
                        if (!memoryCacheKey.isNullOrBlank()) memoryCacheKey(memoryCacheKey)
                        if (!placeholderMemoryCacheKey.isNullOrBlank()) {
                            placeholderMemoryCacheKey(placeholderMemoryCacheKey)
                        }
                    }
                    .build()
            }
            AsyncImage(
                model = imageRequest,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
