package com.xmusic.feature.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.xmusic.core.designsystem.component.secondaryHeader
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.theme.SettingsNavigationTitle
import com.xmusic.core.designsystem.theme.LocalAvailableFestivalSkin
import com.xmusic.core.designsystem.theme.LocalFestivalSkin
import com.xmusic.core.designsystem.theme.XMusicSpacing
import com.xmusic.core.model.MissingSkinHint
import com.xmusic.core.model.SkinIndexEntry
import com.xmusic.core.model.SkinInstallState
import com.xmusic.core.model.SkinReleaseSchedule
import com.xmusic.core.model.SkinSchemaConstants
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
internal fun SettingsBackBar(
    title: String,
    onBack: () -> Unit,
    backLabel: String = "返回设置",
    trailingAction: (@Composable () -> Unit)? = null
) {
    val ink = LocalFestivalSkin.current?.color("header.foreground")
    Row(
        Modifier.fillMaxWidth()
            .secondaryHeader(art = "headerLite")
            .height(48.dp)
            .padding(horizontal = XMusicSpacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(XMusicIcons.ArrowBack, backLabel, Modifier.size(22.dp), ink ?: MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            title,
            Modifier.weight(1f).padding(start = 4.dp),
            style = SettingsNavigationTitle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = ink ?: MaterialTheme.colorScheme.onSurface
        )
        trailingAction?.invoke()
    }
}

@Composable
fun SkinSettingsScreen(
    onBack: () -> Unit,
    onSelect: (String) -> Unit,
    entries: List<SkinIndexEntry> = emptyList(),
    installStates: Map<String, SkinInstallState> = emptyMap(),
    localPreviewUris: Map<String, String> = emptyMap(),
    missingSkinHint: MissingSkinHint? = null,
    isOffline: Boolean = false,
    onDownload: (String) -> Unit = {},
    onCancelDownload: (String) -> Unit = {},
    onUpdate: (String) -> Unit = {},
    onDelete: (String) -> Unit = {},
    onRefresh: () -> Unit = {},
    currentEpochMs: () -> Long = { 0L },
    onDismissMissingHint: () -> Unit = {}
) {
    val active = LocalFestivalSkin.current
    val available = LocalAvailableFestivalSkin.current
    val colors = MaterialTheme.colorScheme
    var pendingDeleteEntry by remember { mutableStateOf<SkinIndexEntry?>(null) }
    var nowMs by remember { mutableLongStateOf(currentEpochMs()) }
    val futureReleases = installStates.values
        .mapNotNull { (it as? SkinInstallState.ComingSoon)?.releaseAtEpochMs }
        .filter { it > nowMs }
    LaunchedEffect(futureReleases, installStates) {
        nowMs = currentEpochMs()
        while (true) {
            val now = nowMs
            val nextDiff = installStates.values
                .mapNotNull { (it as? SkinInstallState.ComingSoon)?.releaseAtEpochMs }
                .filter { it > now }
                .minOfOrNull { it - now } ?: break
            val waitMs = if (nextDiff <= 24L * 3_600_000L) {
                60_000L
            } else {
                (nextDiff - 24L * 3_600_000L).coerceIn(60_000L, 30L * 60_000L)
            }
            delay(waitMs)
            nowMs = currentEpochMs()
        }
    }

    val displayEntries = if (entries.isNotEmpty()) {
        entries
    } else {
        buildList {
            add(SkinIndexEntry(id = SkinSchemaConstants.BUILTIN_SKIN_ID, name = "默认主题", description = "跟随显示设置", builtin = true))
            if (available != null) {
                add(SkinIndexEntry(id = available.id, name = available.name, description = available.description))
            }
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = colors.background) {
        Column(Modifier.fillMaxSize().navigationBarsPadding()) {
            SettingsBackBar(
                title = "主题皮肤",
                onBack = onBack,
                trailingAction = {
                    val ink = LocalFestivalSkin.current?.color("header.foreground")
                    IconButton(onClick = onRefresh) {
                        Icon(
                            XMusicIcons.Refresh,
                            contentDescription = "刷新主题列表",
                            tint = ink ?: MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            )
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = XMusicSpacing.lg, vertical = 10.dp)
            ) {
                if (missingSkinHint != null) {
                    MissingSkinBanner(
                        hint = missingSkinHint,
                        onRestore = { onDownload(missingSkinHint.id) },
                        onDismiss = onDismissMissingHint
                    )
                }
                if (isOffline) {
                    Text(
                        "当前离线，无法获取最新主题列表",
                        Modifier.padding(top = 6.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
                SettingsGroupLabel("正在使用")
                SkinPreview(
                    imageUri = active?.imageUri("preview") ?: active?.id?.let { localPreviewUris[it] },
                    modifier = Modifier.fillMaxWidth().aspectRatio(2.416f).clip(RoundedCornerShape(20.dp)),
                    title = active?.name ?: "默认主题"
                )
                SettingsGroupLabel("可用皮肤")
                SettingsGroupCard {
                    Column {
                        displayEntries.forEachIndexed { index, entry ->
                            if (index > 0) {
                                HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = colors.outlineVariant)
                            }
                            val state = installStates[entry.id] ?: when {
                                entry.id == SkinSchemaConstants.BUILTIN_SKIN_ID ->
                                    if (active == null) SkinInstallState.Active(1, false, removable = false)
                                    else SkinInstallState.BuiltIn
                                active?.id == entry.id ->
                                    SkinInstallState.Active(entry.version, false, removable = false)
                                available?.id == entry.id ->
                                    SkinInstallState.Installed(entry.version, false, removable = false)
                                else -> SkinInstallState.RemoteAvailable
                            }
                            val previewUri = localPreviewUris[entry.id]
                                ?: active?.takeIf { it.id == entry.id }?.imageUri("preview")
                                ?: available?.takeIf { it.id == entry.id }?.imageUri("preview")
                                ?: entry.previewUrl
                            SkinOptionRow(
                                entry = entry,
                                state = state,
                                previewUri = previewUri,
                                nowMs = nowMs,
                                onSelect = { onSelect(entry.id) },
                                onDownload = { onDownload(entry.id) },
                                onCancel = { onCancelDownload(entry.id) },
                                onUpdate = { onUpdate(entry.id) },
                                onDelete = { pendingDeleteEntry = entry }
                            )
                        }
                    }
                }
            }
        }
    }

    pendingDeleteEntry?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteEntry = null },
            title = { Text("删除本地皮肤") },
            text = { Text("确定删除「${target.name}」的本地缓存文件？当前若正在使用将切回默认主题。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteEntry = null
                        onDelete(target.id)
                    }
                ) {
                    Text("删除", color = colors.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteEntry = null }) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
private fun MissingSkinBanner(
    hint: MissingSkinHint,
    onRestore: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        color = colors.primaryContainer,
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "原主题「${hint.name}」尚未下载",
                style = MaterialTheme.typography.titleSmall,
                color = colors.onPrimaryContainer,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                "已安全切回默认主题，可一键下载恢复",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onPrimaryContainer.copy(alpha = 0.82f)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                SkinActionPill("下载恢复", primary = true, onClick = onRestore)
                TextButton(onClick = onDismiss) {
                    Text("忽略", color = colors.onPrimaryContainer)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SkinOptionRow(
    entry: SkinIndexEntry,
    state: SkinInstallState,
    previewUri: String?,
    nowMs: Long,
    onSelect: () -> Unit,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onUpdate: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val sizeParts = if (!entry.builtin) formatSkinSizeParts(entry.sizeBytes) else null
    val descriptionLine = entry.description.trim()

    val canSwitchRow = state is SkinInstallState.BuiltIn || state is SkinInstallState.Installed
    val rowModifier = Modifier
        .fillMaxWidth()
        .then(
            if (canSwitchRow) Modifier.clickable(role = Role.Button, onClick = onSelect)
            else Modifier
        )
        .padding(horizontal = 12.dp, vertical = 14.dp)

    Column(
        modifier = rowModifier,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SkinPreview(
                imageUri = previewUri,
                modifier = Modifier.size(76.dp, 54.dp).clip(RoundedCornerShape(12.dp)),
                contentDescription = "${entry.name} 预览图"
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        entry.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                    entry.badge?.takeIf { it.isNotBlank() }?.let { badgeText ->
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = colors.primary.copy(alpha = 0.14f),
                            modifier = Modifier.align(Alignment.CenterVertically)
                        ) {
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.primary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                if (descriptionLine.isNotEmpty()) {
                    Text(
                        descriptionLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (sizeParts != null) {
                    Text(
                        text = buildAnnotatedString {
                            withStyle(
                                SpanStyle(
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum"
                                )
                            ) {
                                append(sizeParts.value)
                            }
                            append(" ${sizeParts.unit}")
                        },
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            fontWeight = FontWeight.Normal
                        ),
                        color = colors.onSurfaceVariant.copy(alpha = 0.82f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (state is SkinInstallState.Failed) {
                    Text(
                        state.reason,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.error,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            when (state) {
                SkinInstallState.BuiltIn -> SkinActionPill("使用", primary = false, onClick = onSelect)
                SkinInstallState.RemoteAvailable -> SkinActionPill("下载", primary = true, onClick = onDownload)
                is SkinInstallState.ComingSoon -> {
                    val label = SkinReleaseSchedule.formatCountdownLabel(
                        releaseAtEpochMs = state.releaseAtEpochMs,
                        fallbackLabel = state.label,
                        nowEpochMs = nowMs
                    )
                    SkinStatusBadge(label = label)
                }
                is SkinInstallState.RequiresAppUpgrade -> SkinStatusBadge(
                    label = "需 v${state.minAppVersion}+"
                )
                is SkinInstallState.Downloading -> Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${state.progress}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    SkinActionPill("取消", primary = false, onClick = onCancel)
                }
                SkinInstallState.Installing -> Text(
                    "校验中…",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant
                )
                is SkinInstallState.Installed -> FlowRow(
                    modifier = Modifier.widthIn(max = 128.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    if (state.hasUpdate) {
                        SkinActionPill("更新", primary = true, onClick = onUpdate)
                    }
                    SkinActionPill("使用", primary = false, onClick = onSelect)
                    if (state.removable) {
                        SkinDangerGhostButton("删除", onClick = onDelete)
                    }
                }
                is SkinInstallState.Active -> FlowRow(
                    modifier = Modifier.widthIn(max = 128.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    if (state.hasUpdate) {
                        SkinActionPill("更新", primary = true, onClick = onUpdate)
                    }
                    Text(
                        "✓ 使用中",
                        color = colors.primary,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    if (state.removable) {
                        SkinDangerGhostButton("删除", onClick = onDelete)
                    }
                }
                is SkinInstallState.Failed -> SkinActionPill("重试", primary = true, onClick = onDownload)
            }
        }

        if (state is SkinInstallState.Downloading) {
            LinearProgressIndicator(
                progress = { (state.progress / 100f).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(999.dp))
            )
        }
    }
}

@Composable
private fun SkinStatusBadge(label: String) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .defaultMinSize(minHeight = 32.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(colors.surfaceContainerHigh)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun SkinActionPill(label: String, primary: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .defaultMinSize(minHeight = 36.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(if (primary) colors.primary else colors.primaryContainer)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (primary) colors.onPrimary else colors.onPrimaryContainer,
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            ),
            maxLines = 1
        )
    }
}

@Composable
private fun SkinDangerGhostButton(label: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .defaultMinSize(minHeight = 36.dp)
            .clip(RoundedCornerShape(24.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = colors.error,
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            ),
            maxLines = 1
        )
    }
}

private data class SkinSizeParts(val value: String, val unit: String)

private fun formatSkinSizeParts(bytes: Long?): SkinSizeParts? {
    if (bytes == null || bytes <= 0L) return null
    if (bytes < 1024L * 1024L) {
        return SkinSizeParts(value = max(1, (bytes / 1024.0).roundToInt()).toString(), unit = "KB")
    }
    val mb = ((bytes * 10.0) / (1024.0 * 1024.0)).roundToInt() / 10.0
    return SkinSizeParts(value = mb.toString(), unit = "MB")
}

@Composable
private fun SkinPreview(
    imageUri: String?,
    modifier: Modifier,
    title: String? = null,
    contentDescription: String? = title
) {
    var asyncSucceeded by remember(imageUri) { mutableStateOf(false) }
    Box(
        modifier.drawBehind {
            drawRect(Brush.linearGradient(0f to Color(0xFF66376F), .65f to Color(0xFFE34F6B), 1f to Color(0xFFFF9766)))
            drawCircle(Color(0x77FFFFFF), size.width * .10f, Offset(size.width * .78f, size.height * .26f))
            drawCircle(Color(0x44FFFFFF), size.width * .18f, Offset(size.width * .90f, size.height * .88f))
        },
        contentAlignment = Alignment.CenterStart
    ) {
        if (imageUri != null) {
            AsyncImage(
                model = imageUri,
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize(),
                alignment = BiasAlignment(-.66f, 0f),
                contentScale = ContentScale.Crop,
                onState = { state -> asyncSucceeded = state is AsyncImagePainter.State.Success }
            )
        }
        if (title != null && !asyncSucceeded) {
            Text(
                title, Modifier.padding(start = 24.dp), color = Color.White,
                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold
            )
        }
    }
}
