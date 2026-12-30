package com.xmusic.core.designsystem.component

import com.xmusic.core.designsystem.theme.LocalFestivalSkin
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.theme.XMusicFloatingLevel
import com.xmusic.core.designsystem.theme.XMusicRadius
import com.xmusic.core.designsystem.theme.XMusicShadows
import com.xmusic.core.designsystem.theme.floatingSurface
import com.xmusic.core.designsystem.theme.localizedCompactChar
import com.xmusic.core.designsystem.theme.xmusicFloatingShadow
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.model.Track
import com.xmusic.core.model.isLocalMissing
import com.xmusic.core.model.isLocalTrack

/** 列表只订阅当前歌曲标识和状态，不随播放进度重组。 */
data class TrackRowPlayback(val platform: MusicPlatform, val id: String, val status: PlaybackStatus)

enum class WaveStyle { Index, Cover, Background, Ring, ColorRing }

/**
 * 控制当前子树内播放音波动效是否允许刷帧：
 * 当应用退后台或列表被全屏播放页完全遮挡时置为 false，从源头杜绝不可见的高频 Canvas 重绘。
 */
val LocalPlaybackWaveVisible = compositionLocalOf { true }

@Composable
expect fun XMusicPlaybackWave(active: Boolean, style: WaveStyle, modifier: Modifier = Modifier)

/**
 * 全局歌曲更多菜单与播放页共用的「查看歌手 / 查看专辑」导航动作。
 */
@Immutable
data class TrackDetailActions(
    val onViewArtist: (Track) -> Unit,
    val onViewAlbum: (Track) -> Unit
)

val LocalTrackDetailActions = staticCompositionLocalOf<TrackDetailActions?> { null }

/**
 * 全局「查看本地文件信息」弹窗动作，供列表行与收藏/队列菜单复用。
 */
val LocalTrackInfoAction = staticCompositionLocalOf<((Track) -> Unit)?> { null }

/**
 * 统一的歌曲列表行组件，展示序号/封面、歌名、歌手·专辑及右侧「⋮」更多菜单。
 */
