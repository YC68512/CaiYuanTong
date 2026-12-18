package com.caityuantong.app.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.caityuantong.app.R
import com.caityuantong.app.data.personalization.AppIconStyle
import com.caityuantong.app.data.personalization.AppPalette
import com.caityuantong.app.data.personalization.BackdropStyle
import com.caityuantong.app.data.personalization.CUSTOM_AVATAR
import com.caityuantong.app.data.personalization.CourseBlockBorder
import com.caityuantong.app.data.personalization.CourseBlockShape
import com.caityuantong.app.data.personalization.FontSizeLevel
import com.caityuantong.app.data.personalization.GreetingStyle
import com.caityuantong.app.data.personalization.PersonalizationSettings
import com.caityuantong.app.data.personalization.Personalizer
import com.caityuantong.app.data.personalization.SplashStyle
import com.caityuantong.app.data.personalization.ThemeMode
import com.caityuantong.app.data.personalization.TimetableDensity
import com.caityuantong.app.data.personalization.TimetableStyle
import com.caityuantong.app.ui.theme.AppBackdrop
import com.caityuantong.app.ui.theme.LauncherIconManager
import com.caityuantong.app.ui.theme.palettePreviewColor
import kotlin.math.roundToInt

private data class ThemePack(
    val name: String,
    val desc: String,
    val dot: Color,
    val transform: (PersonalizationSettings) -> PersonalizationSettings,
)

private val SEASON_PACKS = listOf(
    ThemePack("春日新绿", "青竹 · 晨雾\n柔和课表 · 圆润描边", Color(0xFF117D74)) {
        it.copy(themeMode = ThemeMode.LIGHT, palette = AppPalette.TEAL, backdrop = BackdropStyle.MIST,
            timetableStyle = TimetableStyle.PASTEL, courseBlockShape = CourseBlockShape.ROUNDED, courseBlockBorder = CourseBlockBorder.SOFT)
    },
    ThemePack("金秋校园", "暖阳 · 暖纸\n柔和描边", Color(0xFFA84E0A)) {
        it.copy(themeMode = ThemeMode.LIGHT, palette = AppPalette.ORANGE, backdrop = BackdropStyle.PAPER,
            timetableStyle = TimetableStyle.COLORFUL, courseBlockShape = CourseBlockShape.ROUNDED, courseBlockBorder = CourseBlockBorder.SOFT)
    },
    ThemePack("冬日星夜", "深色 · 星点背景\n自定义夜蓝", Color(0xFF8FA8FF)) {
        it.copy(themeMode = ThemeMode.DARK, palette = AppPalette.CUSTOM, customHue = 222, backdrop = BackdropStyle.STARS,
            timetableStyle = TimetableStyle.COLORFUL, courseBlockShape = CourseBlockShape.ROUNDED, courseBlockBorder = CourseBlockBorder.SOFT)
    },
    ThemePack("新春暖红", "自定义暖红 · 暖纸\n柔和描边", Color(0xFFB93A3A)) {
        it.copy(themeMode = ThemeMode.LIGHT, palette = AppPalette.CUSTOM, customHue = 4, backdrop = BackdropStyle.PAPER,
            timetableStyle = TimetableStyle.COLORFUL, courseBlockShape = CourseBlockShape.ROUNDED, courseBlockBorder = CourseBlockBorder.SOFT)
    },
)

