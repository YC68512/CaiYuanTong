package com.caityuantong.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.caityuantong.app.R
import com.caityuantong.app.data.personalization.CUSTOM_AVATAR
import com.caityuantong.app.data.personalization.PersonalizationSettings
import com.caityuantong.app.data.personalization.SplashStyle
import com.caityuantong.app.ui.theme.LauncherIconManager

/** 冷启动启动页：品牌页 / 问候页（由个性化设置选择；显示约 1 秒后进入主页）。 */
@Composable
fun LaunchSplashScreen(settings: PersonalizationSettings) {
    val ctx = LocalContext.current
    val customAvatar = remember(settings.avatar) { if (settings.avatar == CUSTOM_AVATAR) loadCustomAvatar(ctx) else null }
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(colors.primaryContainer.copy(alpha = 0.9f), colors.background, colors.background)),
        ),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 32.dp)) {
            if (settings.splashStyle == SplashStyle.GREETING) {
                when {
                    customAvatar != null -> Image(
                        bitmap = customAvatar, contentDescription = "头像", contentScale = ContentScale.Crop,
                        modifier = Modifier.size(92.dp).clip(CircleShape),
                    )
                    settings.avatar.isNotBlank() && settings.avatar != "🎓" -> Box(
                        Modifier.size(92.dp).clip(CircleShape).background(colors.surface),
                        contentAlignment = Alignment.Center,
                    ) { Text(settings.avatar, fontSize = 46.sp) }
                    else -> Box(
                        Modifier.size(92.dp).clip(CircleShape).background(Color.White),
                        contentAlignment = Alignment.Center,
                    ) {
                        // 未设置头像（或仍是默认学士帽）时展示学校官方校徽
                        Image(
                            painter = painterResource(R.drawable.huel_emblem), contentDescription = "河南财经政法大学校徽",
                            contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                Spacer(Modifier.height(22.dp))
                // 固定字标「世界小，河财大」：两行同字号，第二行向右缩进形成错位；「河财大」用主题色加粗强调
                Column(horizontalAlignment = Alignment.Start) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "世界小", fontSize = 39.sp, lineHeight = 48.sp, letterSpacing = 6.sp,
                            fontWeight = FontWeight.Medium, color = colors.onBackground.copy(alpha = 0.68f),
                        )
                        Text(
                            "，", fontSize = 39.sp, lineHeight = 48.sp,
                            color = colors.onBackground.copy(alpha = 0.50f),
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "河财大", fontSize = 39.sp, lineHeight = 48.sp, letterSpacing = 6.sp,
                        fontWeight = FontWeight.Bold, color = colors.primary,
                        modifier = Modifier.padding(start = 34.dp),
                    )
                }
                Spacer(Modifier.height(34.dp))
                Text("财院通", style = MaterialTheme.typography.titleMedium, color = colors.primary, fontWeight = FontWeight.Bold)
            } else {
                Image(
                    painter = painterResource(LauncherIconManager.iconRes(settings.appIcon)),
                    contentDescription = null, modifier = Modifier.size(104.dp),
                )
                Spacer(Modifier.height(20.dp))
                Text("财院通", fontSize = 32.sp, fontWeight = FontWeight.Bold, color = colors.onBackground)
                Spacer(Modifier.height(6.dp))
                Text("课表 · 学习 · 生活", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
        }
    }
}
