package com.xmusic.core.designsystem.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import com.xmusic.core.model.MusicPlatform

/**
 * 是否显示音乐平台原名称（默认 false，使用自定义外显名称）。
 */
val LocalShowOriginalPlatformName = compositionLocalOf { false }

/**
 * 根据当前显示设置返回平台名称。
 */
@Composable
fun MusicPlatform.localizedName(): String {
    return resolveDisplayName(LocalShowOriginalPlatformName.current)
}

/**
 * 根据当前显示设置返回平台单字紧凑标识（如「蜗」/「我」）。
 */
@Composable
fun MusicPlatform.localizedCompactChar(): String {
    return resolveCompactChar(LocalShowOriginalPlatformName.current)
}
