package com.caityuantong.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.caityuantong.app.ui.theme.DangerRed
import com.caityuantong.app.ui.theme.DangerRedDark
import com.caityuantong.app.ui.theme.Elevation
import com.caityuantong.app.ui.theme.Shapes
import com.caityuantong.app.ui.theme.Space
import com.caityuantong.app.ui.theme.Stroke
import com.caityuantong.app.ui.theme.WarnOrange
import com.caityuantong.app.ui.theme.WarnOrangeDark

/** 当前是否深色配色（用于把固定的提示色换成更适合深色背景的亮色）。 */
@Composable
fun isDarkUi(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

/** 警告橙：浅色下是深橙，深色下自动提亮，保证可读。 */
@Composable
fun AppWarnColor(): Color = if (isDarkUi()) WarnOrangeDark else WarnOrange

/** 过期/危险红：浅色下是深红，深色下自动提亮，保证可读。 */
@Composable
fun AppDangerColor(): Color = if (isDarkUi()) DangerRedDark else DangerRed

@Composable
fun SectionCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = Space.page, vertical = Space.s),
        shape = Shapes.card,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = Elevation.card,
        shadowElevation = Elevation.card,
        border = BorderStroke(Stroke.hairline, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    ) {
        Column(Modifier.padding(Space.cardInner)) { content() }
    }
}

@Composable
fun Pill(text: String, fg: Color, bg: Color, modifier: Modifier = Modifier) {
    Box(modifier.background(bg, Shapes.pill).padding(horizontal = Space.chip, vertical = Space.xs)) {
        Text(text, color = fg, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun Header(title: String, subtitle: String? = null, trailing: @Composable (() -> Unit)? = null, leading: @Composable (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().padding(start = Space.pageWide, end = Space.pageWide, top = Space.l, bottom = Space.gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) { leading(); Spacer(Modifier.width(Space.chip)) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (trailing != null) trailing()
    }
}

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, shape = Shapes.button, modifier = modifier) { Text(text) }
}

@Composable
fun OutlineButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, enabled = enabled, shape = Shapes.button, modifier = modifier) { Text(text) }
}

@Composable
fun LoadingText(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(Space.l), strokeWidth = 2.dp)
        Spacer(Modifier.width(Space.chip))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun PasswordField(value: String, onChange: (String) -> Unit, label: String, enabled: Boolean = true) {
    var visible = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, singleLine = true,
        enabled = enabled, shape = Shapes.field, modifier = Modifier.fillMaxWidth(),
        visualTransformation = if (visible.value) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = { TextButton(onClick = { visible.value = !visible.value }) { Text(if (visible.value) "隐藏" else "显示", fontSize = 12.sp) } },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
    )
}

/** 一处小错误/提示条：不把失败伪装成成功。 */
@Composable
fun NoticeBox(text: String, fg: Color, bg: Color, modifier: Modifier = Modifier, compact: Boolean = false) {
    Box(
        modifier.fillMaxWidth().clip(Shapes.field).background(bg)
            .padding(horizontal = Space.m, vertical = if (compact) Space.s else Space.chip),
    ) {
        Text(text, color = fg, style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun EmptyState(icon: String, title: String, body: String, action: (@Composable () -> Unit)? = null) {
    Column(
        Modifier.fillMaxWidth().padding(Space.xxxl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.s),
    ) {
        Text(icon, fontSize = 40.sp)
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (action != null) { Spacer(Modifier.height(Space.xs)); action() }
    }
}

/** 简单的圆点状态徽标。 */
@Composable
fun Dot(color: Color, modifier: Modifier = Modifier) {
    Box(modifier.size(Space.chip).clip(CircleShape).background(color))
}