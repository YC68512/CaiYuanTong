package com.caityuantong.app.ui

import com.caityuantong.app.ui.theme.Shapes

import android.Manifest
import android.content.ClipData
import android.graphics.Bitmap
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.caityuantong.app.BuildConfig
import com.caityuantong.app.R
import com.caityuantong.app.core.AppLog
import com.caityuantong.app.data.AccountPrefs
import com.caityuantong.app.data.personalization.CUSTOM_AVATAR
import com.caityuantong.app.data.personalization.PersonalizationSettings
import com.caityuantong.app.data.personalization.Personalizer
import com.caityuantong.app.reminder.ClassReminderNotifier
import com.caityuantong.app.reminder.ClassReminderScheduler
import com.caityuantong.app.reminder.ReminderPrefs
import com.caityuantong.app.reminder.ReminderSummary
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale

private enum class ClearAction { CREDENTIALS, TIMETABLE }

/** 上课提醒设置卡片：默认关闭；开启时按需申请通知权限，显示下一次提醒，并可发送测试通知。 */
@Composable
private fun ReminderSettingsCard(ctx: Context) {
    var enabled by remember { mutableStateOf(ReminderPrefs.isEnabled(ctx)) }
    var lead by remember { mutableStateOf(ReminderPrefs.leadMinutes(ctx)) }
    var summary by remember { mutableStateOf(ClassReminderScheduler.preview(ctx)) }
    var message by remember { mutableStateOf<String?>(null) }
    var messageIsError by remember { mutableStateOf(false) }

    fun refreshState(text: String? = null, error: Boolean = false, newSummary: ReminderSummary? = null) {
        summary = newSummary ?: if (ReminderPrefs.isEnabled(ctx)) ClassReminderScheduler.preview(ctx) else null
        message = text; messageIsError = error
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            ReminderPrefs.setEnabled(ctx, true); enabled = true
            val s = ClassReminderScheduler.schedule(ctx)
            refreshState(summaryText(s), newSummary = s)
        } else {
            ReminderPrefs.setEnabled(ctx, false); enabled = false
            refreshState("没有通知权限，无法发送上课提醒。可以到系统设置里允许「财院通」发送通知后再开启。", error = true)
        }
    }

    fun enable() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            ReminderPrefs.setEnabled(ctx, true); enabled = true
            val s = ClassReminderScheduler.schedule(ctx)
            refreshState(summaryText(s), newSummary = s)
        }
    }

    fun disable() {
        ReminderPrefs.setEnabled(ctx, false); enabled = false
        ClassReminderScheduler.cancel(ctx)
        refreshState("上课提醒已关闭", newSummary = null)
    }

    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("上课提醒", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (enabled) "已开启 · 课前 $lead 分钟" else "未开启",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = enabled, onCheckedChange = { on -> if (on) enable() else disable() })
        }
        message?.let {
            Spacer(Modifier.height(6.dp))
            Text(it, style = MaterialTheme.typography.labelMedium, color = if (messageIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
        }
        if (enabled && summary != null) {
            Spacer(Modifier.height(8.dp))
            Text("提前多久提醒", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                for (m in listOf(5, 10, 15, 30)) {
                    val selected = lead == m
                    Box(
                        Modifier.clip(RoundedCornerShape(50))
                            .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                            .clickable {
                                lead = m; ReminderPrefs.setLeadMinutes(ctx, m)
                                val s = ClassReminderScheduler.schedule(ctx)
                                refreshState(summaryText(s), newSummary = s)
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text("$m 分钟", fontSize = 12.sp, color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            val s = summary!!
            Text(
                if (s.count == 0) "未来 ${ClassReminderScheduler.HORIZON_DAYS} 天没有可提醒的课（可能课表为空或还没设置开学日期）。"
                else "已安排 ${s.count} 次提醒 · 下一次 ${fmtReminderTime(s.nextTriggerAt)} ${s.nextCourse.orEmpty()}",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary,
            )
            if (!s.exact) {
                Spacer(Modifier.height(4.dp))
                NoticeBox("系统未允许「精确闹钟」，提醒可能被推迟最多约 1 小时。", MaterialTheme.colorScheme.onSecondaryContainer, MaterialTheme.colorScheme.secondaryContainer, compact = true)
                Spacer(Modifier.height(4.dp))
                OutlineButton("去允许精确提醒", onClick = {
                    try {
                        ctx.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (_: Exception) {
                        message = "这台手机没有打开精确提醒设置页，请到系统设置的「闹钟和提醒」里允许财院通"; messageIsError = true
                    }
                })
            }
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                TextButton(onClick = {
                    val ok = ClassReminderNotifier.show(ctx, listOf("这是一条测试提醒：正式提醒会在上课前按你设置的提前时间发送。"), 0L, lead, test = true)
                    message = if (ok) "已发送测试提醒，请下拉通知栏查看" else "发送失败：请检查系统是否允许「财院通」发送通知"
                    messageIsError = !ok
                }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) { Text("发送测试提醒", fontSize = 12.sp) }
            }
        }
    }
}

private fun summaryText(s: ReminderSummary): String =
    if (s.count == 0) "已开启，但未来 ${ClassReminderScheduler.HORIZON_DAYS} 天没有可提醒的课" else "已开启：已安排 ${s.count} 次提醒"

private fun fmtReminderTime(ts: Long?): String =
    if (ts == null) "（暂无）" else SimpleDateFormat("MM月dd日 HH:mm", Locale.US).format(Date(ts))

/** 个人身份头像：未设置时和问候启动页一致，显示学校官方校徽。 */
@Composable
private fun IdentityAvatar(personal: PersonalizationSettings, version: Int = 0) {
    val ctx = LocalContext.current
    val custom = remember(personal.avatar, version) { if (personal.avatar == CUSTOM_AVATAR) loadCustomAvatar(ctx) else null }
    when {
        custom != null -> Image(
            bitmap = custom, contentDescription = "头像", contentScale = ContentScale.Crop,
            modifier = Modifier.size(56.dp).clip(CircleShape),
        )
        personal.avatar.isNotBlank() && personal.avatar != CUSTOM_AVATAR && personal.avatar != "🎓" -> Box(
            Modifier.size(56.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) { Text(personal.avatar, fontSize = 28.sp) }
        else -> Box(
            Modifier.size(56.dp).clip(CircleShape).background(Color.White),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.huel_emblem), contentDescription = "河南财经政法大学校徽",
                contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** 右侧操作统一为「文字 + ›」，整行可点。 */
@Composable
private fun ActionRow(title: String, action: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        Text(action, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(2.dp))
        Icon(Icons.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun DangerListRow(title: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
        Icon(Icons.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun ProfileChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(50))
            .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label, fontSize = 12.sp,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        )
    }
}

private fun prettyDate(iso: String): String {
    val d = runCatching { LocalDate.parse(iso) }.getOrNull() ?: return iso
    val weekday = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")[d.dayOfWeek.value - 1]
    return "${d.year}-%02d-%02d %s".format(Locale.US, d.monthValue, d.dayOfMonth, weekday)
}

/**
 * 「数据与诊断」二级页：隐私与数据说明、诊断日志、账号与凭据。
 * 只改入口层级，弹窗与二次确认流程保持原样（清除凭据/清空缓存仍走同一个确认弹窗）。
 */
@Composable
private fun DataDiagnosticsPage(
    studentId: String, showAccount: Boolean, onToggleAccount: () -> Unit,
    showLog: Boolean, onToggleLog: () -> Unit, onCopyLog: () -> Unit,
    onOpenPrivacy: () -> Unit, onClear: (ClearAction) -> Unit,
    actionMessage: String?, onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().embeddedSecondaryPageInset()) {
AppTopBar(title = "数据与诊断", onBack = onBack, backDescription = "返回我的")
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                SectionCard { ActionRow("隐私与数据", "查看详情", onOpenPrivacy) }
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("诊断日志", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = onToggleLog) { Text(if (showLog) "收起" else "查看") }
                        TextButton(onClick = onCopyLog) { Text("复制") }
                    }
                    if (showLog) {
                        Spacer(Modifier.height(4.dp))
                        HorizontalDivider()
                        Text(
                            AppLog.dump().ifBlank { "（暂无日志）" },
                            fontSize = 11.sp, lineHeight = 16.sp,
                            modifier = Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                SectionCard {
                    Text("账号与凭据", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("教务账号", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                        Text(
                            when { studentId.isBlank() -> "未登录"; showAccount -> studentId; else -> "已隐藏" },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        if (studentId.isNotBlank()) {
                            TextButton(
                                onClick = onToggleAccount,
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                modifier = Modifier.height(28.dp),
                            ) { Text(if (showAccount) "隐藏" else "显示", fontSize = 11.sp) }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    DangerListRow("清除本机凭据") { onClear(ClearAction.CREDENTIALS) }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    DangerListRow("清空课表缓存") { onClear(ClearAction.TIMETABLE) }
                    actionMessage?.let {
                        Spacer(Modifier.height(4.dp))
                        Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
                Text(
                    "清除凭据、清空缓存都会先弹一次确认，确认后才执行。",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                )
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
fun MeScreen(
    vm: TimetableViewModel, ui: TimetableUi,
    personal: PersonalizationSettings = PersonalizationSettings(),
    onUpdatePersonal: ((PersonalizationSettings) -> PersonalizationSettings) -> Unit = {},
    onOpenPersonalization: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
) {
    val ctx = LocalContext.current
    var showLog by remember { mutableStateOf(false) }
    var showPrivacy by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var dateNotice by remember { mutableStateOf<String?>(null) }
    var actionMessage by remember { mutableStateOf<String?>(null) }
    var pendingClear by remember { mutableStateOf<ClearAction?>(null) }
    var showNameDialog by remember { mutableStateOf(false) }
    var nameDraft by remember { mutableStateOf("") }
    var showAvatarDialog by remember { mutableStateOf(false) }
    var avatarMessage by remember { mutableStateOf<String?>(null) }
    var avatarVersion by remember { mutableStateOf(0) }
    var cropSource by remember { mutableStateOf<Bitmap?>(null) }
    // 「数据与诊断」二级页：诊断日志、账号与凭据、隐私说明都收进去
    var showDiagnostics by remember { mutableStateOf(false) }

    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val bmp = loadAvatarSource(ctx, uri)
            if (bmp != null) {
                avatarMessage = null
                showAvatarDialog = false
                cropSource = bmp
            } else {
                avatarMessage = "图片读取失败，请换一张图片再试。"
            }
        }
    }

    val studentId = ui.timetable?.studentId?.trim().orEmpty()
    val updatedAt = ui.timetable?.updatedAt ?: 0L
    val showAccount = personal.showStudentId

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Header(title = "我的")

        // 个人身份栏：点头像/名字可直接修改；教务账号默认隐藏，可点显示/隐藏
        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(62.dp).clip(CircleShape).clickable {
                        avatarMessage = null
                        showAvatarDialog = true
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    IdentityAvatar(personal, avatarVersion)
                    Box(
                        Modifier.align(Alignment.BottomEnd).size(22.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.Edit, contentDescription = "更换头像", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(12.dp))
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    val synced = ui.timetable != null
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable {
                                nameDraft = personal.nickname
                                showNameDialog = true
                            }.padding(vertical = 1.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                Personalizer.displayName(personal), style = MaterialTheme.typography.titleLarge,
                                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            Spacer(Modifier.width(5.dp))
                            Icon(Icons.Filled.Edit, contentDescription = "修改名字", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Pill(
                            if (synced) "已同步" else "未同步",
                            if (synced) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            if (synced) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    if (studentId.isBlank()) {
                        Text("尚未同步教务", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        // 整行宽度显示账号，允许换行/完整展示，不再被右侧「已同步」标记挤成省略号
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (showAccount) "教务账号 $studentId" else "教务账号已隐藏",
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                softWrap = true, maxLines = 2,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = { onUpdatePersonal { it.copy(showStudentId = !showAccount) } },
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                                modifier = Modifier.height(28.dp),
                            ) { Text(if (showAccount) "隐藏" else "显示", fontSize = 11.sp) }
                        }
                    }
                }
            }
        }

        // 高频配置：学期与开学日期（日期选择器自动保存并对齐周一）
        SectionCard {
            Text("学期与开学日期", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(2.dp))
            Text(
                "当前学期：${ui.timetable?.term?.let { "${it.xnm}-${it.xnm + 1} 学年 第 ${it.term} 学期" } ?: "未同步"}",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(10.dp))
            Surface(
                onClick = { showDatePicker = true },
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("第 1 周周一", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            if (ui.termStartInput.isBlank()) "选择日期" else prettyDate(ui.termStartInput),
                            style = MaterialTheme.typography.titleMedium,
                            color = if (ui.termStartInput.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Icon(Icons.Filled.DateRange, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                }
            }
            dateNotice?.let {
                Spacer(Modifier.height(4.dp))
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                PrimaryButton("同步课表", onClick = { vm.openWebLogin() })
                Spacer(Modifier.width(12.dp))
                Text(
                    if (updatedAt > 0) "上次同步 " + SimpleDateFormat("MM-dd HH:mm", Locale.US).format(Date(updatedAt)) else "尚未同步",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        ReminderSettingsCard(ctx)

        // 个性化入口：与隐私入口保持同一种右侧操作样式
        SectionCard { ActionRow("个性化", "去设置", onOpenPersonalization) }

        // 低频运维（隐私说明 / 诊断日志 / 账号与凭据）收进二级页，主列表保持清爽
        SectionCard { ActionRow("数据与诊断", "隐私 · 日志 · 凭据") { showDiagnostics = true } }

        SectionCard { ActionRow("关于财院通", "v${BuildConfig.VERSION_NAME}", onOpenAbout) }
        Spacer(Modifier.height(12.dp))
        BottomBarSpacer()
    }
    if (showDiagnostics) {
        DataDiagnosticsPage(
            studentId = studentId, showAccount = showAccount,
            onToggleAccount = { onUpdatePersonal { it.copy(showStudentId = !showAccount) } },
            showLog = showLog, onToggleLog = { showLog = !showLog },
            onCopyLog = {
                val txt = AppLog.dump()
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("财院通诊断日志", txt))
                actionMessage = "诊断日志已复制"
            },
            onOpenPrivacy = { showPrivacy = true },
            onClear = { pendingClear = it },
            actionMessage = actionMessage,
            onBack = { showDiagnostics = false },
        )
    }
    }

    if (showDatePicker) {
        TermStartDatePickerDialog(
            initialDate = ui.termStartInput,
            onDismiss = { showDatePicker = false },
            onPicked = { iso, adjustedFrom ->
                showDatePicker = false
                vm.updateTermStart(iso)
                vm.saveTermStart()
                dateNotice = adjustedFrom?.let { chosen ->
                    val monday = runCatching { LocalDate.parse(iso) }.getOrNull()
                    "已对齐到该周周一" + if (monday != null) "（${chosen.monthValue}月${chosen.dayOfMonth}日 → ${monday.monthValue}月${monday.dayOfMonth}日）" else ""
                }
            },
        )
    }

    if (showNameDialog) {
        AppAlertDialog(
            onDismissRequest = { showNameDialog = false },
            title = { AppDialogTitle("修改名字") },
            text = {
                Column {
                    OutlinedTextField(
                        value = nameDraft, onValueChange = { nameDraft = it.take(12) },
                        label = { Text("名字") }, singleLine = true,
                        shape = Shapes.field, modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text("最多 12 个字；留空显示「财院人」。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                AppDialogPrimary("保存", onClick = {
                    onUpdatePersonal { it.copy(nickname = nameDraft.trim().take(12)) }
                    showNameDialog = false
                })
            },
            dismissButton = { TextButton(onClick = { showNameDialog = false }) { Text("取消") } },
        )
    }

    if (showAvatarDialog) {
        AppAlertDialog(
            onDismissRequest = { showAvatarDialog = false },
            title = { AppDialogTitle("更换头像") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        ProfileChoiceChip("校徽", personal.avatar.isBlank() || personal.avatar == "🎓") {
                            runCatching { customAvatarFile(ctx).delete() }
                            avatarMessage = null
                            onUpdatePersonal { it.copy(avatar = "") }
                            showAvatarDialog = false
                        }
                        ProfileChoiceChip("相册", personal.avatar == CUSTOM_AVATAR) {
                            avatarMessage = null
                            showAvatarDialog = false
                            try {
                                avatarPicker.launch("image/*")
                            } catch (_: Exception) {
                                showAvatarDialog = true
                                avatarMessage = "这台手机没有可用的图片选择器。"
                            }
                        }
                    }
                    Text("表情头像", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    for (chunk in Personalizer.AVATARS.filter { it != "🎓" }.chunked(5)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (emoji in chunk) {
                                val selected = personal.avatar == emoji
                                Box(
                                    Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(12.dp))
                                        .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                        .border(
                                            width = if (selected) 2.dp else 1.dp,
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                                            shape = RoundedCornerShape(12.dp),
                                        )
                                        .clickable {
                                            runCatching { customAvatarFile(ctx).delete() }
                                            avatarMessage = null
                                            onUpdatePersonal { it.copy(avatar = emoji) }
                                            showAvatarDialog = false
                                        },
                                    contentAlignment = Alignment.Center,
                                ) { Text(emoji, fontSize = 22.sp) }
                            }
                            if (chunk.size < 5) repeat(5 - chunk.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    avatarMessage?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }
                }
            },
            confirmButton = { TextButton(onClick = { showAvatarDialog = false }) { Text("关闭") } },
        )
    }

    cropSource?.let { bmp ->
        AvatarCropDialog(
            bitmap = bmp,
            onDismiss = { cropSource = null },
            onConfirm = { scale, offset, previewPx ->
                val ok = cropAvatarToFile(ctx, bmp, previewPx, scale, offset.x, offset.y)
                cropSource = null
                if (ok) {
                    onUpdatePersonal { it.copy(avatar = CUSTOM_AVATAR) }
                    avatarVersion += 1
                } else {
                    avatarMessage = "头像裁剪或保存失败，请换一张图片再试。"
                    showAvatarDialog = true
                }
            },
        )
    }

    pendingClear?.let { action ->
        val clearCredentials = action == ClearAction.CREDENTIALS
        AppAlertDialog(
            onDismissRequest = { pendingClear = null },
            title = { AppDialogTitle(if (clearCredentials) "清除本机凭据？" else "清空课表缓存？") },
            text = {
                Text(
                    if (clearCredentials) "将清除本机保存的登录凭据，课表缓存会保留。"
                    else "将删除本机课表，下次需要重新同步；开学日期、提醒设置和快递记录不受影响。",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                AppDialogPrimary(if (clearCredentials) "确认清除" else "确认清空", danger = true, onClick = {
                    if (clearCredentials) {
                        AccountPrefs.clearAllCredentials(ctx)
                        actionMessage = "已清除本机凭据"
                    } else {
                        vm.clearTimetable()
                        actionMessage = "课表缓存已清空"
                    }
                    pendingClear = null
                })
            },
            dismissButton = { TextButton(onClick = { pendingClear = null }) { Text("取消") } },
        )
    }

    if (showPrivacy) {
        AppAlertDialog(
            onDismissRequest = { showPrivacy = false },
            title = { AppDialogTitle("隐私与数据说明") },
            text = {
                Column(Modifier.heightIn(max = 430.dp).verticalScroll(rememberScrollState())) {
                    Text(
                        "• 本 App 没有自建服务器，不上传账号、密码、课表到任何第三方，不接入广告或统计 SDK。\n" +
                            "• 网络访问仅用于：教务课表、成绩/考试/空闲教室等只读查询（xk.huel.edu.cn）、学生学业情况学分进度、学习通官方页面及其只读接口（*.chaoxing.com）、校园一卡通只读查询（yktwx2.huel.edu.cn）、学校官网公开公告（www.huel.edu.cn）、慧生活798直饮水只读查询（i.ilife798.com）、胖乖生活洗衣房查询及用户确认后的支付宝订单创建/支付参数（userapi.qiekj.com；附近洗衣房使用固定郑东校区坐标，不读取手机定位）、支付宝官方 SDK 收银台、郑州天气（api.open-meteo.com）。除此之外不访问其他网站；快递取件功能完全在本机运行。\n" +
                            "• 洗衣房查询：用手机号和短信登录胖乖生活（与慧生活798是独立账号）；余额、我的洗衣订单、洗衣机空闲状态为只读查询，查询功能不预约、不直接启动、不发起付款、不取消订单，也不做积分或优惠券任务。当前洗衣进度为只读：仅对官方状态为进行中的订单读取机器名、模式和预计结束时间，在本机按绝对截止时间倒计时；生活页前台且有进行中订单时约每15秒只读核验，后台或切页暂停。本机可选的「洗完了」提醒：仅在已有进行中洗衣且取得官方预计结束时间后，安排后台联网只读核验订单详情，确认官方已完成才通知；本机只保存订单标识的截断哈希、机器/门店/模式名、预计结束时间与重试计数，不保存订单号明文；退出胖乖或令牌失效会清理安排，系统省电可能延后通知。登录令牌用 Android Keystore 的 AES-GCM 密钥加密后仅存本机，下次打开自动恢复；不保存手机号明文、短信验证码、密码或支付凭据，退出登录或令牌失效即清除。\n" +
                            "• 洗衣房空闲提醒默认关闭，需你手动开启并授予通知权限；仅针对你指定的一间洗衣房约每15分钟后台只读检查一次，出现空闲时本机发通知。提醒目标和状态仅存本机，关闭提醒或退出胖乖即取消；系统省电可能延后。\n" +
                            "• 洗衣房扫码与 App 内支付宝结算（可选）：仅在你主动点扫码时申请相机权限并用本机相机识别二维码，不上传相机画面、不后台调用相机。扫码只读取机器、模式、标价与时长；浏览本身不会下单扣款。只有你选中模式、点支付宝结算并在确认框再次确认后，才向胖乖创建真实订单并用支付宝官方 SDK 调起收银台；扣款必须由你本人在支付宝确认，成功后平台可能直接启动机器。本 App 不接触支付宝密码、银行卡或支付凭据，不记录支付参数、订单原文或 SDK 原始返回，支付参数与订单标识仅内存短暂使用。取消/失败只复用同一待支付订单；结果不明时不自动重试下单，请先到官方 App 或支付宝账单确认，避免重复扣款。正金额订单只使用支付宝，不提供余额或微信支付；只有官方 SKU 标价为 0 元且创建订单后只读核验官方应付金额确为 0.00 元时，才调用平台针对该笔0元订单的确认接口（不走支付宝、不扣余额）。不预约也不取消订单。待支付订单可从官方订单列表恢复继续同一笔，不会重新下单；0元恢复同样先核验官方金额，正金额恢复只重新获取支付宝参数。\n" +
                            "• 直饮水只读：用手机号和短信登录慧生活798，图形验证码由你人工看图输入；只查余额、设备状态和消费账单，不自动签到、不刷积分任务、不启动取水、不充值或支付。登录令牌用 Android Keystore 的 AES-GCM 密钥加密后仅存本机，下次打开自动恢复；不保存手机号明文、短信验证码、密码或支付凭据，退出登录或令牌失效即清除。\n" +
                            "• 校园公告：只读取学校官网公开的「通知公告」「学术信息」列表与原文，不需要登录；支持逐页加载、搜索，星标收藏的公开条目仅保存在本机，其余结果仅在本次运行内存显示。\n" +
                            "• 校园一卡通：由你在学校官方 H5 内自行登录；App 只调用只读接口获取余额、卡状态、消费与充值记录，展示结果只在本次运行内存中显示。登录令牌用 Android Keystore 的 AES-GCM 密钥加密后仅存本机，后续自动只读刷新；不保存密码或支付密码，退出登录或令牌失效即清除，不调用充值、挂失、改密接口。充值、挂失、解挂等操作不在本 App 内提供，请使用学校官方渠道。\n" +
                            "• 一卡通完整账单：打开账单页时向学校官方只读流水接口分页查询；已加载账单、搜索/筛选结果和支出/收入汇总只在本次运行内存中计算与显示，不保存到本地。统计只基于当前已加载记录，全部流水以学校官方页面为准。\n" +
                            "• 校园付款码：仅在学校官方 H5「校园码」页面内实时生成和刷新；App 只在内存中把本机加密会话带入官方页面，自身不读取、不解析、不生成、不记录二维码或付款条码内容。学校官方页面会在 WebView 本地存储暂存条码刷新缓存，本 App 在进入前和退出时清除该官方站点 WebView 存储。付款码页禁止截屏录屏，退出即销毁页面；如官方要求支付密码或二次验证，只在官方页面完成。\n" +
                            "• 办事入口：仅提供学校官网公开的官方服务链接，点击后由系统浏览器打开；本 App 不代理登录、不读取或保存这些系统的账号、密码和验证码。\n" +
                            "• 课表、手动新增/修改/删除的课程记录、本机课表调整、天气缓存、上课提醒设置、快递取件记录只写在本机应用私有目录；手动编辑只改本机课表，不写教务系统，重新同步时会保留手动新增课程、已修改课程和已删除标记。最近一次同步的教务原始课表快照仅存本机，用于在「课表设置 → 本机手动修改」中单门或全部恢复教务默认。App 不保存教务/学习通密码，已关闭云备份与设备迁移。\n" +
                            "• 快递自动收集为可选功能：只有你在系统设置里手动授予「通知使用权」后，才读取菜鸟、拼多多、京东、顺丰四个 App 的通知并在本机提取取件码；其他 App 的通知直接忽略，不保存通知原文、不联网、不上传。\n" +
                            "• 日志只记事件类型和排期摘要，绝不记密码、Cookie、通知正文或成绩明细；教务账号默认隐藏，由你在本机点「显示」才明文展示。\n" +
                            "• 成绩、考试、学习通作业/通知、课表调整、快递取件只在本机展示与识别，不上传；不收集身份证号、手机号等无关信息。\n" +
                            "• 登录通过 App 内嵌的学校官方网页完成；网页登录会话只在本次使用中保留，App 被关掉后需要重新登录一次。",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = { TextButton(onClick = { showPrivacy = false }) { Text("知道了") } },
        )
    }
}