@Composable
fun XMusicTrackRow(
    track: Track,
    playback: TrackRowPlayback?,
    onClick: () -> Unit,
    onAddToQueue: (() -> Unit)? = null,
    onPlayNext: (() -> Unit)? = null,
    onManageFavorite: (() -> Unit)? = null,
    onRemoveFromCategory: (() -> Unit)? = null,
    onSwitchSource: (() -> Unit)? = null,
    onViewArtist: (() -> Unit)? = null,
    onViewAlbum: (() -> Unit)? = null,
    onLocalTrackInfo: (() -> Unit)? = null,
    favoriteCategoryCount: Int = 0,
    index: Int? = null,
    showCover: Boolean = false,
    showPlatformBadge: Boolean = false,
    showCoverPlatformBadge: Boolean = false,
    removeFromCategoryLabel: String = "从当前分组移除",
    highlightTop3: Boolean = false,
    extraTag: String? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val detailActions = LocalTrackDetailActions.current
    val localInfoAction = LocalTrackInfoAction.current
    val isLocal = track.isLocalTrack
    val isMissingLocal = isLocal && track.isLocalMissing
    val effectiveSwitchSource = if (isLocal) null else onSwitchSource
    val effectiveLocalInfo = if (isLocal) {
        onLocalTrackInfo ?: localInfoAction?.let { handler -> { handler(track) } }
    } else {
        null
    }
    val effectiveExtraTag = extraTag ?: if (isMissingLocal) "文件已失效" else null
    val effectiveViewArtist = onViewArtist ?: detailActions?.takeIf { track.artist.isNotBlank() }?.let { actions ->
        { actions.onViewArtist(track) }
    }
    val effectiveViewAlbum = onViewAlbum ?: detailActions?.takeIf { track.album.isNotBlank() }?.let { actions ->
        { actions.onViewAlbum(track) }
    }
    val isCurrent = playback?.platform == track.platform && playback.id == track.id
    val active = playback?.status == PlaybackStatus.PLAYING
    val skin = if (isCurrent) LocalFestivalSkin.current else null
    val rowBg = if (isCurrent && skin == null) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
    } else {
        Color.Transparent
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 60.dp)
            .clip(RoundedCornerShape(XMusicRadius.sm))
            .background(rowBg)
            .festivalPlayingRow(isCurrent)
            .alpha(if (isMissingLocal) 0.55f else 1f)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showCover) {
            val coverShape = RoundedCornerShape(XMusicRadius.sm)
            Box {
                XMusicCoverImage(
                    coverUrl = track.coverUrl,
                    contentDescription = track.name,
                    shape = coverShape,
                    placeholderIconSize = 20.dp,
                    borderWidth = 0.dp,
                    modifier = Modifier
                        .size(46.dp)
                        .shadow(
                            elevation = 6.dp,
                            shape = coverShape,
                            ambientColor = Color.Black.copy(alpha = 0.22f),
                            spotColor = Color.Black.copy(alpha = 0.26f)
                        )
                )
                if (isCurrent) {
                    XMusicPlaybackWave(
                        active, WaveStyle.Cover,
                        Modifier.matchParentSize().clip(coverShape).background(Color.Black.copy(alpha = 0.4f))
                    )
                }
                if (showCoverPlatformBadge) {
                    XMusicCoverPlatformCornerBadge(
                        platform = track.platform,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 4.dp, bottom = 3.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
        } else if (index != null) {
            Box(
                modifier = Modifier.width(28.dp),
                contentAlignment = Alignment.Center
            ) {
                if (isCurrent) {
                    XMusicPlaybackWave(active, WaveStyle.Index, Modifier.size(20.dp))
                } else {
                    val isTop3 = highlightTop3 && index in 1..3
                    Text(
                        text = index.toString(),
                        fontSize = 14.sp,
                        fontWeight = if (isTop3) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (isTop3) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        textAlign = TextAlign.Center
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.name,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = if (isCurrent) {
                    if (skin == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (showPlatformBadge) {
                    XMusicPlatformTag(platform = track.platform)
                    Spacer(modifier = Modifier.width(6.dp))
                }
                XMusicTrackQualityBadge(qualities = track.availableQualities, isCurrent = isCurrent)
                if (track.availableQualities.any {
                        it == com.xmusic.core.model.AudioQuality.FLAC_24BIT ||
                            it == com.xmusic.core.model.AudioQuality.FLAC ||
                            it == com.xmusic.core.model.AudioQuality.HIGH_320K
                    }
                ) {
                    Spacer(modifier = Modifier.width(6.dp))
                }
                val subText = if (track.album.isNotBlank()) {
                    "${track.artist} · ${track.album}"
                } else {
                    track.artist
                }
                Text(
                    text = subText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = if (!effectiveExtraTag.isNullOrBlank()) Modifier.weight(1f, fill = false) else Modifier
                )
                if (!effectiveExtraTag.isNullOrBlank()) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .widthIn(max = 108.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                if (isMissingLocal) {
                                    MaterialTheme.colorScheme.error.copy(alpha = 0.12f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainer
                                }
                            )
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = effectiveExtraTag,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isMissingLocal) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (trailingContent != null) {
            trailingContent()
        } else if (
            onPlayNext != null ||
            onAddToQueue != null ||
            onManageFavorite != null ||
            onRemoveFromCategory != null ||
            effectiveSwitchSource != null ||
            effectiveLocalInfo != null ||
            effectiveViewArtist != null ||
            effectiveViewAlbum != null
        ) {
            TrackMoreMenuButton(
                onPlayNext = onPlayNext,
                onAddToQueue = onAddToQueue,
                onManageFavorite = onManageFavorite,
                onRemoveFromCategory = onRemoveFromCategory,
                removeFromCategoryLabel = removeFromCategoryLabel,
                onSwitchSource = effectiveSwitchSource,
                onLocalTrackInfo = effectiveLocalInfo,
                onViewArtist = effectiveViewArtist,
                onViewAlbum = effectiveViewAlbum,
                favoriteCategoryCount = favoriteCategoryCount
            )
        }
    }
}

/**
 * 歌曲列表行右侧「⋮」锚定浮层菜单：提供下一首播放、加入队尾、收藏到分组与可选移出分组。
 */
@Composable
private fun TrackMoreMenuButton(
    onPlayNext: (() -> Unit)?,
    onAddToQueue: (() -> Unit)?,
    onManageFavorite: (() -> Unit)?,
    onRemoveFromCategory: (() -> Unit)?,
    removeFromCategoryLabel: String,
    onSwitchSource: (() -> Unit)?,
    onLocalTrackInfo: (() -> Unit)?,
    onViewArtist: (() -> Unit)?,
    onViewAlbum: (() -> Unit)?,
    favoriteCategoryCount: Int
) {
    val itemCount = listOfNotNull(
        onPlayNext,
        onAddToQueue,
        onManageFavorite,
        onRemoveFromCategory,
        onSwitchSource,
        onLocalTrackInfo,
        onViewArtist,
        onViewAlbum
    ).size
    XMusicMoreMenu("更多操作", itemCount) { dismiss ->
        if (onPlayNext != null) {
            XMusicMenuItem(
                icon = XMusicIcons.PlayArrow,
                label = "下一首播放",
                onClick = {
                    dismiss()
                    onPlayNext()
                }
            )
        }
        if (onAddToQueue != null) {
            XMusicMenuItem(
                icon = XMusicIcons.Add,
                label = "加入播放队列末尾",
                onClick = {
                    dismiss()
                    onAddToQueue()
                }
            )
        }
        if (onManageFavorite != null) {
            val isFav = favoriteCategoryCount > 0
            XMusicMenuItem(
                icon = if (isFav) XMusicIcons.Favorite else XMusicIcons.FavoriteBorder,
                iconTint = if (isFav) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                label = if (isFav) "收藏到分组 ($favoriteCategoryCount)" else "添加到收藏",
                onClick = {
                    dismiss()
                    onManageFavorite()
                }
            )
        }
        if (onSwitchSource != null) {
            XMusicMenuItem(
                icon = XMusicIcons.SwitchSource,
                label = "换源播放",
                onClick = {
                    dismiss()
                    onSwitchSource()
                }
            )
        }
        if (onLocalTrackInfo != null) {
            XMusicMenuItem(
                icon = XMusicIcons.Info,
                label = "本地文件信息",
                onClick = {
                    dismiss()
                    onLocalTrackInfo()
                }
            )
        }
        if (onViewArtist != null) {
            XMusicMenuItem(
                icon = XMusicIcons.Artist,
                label = "查看歌手",
                onClick = {
                    dismiss()
                    onViewArtist()
                }
            )
        }
        if (onViewAlbum != null) {
            XMusicMenuItem(
                icon = XMusicIcons.Album,
                label = "查看专辑",
                onClick = {
                    dismiss()
                    onViewAlbum()
                }
            )
        }
        if (onRemoveFromCategory != null) {
            XMusicMenuItem(
                icon = XMusicIcons.DeleteOutline,
                iconTint = MaterialTheme.colorScheme.error,
                label = removeFromCategoryLabel,
                onClick = {
                    dismiss()
                    onRemoveFromCategory()
                }
            )
        }
    }
}

/** 列表与播放队列共用的当前曲目底纹，不改变点击区域。 */
@Composable
fun Modifier.festivalPlayingRow(isCurrent: Boolean): Modifier {
    if (!isCurrent) return this
    val skin = LocalFestivalSkin.current ?: return this
    val accent = MaterialTheme.colorScheme.primary
    val skinAccent = skin.colorOrNull("player.accent") ?: accent
    val wash = Brush.horizontalGradient(
        listOf(MaterialTheme.colorScheme.primaryContainer, skinAccent.copy(alpha = .09f))
    )
    return background(wash).drawBehind { drawRect(accent, size = Size(3.dp.toPx(), size.height)) }
}

/** 曲目和音源共用的锚定菜单，空间不足时向上展开。 */
@Composable
fun XMusicMoreMenu(
    description: String,
    itemCount: Int,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    content: @Composable (dismiss: () -> Unit) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    var flipUp by remember { mutableStateOf(false) }
    val transitionState = remember { MutableTransitionState(false) }
    transitionState.targetState = expanded
    val density = LocalDensity.current

    // 预估菜单高度，供点击瞬间提前确定朝向，避免首帧翻转闪动
    val estimatedMenuHeightPx = with(density) { (itemCount * 42 + 24).dp.roundToPx() }
    val roomPx = with(density) { XMusicShadows.room.roundToPx() }
    val caretRoomPx = with(density) { 8.dp.roundToPx() }
    val bottomSafeMarginPx = with(density) { 76.dp.roundToPx() }
    val topSafeMarginPx = with(density) { 16.dp.roundToPx() }
    val verticalGapPx = with(density) { 2.dp.roundToPx() }

    val positionProvider = remember(
        roomPx,
        caretRoomPx,
        bottomSafeMarginPx,
        topSafeMarginPx,
        verticalGapPx,
        estimatedMenuHeightPx
    ) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize
            ): IntOffset {
                val cardHeight = (popupContentSize.height - roomPx * 2).coerceAtLeast(estimatedMenuHeightPx)
                val spaceBelow = windowSize.height - anchorBounds.bottom - bottomSafeMarginPx
                val spaceAbove = anchorBounds.top - topSafeMarginPx
                val shouldFlipUp = spaceBelow < cardHeight + verticalGapPx && spaceAbove >= cardHeight
                if (flipUp != shouldFlipUp) {
                    flipUp = shouldFlipUp
                }

                val desiredX = anchorBounds.right - popupContentSize.width + roomPx
                val clampedX = desiredX.coerceIn(-roomPx, (windowSize.width - popupContentSize.width + roomPx).coerceAtLeast(-roomPx))

                val desiredY = if (shouldFlipUp) {
                    // 朝上弹出：卡片下沿在按钮上方，预留的底部 8dp 尖角朝下指向按钮
                    anchorBounds.top - popupContentSize.height + roomPx - verticalGapPx
                } else {
                    // 朝下弹出：卡片上沿在按钮下方，预留的顶部 8dp 尖角朝上指向按钮
                    anchorBounds.bottom - roomPx - caretRoomPx + verticalGapPx
                }
                val clampedY = desiredY.coerceIn(
                    topSafeMarginPx - roomPx,
                    (windowSize.height - popupContentSize.height + roomPx - topSafeMarginPx).coerceAtLeast(topSafeMarginPx - roomPx)
                )
                return IntOffset(clampedX, clampedY)
            }
        }
    }

    Box {
        IconButton(
            onClick = { expanded = !expanded },
            modifier = Modifier.size(48.dp)
        ) {
            Icon(
                imageVector = XMusicIcons.MoreVert,
                contentDescription = description,
                tint = tint,
                modifier = Modifier.size(19.dp)
            )
        }

        if (transitionState.currentState || transitionState.targetState) {
            Popup(
                popupPositionProvider = positionProvider,
                onDismissRequest = { expanded = false },
                properties = PopupProperties(
                    focusable = true,
                    clippingEnabled = false
                )
            ) {
                val shape = RoundedCornerShape(18.dp)
                val bg = MaterialTheme.colorScheme.floatingSurface
                val originY = if (flipUp) 1f else 0f
                Box(modifier = Modifier.popupDismissArea(flipUp) { expanded = false }) {
                    AnimatedVisibility(
                        visibleState = transitionState,
                        enter = fadeIn(tween(140)) + scaleIn(
                            initialScale = 0.72f,
                            // 196dp 宽，尖角中心距右缘 28dp（168 / 196 ≈ 0.86），随朝向从顶部或底部尖角展开
                            transformOrigin = TransformOrigin(0.86f, originY),
                            animationSpec = spring(
                                dampingRatio = 0.68f,
                                stiffness = 520f
                            )
                        ),
                        exit = fadeOut(tween(140)) + scaleOut(
                            targetScale = 0.72f,
                            transformOrigin = TransformOrigin(0.86f, originY),
                            animationSpec = tween(160, easing = FastOutLinearInEasing)
                        )
                    ) {
                        Box {
                            Column(
                                modifier = Modifier
                                    .width(196.dp)
                                    .padding(
                                        top = if (flipUp) 0.dp else 8.dp,
                                        bottom = if (flipUp) 8.dp else 0.dp
                                    )
                                    .xmusicFloatingShadow(shape, XMusicFloatingLevel.Popup)
                                    .clip(shape)
                                    .background(bg)
                                    .padding(6.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                content { expanded = false }
                            }
                            // 尖角完整处于 Box 正坐标区域内，朝下时骑在卡片上沿，朝上时骑在卡片下沿
                            XMusicPopupCaret(
                                fillColor = bg,
                                modifier = if (flipUp) {
                                    Modifier
                                        .align(Alignment.BottomEnd)
                                        .offset(x = (-23).dp, y = (-3).dp)
                                } else {
                                    Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = (-23).dp, y = 3.dp)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun XMusicMenuItem(
    icon: ImageVector,
    label: String,
    iconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(if (icon == XMusicIcons.DeleteOutline || icon == XMusicIcons.SwitchSource) 20.dp else 18.dp)
        )
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * 封面左下角无背景单字平台角标：纯白粗体字搭配柔和外侧深色描边，对齐 H5 原型 `.cover-platform-badge`。
 */
@Composable
fun XMusicCoverPlatformCornerBadge(
    platform: MusicPlatform,
    modifier: Modifier = Modifier
) {
    val label = platform.localizedCompactChar()
    if (label.isEmpty()) return
    val density = LocalDensity.current
    val strokeWidthPx = with(density) { 1.5.dp.toPx() }
    val shadowOffsetYPx = with(density) { 1.dp.toPx() }
    val shadowBlurPx = with(density) { 2.dp.toPx() }
    val clampedFontSp = (10f / density.fontScale.coerceAtLeast(1f) * density.fontScale.coerceIn(1f, 1.25f)).sp
    Box(modifier = modifier.clearAndSetSemantics { }) {
        Text(
            text = label,
            style = TextStyle(
                fontSize = clampedFontSp,
                fontWeight = FontWeight.ExtraBold,
                lineHeight = clampedFontSp,
                color = Color.Black.copy(alpha = 0.34f),
                drawStyle = Stroke(width = strokeWidthPx, join = StrokeJoin.Round)
            ),
            maxLines = 1,
            softWrap = false
        )
        Text(
            text = label,
            style = TextStyle(
                fontSize = clampedFontSp,
                fontWeight = FontWeight.ExtraBold,
                lineHeight = clampedFontSp,
                color = Color.White,
                shadow = Shadow(
                    color = Color.Black.copy(alpha = 0.32f),
                    offset = Offset(0f, shadowOffsetYPx),
                    blurRadius = shadowBlurPx
                )
            ),
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun XMusicPlatformTag(
    platform: MusicPlatform,
    modifier: Modifier = Modifier
) {
    val label = when (platform) {
        MusicPlatform.KW -> "酷我"
        MusicPlatform.WY -> "网易"
        MusicPlatform.TX -> "QQ"
        MusicPlatform.KG -> "酷狗"
        MusicPlatform.MG -> "咪咕"
        MusicPlatform.QS -> "汽水"
        MusicPlatform.LOCAL -> "本地"
    }
    Box(
        modifier = modifier
            .height(17.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .padding(horizontal = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            lineHeight = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            maxLines = 1,
            softWrap = false
        )
    }
}
