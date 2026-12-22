package com.xmusic.feature.mine

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

const val FEEDBACK_MESSAGE_MIN_LENGTH = 5
const val FEEDBACK_MESSAGE_MAX_LENGTH = 500
const val FEEDBACK_CONTACT_MAX_LENGTH = 100

/**
 * 意见反馈弹窗不可变状态（对齐 H5 原型 `docs/ui-prototype/index.html`）。
 */
data class UserFeedbackUiState(
    val visible: Boolean = false,
    val message: String = "",
    val contact: String = "",
    val includeDiagnostics: Boolean = true,
    val isSubmitting: Boolean = false,
    val errorMessage: String? = null
)

/**
 * 意见反馈居中弹窗（24dp 圆角 Material 3 风格，零副作用）。
 */
@Composable
fun UserFeedbackDialog(
    state: UserFeedbackUiState,
    onMessageChange: (String) -> Unit,
    onContactChange: (String) -> Unit,
    onIncludeDiagnosticsChange: (Boolean) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit
) {
    if (!state.visible) return
    val colors = MaterialTheme.colorScheme
    var messageFocused by remember { mutableStateOf(false) }
    var contactFocused by remember { mutableStateOf(false) }
    val trimmedCount = state.message.trim().length

    Dialog(
        onDismissRequest = { if (!state.isSubmitting) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .widthIn(max = 420.dp),
            shape = RoundedCornerShape(24.dp),
            color = colors.surface,
            tonalElevation = 0.dp,
            shadowElevation = 12.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 18.dp)
            ) {
                Text(
                    text = "意见反馈",
                    color = colors.onSurface,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "遇到闪退、播放异常或有改进建议，欢迎告诉我们。",
                    color = colors.onSurfaceVariant,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
                Spacer(Modifier.height(14.dp))

                // 反馈正文多行输入框 + 右下角实时字数统计
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(116.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surfaceContainer)
                        .then(
                            if (messageFocused) {
                                Modifier.border(2.dp, colors.primary, RoundedCornerShape(14.dp))
                            } else {
                                Modifier
                            }
                        )
                ) {
                    BasicTextField(
                        value = state.message,
                        onValueChange = { raw ->
                            if (!state.isSubmitting) {
                                onMessageChange(raw.take(FEEDBACK_MESSAGE_MAX_LENGTH))
                            }
                        },
                        enabled = !state.isSubmitting,
                        textStyle = TextStyle(
                            color = colors.onSurface,
                            fontSize = 14.sp,
                            lineHeight = 21.sp
                        ),
                        cursorBrush = SolidColor(colors.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(116.dp)
                            .onFocusChanged { messageFocused = it.isFocused }
                            .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 26.dp),
                        decorationBox = { innerTextField ->
                            if (state.message.isEmpty()) {
                                Text(
                                    text = "请描述遇到的问题或改进建议（至少 $FEEDBACK_MESSAGE_MIN_LENGTH 个字）",
                                    color = colors.onSurfaceVariant.copy(alpha = 0.72f),
                                    fontSize = 14.sp,
                                    lineHeight = 21.sp
                                )
                            }
                            innerTextField()
                        }
                    )
                    Text(
                        text = "$trimmedCount / $FEEDBACK_MESSAGE_MAX_LENGTH",
                        color = colors.onSurfaceVariant,
                        fontSize = 11.sp,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 12.dp, bottom = 8.dp)
                    )
                }

                Spacer(Modifier.height(12.dp))

                // 可选联系方式输入框
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surfaceContainer)
                        .then(
                            if (contactFocused) {
                                Modifier.border(2.dp, colors.primary, RoundedCornerShape(14.dp))
                            } else {
                                Modifier
                            }
                        )
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    BasicTextField(
                        value = state.contact,
                        onValueChange = { raw ->
                            if (!state.isSubmitting) {
                                onContactChange(raw.replace("\n", "").take(FEEDBACK_CONTACT_MAX_LENGTH))
                            }
                        },
                        enabled = !state.isSubmitting,
                        singleLine = true,
                        textStyle = TextStyle(
                            color = colors.onSurface,
                            fontSize = 14.sp
                        ),
                        cursorBrush = SolidColor(colors.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { contactFocused = it.isFocused },
                        decorationBox = { innerTextField ->
                            if (state.contact.isEmpty()) {
                                Text(
                                    text = "联系方式（选填，如邮箱 / QQ / 微信）",
                                    color = colors.onSurfaceVariant.copy(alpha = 0.72f),
                                    fontSize = 14.sp
                                )
                            }
                            innerTextField()
                        }
                    )
                }

                Spacer(Modifier.height(12.dp))

                // 默认勾选：附带脱敏诊断日志
                val diagBg = if (state.includeDiagnostics) colors.primaryContainer else colors.surfaceContainer
                val diagTitleColor = if (state.includeDiagnostics) colors.onPrimaryContainer else colors.onSurface
                val diagSubColor = if (state.includeDiagnostics) {
                    colors.onPrimaryContainer.copy(alpha = 0.84f)
                } else {
                    colors.onSurfaceVariant
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(diagBg)
                        .clickable(
                            enabled = !state.isSubmitting,
                            role = Role.Checkbox,
                            onClick = { onIncludeDiagnosticsChange(!state.includeDiagnostics) }
                        )
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Checkbox(
                        checked = state.includeDiagnostics,
                        onCheckedChange = null,
                        enabled = !state.isSubmitting,
                        colors = CheckboxDefaults.colors(
                            checkedColor = colors.primary,
                            checkmarkColor = colors.onPrimary
                        ),
                        modifier = Modifier.padding(top = 2.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "附带脱敏诊断日志",
                            color = diagTitleColor,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "包含应用版本、设备型号、播放状态及脱敏运行轨迹，不含音源脚本与个人隐私。",
                            color = diagSubColor,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                }

                if (!state.errorMessage.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = state.errorMessage,
                        color = colors.error,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                } else {
                    Spacer(Modifier.height(10.dp))
                }

                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismiss,
                        enabled = !state.isSubmitting,
                        modifier = Modifier.heightIn(min = 44.dp)
                    ) {
                        Text("取消")
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = onSubmit,
                        enabled = !state.isSubmitting,
                        modifier = Modifier.heightIn(min = 44.dp),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
                    ) {
                        if (state.isSubmitting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = colors.onPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("提交中")
                        } else {
                            Text("提交反馈")
                        }
                    }
                }
            }
        }
    }
}
