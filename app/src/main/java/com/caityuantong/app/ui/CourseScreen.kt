package com.caityuantong.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.caityuantong.app.data.Course
import com.caityuantong.app.data.CourseEditLogic
import com.caityuantong.app.data.adjust.AdjustKind
import com.caityuantong.app.data.adjust.ComposedCourse
import com.caityuantong.app.data.adjust.ScheduleAdjustment
import com.caityuantong.app.data.adjust.ScheduleComposer
import com.caityuantong.app.data.personalization.CUSTOM_AVATAR
import com.caityuantong.app.data.personalization.FontSizeLevel
import com.caityuantong.app.data.personalization.PersonalizationSettings
import com.caityuantong.app.data.personalization.Personalizer
import com.caityuantong.app.data.personalization.TimetableDensity
import com.caityuantong.app.data.personalization.TimetableStyle
import java.util.Calendar

/** 调整后的课程块边框色（琥珀色），用来和教务原始课程区分。 */
private val ADJUST_BORDER = Color(0xFFFFC107)
private val ADJUST_TEXT = Color(0xFFB3631A)

// 日常课表色板：低饱和「莫兰迪」调，8 个色相均匀分散；白字对比度实测 5.71–6.43:1，统一白字即可读。
// 三套色板分工明确：日常（低饱和深色配白字）/ 柔和（浅底配深字）/ 高对比（无障碍兜底）。
private val COURSE_PALETTE = listOf(
    Color(0xFF46628C), Color(0xFF3F6B63), Color(0xFF8A5B33), Color(0xFF6B5680),
    Color(0xFF4B6478), Color(0xFF8C5462), Color(0xFF5F6B45), Color(0xFF77594A),
)

/** 按块底色在白字/深字里取对比度更高的一种，避免以后换色板后文字发灰看不见。 */
private fun blockTextFor(bg: Color): Color {
    fun ratio(a: Color, b: Color): Float {
        val la = a.luminance()
        val lb = b.luminance()
        return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
    }
    return if (ratio(bg, Color.White) >= ratio(bg, PASTEL_TEXT)) Color.White else PASTEL_TEXT
}

private val PASTEL_COURSE_PALETTE = listOf(
    Color(0xFFB7D3F5), Color(0xFFB2E3DA), Color(0xFFFFD7B0), Color(0xFFDFC7F2),
    Color(0xFFB6E1F2), Color(0xFFF8C5D8), Color(0xFFD9E8B6), Color(0xFFE8D3BF),
)

private val HIGH_CONTRAST_COURSE_PALETTE = listOf(
    Color(0xFF0B4FBA), Color(0xFF006B54), Color(0xFFA64000), Color(0xFF651A9A),
    Color(0xFF005A73), Color(0xFFA10F4A), Color(0xFF3E5C00), Color(0xFF6B3D00),
)

private val PASTEL_TEXT = Color(0xFF232735)

/** 没单独指定颜色的课程：对课程名做 FNV-1a + 位混合后稳定散列到色板槽位；像随机分配，但每次打开颜色不变、同屏尽量分散。 */
private fun defaultCourseColorSlot(name: String, paletteSize: Int): Int {
    if (paletteSize <= 0) return 0
    var h = 2166136261L
    for (ch in name) {
        h = h xor ch.code.toLong()
        h = (h * 16777619L) and 0xFFFFFFFFL
    }
    h = h xor (h ushr 16); h = (h * 0x7FEB352DL) and 0xFFFFFFFFL
    h = h xor (h ushr 15); h = (h * 0x846CA68BL) and 0xFFFFFFFFL
    h = h xor (h ushr 16)
    return ((h % paletteSize.toLong()).toInt() + paletteSize) % paletteSize
}

private const val MAX_PERIOD = 13
private const val EVENING_FIRST = 11   // 第 11 节起算晚课
private const val MIN_WEEK = 1
private const val MAX_WEEK = 25

