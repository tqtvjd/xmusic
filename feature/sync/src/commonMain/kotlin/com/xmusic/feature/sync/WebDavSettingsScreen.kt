package com.xmusic.feature.sync

import com.xmusic.core.designsystem.component.XMusicResultDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import com.xmusic.core.designsystem.component.secondaryHeader
import com.xmusic.core.designsystem.theme.LocalFestivalSkin
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.feature.sync.WebDavSyncUiState
import com.xmusic.core.designsystem.component.XMusicErrorBanner
import com.xmusic.core.designsystem.theme.XMusicRadius
import com.xmusic.core.designsystem.theme.XMusicSpacing
import com.xmusic.core.designsystem.theme.xmusicChoice
import com.xmusic.core.model.WebDavRestoreMode

/**
 * WebDAV 云端同步设置三级页面：支持服务器配置、连通性测试、手动备份与合并/覆盖恢复。
 */
@Composable
fun WebDavSettingsScreen(
    state: WebDavSyncUiState,
    onBack: () -> Unit,
    onServerUrlChange: (String) -> Unit,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onRemoteDirChange: (String) -> Unit,
    onIncludeScriptsChange: (Boolean) -> Unit,
    onTestConnection: (Boolean) -> Unit,
    onBackupNow: (Boolean) -> Unit,
    onRestoreNow: (WebDavRestoreMode, Boolean) -> Unit,
    onRecoverCredentials: () -> Unit,
    onDismissMessage: () -> Unit,
    modifier: Modifier = Modifier
) {
    state.statusMessage?.let { message ->
        XMusicResultDialog(
            "WebDAV",
            listOfNotNull(message, state.errorMessage).joinToString("\n"),
            onDismissMessage
        )
    }
    var passwordVisible by remember { mutableStateOf(false) }
    var showRestoreDialog by remember { mutableStateOf(false) }
    var selectedRestoreMode by remember { mutableStateOf(WebDavRestoreMode.MERGE) }
    var httpAction by remember(state.config) { mutableStateOf<((Boolean) -> Unit)?>(null) }
    val canEdit = !state.isBusy && !state.isConfigLoading
    val canSync = canEdit && !state.credentialsUnavailable
    val runOperation: ((Boolean) -> Unit) -> Unit = { action ->
        if (state.config.usesInsecureHttp && state.config.isConfigured) {
            httpAction = action
        } else {
            action(false)
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
        ) {
            val headerInk = LocalFestivalSkin.current?.color("header.foreground")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .secondaryHeader(art = "headerLite")
                    .height(48.dp)
                    .padding(horizontal = XMusicSpacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = XMusicIcons.ArrowBack,
                        contentDescription = "返回设置",
                        tint = headerInk ?: MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "返回设置",
                    style = MaterialTheme.typography.titleMedium,
                    color = headerInk ?: MaterialTheme.colorScheme.onSurface
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = XMusicSpacing.lg)
            ) {
                Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("WebDAV 同步", Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
                    val status = when {
                        state.isConfigLoading -> "读取中"
                        state.credentialsUnavailable -> "凭据失效"
                        state.isBusy -> "连接中"
                        state.errorMessage != null -> "操作失败"
                        state.config.isConfigured -> "已配置"
                        else -> "未配置"
                    }
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surface) {
                        Text(status, Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                state.errorMessage?.takeIf { state.statusMessage == null }?.let { err ->
                    XMusicErrorBanner(
                        message = err,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                }

                if (state.credentialsUnavailable) {
                    WebDavCredentialRecovery(
                        canSave = canEdit && state.config.username.isNotBlank(),
                        onSave = onRecoverCredentials
                    )
                }

                val fieldColors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent
                )
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(XMusicRadius.md),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("服务器与账户", fontWeight = FontWeight.Bold)
                        TextField(shape = RoundedCornerShape(14.dp), colors = fieldColors,
                            value = state.config.serverUrl,
                            onValueChange = onServerUrlChange,
                            label = { Text("服务器地址") },
                            placeholder = { Text("如 https://dav.jianguoyun.com/dav/") },
                            singleLine = true,
                            enabled = canEdit,
                            modifier = Modifier.fillMaxWidth()
                        )
                        TextField(shape = RoundedCornerShape(14.dp), colors = fieldColors,
                            value = state.config.username,
                            onValueChange = onUsernameChange,
                            label = { Text("用户名") },
                            singleLine = true,
                            enabled = canEdit,
                            modifier = Modifier.fillMaxWidth()
                        )
                        TextField(shape = RoundedCornerShape(14.dp), colors = fieldColors,
                            value = state.config.password,
                            onValueChange = onPasswordChange,
                            label = { Text("密码 / 应用专用密码") },
                            singleLine = true,
                            enabled = canEdit,
                            visualTransformation = if (passwordVisible) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            trailingIcon = {
                                IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                    Icon(
                                        imageVector = if (passwordVisible) {
                                            XMusicIcons.VisibilityOff
                                        } else {
                                            XMusicIcons.Visibility
                                        },
                                        contentDescription = if (passwordVisible) "隐藏密码" else "显示密码",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(XMusicRadius.md)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("备份选项", fontWeight = FontWeight.Bold)
                        TextField(shape = RoundedCornerShape(14.dp), colors = fieldColors,
                            value = state.config.remoteDir,
                            onValueChange = onRemoteDirChange,
                            label = { Text("远程备份目录") },
                            placeholder = { Text("/XMusic") },
                            singleLine = true,
                            enabled = canEdit,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "备份包含已导入音源脚本",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "勾选后将同步自定义 .js 音源元数据（不含密码）",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Switch(
                                checked = state.config.includeScripts,
                                onCheckedChange = onIncludeScriptsChange,
                                enabled = canEdit
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                OutlinedButton(
                    onClick = { runOperation(onTestConnection) },
                    enabled = canSync,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (state.isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text("测试连接")
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { runOperation(onBackupNow) },
                        enabled = canSync,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = XMusicIcons.CloudUpload,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("立即备份", fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                        onClick = { showRestoreDialog = true },
                        enabled = canSync,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = XMusicIcons.CloudDownload,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("从云端恢复", fontWeight = FontWeight.SemiBold)
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "备份文件将保存在远程目录下的 xmusic-backup.json，包含：收藏分组、试听记录、显示与播放偏好、最近播放进度。账号密码仅保存在本地，不会上传到云端。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(28.dp))
            }
        }
    }

    if (showRestoreDialog) {
        AlertDialog(
            onDismissRequest = { showRestoreDialog = false },
            title = { Text("选择恢复模式") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    WebDavRestoreMode.entries.forEach { mode ->
                        val selected = selectedRestoreMode == mode
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .xmusicChoice(selected, RoundedCornerShape(10.dp), MaterialTheme.colorScheme)
                                .clickable { selectedRestoreMode = mode }
                                .padding(vertical = 6.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = { selectedRestoreMode = mode }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = mode.displayName,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = mode.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRestoreDialog = false
                        val mode = selectedRestoreMode
                        runOperation { allowHttp -> onRestoreNow(mode, allowHttp) }
                    }
                ) {
                    Text("开始恢复")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreDialog = false }) {
                    Text("取消")
                }
            }
        )
    }

    httpAction?.let { action ->
        AlertDialog(
            onDismissRequest = { httpAction = null },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(22.dp),
            title = { Text("使用 HTTP 连接？", fontSize = 18.sp, fontWeight = FontWeight.Bold) },
            text = {
                Text("HTTP 不加密。继续后，WebDAV 用户名、密码和备份数据可能在传输途中被读取。服务器支持 HTTPS 时，请先修改地址。")
            },
            dismissButton = { TextButton(onClick = { httpAction = null }) { Text("取消") } },
            confirmButton = {
                TextButton(onClick = {
                    httpAction = null
                    action(true)
                }) { Text("继续连接") }
            }
        )
    }
}

@Composable
private fun WebDavCredentialRecovery(canSave: Boolean, onSave: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = colors.surface,
        shape = RoundedCornerShape(XMusicRadius.md),
        border = BorderStroke(1.dp, colors.error),
        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(
                text = "WebDAV 凭据无法读取，请重新输入用户名与密码。服务器地址和远程备份目录已保留。",
                style = MaterialTheme.typography.bodySmall,
                fontSize = 12.sp,
                color = colors.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
            Box(
                modifier = Modifier.heightIn(min = 48.dp)
                    .clip(CircleShape)
                    .clickable(enabled = canSave, role = Role.Button, onClick = onSave),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    color = colors.surfaceContainerHigh.copy(alpha = if (canSave) 1f else 0.5f),
                    shape = CircleShape
                ) {
                    Box(
                        modifier = Modifier.heightIn(min = 28.dp).padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "保存凭据",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface.copy(alpha = if (canSave) 1f else 0.5f)
                        )
                    }
                }
            }
        }
    }
}