/** 个性化设置全屏页：主题色/深浅色、课表外观、昵称头像与问候、动效。全部本机保存、立即生效。 */
@Composable
fun PersonalizationScreen(
    settings: PersonalizationSettings,
    onUpdate: ((PersonalizationSettings) -> PersonalizationSettings) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    var avatarMessage by remember { mutableStateOf<String?>(null) }
    var cropSource by remember { mutableStateOf<Bitmap?>(null) }
    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val bmp = loadAvatarSource(ctx, uri)
            if (bmp != null) { avatarMessage = null; cropSource = bmp }
            else avatarMessage = "图片读取失败，请换一张图片再试。"
        }
    }
    AppBackdrop(settings.backdrop, Modifier.fillMaxSize()) {
        Surface(Modifier.fillMaxSize(), color = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground) {
        Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState())) {
            AppTopBar(title = "个性化", onBack = onBack)


            // ① 主题与配色
            SectionCard {
                Text("主题与配色", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text("显示模式", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.values().forEach { mode ->
                        ChoiceChip(mode.label, settings.themeMode == mode) { onUpdate { it.copy(themeMode = mode) } }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("主题色", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                // 两行完整展示 6 个主题色（含自定义），不用横向滚动
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AppPalette.values().toList().chunked(3).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { p ->
                                val selected = settings.palette == p
                                ChoiceChip(
                                    label = p.label, selected = selected,
                                    dotColor = if (selected) MaterialTheme.colorScheme.onPrimary else palettePreviewColor(p, customHue = settings.customHue),
                                ) { onUpdate { it.copy(palette = p) } }
                            }
                        }
                    }
                }
                if (settings.palette == AppPalette.CUSTOM) {
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(22.dp).clip(CircleShape)
                                .background(palettePreviewColor(AppPalette.CUSTOM, dark = false, customHue = settings.customHue)),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("色相", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.weight(1f))
                        Text("${settings.customHue}°", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    Slider(
                        value = settings.customHue.toFloat(),
                        onValueChange = { v -> onUpdate { it.copy(customHue = v.roundToInt().coerceIn(0, 359)) } },
                        valueRange = 0f..359f,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text("页面背景", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BackdropStyle.values().forEach { b ->
                        ChoiceChip(b.label, settings.backdrop == b) { onUpdate { it.copy(backdrop = b) } }
                    }
                }

            }

            // 限定主题包：一键套用整套配色与背景，之后仍可逐项微调
            SectionCard {
                Text("季节限定主题", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SEASON_PACKS.forEach { pack ->
                        Column(
                            Modifier.width(142.dp).clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                .clickable { onUpdate(pack.transform) }
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                        ) {
                            Box(Modifier.size(24.dp).clip(CircleShape).background(pack.dot))
                            Spacer(Modifier.height(6.dp))
                            Text(pack.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(2.dp))
                            Text(pack.desc, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            // ② 课表外观
            SectionCard {
                Text("课表外观", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text("课程块配色", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TimetableStyle.values().forEach { st ->
                        ChoiceChip(st.label, settings.timetableStyle == st) { onUpdate { it.copy(timetableStyle = st) } }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("课表密度", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TimetableDensity.values().forEach { d ->
                        ChoiceChip(d.label + if (d == TimetableDensity.COMPACT) "（同屏更多）" else "", settings.timetableDensity == d) { onUpdate { it.copy(timetableDensity = d) } }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("课程块形状", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CourseBlockShape.values().forEach { sh ->
                        ChoiceChip(sh.label, settings.courseBlockShape == sh) { onUpdate { it.copy(courseBlockShape = sh) } }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("课程块边框", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CourseBlockBorder.values().forEach { bd ->
                        ChoiceChip(bd.label, settings.courseBlockBorder == bd) { onUpdate { it.copy(courseBlockBorder = bd) } }
                    }
                }
                Spacer(Modifier.height(8.dp))
                SettingSwitchRow("课程块显示教室", "", settings.showRoomOnBlock) { v -> onUpdate { it.copy(showRoomOnBlock = v) } }
                SettingSwitchRow("课程块显示老师", "", settings.showTeacherOnBlock) { v -> onUpdate { it.copy(showTeacherOnBlock = v) } }

            }

            // ③ 昵称、头像、问候
            SectionCard {
                Text("昵称与问候", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                var nick by remember { mutableStateOf(settings.nickname) }
                OutlinedTextField(
                    value = nick,
                    onValueChange = { raw ->
                        val v = raw.take(12)
                        nick = v
                        onUpdate { it.copy(nickname = v) }
                    },
                    label = { Text("昵称（最多 12 个字，留空 = 财院人）", fontSize = 12.sp) },
                    singleLine = true, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth(),
                    textStyle = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(10.dp))
                Text("头像", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChoiceChip("不设", settings.avatar.isBlank()) {
                        runCatching { customAvatarFile(ctx).delete() }
                        avatarMessage = null
                        onUpdate { it.copy(avatar = "") }
                    }
                    ChoiceChip("相册", settings.avatar == CUSTOM_AVATAR) {
                        avatarMessage = null
                        try { avatarPicker.launch("image/*") } catch (_: Exception) { avatarMessage = "这台手机没有可用的图片选择器。" }
                    }
                    Personalizer.AVATARS.forEach { emoji ->
                        ChoiceChip(emoji, settings.avatar == emoji) {
                            runCatching { customAvatarFile(ctx).delete() }
                            avatarMessage = null
                            onUpdate { it.copy(avatar = emoji) }
                        }
                    }
                }

                avatarMessage?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp)) }
                Spacer(Modifier.height(10.dp))
                Text("问候方式", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GreetingStyle.values().forEach { g ->
                        ChoiceChip(g.label, settings.greetingStyle == g) { onUpdate { it.copy(greetingStyle = g) } }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)).padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Text(
                        "首页预览：${Personalizer.greetingTitle(settings, System.currentTimeMillis())}",
                        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }

            // ④ 字体与动效
            SectionCard {
                Text("字体与动效", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text("字体大小", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FontSizeLevel.values().forEach { f ->
                        ChoiceChip(f.label, settings.fontSize == f) { onUpdate { it.copy(fontSize = f) } }
                    }
                }

                Spacer(Modifier.height(6.dp))
                SettingSwitchRow("减少动效", "", settings.reduceMotion) { v -> onUpdate { it.copy(reduceMotion = v) } }
            }

            // ⑤ 桌面图标与启动页
            SectionCard {
                Text("桌面图标与启动页", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text("桌面图标", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    AppIconStyle.values().forEach { icon ->
                        val selected = settings.appIcon == icon
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { onUpdate { it.copy(appIcon = icon) } }.padding(vertical = 2.dp),
                        ) {
                            Box(
                                Modifier.size(56.dp).clip(RoundedCornerShape(16.dp))
                                    .then(if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp)) else Modifier)
                                    .padding(3.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Image(painterResource(LauncherIconManager.iconRes(icon)), contentDescription = "${icon.label}图标", modifier = Modifier.size(46.dp))
                            }
                            Spacer(Modifier.height(3.dp))
                            Text(
                                icon.label, style = MaterialTheme.typography.labelSmall,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text("启动页样式（下次冷启动生效）", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SplashStyle.values().forEach { st ->
                        ChoiceChip(st.label, settings.splashStyle == st) { onUpdate { it.copy(splashStyle = st) } }
                    }
                }

            }

            Spacer(Modifier.height(24.dp))
        }
        }
    }
    cropSource?.let { bmp ->
        AvatarCropDialog(
            bitmap = bmp,
            onDismiss = { cropSource = null },
            onConfirm = { scale, offset, previewPx ->
                val ok = cropAvatarToFile(ctx, bmp, previewPx, scale, offset.x, offset.y)
                cropSource = null
                if (ok) {
                    avatarMessage = null
                    onUpdate { it.copy(avatar = CUSTOM_AVATAR) }
                } else {
                    avatarMessage = "头像裁剪或保存失败，请换一张图片再试。"
                }
            },
        )
    }
}

@Composable
private fun ChoiceChip(label: String, selected: Boolean, dotColor: Color? = null, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(50))
            .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dotColor != null) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(dotColor))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            label, fontSize = 12.sp,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        )
    }
}

@Composable
private fun SettingSwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
