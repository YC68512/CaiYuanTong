package com.caityuantong.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 课表设置：把「显示周末 / 隐藏晚课 / 调课调整」等低频控件从主界面收进弹窗。 */
@Composable
fun CourseSettingsDialog(
    showWeekend: Boolean,
    onShowWeekendChange: (Boolean) -> Unit,
    hideEvening: Boolean,
    onHideEveningChange: (Boolean) -> Unit,
    adjustmentsTotal: Int,
    adjustmentsActive: Int,
    totalBlocks: Int,
    onOpenAdjustments: () -> Unit,
    manualCount: Int = 0,
    editedCount: Int = 0,
    hiddenCount: Int = 0,
    onOpenLocalEdits: () -> Unit = {},
    onSync: () -> Unit,
    onDismiss: () -> Unit,
) {
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { AppDialogTitle("课表设置") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("共 $totalBlocks 个时段", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { onDismiss(); onSync() }, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp)) {
                    Text("同步教务课表", fontSize = 14.sp)
                }
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("显示周末", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    Switch(checked = showWeekend, onCheckedChange = onShowWeekendChange)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("隐藏晚课", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    Switch(checked = hideEvening, onCheckedChange = onHideEveningChange)
                }
                Spacer(Modifier.height(4.dp))
                HorizontalDivider()
                Spacer(Modifier.height(4.dp))
                Text("课表调整", style = MaterialTheme.typography.titleSmall)
                Text(
                    if (adjustmentsTotal == 0) "暂无调课调整"
                    else "已调整 $adjustmentsTotal 条 · 生效 $adjustmentsActive 条",
                    style = MaterialTheme.typography.bodyMedium, color = if (adjustmentsActive > 0) AppWarnColor() else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = onOpenAdjustments, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp)) {
                    Text(if (adjustmentsTotal == 0) "管理 / 识别调课通知" else "查看与管理（$adjustmentsTotal）", fontSize = 14.sp)
                }
                Spacer(Modifier.height(4.dp))
                HorizontalDivider()
                Spacer(Modifier.height(4.dp))
                Text("本机手动修改", style = MaterialTheme.typography.titleSmall)
                val localTotal = manualCount + editedCount + hiddenCount
                Text(
                    if (localTotal == 0) "暂无手动新增、修改或隐藏的课程"
                    else "手动添加 $manualCount · 已修改 $editedCount · 已隐藏 $hiddenCount",
                    style = MaterialTheme.typography.bodyMedium, color = if (localTotal > 0) AppWarnColor() else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = onOpenLocalEdits, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp)) {
                    Text(if (localTotal == 0) "查看手动修改" else "管理 / 恢复教务默认（$localTotal）", fontSize = 14.sp)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}
