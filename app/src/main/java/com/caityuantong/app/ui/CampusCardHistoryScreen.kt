package com.caityuantong.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.caityuantong.app.data.campuscard.CampusCardRecord
import java.util.Locale

private enum class HistoryType(val label: String) { ALL("全部"), EXPENSE("消费"), INCOME("收入/充值") }

private fun historyMoney(v: Double): String = String.format(Locale.US, "%.2f", v)

/**
 * 一卡通完整账单：官方个人流水分页只读加载，本地筛选、搜索与汇总。
 * 统计明确标注只基于当前已加载的记录，不把部分数据冒充完整月度账单。
 */
@Composable
fun CampusCardHistoryScreen(vm: CampusCardViewModel, ui: CampusCardUi, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    var type by rememberSaveable { mutableStateOf(HistoryType.ALL.name) }
    var month by rememberSaveable { mutableStateOf("全部月份") }
    var query by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(Unit) {
        if (ui.allRecords.isEmpty() && !ui.historyLoading) vm.loadHistory(reset = true)
    }

    val records = ui.allRecords
    val months = remember(records) {
        records.mapNotNull { r -> Regex("""^(\d{4}-\d{2})""").find(r.time.trim())?.groupValues?.getOrNull(1) }.distinct().sortedDescending()
    }
    val selectedType = runCatching { HistoryType.valueOf(type) }.getOrDefault(HistoryType.ALL)
    val keyword = query.trim()
    val filtered = remember(records, selectedType, month, keyword) {
        records.filter { r ->
            val typeOk = when (selectedType) {
                HistoryType.ALL -> true
                HistoryType.EXPENSE -> !r.income
                HistoryType.INCOME -> r.income
            }
            val monthOk = month == "全部月份" || r.time.trim().startsWith(month)
            val queryOk = keyword.isBlank() || r.title.contains(keyword, ignoreCase = true) ||
                r.category.contains(keyword, ignoreCase = true) || r.time.contains(keyword)
            typeOk && monthOk && queryOk
        }
    }
    val expense = filtered.filter { !it.income }.sumOf { it.amount }
    val income = filtered.filter { it.income }.sumOf { it.amount }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().embeddedSecondaryPageInset()) {
            AppTopBar(
                title = "一卡通账单",
                subtitle = "官方流水只读 · 统计仅基于已加载记录",
                backDescription = "返回一卡通",
                onBack = onBack,
                actions = {
                    TextButton(onClick = { vm.loadHistory(reset = true) }, enabled = !ui.historyLoading && !ui.historyLoadingMore) {
                        if (ui.historyLoading) {
                            CircularProgressIndicator(Modifier.size(15.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(4.dp))
                            Text("读取中", fontSize = 13.sp)
                        } else {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(3.dp))
                            Text("刷新", fontSize = 13.sp)
                        }
                    }
                },
            )
            ui.historyError?.let {
                Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    NoticeBox(it, MaterialTheme.colorScheme.onErrorContainer, MaterialTheme.colorScheme.errorContainer, compact = true)
                }
            }
            if (records.isEmpty() && ui.historyLoading) {
                Box(Modifier.fillMaxWidth().padding(24.dp)) { LoadingText("正在读取完整账单…") }
            } else {
                LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(bottom = 24.dp)) {
                    item(key = "summary") {
                        SectionCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("当前筛选汇总", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Spacer(Modifier.height(4.dp))
                                    Row {
                                        Column(Modifier.weight(1f)) {
                                            Text("支出合计", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text("¥${historyMoney(expense)}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                        }
                                        Column(Modifier.weight(1f)) {
                                            Text("收入/充值合计", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text("¥${historyMoney(income)}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                        }
                                        Column(Modifier.width(64.dp)) {
                                            Text("记录", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text("${filtered.size} 笔", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            val totalText = ui.historyTotal?.let { "，官方共 $it 条" }.orEmpty()
                            Text(
                                "基于当前已加载的 ${records.size} 条记录$totalText；未加载的记录不计入统计。",
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    item(key = "search") {
                        OutlinedTextField(
                            value = query, onValueChange = { query = it }, singleLine = true,
                            placeholder = { Text("搜索商户、项目、分类或日期", fontSize = 13.sp) },
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(19.dp)) },
                            trailingIcon = if (query.isNotEmpty()) {
                                { IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, contentDescription = "清除搜索", modifier = Modifier.size(18.dp)) } }
                            } else null,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp),
                        )
                    }
                    item(key = "type-filter") {
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            HistoryType.values().forEach { t ->
                                val selected = t == selectedType
                                Surface(
                                    onClick = { type = t.name },
                                    shape = RoundedCornerShape(50),
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                ) {
                                    Text(
                                        t.label, fontSize = 13.sp,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    }
                    if (months.isNotEmpty()) {
                        item(key = "month-filter") {
                            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                (listOf("全部月份") + months).forEach { m ->
                                    val selected = m == month
                                    Surface(
                                        onClick = { month = m },
                                        shape = RoundedCornerShape(50),
                                        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f),
                                    ) {
                                        Text(
                                            m, fontSize = 12.sp,
                                            color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (filtered.isEmpty()) {
                        item(key = "empty") {
                            Box(Modifier.fillMaxWidth().padding(24.dp)) {
                                Text(
                                    when {
                                        records.isEmpty() && ui.historyError == null -> "暂无账单记录"
                                        records.isEmpty() -> "账单还没有读到，点右上角「刷新」重试。"
                                        else -> "当前筛选条件下没有记录，试试清除搜索或切换月份/类型。"
                                    },
                                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    } else {
                        items(filtered, key = { "${it.time}|${it.title}|${it.amount}|${it.income}|${it.category}" }) { record ->
                            SectionCard { HistoryRecordRow(record) }
                        }
                    }
                    item(key = "footer") {
                        Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                            when {
                                ui.historyLoadingMore -> Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(6.dp))
                                    Text("正在加载更多历史账单…", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                ui.historyHasMore -> OutlinedButton(
                                    onClick = { vm.loadHistory(reset = false) },
                                    enabled = !ui.historyLoading && !ui.historyLoadingMore,
                                    shape = RoundedCornerShape(12.dp),
                                ) { Text("加载更多历史账单", fontSize = 13.sp) }
                                records.isNotEmpty() -> Text(
                                    "已加载全部 ${records.size} 条账单",
                                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    item(key = "history-note") {
                        Text(
                            "账单由学校官方接口返回，本页只读查询、仅在本次运行内存中显示。支出/收入汇总在本地计算，仅代表当前筛选下已加载的记录。",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryRecordRow(r: CampusCardRecord) {
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(r.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Text(
                (if (r.income) "+" else "-") + "¥" + historyMoney(r.amount),
                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                color = if (r.income) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
        }
        val sub = listOfNotNull(r.time.takeIf { it.isNotBlank() }, r.category.takeIf { it.isNotBlank() && it != r.title }).joinToString(" · ")
        if (sub.isNotBlank()) {
            Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (r.fee != null && r.fee > 0.0) {
            Text("手续费 ¥${historyMoney(r.fee)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
