package com.caityuantong.app.ui

import com.caityuantong.app.ui.theme.Shapes

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.caityuantong.app.data.Course
import com.caityuantong.app.data.adjust.AdjustKind
import com.caityuantong.app.data.adjust.AdjustProposal
import com.caityuantong.app.data.adjust.NoticeParser
import com.caityuantong.app.data.adjust.ScheduleAdjustment

private val AMBER_TEXT = Color(0xFFB3631A)
private val DAY_SHORT = listOf("一", "二", "三", "四", "五", "六", "日")

val AdjustKind.short: String
    get() = when (this) {
        AdjustKind.MOVE -> "调课"
        AdjustKind.CANCEL -> "停课"
        AdjustKind.ADD -> "补课"
        AdjustKind.ROOM -> "换教室"
    }

@Composable
private fun PickChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(50))
            .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(
            label, fontSize = 12.sp,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
        )
    }
}

@Composable
private fun NumField(label: String, value: Int?, onChange: (Int?) -> Unit, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = value?.toString() ?: "",
        onValueChange = { s -> onChange(s.filter { it.isDigit() }.take(2).toIntOrNull()) },
        label = { Text(label, fontSize = 10.sp) },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        shape = RoundedCornerShape(8.dp),
        modifier = modifier,
    )
}

@Composable
private fun DayPicker(label: String, value: Int?, onChange: (Int) -> Unit) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(3.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            for (i in 1..7) {
                val selected = value == i
                Box(
                    Modifier.weight(1f).clip(RoundedCornerShape(7.dp))
                        .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { onChange(i) }
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        DAY_SHORT[i - 1], fontSize = 12.sp,
                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}

@Composable
private fun TimeFields(
    label: String, week: Int?, day: Int?, start: Int?, end: Int?,
    onWeek: (Int?) -> Unit, onDay: (Int) -> Unit, onStart: (Int?) -> Unit, onEnd: (Int?) -> Unit,
    weekLabel: String = "周次",
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            NumField(weekLabel, week, onWeek, Modifier.weight(1.2f))
            NumField("起始节", start, onStart, Modifier.weight(1f))
            NumField("结束节", end, onEnd, Modifier.weight(1f))
        }
        DayPicker(if (day == null) "星期（未确定，请点选）" else "星期", day, onDay)
    }
}

