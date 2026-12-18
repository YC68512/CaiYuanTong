package com.caityuantong.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.caityuantong.app.data.adjust.ComposedCourse

/**
 * 学期周次总览（校历定位用）：
 * 按第 1 周周一推算每周的日期范围，标出本周和当前查看的周，并显示该周课表中的时段数
 * （已叠加本机调课/停课/补课调整）。点任意一周直接跳过去。
 */
@Composable
fun SemesterOverviewDialog(
    termLabel: String,
    termStartTs: Long,
    selectedWeek: Int,
    currentWeek: Int?,
    courses: List<ComposedCourse>,
    lastWeek: Int,
    onPickWeek: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val firstMonday = WeekLogic.mondayOfWeek(termStartTs)
    val weeks = (1..lastWeek).toList()
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (selectedWeek - 1).coerceIn(0, (lastWeek - 1).coerceAtLeast(0)))
    val currentValid = currentWeek != null && currentWeek in 1..lastWeek

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                AppDialogTitle("学期周次总览")
                Spacer(Modifier.height(2.dp))
                Text(
                    "$termLabel · 第 1 周周一 ${WeekLogic.formatYmd(firstMonday)}",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        text = {
            Column(Modifier.fillMaxWidth()) {
                Text(
                    when {
                        currentValid -> "今天是第 $currentWeek 周，点任意一周可直接跳转。"
                        currentWeek != null && currentWeek < 1 -> "按开学日期推算，现在还没到第 1 周；点任意一周可提前查看。"
                        else -> "点任意一周可直接跳转到那一周的课表。"
                    },
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(6.dp))
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(weeks, key = { it }) { w ->
                        val isCurrent = currentWeek == w
                        val isSelected = selectedWeek == w
                        val count = courses.count { w in it.course.weeks }
                        val shape = RoundedCornerShape(10.dp)
                        val base = Modifier.fillMaxWidth().clip(shape)
                            .background(
                                when {
                                    isSelected -> MaterialTheme.colorScheme.primaryContainer
                                    isCurrent -> Color(0xFFE6F5EC)
                                    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                }
                            )
                        val decorated = if (isSelected) base.border(1.dp, MaterialTheme.colorScheme.primary, shape) else base
                        Row(
                            decorated.clickable { onPickWeek(w) }.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "第${w}周", fontWeight = if (isSelected || isCurrent) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 14.sp,
                                color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.width(58.dp),
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    WeekLogic.weekRangeLabel(termStartTs, w),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    if (count > 0) "课表上有 $count 个时段" else "这一周课表没有安排",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (isCurrent) {
                                Pill("本周", Color(0xFF1B8F5A), Color(0xFFD9F2E3))
                            } else if (isSelected) {
                                Text("当前查看", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
        dismissButton = if (currentValid) {
            { TextButton(onClick = { onPickWeek(currentWeek!!) }) { Text("跳到本周") } }
        } else null,
    )
}
