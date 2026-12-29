package com.xmusic.feature.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.xmusic.core.designsystem.component.secondaryHeader
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.theme.LocalAvailableFestivalSkin
import com.xmusic.core.designsystem.theme.LocalFestivalSkin
import com.xmusic.core.designsystem.theme.XMusicSpacing
import com.xmusic.core.model.MissingSkinHint
import com.xmusic.core.model.SkinIndexEntry
import com.xmusic.core.model.SkinInstallState
import com.xmusic.core.model.SkinSchemaConstants
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
internal fun SettingsBackBar(label: String, onBack: () -> Unit) {
    val ink = LocalFestivalSkin.current?.color("header.foreground")
    Row(
        Modifier.fillMaxWidth()
            .secondaryHeader(art = "headerLite")
            .height(48.dp)
            .padding(horizontal = XMusicSpacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(XMusicIcons.ArrowBack, label, Modifier.size(22.dp), ink ?: MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            label, Modifier.padding(start = 4.dp),
            style = MaterialTheme.typography.titleMedium,
            color = ink ?: MaterialTheme.colorScheme.onSurface
        )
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
    onDismissMissingHint: () -> Unit = {}
) {
    val active = LocalFestivalSkin.current
    val available = LocalAvailableFestivalSkin.current
    val colors = MaterialTheme.colorScheme
    var pendingDeleteEntry by remember { mutableStateOf<SkinIndexEntry?>(null) }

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
            SettingsBackBar("返回设置", onBack)
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = XMusicSpacing.lg, vertical = 10.dp)
            ) {
                Text("主题皮肤", style = MaterialTheme.typography.headlineMedium, color = colors.onSurface)
                if (missingSkinHint != null) {
                    MissingSkinBanner(
                        hint = missingSkinHint,
                        onRestore = { onDownload(missingSkinHint.id) },
                        onDismiss = onDismissMissingHint
                    )
                }
                if (isOffline) {
                    Text(
                        "当前离线，仅显示本地已安装主题",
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

@Composable
private fun SkinOptionRow(
    entry: SkinIndexEntry,
    state: SkinInstallState,
    previewUri: String?,
    onSelect: () -> Unit,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onUpdate: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val sizeText = formatSkinBytes(entry.sizeBytes)
    val metaLine = buildList {
        if (entry.description.isNotBlank()) add(entry.description)
        if (!entry.builtin) {
            val verText = when (state) {
                is SkinInstallState.Installed ->
                    if (state.hasUpdate) "v${state.version} → v${entry.version}" else "v${state.version}"
                is SkinInstallState.Active ->
                    if (state.hasUpdate) "v${state.version} → v${entry.version}" else "v${state.version}"
                else -> "v${entry.version}"
            }
            add(listOfNotNull(verText, sizeText).joinToString(" · "))
        }
    }.joinToString(" · ")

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
                Text(
                    entry.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (metaLine.isNotBlank()) {
                    Text(
                        metaLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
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
                is SkinInstallState.Installed -> SkinActionPill("使用", primary = false, onClick = onSelect)
                is SkinInstallState.Active -> Text(
                    "✓ 使用中",
                    color = colors.primary,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                is SkinInstallState.Failed -> SkinActionPill("重试", primary = true, onClick = onDownload)
            }
        }

        if (state is SkinInstallState.Downloading) {
            LinearProgressIndicator(
                progress = { (state.progress / 100f).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(999.dp))
            )
        }

        val hasUpdate = (state is SkinInstallState.Installed && state.hasUpdate) ||
            (state is SkinInstallState.Active && state.hasUpdate)
        val removable = (state is SkinInstallState.Installed && state.removable) ||
            (state is SkinInstallState.Active && state.removable)
        if (hasUpdate || removable) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (hasUpdate) {
                    SkinActionPill("更新至 v${entry.version}", primary = true, onClick = onUpdate)
                }
                if (removable) {
                    TextButton(onClick = onDelete) {
                        Text("删除本地皮肤", color = colors.error, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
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
            style = MaterialTheme.typography.labelLarge
        )
    }
}

private fun formatSkinBytes(bytes: Long?): String? {
    if (bytes == null || bytes <= 0L) return null
    if (bytes < 1024L * 1024L) return "${max(1, (bytes / 1024.0).roundToInt())} KB"
    val mb = ((bytes * 10.0) / (1024.0 * 1024.0)).roundToInt() / 10.0
    return "$mb MB"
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