/** 调整编辑器：识别结果预填，用户核对/微调后才会写入课表叠加层。 */
@Composable
fun AdjustEditorDialog(
    initial: ScheduleAdjustment,
    courses: List<Course>,
    title: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (ScheduleAdjustment) -> Unit,
) {
    var d by remember(initial) { mutableStateOf(initial) }
    var error by remember { mutableStateOf<String?>(null) }
    val names = courses.map { it.name }.distinct()

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { AppDialogTitle(title) },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("课程", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (names.isEmpty()) {
                    Text("课表里还没有课程，无法带入调整。请先同步教务课表。", color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                } else {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (n in names) {
                            PickChip(n, d.courseName == n) { d = d.copy(courseName = n); error = null }
                        }
                    }
                }
                Text("类型", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AdjustKind.values().forEach { k ->
                        PickChip(k.short, d.kind == k) { d = d.copy(kind = k); error = null }
                    }
                }
                when (d.kind) {
                    AdjustKind.MOVE -> {
                        TimeFields("原来的上课时间", d.fromWeek, d.fromDay, d.fromStart, d.fromEnd,
                            { d = d.copy(fromWeek = it) }, { d = d.copy(fromDay = it) }, { d = d.copy(fromStart = it) }, { d = d.copy(fromEnd = it) })
                        TimeFields("调整后的上课时间", d.toWeek, d.toDay, d.toStart, d.toEnd,
                            { d = d.copy(toWeek = it) }, { d = d.copy(toDay = it) }, { d = d.copy(toStart = it) }, { d = d.copy(toEnd = it) })
                        OutlinedTextField(
                            value = d.toPlace, onValueChange = { d = d.copy(toPlace = it) },
                            label = { Text("新地点（不填 = 沿用原教室）", fontSize = 11.sp) }, singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium, shape = Shapes.field, modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    AdjustKind.CANCEL -> {
                        TimeFields("停课的时间", d.fromWeek, d.fromDay, d.fromStart, d.fromEnd,
                            { d = d.copy(fromWeek = it) }, { d = d.copy(fromDay = it) }, { d = d.copy(fromStart = it) }, { d = d.copy(fromEnd = it) })
                        Text("仅本周生效", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    AdjustKind.ADD -> {
                        TimeFields("补课/加课的时间", d.toWeek, d.toDay, d.toStart, d.toEnd,
                            { d = d.copy(toWeek = it) }, { d = d.copy(toDay = it) }, { d = d.copy(toStart = it) }, { d = d.copy(toEnd = it) })
                        OutlinedTextField(
                            value = d.toPlace, onValueChange = { d = d.copy(toPlace = it) },
                            label = { Text("地点（可不填）", fontSize = 11.sp) }, singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium, shape = Shapes.field, modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    AdjustKind.ROOM -> {
                        NumField("周次（留空 = 每周）", d.fromWeek, { d = d.copy(fromWeek = it) }, Modifier.width(170.dp))
                        OutlinedTextField(
                            value = d.toPlace, onValueChange = { d = d.copy(toPlace = it) },
                            label = { Text("新的教室/地点", fontSize = 11.sp) }, singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium, shape = Shapes.field, modifier = Modifier.fillMaxWidth(),
                        )
                        Text("留空则以后每周生效", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (d.note.isNotBlank()) {
                    Text("通知原文：${d.note.take(220)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 4, overflow = TextOverflow.Ellipsis)
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp) }
            }
        },
        confirmButton = {
            AppDialogPrimary(confirmLabel, onClick = {
                val err = validateAdjustment(d, courses)
                if (err != null) error = err else {
                    error = null
                    onConfirm(d.copy(courseName = d.courseName.trim(), toPlace = d.toPlace.trim(), source = d.source.trim()))
                }
            })
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

private fun validateAdjustment(d: ScheduleAdjustment, courses: List<Course>): String? {
    if (courses.none { it.name == d.courseName }) return "请先选择要调整的课程"
    fun periodOk(s: Int?, e: Int?) = s != null && e != null && s in 1..13 && e in s..13
    fun weekOk(w: Int?) = w != null && w in 1..25
    when (d.kind) {
        AdjustKind.MOVE -> {
            if (!weekOk(d.fromWeek)) return "原周次请填 1-25 的数字"
            if (d.fromDay !in 1..7) return "请选择原来的星期"
            if (!periodOk(d.fromStart, d.fromEnd)) return "原节次请填 1-13，且结束节不小于起始节"
            if (!weekOk(d.toWeek)) return "调整后的周次请填 1-25 的数字"
            if (d.toDay !in 1..7) return "请选择调整后的星期"
            if (!periodOk(d.toStart, d.toEnd)) return "调整后的节次请填 1-13，且结束节不小于起始节"
        }
        AdjustKind.CANCEL -> {
            if (!weekOk(d.fromWeek)) return "周次请填 1-25 的数字"
            if (d.fromDay !in 1..7) return "请选择星期"
            if (!periodOk(d.fromStart, d.fromEnd)) return "节次请填 1-13，且结束节不小于起始节"
        }
        AdjustKind.ADD -> {
            if (!weekOk(d.toWeek)) return "周次请填 1-25 的数字"
            if (d.toDay !in 1..7) return "请选择星期"
            if (!periodOk(d.toStart, d.toEnd)) return "节次请填 1-13，且结束节不小于起始节"
        }
        AdjustKind.ROOM -> {
            if (d.fromWeek != null && d.fromWeek !in 1..25) return "周次请填 1-25 的数字，或留空表示每周"
            if (d.toPlace.isBlank()) return "请填写新的教室/地点"
        }
    }
    return null
}

/** 已应用的本地调整清单：可开关、修改、撤销。 */
@Composable
fun AdjustmentsDialog(
    adjustments: List<ScheduleAdjustment>,
    onToggle: (String, Boolean) -> Unit,
    onEdit: (ScheduleAdjustment) -> Unit,
    onDelete: (String) -> Unit,
    onPaste: () -> Unit,
    onAdd: () -> Unit,
    onDismiss: () -> Unit,
) {
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { AppDialogTitle("课表调整") },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 440.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (adjustments.isEmpty()) {
                    Text("暂无调课调整", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                for (a in adjustments) {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)).padding(horizontal = 8.dp, vertical = 6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${a.kind.short} · ${a.courseName}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), color = if (a.enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(if (a.enabled) "生效中" else "已停用", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(4.dp))
                            Switch(checked = a.enabled, onCheckedChange = { onToggle(a.id, it) })
                        }
                        Text(a.describe(), style = MaterialTheme.typography.bodySmall, color = if (a.enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                        Row {
                            TextButton(onClick = { onEdit(a) }) { Text("修改", fontSize = 13.sp) }
                            TextButton(onClick = { onDelete(a.id) }) { Text("删除", fontSize = 13.sp, color = MaterialTheme.colorScheme.error) }
                            if (a.source.isNotBlank()) Text("来自：${a.source.take(24)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.CenterVertically).weight(1f))
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onPaste) { Text("粘贴通知识别", fontSize = 13.sp) }
                    TextButton(onClick = onAdd) { Text("手动新增", fontSize = 13.sp) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}

/** 手动粘贴通知文字识别（学习通通知暂时读不到时的兜底，也方便核对识别效果）。 */
@Composable
fun PasteNoticeDialog(
    courses: List<Course>, currentWeek: Int?,
    onDismiss: () -> Unit, onParsed: (AdjustProposal) -> Unit,
) {
    var text by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { AppDialogTitle("粘贴调课通知") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = text, onValueChange = { text = it; err = null },
                    placeholder = { Text("粘贴调课、停课、补课或换教室的通知内容", fontSize = 12.sp) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 150.dp), textStyle = MaterialTheme.typography.bodyMedium,
                    shape = Shapes.field,
                )
                err?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp) }
                if (currentWeek == null || currentWeek < 1) Text("当前不在教学周，「本周/下周」需手动填写。", style = MaterialTheme.typography.labelSmall, color = AMBER_TEXT)
            }
        },
        confirmButton = {
            AppDialogPrimary("识别", onClick = {
                val p = NoticeParser.parse(text, courses, currentWeek, sourceTitle = "手动粘贴")
                if (p == null) err = "没识别出调课/停课/补课/换教室信息。请确认文字里有这类字样，或改用课表页的「调整」手动填写。"
                else onParsed(p)
            })
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
