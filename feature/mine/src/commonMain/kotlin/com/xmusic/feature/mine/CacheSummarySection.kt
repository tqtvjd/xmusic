package com.xmusic.feature.mine

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.theme.LocalFestivalSkin
import com.xmusic.core.designsystem.theme.sceneCardShadow
import com.xmusic.core.model.PlaybackPreferences
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import coil3.compose.AsyncImage
import com.xmusic.core.designsystem.component.XMusicClearDialog
import com.xmusic.core.designsystem.component.XMusicCoverImage
import com.xmusic.core.designsystem.theme.rememberSceneTokens
import com.xmusic.core.designsystem.theme.xmusicChoice
import com.xmusic.core.model.Track
import kotlin.math.roundToInt

@Composable
internal fun CacheSummarySection(
    state: CachedAudioState,
    limit: Long,
    onLimit: (Long) -> Unit,
    onClearOther: () -> Unit,
    onClearAll: () -> Unit,
    onDeleteFragment: (CachedFragmentItem) -> Unit,
    onClearFragments: () -> Unit,
    onPlayFragment: (Track) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val scene = rememberSceneTokens()
    val shape = RoundedCornerShape(19.dp)
    var showLimits by remember { mutableStateOf(false) }
    var showFragments by remember { mutableStateOf(false) }
    var pendingConfirmLimit by remember { mutableStateOf<Long?>(null) }
    var deletingKeys by remember { mutableStateOf(emptySet<String>()) }
    var clearingFragments by remember { mutableStateOf(false) }
    val disabled = limit == PlaybackPreferences.CACHE_DISABLED
    val hasFragments = !disabled && (state.fragments.isNotEmpty() || state.fragmentBytes > 0L)
    LaunchedEffect(showFragments, state.fragments.isEmpty(), state.fragmentBytes) {
        if (showFragments && state.fragments.isEmpty() && state.fragmentBytes <= 0L) {
            showFragments = false
        }
    }
    LaunchedEffect(state.fragments) {
        val active = state.fragments.map { it.key }.toSet()
        deletingKeys = deletingKeys intersect active
    }
    LaunchedEffect(showFragments) {
        if (showFragments) clearingFragments = false
    }
    Column(Modifier.padding(top = 12.dp, bottom = 6.dp).sceneCardShadow(shape).clip(shape).background(colors.surface)) {
        Box(Modifier.fillMaxWidth().background(scene.heroBrush)) {
            LocalFestivalSkin.current?.imageUri("libraryDecor")?.let { uri ->
                AsyncImage(uri, null, Modifier.align(Alignment.TopEnd).height(48.dp), contentScale = ContentScale.FillHeight)
            }
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (limit > 0) {
                    val fraction = (state.audioBytes.toFloat() / limit).coerceIn(0f, 1f)
                    val percent = (fraction * 100).roundToInt()
                    Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            progress = { fraction }, modifier = Modifier.fillMaxSize(),
                            color = if (percent >= 85 && LocalFestivalSkin.current == null) colors.error else scene.highlight,
                            trackColor = scene.onHero.copy(alpha = .14f), strokeWidth = 5.dp
                        )
                        Text("$percent%", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = scene.onHero)
                    }
                } else Icon(XMusicIcons.Storage, null, Modifier.size(28.dp), scene.onHero)
                Column(Modifier.weight(1f)) {
                    Text("音频缓存", color = scene.onHero.copy(alpha = .88f), fontSize = 12.sp)
                    val usage = cacheSize(state.audioBytes)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(if (disabled) "已关闭" else usage.substringBefore(' '), color = scene.onHero,
                            fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold)
                        if (!disabled) Text(" " + usage.substringAfter(' '), color = scene.onHero,
                            fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Surface(onClick = { showLimits = true }, enabled = !state.busy, shape = CircleShape, color = colors.surface) {
                    Row(Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (disabled) "设置上限" else "上限 ${PlaybackPreferences.formatCacheLimit(limit)}",
                            fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Icon(XMusicIcons.KeyboardArrowDown, null, Modifier.size(16.dp))
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            @Composable
            fun RowScope.stat(label: String, bytes: Long) {
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(label, fontSize = 12.sp, color = colors.onSurfaceVariant)
                    Text(cacheSize(bytes), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
            stat("完整歌曲 · ${state.songs.size} 首", state.completeBytes)
            VerticalDivider(Modifier.height(36.dp))
            Column(
                modifier = Modifier.weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .then(if (hasFragments) Modifier.clickable { showFragments = true } else Modifier)
                    .padding(vertical = 4.dp, horizontal = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = when {
                        !hasFragments -> "临时片段"
                        state.fragments.isNotEmpty() -> "临时片段 · ${state.fragments.size} 首 ›"
                        else -> "临时片段 ›"
                    },
                    fontSize = 12.sp,
                    fontWeight = if (hasFragments) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (hasFragments) colors.primary else colors.onSurfaceVariant
                )
                Text(cacheSize(state.fragmentBytes), fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
            VerticalDivider(Modifier.height(36.dp))
            stat("图片与歌词", state.otherBytes)
        }
        val other = state.fragmentBytes + state.otherBytes
        if (state.unidentifiedBytes > 0) {
            val hint = if (other > 0) "清理其他时保留" else "已保留，仅清空全部时移除"
            Text("未识别的完整音频 · ${cacheSize(state.unidentifiedBytes)}（$hint）",
                Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(bottom = 6.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                color = colors.onSurfaceVariant, fontSize = 12.sp, lineHeight = 17.sp)
        }
        if (!disabled) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onClearOther, enabled = other > 0 && !state.busy,
                    colors = ButtonDefaults.textButtonColors(containerColor = colors.surfaceContainer, contentColor = colors.onSurface)) {
                    Text("清理其他 (${cacheSize(other)})", fontSize = 12.sp)
                }
                TextButton(onClick = onClearAll, enabled = state.audioBytes + state.otherBytes > 0 && !state.busy,
                    colors = ButtonDefaults.textButtonColors(containerColor = colors.error.copy(alpha = .1f), contentColor = colors.error)) {
                    Icon(XMusicIcons.DeleteOutline, null, Modifier.size(17.dp))
                    Text(" 清空全部", fontSize = 12.sp)
                }
            }
        }
    }
    if (showLimits) {
        AlertDialog(
            onDismissRequest = { showLimits = false },
            containerColor = colors.surface,
            title = { Text("音频缓存上限") },
            text = {
                Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("超出上限时自动清理较早播放的音频。关闭将清空现有音频缓存并停止写入。")
                    PlaybackPreferences.CACHE_SIZE_OPTIONS.chunked(2).forEach { options ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            options.forEach { option ->
                                val selected = option.bytes == limit
                                Row(Modifier.weight(1f).xmusicChoice(selected, RoundedCornerShape(14.dp), colors)
                                    .selectable(selected, role = Role.RadioButton) {
                                        showLimits = false
                                        if (!selected) {
                                            val needsConfirm = (option.bytes == PlaybackPreferences.CACHE_DISABLED && state.audioBytes > 0L) ||
                                                (option.bytes > 0L && option.bytes < state.audioBytes)
                                            if (needsConfirm) pendingConfirmLimit = option.bytes
                                            else onLimit(option.bytes)
                                        }
                                    }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(option.label, Modifier.weight(1f))
                                    if (selected) Icon(XMusicIcons.Check, null, Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showLimits = false }) { Text("关闭弹窗") } }
        )
    }
    if (showFragments) {
        AlertDialog(
            onDismissRequest = { showFragments = false },
            containerColor = colors.surface,
            title = {
                Text(if (state.fragments.isNotEmpty()) "临时片段（${state.fragments.size} 首）" else "临时片段")
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "未播放完整的缓冲片段；联网重播同音质歌曲时会自动续存，也可按需清理。",
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = colors.onSurfaceVariant
                    )
                    if (state.fragments.isEmpty()) {
                        Text(
                            "暂无可识别曲目的临时片段。",
                            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            fontSize = 13.sp,
                            color = colors.onSurfaceVariant
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.surfaceContainerLow)
                        ) {
                            itemsIndexed(state.fragments, key = { _, item -> item.key }) { index, item ->
                                if (index > 0) HorizontalDivider(color = colors.onSurface.copy(alpha = .08f))
                                val track = item.track
                                val pct = item.progressPercent
                                val sizeText = if (item.totalBytes != null) {
                                    "${cacheSize(item.cachedBytes)} / ${cacheSize(item.totalBytes)}"
                                } else {
                                    "${cacheSize(item.cachedBytes)} · 比例未知"
                                }
                                val time = relativeTouchLabel(item.touchedMs)
                                val tint = if (item.quality.isLossless) colors.primary else colors.onSurfaceVariant
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            showFragments = false
                                            onPlayFragment(track)
                                        }
                                        .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    XMusicCoverImage(
                                        track.coverUrl,
                                        null,
                                        RoundedCornerShape(9.dp),
                                        Modifier.size(44.dp),
                                        placeholderSeed = track.name
                                    )
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text(
                                            track.name,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" · "),
                                            fontSize = 11.sp,
                                            color = colors.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Text(
                                                qualityBadgeLabel(item.quality),
                                                Modifier
                                                    .background(tint.copy(alpha = .12f), RoundedCornerShape(4.dp))
                                                    .padding(horizontal = 4.dp),
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 10.sp,
                                                lineHeight = 14.sp,
                                                color = tint
                                            )
                                            Text(
                                                listOf(sizeText, time).filter { it.isNotBlank() }.joinToString(" · "),
                                                fontSize = 11.sp,
                                                color = colors.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (pct != null) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                LinearProgressIndicator(
                                                    progress = { pct / 100f },
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(3.dp)
                                                        .clip(CircleShape),
                                                    color = colors.primary,
                                                    trackColor = colors.onSurface.copy(alpha = .12f)
                                                )
                                                Text(
                                                    "$pct%",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = colors.primary
                                                )
                                            }
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            deletingKeys = deletingKeys + item.key
                                            onDeleteFragment(item)
                                        },
                                        enabled = item.key !in deletingKeys && !clearingFragments,
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            XMusicIcons.DeleteOutline,
                                            "删除此临时片段",
                                            Modifier.size(18.dp),
                                            colors.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (state.unidentifiedFragmentBytes > 0L) {
                        Text(
                            "另含 ${cacheSize(state.unidentifiedFragmentBytes)} 未识别临时片段（可在清理时一并移除）",
                            fontSize = 12.sp,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        clearingFragments = true
                        showFragments = false
                        onClearFragments()
                    },
                    enabled = !clearingFragments && (state.fragments.isNotEmpty() || state.fragmentBytes > 0L),
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.error)
                ) {
                    Text("清空临时片段")
                }
            },
            confirmButton = {
                TextButton(onClick = { showFragments = false }) { Text("关闭") }
            }
        )
    }
    pendingConfirmLimit?.let { target ->
        if (target == PlaybackPreferences.CACHE_DISABLED) {
            XMusicClearDialog(
                title = "关闭音频缓存并清空？",
                detail = "当前已缓存 ${cacheSize(state.audioBytes)} 音频。关闭缓存将立即清空全部已缓存歌曲与临时片段，并停止后续写入（不影响收藏和试听记录）。是否确认？",
                onDismiss = { pendingConfirmLimit = null },
                onConfirm = {
                    pendingConfirmLimit = null
                    onLimit(target)
                },
                confirmLabel = "确认关闭并清空"
            )
        } else {
            val excess = (state.audioBytes - target).coerceAtLeast(0L)
            XMusicClearDialog(
                title = "释放超出上限的缓存？",
                detail = "所选上限（${PlaybackPreferences.formatCacheLimit(target)}）小于当前已缓存的 ${cacheSize(state.audioBytes)}，确认后将按最近最少播放顺序自动释放约 ${cacheSize(excess)} 空间，是否继续？",
                onDismiss = { pendingConfirmLimit = null },
                onConfirm = {
                    pendingConfirmLimit = null
                    onLimit(target)
                },
                confirmLabel = "确认并释放"
            )
        }
    }
}