/** 手势约定：底部导航只响应点击；左右滑动只作用于课表网格，用于切换周次。 */
@Composable
fun CourseScreen(
    vm: TimetableViewModel,
    ui: TimetableUi,
    personal: PersonalizationSettings = PersonalizationSettings(),
    onPersonalUpdate: ((PersonalizationSettings) -> PersonalizationSettings) -> Unit = {},
) {
    val ctx = LocalContext.current
    val customAvatar = remember(personal.avatar) { if (personal.avatar == CUSTOM_AVATAR) loadCustomAvatar(ctx) else null }
    val personalPalette = when (personal.timetableStyle) {
        TimetableStyle.COLORFUL -> COURSE_PALETTE
        TimetableStyle.PASTEL -> PASTEL_COURSE_PALETTE
        TimetableStyle.HIGH_CONTRAST -> HIGH_CONTRAST_COURSE_PALETTE
    }
    val selectedWeek by vm.selectedWeek.collectAsStateWithLifecycle()
    val showWeekend by vm.showWeekend.collectAsStateWithLifecycle()
    val hideEvening by vm.hideEvening.collectAsStateWithLifecycle()
    val adjustments by vm.adjustments.collectAsStateWithLifecycle()
    val tt = ui.timetable
    val now = System.currentTimeMillis()
    val termStartTs = WeekLogic.parseDate(ui.termStartInput) ?: tt?.term?.termStart?.let { WeekLogic.parseDate(it) }
    val currentWeek = termStartTs?.let { WeekLogic.weekNumber(it, now) }
    var detailCourse by remember { mutableStateOf<Course?>(null) }
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    // 本地调整：合成后的课表（不改动 tt.courses 原始数据）
    val composed = remember(tt?.courses, adjustments) {
        tt?.let { ScheduleComposer.compose(it.courses, adjustments) } ?: emptyList()
    }
    var showAdjustments by remember { mutableStateOf(false) }
    var showPaste by remember { mutableStateOf(false) }
    var editingAdjustment by remember { mutableStateOf<ScheduleAdjustment?>(null) }
    var editingIsNew by remember { mutableStateOf(false) }
    var showOverview by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    // 手动课表编辑：新增/修改/删除只写本机，重新同步会保留
    var showCourseEditor by remember { mutableStateOf(false) }
    var editingCourse by remember { mutableStateOf<Course?>(null) }
    var deletingCourse by remember { mutableStateOf<Course?>(null) }
    var showLocalEdits by remember { mutableStateOf(false) }
    val localEditSummary = tt?.let { CourseEditLogic.summary(it) } ?: CourseEditLogic.EditSummary(0, 0, 0)

    Column(Modifier.fillMaxSize()) {
        // 顶部标题：固定不随课表滚动
        Header(
            title = Personalizer.greetingTitle(personal, now),
            // 副标题只留日期：周次统一由下方周次选择器表达，同一信息不再出现两遍
            subtitle = WeekLogic.todayLabel(),
            leading = when {
                customAvatar != null -> ({
                    Image(
                        bitmap = customAvatar, contentDescription = "头像", contentScale = ContentScale.Crop,
                        modifier = Modifier.size(46.dp).clip(CircleShape),
                    )
                })
                personal.avatar.isNotBlank() && personal.avatar != CUSTOM_AVATAR -> ({
                    Box(
                        Modifier.size(46.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) { Text(personal.avatar, fontSize = 24.sp) }
                })
                else -> null
            },
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (tt != null && tt.courses.isNotEmpty()) {
                        IconButton(
                            onClick = { searching = !searching; if (!searching) query = "" },
                            modifier = Modifier.size(44.dp),
                        ) {
                            Icon(
                                imageVector = if (searching) Icons.Filled.Close else Icons.Filled.Search,
                                contentDescription = if (searching) "取消搜索" else "搜索课程",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    if (tt == null) {
                        TextButton(onClick = { vm.openWebLogin() }) { Text("去登录") }
                    }
                    IconButton(
                        onClick = { editingCourse = null; showCourseEditor = true },
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "手动添加课程", tint = MaterialTheme.colorScheme.primary)
                    }
                    // 设置与搜索同一操作区：都收在页头右侧，课表控制行只留周次相关操作
                    TextButton(
                        onClick = { showSettings = true },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.height(32.dp),
                    ) { Text("设置", fontSize = 13.sp, color = MaterialTheme.colorScheme.primary) }
                }
            },
        )
        // 搜索框与结果（只在搜索时显示，覆盖在网格上方）
        if (searching && tt != null) {
            SearchPanel(courses = tt.courses, query = query, onQueryChange = { query = it },
                onPick = { c ->
                    // 跳到这门课所在的第一周，并弹出详情
                    val w = c.weeks.minOrNull()
                    if (w != null) vm.selectWeek(w)
                    searching = false; query = ""
                    detailCourse = c
                })
        }

        if (tt == null || tt.courses.isEmpty()) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                SectionCard {
                    if (tt == null) {
                        EmptyState(
                            icon = "📅",
                            title = "还没有课表",
                            body = "打开教务登录页同步，或点右上角 + 手动添加课程。",
                            action = { PrimaryButton("打开教务登录页", onClick = { vm.openWebLogin() }) },
                        )
                    } else {
                        EmptyState(
                            icon = "🗓️",
                            title = "当前没有课程",
                            body = "可点右上角 + 手动添加；若教务返回了空课表，也可稍后重新同步。",
                            action = { PrimaryButton("手动添加课程", onClick = { editingCourse = null; showCourseEditor = true }) },
                        )
                    }
                }
                BottomBarSpacer()
            }
        } else {
            // 控制区：只保留周次选择器 + 日期范围 + 低频设置入口，把空间让给课表
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                if (termStartTs == null) {
                    Spacer(Modifier.height(4.dp))
                    NoticeBox(
                        "设置第 1 周的周一日期",
                        MaterialTheme.colorScheme.onSecondaryContainer, MaterialTheme.colorScheme.secondaryContainer, compact = true,
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = ui.termStartInput, onValueChange = { vm.updateTermStart(it) },
                            placeholder = { Text("开学日期，如 2026-09-07", fontSize = 13.sp) }, singleLine = true,
                            shape = RoundedCornerShape(10.dp), modifier = Modifier.weight(1f),
                            textStyle = MaterialTheme.typography.bodyMedium,
                        )
                        TextButton(onClick = { vm.saveTermStart() }) { Text("保存") }
                    }
                }
                Spacer(Modifier.height(2.dp))
                val range = termStartTs?.let { WeekLogic.weekRangeLabel(it, selectedWeek) }
                val activeAdjustments = adjustments.count { it.enabled }
                WeekSelectorRow(
                    selectedWeek = selectedWeek,
                    currentWeek = currentWeek,
                    range = range,
                    subtitle = when {
                        ui.syncing -> "同步中…"
                        termStartTs != null -> "共 ${composed.size} 个时段"
                        else -> ""
                    },
                    compact = personal.fontSize == FontSizeLevel.EXTRA_LARGE,
                    adjustmentActive = activeAdjustments,
                    onOpenOverview = if (termStartTs != null) ({ showOverview = true }) else null,
                    onBackToCurrent = { currentWeek?.let { vm.selectWeek(it) } },
                    onOpenAdjustments = { showSettings = true },
                )
                if (ui.error != null) {
                    Spacer(Modifier.height(2.dp))
                    NoticeBox(ui.error, MaterialTheme.colorScheme.onErrorContainer, MaterialTheme.colorScheme.errorContainer, compact = true)
                }
            }
            // 课表区：上下滚动看节次，左右滑动切周；点击课程块弹出详情
            Box(
                Modifier.fillMaxWidth().weight(1f)
                    .pointerInput(Unit) {
                        // 只认水平方向明显的滑动；轻微抖动或竖向滚动不触发切周
                        var totalDx = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { totalDx = 0f },
                            onDragEnd = {
                                val threshold = 72.dp.toPx()
                                if (totalDx <= -threshold) vm.selectWeek((vm.selectedWeek.value + 1).coerceAtMost(MAX_WEEK))
                                else if (totalDx >= threshold) vm.selectWeek((vm.selectedWeek.value - 1).coerceAtLeast(MIN_WEEK))
                            },
                            onDragCancel = { totalDx = 0f },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                totalDx += dragAmount
                            },
                        )
                    },
            ) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    WeekGrid(
                        courses = composed, week = selectedWeek, showWeekend = showWeekend, hideEvening = hideEvening,
                        termStartTs = termStartTs, todayTs = now, settings = personal,
                        onCourseClick = { detailCourse = it },
                    )
                    if (tt.updatedAt > 0) {
                        Text(
                            "上次同步：${formatTime(tt.updatedAt)}",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 14.dp, top = 8.dp, bottom = 12.dp),
                        )
                    } else {
                        Spacer(Modifier.height(16.dp))
                    }
                    BottomBarSpacer()
                }
            }
        }
    }

    detailCourse?.let { c ->
        CourseDetailDialog(
            course = c, onDismiss = { detailCourse = null },
            paletteColors = personalPalette,
            overrideIndex = personal.courseColorOverrides[c.name],
            onEdit = {
                val base = tt?.courses?.firstOrNull { it.localId == c.localId } ?: c
                detailCourse = null
                editingCourse = base
                showCourseEditor = true
            },
            onDelete = {
                val base = tt?.courses?.firstOrNull { it.localId == c.localId } ?: c
                detailCourse = null
                deletingCourse = base
            },
            onPickColor = { idx ->
                onPersonalUpdate { s ->
                    val m = s.courseColorOverrides.toMutableMap()
                    if (idx == null) m.remove(c.name) else m[c.name] = idx
                    s.copy(courseColorOverrides = m)
                }
            },
        )
    }
    if (showSettings) {
        CourseSettingsDialog(
            showWeekend = showWeekend, onShowWeekendChange = { vm.setShowWeekend(it) },
            hideEvening = hideEvening, onHideEveningChange = { vm.setHideEvening(it) },
            adjustmentsTotal = adjustments.size, adjustmentsActive = adjustments.count { it.enabled },
            totalBlocks = composed.size,
            onOpenAdjustments = { showSettings = false; showAdjustments = true },
            manualCount = localEditSummary.manual, editedCount = localEditSummary.edited, hiddenCount = localEditSummary.hidden,
            onOpenLocalEdits = { showSettings = false; showLocalEdits = true },
            onSync = { showSettings = false; vm.openWebLogin() },
            onDismiss = { showSettings = false },
        )
    }
    if (showLocalEdits && tt != null) {
        LocalCourseEditsDialog(
            timetable = tt,
            onRestoreCourse = { key -> vm.restoreOfficialCourse(key) },
            onRestoreAll = { vm.restoreAllOfficialCourses() },
            onDeleteManual = { localId -> vm.deleteCourse(localId) },
            onDismiss = { showLocalEdits = false },
        )
    }
    if (showAdjustments) {
        AdjustmentsDialog(
            adjustments = adjustments,
            onToggle = { id, on -> vm.setAdjustmentEnabled(id, on) },
            onEdit = { a -> showAdjustments = false; editingIsNew = false; editingAdjustment = a },
            onDelete = { id -> vm.removeAdjustment(id) },
            onPaste = { showAdjustments = false; showPaste = true },
            onAdd = {
                showAdjustments = false; editingIsNew = true
                editingAdjustment = ScheduleAdjustment(kind = AdjustKind.MOVE, courseName = tt?.courses?.firstOrNull()?.name.orEmpty(), createdAt = System.currentTimeMillis())
            },
            onDismiss = { showAdjustments = false },
        )
    }
    if (showPaste) {
        PasteNoticeDialog(
            courses = tt?.courses.orEmpty(), currentWeek = currentWeek?.takeIf { it >= 1 },
            onDismiss = { showPaste = false },
            onParsed = { p -> showPaste = false; editingIsNew = true; editingAdjustment = p.toAdjustment() },
        )
    }
    editingAdjustment?.let { a ->
        AdjustEditorDialog(
            initial = a, courses = tt?.courses.orEmpty(),
            title = if (editingIsNew) "带入课表 · 确认调整" else "修改调整",
            confirmLabel = if (editingIsNew) "应用到课表" else "保存修改",
            onDismiss = { editingAdjustment = null; editingIsNew = false },
            onConfirm = { adj ->
                if (editingIsNew) vm.addAdjustment(adj) else vm.updateAdjustment(adj)
                editingAdjustment = null; editingIsNew = false
            },
        )
    }
    if (showOverview && tt != null && termStartTs != null) {
        SemesterOverviewDialog(
            termLabel = vm.termLabel(tt.term.xnm, tt.term.term),
            termStartTs = termStartTs,
            selectedWeek = selectedWeek,
            currentWeek = currentWeek,
            courses = composed,
            lastWeek = MAX_WEEK,
            onPickWeek = { w -> vm.selectWeek(w); showOverview = false },
            onDismiss = { showOverview = false },
        )
    }
    if (showCourseEditor) {
        CourseEditorDialog(
            initial = editingCourse,
            title = if (editingCourse == null) "手动添加课程" else "编辑课程",
            onDismiss = { showCourseEditor = false; editingCourse = null },
            onConfirm = { course ->
                val ok = if (editingCourse == null) vm.addManualCourse(course) else vm.updateCourse(course)
                if (ok) { showCourseEditor = false; editingCourse = null }
            },
        )
    }
    deletingCourse?.let { c ->
        AppAlertDialog(
            onDismissRequest = { deletingCourse = null },
            title = { AppDialogTitle("删除这门课？") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${c.name}${if (c.teacher.isNotBlank()) " · ${c.teacher}" else ""}", fontWeight = FontWeight.SemiBold)
                    Text("将从本机课表移除，不会修改教务系统。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        if (c.manual) "这是手动添加的课程，删除后可通过右上角 + 重新添加。"
                        else "这是教务课程：本机删除后重新同步也不会自动恢复；如需恢复，可用右上角 + 按原信息手动添加。",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                AppDialogPrimary("删除", danger = true, onClick = { vm.deleteCourse(c.localId); deletingCourse = null })
            },
            dismissButton = { TextButton(onClick = { deletingCourse = null }) { Text("取消") } },
        )
    }
}

