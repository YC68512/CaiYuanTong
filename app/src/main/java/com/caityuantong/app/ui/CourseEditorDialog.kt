package com.caityuantong.app.ui

import com.caityuantong.app.ui.theme.Shapes

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.caityuantong.app.data.Course
import com.caityuantong.app.data.CourseEditLogic
import com.caityuantong.app.data.Timetable
import com.caityuantong.app.data.adjust.ScheduleComposer
import com.caityuantong.app.data.jwxt.JwxtClient
import androidx.compose.material3.HorizontalDivider

private val EDITOR_DAYS = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

/** 手动添加/编辑一门课：只影响本机课表，不改教务。 */
@Composable
fun CourseEditorDialog(
    initial: Course?,
    title: String,
    onDismiss: () -> Unit,
    onConfirm: (Course) -> Unit,
) {
    var name by remember(initial) { mutableStateOf(initial?.name.orEmpty()) }
    var teacher by remember(initial) { mutableStateOf(initial?.teacher.orEmpty()) }
    var place by remember(initial) { mutableStateOf(initial?.place.orEmpty()) }
    var className by remember(initial) { mutableStateOf(initial?.className.orEmpty()) }
    var day by remember(initial) { mutableStateOf(initial?.dayOfWeek?.takeIf { it in 1..7 } ?: 1) }
    var startText by remember(initial) { mutableStateOf((initial?.startPeriod ?: 1).toString()) }
    var endText by remember(initial) { mutableStateOf((initial?.endPeriod ?: 2).toString()) }
    var weeksText by remember(initial) {
        mutableStateOf(initial?.weeks?.takeIf { it.isNotEmpty() }?.let { ScheduleComposer.formatWeeks(it) } ?: "1-16")
    }
    var error by remember(initial) { mutableStateOf<String?>(null) }
    val parsedWeeks = remember(weeksText) { JwxtClient.parseWeeks(weeksText).distinct().sorted() }

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { AppDialogTitle(title) },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it; error = null }, singleLine = true,
                    label = { Text("课程名称 *") }, shape = Shapes.field, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = teacher, onValueChange = { teacher = it; error = null }, singleLine = true,
                    label = { Text("老师（可选）") }, shape = Shapes.field, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = place, onValueChange = { place = it; error = null }, singleLine = true,
                    label = { Text("地点（可选）") }, shape = Shapes.field, modifier = Modifier.fillMaxWidth(),
                )
                Text("星期", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (d in 1..7) {
                        val selected = day == d
                        Surface(
                            onClick = { day = d; error = null }, shape = RoundedCornerShape(50),
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        ) {
                            Text(
                                EDITOR_DAYS[d - 1], fontSize = 12.sp,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = startText, onValueChange = { startText = it.filter { ch -> ch.isDigit() }.take(2); error = null },
                        label = { Text("开始节") }, singleLine = true, shape = Shapes.field,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.width(108.dp),
                    )
                    Text("至", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(
                        value = endText, onValueChange = { endText = it.filter { ch -> ch.isDigit() }.take(2); error = null },
                        label = { Text("结束节") }, singleLine = true, shape = Shapes.field,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.width(108.dp),
                    )
                }
                OutlinedTextField(
                    value = weeksText, onValueChange = { weeksText = it; error = null }, singleLine = true,
                    label = { Text("上课周次 *") }, placeholder = { Text("如 1-16,18 或 1-15单周") },
                    shape = Shapes.field, modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    if (parsedWeeks.isEmpty()) "周次格式：1-16、1-15单周、1-16双周、1-8,10-16" else "将保存为 ${CourseEditLogic.weeksLabel(parsedWeeks)}，共 ${parsedWeeks.size} 周",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = className, onValueChange = { className = it; error = null }, singleLine = true,
                    label = { Text("教学班（可选）") }, shape = Shapes.field, modifier = Modifier.fillMaxWidth(),
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }
                Spacer(Modifier.height(2.dp))
                Text("只修改本机课表，不会改动教务系统；手动添加或修改的内容在重新同步后仍会保留。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
confirmButton = {
            AppDialogPrimary(if (initial == null) "添加课程" else "保存修改", onClick = {
                val start = startText.toIntOrNull()
                val end = endText.toIntOrNull()
                if (start == null || end == null) { error = "节次请填写 1-13 的数字"; return@AppDialogPrimary }
                if (parsedWeeks.isEmpty()) { error = "请填写有效的上课周次，例如 1-16 或 1-15单周"; return@AppDialogPrimary }
                val draft = Course(
                    name = name.trim(), teacher = teacher.trim(), place = place.trim(),
                    dayOfWeek = day, startPeriod = start, endPeriod = end,
                    weeks = parsedWeeks, weeksText = CourseEditLogic.weeksLabel(parsedWeeks), className = className.trim(),
                    localId = initial?.localId.orEmpty(),
                )
                val msg = CourseEditLogic.validate(draft)
                if (msg != null) { error = msg } else onConfirm(draft)
            })
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

private fun courseSlotLabel(c: Course): String {
    val day = EDITOR_DAYS.getOrElse(c.dayOfWeek - 1) { "?" }
    val period = if (c.startPeriod == c.endPeriod) "第${c.startPeriod}节" else "第${c.startPeriod}-${c.endPeriod}节"
    val weeks = if (c.weeks.isEmpty()) "周次未定" else CourseEditLogic.weeksLabel(c.weeks)
    return "$day $period · $weeks"
}

/** 管理本机手动编辑：查看手动新增/已修改/已隐藏的教务课程，支持单门或全部恢复教务默认。 */
@Composable
fun LocalCourseEditsDialog(
    timetable: Timetable,
    onRestoreCourse: (String) -> Unit,
    onRestoreAll: () -> Unit,
    onDeleteManual: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val summary = remember(timetable) { CourseEditLogic.summary(timetable) }
    val official = remember(timetable.officialCourses) { CourseEditLogic.officialByKey(timetable) }
    val manual = remember(timetable.courses) { timetable.courses.filter { it.manual } }
    val edited = remember(timetable.courses) { timetable.courses.filter { !it.manual && it.edited } }
    val hidden = remember(timetable.deletedKeys, timetable.officialCourses) { timetable.deletedKeys.map { key -> key to official[key] } }
    val hasBaseline = timetable.officialCourses.isNotEmpty()
    var confirmAll by remember { mutableStateOf(false) }

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { AppDialogTitle("本机手动修改") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (summary.total == 0) {
                    Text("当前没有手动修改，课表与教务同步结果一致。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Text("手动添加 ${summary.manual} 门 · 已修改 ${summary.edited} 门 · 已隐藏 ${summary.hidden} 门", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (!hasBaseline) {
                        Text("本机还没有保存教务原始快照：单门/全部恢复前请先重新同步一次教务课表。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                    }
                }
                if (manual.isNotEmpty()) {
                    HorizontalDivider()
                    Text("手动添加的课程", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    for (c in manual) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(c.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text(courseSlotLabel(c), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = { onDeleteManual(c.localId) }) { Text("删除", color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }
                        }
                    }
                }
                if (edited.isNotEmpty()) {
                    HorizontalDivider()
                    Text("已修改的教务课程", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    for (c in edited) {
                        val key = c.originKey.ifBlank { CourseEditLogic.originKey(c) }
                        val raw = official[key]
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(c.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                if (raw != null && raw.name != c.name) Text("教务原名：${raw.name}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(courseSlotLabel(c), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (raw != null) TextButton(onClick = { onRestoreCourse(key) }) { Text("恢复原始", fontSize = 12.sp) }
                        }
                    }
                }
                if (hidden.isNotEmpty()) {
                    HorizontalDivider()
                    Text("已隐藏的教务课程", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    for ((key, raw) in hidden) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(raw?.name ?: "已隐藏的教务课程", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                if (raw != null) Text(courseSlotLabel(raw), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                else Text("需要重新同步一次教务后可查看并恢复", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (raw != null) TextButton(onClick = { onRestoreCourse(key) }) { Text("恢复显示", fontSize = 12.sp) }
                        }
                    }
                }
                if (summary.total > 0 && hasBaseline) {
                    HorizontalDivider()
                    TextButton(onClick = { confirmAll = true }, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp)) {
                        Text("全部恢复教务默认", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                    }
                    Text("将清除手动新增的课程、撤销所有修改与隐藏，回到最近一次同步的教务原始课表。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
    if (confirmAll) {
        AppAlertDialog(
            onDismissRequest = { confirmAll = false },
            title = { AppDialogTitle("恢复全部教务默认？") },
            text = { Text("将删除手动添加的 ${summary.manual} 门课，撤销 ${summary.edited} 门修改并恢复 ${summary.hidden} 门隐藏课程，只影响本机课表，不改教务系统。") },
            confirmButton = {
                AppDialogPrimary("确认恢复", danger = true, onClick = { confirmAll = false; onRestoreAll() })
            },
            dismissButton = { TextButton(onClick = { confirmAll = false }) { Text("取消") } },
        )
    }
}
