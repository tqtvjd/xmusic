package com.xmusic.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** 插画独立于皮肤包，打开提醒无需下载任何皮肤资源。 */
@Composable
internal fun SpringInviteDialog(onDismiss: () -> Unit, onSettings: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val progress = remember { Animatable(0f) }
        LaunchedEffect(Unit) { progress.animateTo(1f, tween(360)) }
        val shape = RoundedCornerShape(28.dp)
        BoxWithConstraints(
            Modifier.padding(horizontal = 20.dp).width(332.dp).graphicsLayer {
                alpha = progress.value
                scaleX = 0.94f + 0.06f * progress.value
                scaleY = scaleX
                translationY = 14.dp.toPx() * (1f - progress.value)
            }.background(
                Brush.radialGradient(listOf(Color(0xFFDF3921), Color(0xFFA5101B), Color(0xFF76091A))),
                shape
            ).border(1.dp, Color(0xFFF7CB80), shape)
                .padding(6.dp).border(1.dp, Color(0x66FFDB89), RoundedCornerShape(22.dp))
        ) {
            val titleSize = (maxWidth.value / 9.6f).coerceIn(22f, 31f)
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 4.dp, bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Image(
                    painterResource(R.drawable.spring_invite), contentDescription = null,
                    modifier = Modifier.fillMaxWidth(0.97f), contentScale = ContentScale.FillWidth
                )
                Row(
                    Modifier.padding(top = 8.dp, bottom = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val line = Modifier.width(45.dp).height(1.dp)
                    val gold = Color(0xFFFFDB89)
                    Spacer(line.background(Brush.horizontalGradient(listOf(Color.Transparent, gold))))
                    Text("2027 · 丁未羊年", color = Color(0xFFFFE5AD), fontSize = 13.sp, letterSpacing = 2.sp)
                    Spacer(line.background(Brush.horizontalGradient(listOf(gold, Color.Transparent))))
                }
                Text(
                    "春节限定主题来啦", Modifier.semantics { heading() },
                    fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, color = Color(0xFFFFF0C6),
                    fontSize = titleSize.sp, lineHeight = (1.35f * titleSize).sp,
                    textAlign = TextAlign.Center, letterSpacing = 2.sp
                )
                Text(
                    "金羊踏云，换上红金唱片听新歌",
                    Modifier.padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 23.dp),
                    color = Color(0xFFFFE2C4), fontSize = 14.sp, lineHeight = 22.sp, textAlign = TextAlign.Center
                )
                val action = Modifier.fillMaxWidth(0.86f).height(50.dp)
                Button(
                    onClick = onSettings,
                    modifier = action.background(
                        Brush.verticalGradient(listOf(Color(0xFFFFEDBA), Color(0xFFFFCA76))), CircleShape
                    ),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent)
                ) {
                    Text("去设置", color = Color(0xFF83111B), fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                }
                Spacer(Modifier.height(4.dp))
                TextButton(onClick = onDismiss, modifier = action) {
                    Text("暂不使用", color = Color(0xFFFFE4C4), fontSize = 14.sp)
                }
            }
        }
    }
}
