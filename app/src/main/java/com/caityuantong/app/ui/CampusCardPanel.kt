package com.caityuantong.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.caityuantong.app.data.campuscard.CampusCardRecord
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class CardRecordTab(val label: String) { CONSUMPTION("消费明细"), RECHARGE("充值记录") }

private fun money(v: Double): String = String.format(Locale.US, "%.2f", v)

private fun shortTime(t: String): String {
    val s = t.trim().replace('T', ' ')
    return if (s.length >= 16) s.take(16) else s
}

/** 生活页「校园一卡通」：只读展示余额、卡状态、最近消费与充值记录；付款码只在学校官方页面实时生成。 */
@Composable
fun CampusCardPanel(vm: CampusCardViewModel, ui: CampusCardUi, onOpenPay: () -> Unit = {}, onOpenHistory: () -> Unit = {}, onOpenElectricitySettings: () -> Unit = {}) {
    var tab by remember { mutableStateOf(CardRecordTab.CONSUMPTION) }
    // 与「学习通待办与通知」一致：默认收起流水，只保留摘要；点整行再展开
    var recordsExpanded by remember { mutableStateOf(false) }

    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("校园一卡通", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (ui.summary != null) {
                TextButton(
                    onClick = { vm.logout(); recordsExpanded = false },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    modifier = Modifier.height(32.dp),
                ) { Text("退出", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Pill("查询只读", MaterialTheme.colorScheme.onPrimaryContainer, MaterialTheme.colorScheme.primaryContainer)
        }

        val summary = ui.summary
        if (summary == null) {
            Spacer(Modifier.height(8.dp))
            if (ui.loading) {
                LoadingText("正在读取一卡通…")
            } else {
                FilledTonalButton(
                    onClick = { vm.openWeb() },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.primary,
                    ),
                    modifier = Modifier.height(36.dp),
                ) { Text("登录并读取", fontSize = 13.sp, fontWeight = FontWeight.Bold) }
            }
        } else {
            val normal = summary.status == "正常"
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("校园卡余额", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "¥${money(summary.balance)}",
                        fontSize = 30.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Pill(
                        summary.status,
                        if (normal) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer,
                        if (normal) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer,
                    )
                    if (summary.accountTail.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text("卡号尾号 ${summary.accountTail}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (ui.paymentReady) {
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalButton(
                        onClick = onOpenPay,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.primary,
                        ),
                        modifier = Modifier.height(36.dp),
                    ) { Text("打开付款码", fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "学校官方页面实时生成，请勿截图或转发",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val stamp = if (ui.updatedAt > 0) SimpleDateFormat("HH:mm", Locale.US).format(Date(ui.updatedAt)) else ""
                Text(
                    if (stamp.isNotBlank()) "更新于 $stamp" else "",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = { vm.refresh() },
                    enabled = !ui.loading,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    modifier = Modifier.height(30.dp),
                ) { Text(if (ui.loading) "读取中…" else "重新读取", fontSize = 12.sp) }
            }
            Spacer(Modifier.height(8.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            Spacer(Modifier.height(8.dp))
            val electricity = ui.electricity
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "郑东宿舍电费",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = onOpenElectricitySettings,
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                            modifier = Modifier.height(26.dp),
                        ) { Text("切换", fontSize = 12.sp) }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        electricity?.roomName ?: "未读取",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    if (electricity != null) "${money(electricity.balance)} ${electricity.unit}" else "--",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.height(6.dp))
            // 整行可点：收起时仍能看到近期消费/充值条数，展开后才占空间显示页签与流水
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f))
                    .clickable { recordsExpanded = !recordsExpanded }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "消费与充值记录",
                        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        "近期消费 ${ui.consumption.size} 条 · 充值 ${ui.recharge.size} 条",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f),
                        modifier = Modifier.padding(top = 1.dp),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    if (recordsExpanded) "收起 ▴" else "展开 ▾",
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (recordsExpanded) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CardRecordTab.values().forEach { t ->
                        val selected = tab == t
                        Surface(
                            onClick = { tab = t },
                            shape = RoundedCornerShape(50),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        ) {
                            Text(
                                t.label, fontSize = 12.sp,
                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(2.dp))
                val list = if (tab == CardRecordTab.CONSUMPTION) ui.consumption else ui.recharge
                if (list.isEmpty()) {
                    Text(
                        if (tab == CardRecordTab.CONSUMPTION) "暂无消费记录" else "暂无充值记录",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 10.dp),
                    )
                } else {
                    for (r in list.take(10)) CardRecordRow(r)
                    if (list.size > 10) {
                        Spacer(Modifier.height(2.dp))
                        Text("仅显示最近 10 条", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(4.dp))
                TextButton(
                    onClick = onOpenHistory,
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                    modifier = Modifier.height(32.dp),
                ) { Text("查看全部账单与统计 ›", fontSize = 13.sp, fontWeight = FontWeight.Medium) }
            }
        }

        if (summary != null && ui.loading) {
            Spacer(Modifier.height(4.dp))
            LoadingText("正在更新一卡通…")
        }
        ui.error?.let {
            Spacer(Modifier.height(6.dp))
            NoticeBox(it, MaterialTheme.colorScheme.onErrorContainer, MaterialTheme.colorScheme.errorContainer, compact = true)
        }
        ui.warning?.let {
            Spacer(Modifier.height(6.dp))
            NoticeBox(it, AppWarnColor(), MaterialTheme.colorScheme.surfaceVariant, compact = true)
        }
    }
}

@Composable
private fun CardRecordRow(r: CampusCardRecord) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                r.title, style = MaterialTheme.typography.titleSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                (if (r.income) "+" else "-") + "¥" + money(r.amount),
                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                color = if (r.income) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
        }
        val sub = listOfNotNull(
            shortTime(r.time).takeIf { it.isNotBlank() },
            r.category.takeIf { it.isNotBlank() && it != r.title },
        ).joinToString(" · ")
        if (sub.isNotBlank()) {
            Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (r.fee != null && r.fee > 0.0) {
            Text("手续费 ¥${money(r.fee)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
