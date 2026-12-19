package com.caityuantong.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.caityuantong.app.data.jwxt.RoomItem
import com.caityuantong.app.data.jwxt.RoomQuery
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val ROOM_DAYS = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
private val ROOM_DAY_SHORT = listOf("一", "二", "三", "四", "五", "六", "日")

/** 学习页「空闲教室」：选条件 → 在教务网页会话里只读查询 → 汇总展示。 */
@Composable
fun EmptyRoomsPanel(vm: StudyViewModel, ui: StudyUi) {
    val q = ui.roomsQuery
    var showAll by remember { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(Unit) { vm.autoRefreshRoomsIfNeeded() }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) vm.autoRefreshRoomsIfNeeded()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    SectionCard {
        Text("空闲教室查询", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))

        // 周次
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("周次", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            SmallStepButton("−", enabled = q.week > 1) { vm.updateRoomQuery(q.copy(week = q.week - 1)) }
            Text("第 ${q.week} 周", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 6.dp))
            SmallStepButton("+", enabled = q.week < 25) { vm.updateRoomQuery(q.copy(week = q.week + 1)) }
        }
        Spacer(Modifier.height(4.dp))

        // 星期
        Text("星期", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            for (d in 1..7) {
                val selected = q.day == d
                Box(
                    Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                        .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { vm.updateRoomQuery(q.copy(day = d)) }
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(ROOM_DAY_SHORT[d - 1], fontSize = 12.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Spacer(Modifier.height(6.dp))

        // 节次范围：分成两行，标签和数字不换行
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            PeriodRangeStepper(
                label = "起始节", value = q.startPeriod, canDec = q.startPeriod > 1, canInc = q.startPeriod < 13,
                onDec = { vm.updateRoomQuery(q.copy(startPeriod = q.startPeriod - 1, endPeriod = maxOf(q.endPeriod, q.startPeriod - 1))) },
                onInc = { vm.updateRoomQuery(q.copy(startPeriod = q.startPeriod + 1, endPeriod = maxOf(q.endPeriod, q.startPeriod + 1))) },
            )
            PeriodRangeStepper(
                label = "结束节", value = q.endPeriod, canDec = q.endPeriod > 1, canInc = q.endPeriod < 13,
                onDec = { vm.updateRoomQuery(q.copy(startPeriod = minOf(q.startPeriod, q.endPeriod - 1), endPeriod = q.endPeriod - 1)) },
                onInc = { vm.updateRoomQuery(q.copy(endPeriod = q.endPeriod + 1)) },
            )
        }
        Spacer(Modifier.height(6.dp))
        val periods = if (q.startPeriod == q.endPeriod) "第 ${q.startPeriod} 节" else "第 ${q.startPeriod}-${q.endPeriod} 节"
        Text(
            "当前条件：第 ${q.week} 周 · ${ROOM_DAYS.getOrElse(q.day - 1) { "周?" }} · $periods",
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium,
        )
        Spacer(Modifier.height(8.dp))
        val busy = ui.parsing || ui.roomsRefreshing
        PrimaryButton(
            text = when {
                busy -> "正在更新…"
                ui.rooms == null -> "登录并读取全部"
                else -> "重新读取全部"
            },
            enabled = !busy, onClick = { vm.openJwxtWeb() },
        )
        if (ui.roomsError != null) {
            Spacer(Modifier.height(6.dp))
            NoticeBox(ui.roomsError, MaterialTheme.colorScheme.onErrorContainer, MaterialTheme.colorScheme.errorContainer)
        }
    }

    val rooms = ui.rooms
    if (rooms != null) {
        val reported = ui.roomsTotal ?: rooms.size
        val incomplete = reported > rooms.size
        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("查询结果", style = MaterialTheme.typography.titleMedium)
                    val stamp = if (ui.roomsQueriedAt > 0) SimpleDateFormat("HH:mm", Locale.US).format(Date(ui.roomsQueriedAt)) else ""
                    Text(
                        "读取于 $stamp · 来源：教务只读查询" + if (incomplete) " · 本次只读到 ${rooms.size}/$reported 间" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (incomplete) AppWarnColor() else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (rooms.isNotEmpty()) Pill(if (incomplete) "${rooms.size}/$reported 间" else "$reported 间", MaterialTheme.colorScheme.onPrimaryContainer, MaterialTheme.colorScheme.primaryContainer)
                TextButton(
                    onClick = { vm.toggleRoomsCollapsed() },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.height(34.dp),
                ) {
                    Text(if (ui.roomsCollapsed) "展开结果 ▾" else "收起结果 ▴", fontSize = 12.sp)
                }
            }
            if (!ui.roomsCollapsed) {
                Spacer(Modifier.height(6.dp))
                if (incomplete) {
                    NoticeBox("本次已读到的空闲教室共 ${rooms.size} 间；教务报告原始记录 $reported 条，可能包含重复登记或本次分页未读全，下面的列表只包含已读到的部分。", AppWarnColor(), MaterialTheme.colorScheme.surfaceVariant)
                    Spacer(Modifier.height(6.dp))
                }
                if (rooms.isEmpty()) {
                    Text("没有查到空闲教室", style = MaterialTheme.typography.titleSmall)
                    Text("这个时段没有查到空闲教室，可换个周次或节次再试。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                } else {
                    val sorted = remember(rooms) {
                        rooms.distinctBy { listOf(it.campus, it.building, it.name) }
                            .sortedWith(compareBy({ it.campus }, { it.building }, { it.name }))
                    }
                    val shown = if (showAll) sorted else sorted.take(80)
                    for (r in shown) RoomRow(r)
                    if (sorted.size > 80) {
                        TextButton(onClick = { showAll = !showAll }, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp)) {
                            Text(if (showAll) "收起" else "展开全部 ${sorted.size} 间", fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SmallStepButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    TextButton(
        onClick = onClick, enabled = enabled,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
        modifier = Modifier.height(34.dp),
    ) { Text(label, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
}

@Composable
private fun PeriodRangeStepper(
    label: String, value: Int, canDec: Boolean, canInc: Boolean, onDec: () -> Unit, onInc: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(58.dp))
        SmallStepButton("−", enabled = canDec, onClick = onDec)
        Box(Modifier.width(82.dp), contentAlignment = Alignment.Center) {
            Text("第 $value 节", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1)
        }
        SmallStepButton("+", enabled = canInc, onClick = onInc)
    }
}

@Composable
private fun RoomRow(r: RoomItem) {
    Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(r.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            if (r.seats != null) Text("${r.seats} 座", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
        val sub = listOfNotNull(
            r.campus.takeIf { it.isNotBlank() },
            r.building.takeIf { it.isNotBlank() && it != r.name },
            r.floor.takeIf { Regex("^[0-9一二三四五六七八九十]+[层楼]?$").matches(it.trim()) }?.let {
                it.trim().removeSuffix("层").removeSuffix("楼") + " 层"
            },
            r.category.takeIf { it.isNotBlank() },
        ).joinToString(" · ")
        if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
