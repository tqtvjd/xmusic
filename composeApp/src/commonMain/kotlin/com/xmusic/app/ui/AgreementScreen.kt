package com.xmusic.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.app.agreement.AgreementDocument
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.theme.XMusicSpacing
import kotlin.math.hypot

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
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        // 与 HTML 原型一致：品牌色光晕固定在顶部中央，并在最远角距离 56% 处淡出。
        val glowRadius = hypot(constraints.maxWidth / 2f, constraints.maxHeight.toFloat()) * 0.56f
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            colors.primary.copy(alpha = 0.22f),
                            colors.primary.copy(alpha = 0f)
                        ),
                        center = Offset(constraints.maxWidth / 2f, 0f),
                        radius = glowRadius.coerceAtLeast(1f)
                    )
                )
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(start = 22.dp, end = 22.dp, top = 52.dp, bottom = 22.dp)
        ) {
            AgreementHero(modifier = Modifier.align(Alignment.CenterHorizontally))
            Spacer(modifier = Modifier.height(14.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(2.dp)
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = colors.surface,
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, colors.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(
                            start = 16.dp,
                            end = 16.dp,
                            top = 18.dp,
                            bottom = 20.dp
                        )
                    ) {
                        AgreementDocumentContent()
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            Button(
                onClick = onAccept,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .shadow(
                        elevation = 10.dp,
                        shape = CircleShape,
                        ambientColor = colors.primary.copy(alpha = 0.30f),
                        spotColor = colors.primary.copy(alpha = 0.30f)
                    ),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primary,
                    contentColor = colors.onPrimary
                ),
                elevation = ButtonDefaults.buttonElevation(
                    defaultElevation = 0.dp,
                    pressedElevation = 0.dp,
                    focusedElevation = 0.dp,
                    hoveredElevation = 0.dp,
                    disabledElevation = 0.dp
                ),
                contentPadding = PaddingValues(0.dp)
            ) {
                Text(
                    text = "同意并继续",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            TextButton(
                onClick = onReject,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp),
                contentPadding = PaddingValues(0.dp)
            ) {
                Text(
                    text = "不同意，退出应用",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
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
                    Column(
                        modifier = Modifier.padding(
                            start = 16.dp,
                            end = 16.dp,
                            top = 18.dp,
                            bottom = 20.dp
                        )
                    ) {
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
        VinylWaveLogo(size = 56.dp)
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "XMusic",
            fontSize = 24.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.4).sp,
            color = colors.onSurface
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "用户许可协议与免责声明",
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = colors.onSurface
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "首次使用前请完整阅读以下条款。同意后方可使用本软件。",
            modifier = Modifier.widthIn(max = 300.dp),
            fontSize = 12.sp,
            lineHeight = 19.2.sp,
            textAlign = TextAlign.Center,
            color = colors.onSurfaceVariant
        )
    }
}

/**
 * 黑胶声波标识：与 HTML 原型 `getLogoSvg('vinyl-wave')` 一致的圆角方块、双环黑胶与圆润 X。
 */
@Composable
private fun VinylWaveLogo(size: Dp = 56.dp) {
    val colors = MaterialTheme.colorScheme
    Canvas(modifier = Modifier.size(size)) {
        // 画布按原型 120x120 viewBox 等比缩放
        val unit = this.size.minDimension / 120f
        val boxTopLeft = Offset(4f * unit, 4f * unit)
        val boxSize = Size(112f * unit, 112f * unit)
        val boxCorner = CornerRadius(30f * unit, 30f * unit)
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(colors.primary, colors.onPrimaryContainer),
                start = Offset(12f * unit, 8f * unit),
                end = Offset(108f * unit, 112f * unit)
            ),
            topLeft = boxTopLeft,
            size = boxSize,
            cornerRadius = boxCorner
        )
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(Color.White.copy(alpha = 0.28f), Color.Transparent),
                start = Offset(20f * unit, 12f * unit),
                end = Offset(90f * unit, 90f * unit)
            ),
            topLeft = boxTopLeft,
            size = boxSize,
            cornerRadius = boxCorner
        )
        val center = Offset(60f * unit, 60f * unit)
        drawCircle(
            color = Color.White.copy(alpha = 0.16f),
            radius = 42f * unit,
            center = center,
            style = Stroke(width = 2f * unit)
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.12f),
            radius = 32f * unit,
            center = center,
            style = Stroke(width = 1.5f * unit)
        )
        drawLine(
            color = Color.White,
            start = Offset(38f * unit, 38f * unit),
            end = Offset(82f * unit, 82f * unit),
            strokeWidth = 13f * unit,
            cap = StrokeCap.Round
        )
        drawLine(
            color = Color.White.copy(alpha = 0.90f),
            start = Offset(82f * unit, 38f * unit),
            end = Offset(38f * unit, 82f * unit),
            strokeWidth = 13f * unit,
            cap = StrokeCap.Round
        )
        drawCircle(color = colors.primary, radius = 7f * unit, center = center)
        drawCircle(color = Color.White, radius = 3.2f * unit, center = center)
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