/** 搜索课程：按课程名、老师、教室匹配；点结果跳到那门课所在周并打开详情。 */
@Composable
private fun SearchPanel(courses: List<Course>, query: String, onQueryChange: (String) -> Unit, onPick: (Course) -> Unit) {
    val q = query.trim()
    val results = remember(courses, q) {
        if (q.isEmpty()) emptyList()
        else courses.filter { c ->
            c.name.contains(q, ignoreCase = true) || c.teacher.contains(q, ignoreCase = true) ||
                c.place.contains(q, ignoreCase = true) || c.weeksText.contains(q, ignoreCase = true)
        }.sortedWith(compareBy({ it.dayOfWeek }, { it.startPeriod }, { it.name }))
    }
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 12.dp, vertical = 6.dp)) {
        OutlinedTextField(
            value = query, onValueChange = onQueryChange,
            placeholder = { Text("搜课程名 / 老师 / 教室，如：数据结构", fontSize = 13.sp) },
            singleLine = true, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth(),
            textStyle = MaterialTheme.typography.bodyMedium,
        )
        if (q.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            if (results.isEmpty()) {
                Text("没有找到匹配的课程", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp))
            } else {
                Text("找到 ${results.size} 个结果", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Column(Modifier.fillMaxWidth().heightIn(max = 280.dp).verticalScroll(rememberScrollState())) {
                    val dayLabels = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
                    for (c in results) {
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                .pointerInput(c) { detectTapGestures(onTap = { onPick(c) }) }
                                .padding(horizontal = 6.dp, vertical = 7.dp),
                        ) {
                            Text(c.name, style = MaterialTheme.typography.titleSmall)
                            val sub = listOfNotNull(
                                "${dayLabels.getOrElse(c.dayOfWeek - 1) { "?" }} 第 ${c.startPeriod}-${c.endPeriod} 节",
                                c.place.takeIf { it.isNotBlank() }?.let { "@$it" },
                                c.teacher.takeIf { it.isNotBlank() },
                                c.weeksText.takeIf { it.isNotBlank() },
                            ).joinToString(" · ")
                            Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

/** 紧凑周次选择器：点「第 N 周 ▾」打开学期总览；删掉低效的上一周/下一周按钮。 */
@Composable
private fun WeekSelectorRow(
    selectedWeek: Int,
    currentWeek: Int?,
    range: String?,
    subtitle: String,
    compact: Boolean = false,
    adjustmentActive: Int,
    onOpenOverview: (() -> Unit)?,
    onBackToCurrent: () -> Unit,
    onOpenAdjustments: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        val badge = Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.primaryContainer)
            .then(if (onOpenOverview != null) Modifier.clickable(onClick = onOpenOverview) else Modifier)
            .padding(horizontal = 14.dp, vertical = 8.dp)
        Box(badge) {
            Text(
                "第 $selectedWeek 周" + if (onOpenOverview != null) " ▾" else "",
                color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold, fontSize = 15.sp,
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            if (range != null) {
                Text(
                    range,
                    style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (currentWeek != null && currentWeek >= 1 && currentWeek != selectedWeek) {
            TextButton(
                onClick = onBackToCurrent,
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                modifier = Modifier.height(32.dp),
            ) { Text("本周", fontSize = 12.sp) }
        }
        // 有本机调整时只留一枚「已调 N」胶囊，点开仍是同一个设置弹窗；设置入口已移到页头
        if (adjustmentActive > 0) {
            Box(
                Modifier.clip(RoundedCornerShape(50)).background(ADJUST_TEXT.copy(alpha = 0.12f))
                    .clickable(onClick = onOpenAdjustments)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) { Text("已调 $adjustmentActive", fontSize = 11.sp, color = ADJUST_TEXT, fontWeight = FontWeight.Medium) }
        }
    }
}

/** 一门课在它所属星期列里的排布（处理同一时段重叠的课：分栏并排）。带 adjustmentIds 的块来自本机调整。 */
private data class Placed(val item: ComposedCourse, val lane: Int, val lanes: Int)

/** 把某一天的课按“重叠簇”分栏：同一时段多门课并排显示，不互相盖住。 */
private fun layoutDay(dayCourses: List<ComposedCourse>): List<Placed> {
    val sorted = dayCourses.sortedWith(compareBy({ it.course.startPeriod }, { it.course.endPeriod }, { it.course.name }))
    val out = ArrayList<Placed>()
    var cluster = ArrayList<ComposedCourse>()
    var clusterEnd = -1
    fun flush() {
        if (cluster.isEmpty()) return
        val laneEnds = ArrayList<Int>()
        val laneOf = HashMap<Int, Int>()
        for ((idx, item) in cluster.withIndex()) {
            val c = item.course
            var assigned = -1
            for (i in laneEnds.indices) if (laneEnds[i] < c.startPeriod) { assigned = i; break }
            if (assigned == -1) { laneEnds.add(c.endPeriod); assigned = laneEnds.size - 1 } else laneEnds[assigned] = c.endPeriod
            laneOf[idx] = assigned
        }
        val lanes = laneEnds.size
        for ((idx, item) in cluster.withIndex()) out.add(Placed(item, laneOf[idx] ?: 0, lanes))
        cluster = ArrayList()
        clusterEnd = -1
    }
    for (item in sorted) {
        val c = item.course
        if (cluster.isNotEmpty() && c.startPeriod > clusterEnd) flush()
        cluster.add(item)
        clusterEnd = maxOf(clusterEnd, c.endPeriod)
    }
    flush()
    return out
}

/** 某周的周一 00:00 时间戳。 */
private fun mondayOfWeek(termStartTs: Long, week: Int): Long {
    val c = Calendar.getInstance()
    c.timeInMillis = WeekLogic.mondayOfWeek(termStartTs)
    c.add(Calendar.DAY_OF_YEAR, (week - 1) * 7)
    return c.timeInMillis
}

/**
 * 周视图网格：**列 = 周一…周日，行 = 第 1…13 节**。
 * 课程块放在它所属的星期列，纵向从起始节跨到结束节（例如 3-5 节占三行）。
 * 当天所在列高亮；卡片颜色按课程名固定分配；点击课程块弹出详情。
 */
@Composable
private fun WeekGrid(
    courses: List<ComposedCourse>, week: Int, showWeekend: Boolean, hideEvening: Boolean,
    termStartTs: Long?, todayTs: Long, settings: PersonalizationSettings, onCourseClick: (Course) -> Unit,
) {
    val days = if (showWeekend) (1..7).toList() else (1..5).toList()
    val maxPeriod = if (hideEvening) EVENING_FIRST - 1 else MAX_PERIOD
    val compact = settings.timetableDensity == TimetableDensity.COMPACT
    val palette = when (settings.timetableStyle) {
        TimetableStyle.COLORFUL -> COURSE_PALETTE
        TimetableStyle.PASTEL -> PASTEL_COURSE_PALETTE
        TimetableStyle.HIGH_CONTRAST -> HIGH_CONTRAST_COURSE_PALETTE
    }
    val darkBlockText = settings.timetableStyle == TimetableStyle.PASTEL
    val blockText = if (darkBlockText) PASTEL_TEXT else Color.White
    val inWeek = courses.filter { item ->
        val c = item.course
        week in c.weeks && c.dayOfWeek in days && c.startPeriod <= maxPeriod
    }.map { item ->
        val c = item.course
        if (c.endPeriod > maxPeriod) item.copy(course = c.copy(endPeriod = maxPeriod)) else item
    }

    val nameColor = HashMap<String, Color>()
    courses.map { it.course.name }.distinct().forEach { n ->
        val slot = settings.courseColorOverrides[n]?.coerceIn(0, palette.size - 1)
            ?: defaultCourseColorSlot(n, palette.size)
        nameColor[n] = palette[slot]
    }
    val dayLabels = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

    val mondayTs = termStartTs?.let { mondayOfWeek(it, week) }
    val todayCal = Calendar.getInstance().apply { timeInMillis = todayTs }
    val todayY = todayCal.get(Calendar.YEAR); val todayM = todayCal.get(Calendar.MONTH); val todayD = todayCal.get(Calendar.DAY_OF_MONTH)
    val nowProgress = periodGridProgress(todayCal.get(Calendar.HOUR_OF_DAY) * 60 + todayCal.get(Calendar.MINUTE), maxPeriod)
    // 今天「下一节课」：给它加一圈高亮描边，比整块高饱和更克制
    val nowPeriod = nowProgress?.let { it.toInt() + 1 }
    val todayDow = WeekLogic.weekdayIndex(todayTs)
    val nextCourse = if (nowPeriod != null) {
        inWeek.filter { it.course.dayOfWeek == todayDow && it.course.startPeriod > nowPeriod }
            .minByOrNull { it.course.startPeriod }?.course
    } else null

    val rowHeight = if (compact) 48.dp else 60.dp
    val gutterWidth = 34.dp
    val gridHeight = rowHeight * maxPeriod

    Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
        // 星期表头
        Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.Bottom) {
            Box(Modifier.width(gutterWidth), contentAlignment = Alignment.BottomCenter) {
                val m = if (mondayTs != null) Calendar.getInstance().apply { timeInMillis = mondayTs }.get(Calendar.MONTH) + 1 else null
                Text(if (m != null) "${m}月" else "", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Medium)
            }
            for (day in days) {
                val cal = mondayTs?.let { Calendar.getInstance().apply { timeInMillis = it; add(Calendar.DAY_OF_YEAR, day - 1) } }
                val isToday = cal != null && cal.get(Calendar.YEAR) == todayY && cal.get(Calendar.MONTH) == todayM && cal.get(Calendar.DAY_OF_MONTH) == todayD
                Column(
                    Modifier.weight(1f).padding(horizontal = 1.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isToday) MaterialTheme.colorScheme.primary else Color.Transparent)
                        .padding(vertical = 3.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(dayLabels[day - 1], fontSize = 11.sp, fontWeight = FontWeight.Medium,
                        color = if (isToday) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
                    if (cal != null) {
                        Text("${cal.get(Calendar.DAY_OF_MONTH)}", fontSize = 15.sp, fontWeight = FontWeight.Bold,
                            color = if (isToday) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }

        Row(Modifier.fillMaxWidth().height(gridHeight)) {
            // 左侧节次与时间栏
            Column(Modifier.width(gutterWidth).fillMaxHeight()) {
                for (p in 1..maxPeriod) {
                    val times = PERIOD_TIMES[p]
                    Column(Modifier.height(rowHeight).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Text("$p", fontSize = if (compact) 12.sp else 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        if (times != null) {
                            Text(times.first, fontSize = if (compact) 7.5.sp else 8.sp, lineHeight = if (compact) 9.sp else 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(times.second, fontSize = if (compact) 7.5.sp else 8.sp, lineHeight = if (compact) 9.sp else 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            // 每一天一列
            for (day in days) {
                val placed = layoutDay(inWeek.filter { it.course.dayOfWeek == day })
                val cal = mondayTs?.let { Calendar.getInstance().apply { timeInMillis = it; add(Calendar.DAY_OF_YEAR, day - 1) } }
                val isToday = cal != null && cal.get(Calendar.YEAR) == todayY && cal.get(Calendar.MONTH) == todayM && cal.get(Calendar.DAY_OF_MONTH) == todayD
                BoxWithConstraints(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 1.dp)) {
                    val colWidth: Dp = maxWidth
                    if (isToday) {
                        Box(Modifier.fillMaxWidth().fillMaxHeight().clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.05f)))
                    }
                    for (p in 1..maxPeriod) {
                        Box(
                            Modifier.offset(y = rowHeight * (p - 1)).fillMaxWidth().height(rowHeight)
                                .padding(vertical = 2.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f)),
                        )
                    }
                    for (pl in placed) {
                        val c = pl.item.course
                        val adjusted = pl.item.adjustmentIds.isNotEmpty()
                        val span = (c.endPeriod - c.startPeriod + 1).coerceAtLeast(1)
                        val laneWidth = colWidth / pl.lanes
                        val color = nameColor[c.name] ?: palette[0]
                        val txt = blockTextFor(color)
                        val isNext = isToday && nextCourse != null &&
                            nextCourse.name == c.name && nextCourse.startPeriod == c.startPeriod
                        val radiusDp = (settings.courseBlockShape.radiusDp - if (compact) 1f else 0f).coerceAtLeast(3f)
                        val shape = RoundedCornerShape(radiusDp.dp)
                        val base = Modifier.offset(x = laneWidth * pl.lane, y = rowHeight * (c.startPeriod - 1))
                            .width(laneWidth)
                            .height(rowHeight * span - 4.dp)
                            .padding(horizontal = 1.dp)
                            .clip(shape)
                            .background(color.copy(alpha = 0.92f))
                        // 来自通知/本机调整的课程块：始终加琥珀色边框；其他块按个性化设置决定是否描边
                        val blockBorder = settings.courseBlockBorder
                        val decorated = when {
                            adjusted -> base.border(2.dp, ADJUST_BORDER, shape)
                            isNext -> base.border(2.dp, txt.copy(alpha = 0.95f), shape)
                            blockBorder.widthDp > 0f -> base.border(blockBorder.widthDp.dp, txt.copy(alpha = blockBorder.alpha), shape)
                            else -> base
                        }
                        Column(
                            decorated
                                // 点击课程块 → 弹出详情（不会与水平滑周冲突：轻点才是点击，拖动走手势）
                                .pointerInput(c, adjusted) { detectTapGestures(onTap = { onCourseClick(c) }) }
                                .padding(horizontal = 2.5.dp, vertical = if (compact) 3.dp else 4.dp),
                        ) {
                            if (adjusted) {
                                Text("调整", color = if (darkBlockText) Color(0xFF8A4B00) else Color(0xFFFFF3C4), fontSize = 7.sp, lineHeight = 8.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                            val displayName = remember(c.name) { CourseNameFormatter.shortForBlock(c.name) }
                            val longName = displayName.length > 10
                            val nameSize = when {
                                compact && pl.lanes >= 2 -> 8.sp
                                compact -> if (longName) 8.sp else 8.5.sp
                                pl.lanes >= 2 -> 8.5.sp
                                longName -> 8.5.sp
                                else -> 9.sp
                            }
                            // 最多 3 行：把空间留给教室和老师；完整原名始终可在详情里看到
                            val nameLines = if (span >= 2) 3 else 2
                            Text(
                                displayName, color = txt, fontSize = nameSize,
                                lineHeight = if (compact) 9.sp else 10.sp, fontWeight = FontWeight.Bold,
                                maxLines = nameLines, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Start,
                            )
                            if (settings.showRoomOnBlock || settings.showTeacherOnBlock) Spacer(Modifier.height(if (compact) 1.dp else 2.dp))
                            if (settings.showRoomOnBlock && c.place.isNotBlank()) {
                                Text(c.place, color = txt.copy(alpha = 0.95f), fontSize = if (compact) 6.8.sp else 7.5.sp, lineHeight = if (compact) 8.sp else 9.sp,
                                    maxLines = if (span >= 3) 3 else 2, overflow = TextOverflow.Ellipsis)
                            }
                            if (settings.showTeacherOnBlock && c.teacher.isNotBlank()) {
                                Text(c.teacher, color = txt.copy(alpha = 0.9f), fontSize = if (compact) 6.8.sp else 7.5.sp, lineHeight = if (compact) 8.sp else 9.sp,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    // 当前时间指示线：只画在今天这一列；起点加一个圆点，视线更容易抓住「现在」
                    if (isToday && nowProgress != null) {
                        Row(
                            Modifier.offset(y = rowHeight * nowProgress).fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(5.dp).clip(CircleShape).background(AppDangerColor()))
                            Box(
                                Modifier.weight(1f).height(2.dp).clip(RoundedCornerShape(50))
                                    .background(AppDangerColor().copy(alpha = 0.9f)),
                            )
                        }
                    }
                }
            }
        }
        if (inWeek.isEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text("第 $week 周没有课程。左右滑动可切换周，或在「设置」里调整周末/晚课显示。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
        }
    }
}

/** 课程详情弹窗：点课表里的课程块打开，显示完整信息（课名不截断）。 */
@Composable
private fun CourseDetailDialog(
    course: Course, onDismiss: () -> Unit,
    paletteColors: List<Color>, overrideIndex: Int?, onPickColor: (Int?) -> Unit,
    onEdit: () -> Unit, onDelete: () -> Unit,
) {
    val dayLabels = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
    val start = PERIOD_TIMES[course.startPeriod]?.first ?: ""
    val end = PERIOD_TIMES[course.endPeriod]?.second ?: ""
    var showColors by remember(course.name) { mutableStateOf(false) }
    val effectiveSlot = (overrideIndex ?: defaultCourseColorSlot(course.name, paletteColors.size))
        .coerceIn(0, (paletteColors.size - 1).coerceAtLeast(0))
    val currentColor = paletteColors.getOrElse(effectiveSlot) { MaterialTheme.colorScheme.primary }
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                AppDialogTitle(course.name, Modifier.weight(1f))
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "关闭", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                DetailRow("时间", "${dayLabels.getOrElse(course.dayOfWeek - 1) { "?" }} 第 ${course.startPeriod}-${course.endPeriod} 节" +
                    if (start.isNotEmpty() && end.isNotEmpty()) "（$start–$end）" else "")
                DetailRow("地点", course.place.ifBlank { "未排地点" })
                DetailRow("老师", course.teacher.ifBlank { "未注明" })
                DetailRow("周次", course.weeksText.ifBlank { "见教务" })
                if (course.className.isNotBlank()) DetailRow("教学班", course.className)

                Spacer(Modifier.height(2.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("配色", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.weight(1f))
                    Box(
                        Modifier.size(18.dp).clip(CircleShape).background(currentColor)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                    )
                    Spacer(Modifier.width(6.dp))
                    TextButton(
                        onClick = { showColors = !showColors },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.height(30.dp),
                    ) { Text(if (showColors) "收起" else "更换", fontSize = 12.sp) }
                }
                if (showColors) {
                    // 颜色默认收起；点「更换」才展开。不选就保持/使用默认的随机配色
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (chunk in paletteColors.withIndex().chunked(4)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                for ((idx, color) in chunk) {
                                    val selected = overrideIndex == idx
                                    Box(
                                        Modifier.size(28.dp).clip(CircleShape).background(color)
                                            .border(
                                                width = if (selected) 3.dp else 1.dp,
                                                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant,
                                                shape = CircleShape,
                                            )
                                            .clickable { onPickColor(idx); showColors = false },
                                    )
                                }
                            }
                        }
                        TextButton(
                            onClick = { onPickColor(null); showColors = false },
                            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp),
                            modifier = Modifier.height(28.dp),
                        ) {
                            Text(
                                if (overrideIndex == null) "默认随机" else "恢复默认随机",
                                fontSize = 12.sp,
                                color = if (overrideIndex == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = if (overrideIndex == null) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onDelete) { Text("删除", color = MaterialTheme.colorScheme.error, fontSize = 13.sp) }
                TextButton(onClick = onEdit) { Text("编辑课程", fontWeight = FontWeight.Bold, fontSize = 13.sp) }
            }
        },
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(56.dp))
        Text(value, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}

private fun formatTime(ts: Long): String {
    val c = Calendar.getInstance().apply { timeInMillis = ts }
    return String.format(java.util.Locale.US, "%d-%02d-%02d %02d:%02d",
        c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH),
        c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))
}
