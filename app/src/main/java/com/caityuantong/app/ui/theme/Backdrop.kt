package com.caityuantong.app.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.material3.MaterialTheme
import com.caityuantong.app.data.personalization.BackdropStyle

/**
 * 页面装饰背景：纯代码绘制的柔和渐变与点缀图案（不使用位图素材），浅色/深色自动适配。
 * 只画在 Scaffold 内容后面，卡片与胶囊底栏保持不透明以保证文字清晰。
 */
@Composable
fun AppBackdrop(style: BackdropStyle, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val bg = MaterialTheme.colorScheme.background
    val primary = MaterialTheme.colorScheme.primary
    val dark = MaterialTheme.colorScheme.background.red + MaterialTheme.colorScheme.background.green + MaterialTheme.colorScheme.background.blue < 1.2f
    val brush: Brush = when (style) {
        BackdropStyle.DEFAULT -> SolidColor(bg)
        BackdropStyle.MIST -> if (dark) Brush.linearGradient(
            listOf(lerp(bg, primary, 0.16f), lerp(bg, Color(0xFF1C8F88), 0.11f), bg),
        ) else Brush.linearGradient(
            listOf(lerp(bg, primary, 0.10f), lerp(bg, Color(0xFF9BDDD6), 0.14f), bg),
        )
        BackdropStyle.PAPER -> if (dark) Brush.verticalGradient(
            listOf(lerp(bg, Color(0xFFFFB77A), 0.06f), bg),
        ) else Brush.verticalGradient(listOf(Color(0xFFFFF8EC), Color(0xFFFFF1E3), bg))
        BackdropStyle.STARS -> if (dark) Brush.verticalGradient(
            listOf(Color(0xFF0B1120), Color(0xFF131A2B), bg),
        ) else Brush.linearGradient(listOf(lerp(bg, primary, 0.08f), bg, lerp(bg, primary, 0.10f)))
    }
    Box(modifier.background(brush)) {
        when (style) {
            BackdropStyle.MIST -> Canvas(Modifier.fillMaxSize()) {
                drawCircle(primary.copy(alpha = if (dark) 0.10f else 0.07f), radius = size.minDimension * 0.52f, center = Offset(size.width * 0.96f, size.height * 0.10f))
                drawCircle(Color(0xFF58BDB3).copy(alpha = if (dark) 0.08f else 0.10f), radius = size.minDimension * 0.42f, center = Offset(size.width * 0.04f, size.height * 0.72f))
                drawCircle(primary.copy(alpha = if (dark) 0.05f else 0.045f), radius = size.minDimension * 0.30f, center = Offset(size.width * 0.82f, size.height * 0.92f))
            }
            BackdropStyle.PAPER -> Canvas(Modifier.fillMaxSize()) {
                val fiber = if (dark) Color(0xFFFFD8B0).copy(alpha = 0.035f) else Color(0xFF8B6B4A).copy(alpha = 0.055f)
                for (i in 0 until 42) {
                    val x = ((i * 97 + 13) % 101) / 100f * size.width
                    val y = ((i * 53 + 7) % 103) / 100f * size.height
                    drawCircle(fiber, radius = 1.1f + (i % 3) * 0.5f, center = Offset(x, y))
                }
            }
            BackdropStyle.STARS -> Canvas(Modifier.fillMaxSize()) {
                val cols = 7; val rows = 15
                val star = if (dark) Color.White.copy(alpha = 0.42f) else primary.copy(alpha = 0.12f)
                val starWarm = if (dark) Color(0xFFFFE2A8).copy(alpha = 0.46f) else primary.copy(alpha = 0.10f)
                for (r in 0 until rows) for (c in 0 until cols) {
                    val x = ((c + 0.30f + (r % 2) * 0.45f + ((r * 7 + c * 3) % 5) * 0.035f) / cols) * size.width
                    val y = ((r + 0.35f + ((c * 7 + r * 2) % 5) * 0.07f) / rows) * size.height
                    val radius = 1.0f + ((r * 3 + c * 5) % 4) * 0.55f
                    drawCircle(if ((r + c) % 5 == 0) starWarm else star, radius = radius, center = Offset(x, y))
                }
            }
            else -> Unit
        }
        content()
    }
}
