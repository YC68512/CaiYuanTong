package com.caityuantong.app.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.TemporalAdjusters

/** 把毫秒时间戳（UTC 零点）转成本地日期文本；用于日期选择器。 */
internal fun datePickerMillisToIso(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toString()

/** 把学校第 1 周的日期自动对齐到所在周的周一（周日也归到该周周一）。 */
internal fun snapToMondayIso(iso: String): String? = runCatching {
    LocalDate.parse(iso).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toString()
}.getOrNull()

/**
 * 「第 1 周周一」日期选择器。
 * 用户选任意日期都会自动吸附到该日期所在周的周一，避免手输格式错误或选到非周一。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TermStartDatePickerDialog(
    initialDate: String,
    onDismiss: () -> Unit,
    onPicked: (isoMonday: String, adjustedFrom: LocalDate?) -> Unit,
) {
    val initialMillis = remember(initialDate) {
        runCatching {
            LocalDate.parse(initialDate).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        }.getOrNull() ?: LocalDate.now().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    }
    val state = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
    // 外框、标题与底部按钮按全 App 对话框规范：实色 surface、24dp 圆角、标题统一、主操作实心
    DatePickerDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        colors = DatePickerDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
        confirmButton = {
            AppDialogPrimary(
                "确定",
                enabled = state.selectedDateMillis != null,
                onClick = {
                    val millis = state.selectedDateMillis ?: return@AppDialogPrimary
                    val chosen = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                    val monday = chosen.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                    onPicked(monday.toString(), chosen.takeIf { it != monday })
                },
            )
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    ) {
        DatePicker(
            state = state,
            showModeToggle = false,
            title = {
                AppDialogTitle("选择第 1 周周一", Modifier.padding(start = 24.dp, top = 16.dp))
            },
        )
    }
}
