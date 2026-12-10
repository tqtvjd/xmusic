package com.xmusic.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.app.agreement.AgreementDocument
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.theme.XMusicSpacing

/**
 * 首次启动许可协议门禁页：未同意前不可进入主界面，拒绝则退出应用。
 */
@Composable
fun AgreementGateScreen(
    onAccept: () -> Unit,
    onReject: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        colors.primary.copy(alpha = 0.16f),
                        colors.background
                    )
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(start = 22.dp, end = 22.dp, top = 16.dp, bottom = 22.dp)
        ) {
            AgreementHero(modifier = Modifier.align(Alignment.CenterHorizontally))
            Spacer(modifier = Modifier.height(14.dp))
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                color = colors.surface,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, colors.outlineVariant)
            ) {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 18.dp)
                ) {
                    AgreementDocumentContent()
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            Button(
                onClick = onAccept,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = CircleShape
            ) {
                Text(
                    text = "同意并继续",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            TextButton(
                onClick = onReject,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "不同意，退出应用",
                    fontSize = 12.5.sp,
                    color = colors.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * 设置 → 关于中的独立协议文档页。
 */
@Composable
fun AgreementDocumentScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = colors.background,
        modifier = modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .padding(horizontal = XMusicSpacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = XMusicIcons.ArrowBack,
                        contentDescription = "返回设置",
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "返回设置",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = XMusicSpacing.lg)
            ) {
                Text(
                    text = "用户许可协议",
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.onSurface,
                    modifier = Modifier.padding(top = 4.dp, bottom = 10.dp)
                )
                Text(
                    text = "当前状态：已同意 · 协议版本 ${AgreementDocument.VERSION_NAME}",
                    fontSize = 12.sp,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = colors.surface,
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, colors.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp)) {
                        AgreementDocumentContent()
                    }
                }
                Spacer(modifier = Modifier.height(28.dp))
            }
        }
    }
}

@Composable
private fun AgreementHero(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AgreementLogo()
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "XMusic",
            fontSize = 24.sp,
            fontWeight = FontWeight.ExtraBold,
            color = colors.onSurface
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "用户许可协议与免责声明",
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = colors.onSurface
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "首次使用前请完整阅读以下条款。同意后方可使用本软件。",
            modifier = Modifier.widthIn(max = 300.dp),
            fontSize = 12.sp,
            lineHeight = 18.sp,
            textAlign = TextAlign.Center,
            color = colors.onSurfaceVariant
        )
    }
}

/**
 * 黑胶风格应用标识：外圈品牌色、内圈深色唱片与播放符号。
 */
@Composable
private fun AgreementLogo(size: Dp = 56.dp) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(size)
            .background(
                brush = Brush.linearGradient(
                    colors = listOf(colors.primary, colors.onPrimaryContainer)
                ),
                shape = CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(size * 0.78f)
                .background(Color.Black.copy(alpha = 0.68f), CircleShape)
                .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = XMusicIcons.PlayArrow,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(size * 0.38f)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AgreementDocumentContent() {
    val colors = MaterialTheme.colorScheme
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        AgreementDocument.tags.forEach { tag ->
            Surface(
                color = colors.primaryContainer,
                contentColor = colors.onPrimaryContainer,
                shape = CircleShape
            ) {
                Text(
                    text = tag,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
    Spacer(modifier = Modifier.height(14.dp))
    Text(
        text = AgreementDocument.INTRO,
        fontSize = 12.5.sp,
        lineHeight = 21.sp,
        color = colors.onSurface
    )
    AgreementDocument.sections.forEach { section ->
        Text(
            text = section.title,
            modifier = Modifier.padding(top = 16.dp, bottom = 6.dp),
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = colors.primary
        )
        section.items.forEach { item ->
            Row(modifier = Modifier.padding(bottom = 5.dp)) {
                Text(
                    text = "•",
                    modifier = Modifier.padding(end = 6.dp),
                    fontSize = 12.5.sp,
                    lineHeight = 21.sp,
                    color = colors.onSurface
                )
                Text(
                    text = item,
                    fontSize = 12.5.sp,
                    lineHeight = 21.sp,
                    color = colors.onSurface
                )
            }
        }
    }
    Text(
        text = "协议版本 ${AgreementDocument.VERSION_NAME} · 更新日期 ${AgreementDocument.UPDATED_DATE} · XMusic 项目组",
        modifier = Modifier.padding(top = 16.dp),
        fontSize = 11.sp,
        lineHeight = 17.sp,
        color = colors.onSurfaceVariant
    )
}
