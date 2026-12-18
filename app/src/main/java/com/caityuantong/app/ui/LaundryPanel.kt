package com.caityuantong.app.ui

import com.caityuantong.app.ui.theme.Shapes

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import com.caityuantong.app.laundry.LaundryFinishReminder
import com.caityuantong.app.laundry.LaundryReminder
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.caityuantong.app.data.laundry.LaundryOrder
import com.caityuantong.app.data.laundry.LaundryProtocol
import com.caityuantong.app.data.laundry.LaundryTime
import com.caityuantong.app.data.laundry.laundryAreaOf
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 生活页「洗衣房」：胖乖生活查询看板（余额、空闲洗衣机、我的订单）+ 扫码识机与用户确认后的支付宝结算入口。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LaundryPanel(vm: LaundryViewModel, ui: LaundryUi, onOpenScan: () -> Unit = {}) {
    var showLogin by remember { mutableStateOf(false) }
    var ordersExpanded by remember { mutableStateOf(false) }
    var reminderNotice by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            vm.enableReminderForSelected()
            reminderNotice = null
        } else {
            reminderNotice = "系统通知权限未授予，空闲提醒未开启"
        }
    }
    LaunchedEffect(ui.loggedIn) { if (ui.loggedIn) showLogin = false }

    // 实时性：生活页在前台可见且已登录时只读刷新；有正在进行的洗衣时每 15 秒核验一次官方订单状态，否则 30 秒。
    // 切到别的页或退到后台由生命周期暂停；剩余时间倒计时用官方预计结束的绝对时间计算，回到前台自动校正。
    val lifecycleOwner = LocalLifecycleOwner.current
    val hasActiveWash = ui.activeWashes.isNotEmpty()
    LaunchedEffect(ui.loggedIn, lifecycleOwner, hasActiveWash) {
        if (!ui.loggedIn) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (isActive) {
                delay(if (hasActiveWash) 15_000L else 30_000L)
                vm.refresh()
            }
        }
    }

    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("洗衣房", style = MaterialTheme.typography.titleMedium)
                Text("胖乖生活 · 查询看板 · 扫码结算", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (ui.loggedIn) {
                TextButton(
                    onClick = { vm.logout(); ordersExpanded = false },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    modifier = Modifier.height(32.dp),
                ) { Text("退出", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Pill("查询只读", MaterialTheme.colorScheme.onPrimaryContainer, MaterialTheme.colorScheme.primaryContainer)
        }

        if (!ui.loggedIn) {
            ui.error?.let {
                Spacer(Modifier.height(6.dp))
                NoticeBox(it, MaterialTheme.colorScheme.onErrorContainer, MaterialTheme.colorScheme.errorContainer, compact = true)
            }
            Spacer(Modifier.height(8.dp))
            FilledTonalButton(
                onClick = { vm.beginLogin(); showLogin = true },
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.primary,
                ),
                modifier = Modifier.height(36.dp),
            ) { Text("登录并读取", fontSize = 13.sp, fontWeight = FontWeight.Bold) }
        } else {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("胖乖账户余额", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(2.dp))
                    val hasBalance = ui.balanceLoaded && ui.balance != null
                    Text(
                        when {
                            hasBalance -> LaundryProtocol.displayAmount(ui.balance)
                            ui.loading && !ui.balanceLoaded -> "读取中…"
                            else -> "未读到"
                        },
                        fontSize = if (hasBalance) 30.sp else 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (hasBalance) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    if (ui.phoneMasked.isNotBlank()) {
                        Text("手机号 ${ui.phoneMasked}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (ui.updatedAt > 0) {
                        Spacer(Modifier.height(2.dp))
                        val stamp = SimpleDateFormat("HH:mm", Locale.US).format(Date(ui.updatedAt))
                        Text("自动刷新 · $stamp", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                TextButton(
                    onClick = { vm.refresh() }, enabled = !ui.loading,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp), modifier = Modifier.height(30.dp),
                ) { Text(if (ui.loading) "读取中…" else "重新读取", fontSize = 12.sp) }
            }
            ui.error?.let { NoticeBox(it, AppWarnColor(), MaterialTheme.colorScheme.surfaceVariant, compact = true) }

            for (wash in ui.activeWashes) {
                Spacer(Modifier.height(8.dp))
                ActiveWashCard(wash)
            }

            val pendingOrders = ui.orders.orEmpty().filter { it.orderStatus == 0 }
            for (pending in pendingOrders.take(2)) {
                Spacer(Modifier.height(8.dp))
                PendingLaundryOrderCard(pending) {
                    if (!ui.scan.pay.phase.busy) {
                        vm.resumePendingOrder(pending)
                        onOpenScan()
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            FilledTonalButton(
                onClick = { vm.resetScan(); onOpenScan() },
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
                modifier = Modifier.height(38.dp),
            ) { Text("扫码识机 · 选模式支付宝结算", fontSize = 13.sp, fontWeight = FontWeight.Bold) }
            Spacer(Modifier.height(2.dp))
            Text("扫码看模式与价格不扣款；仅在你二次确认后创建真实订单并调起支付宝官方 SDK，由你本人付款。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            Spacer(Modifier.height(8.dp))
            val rooms = ui.rooms
            val selected = rooms.firstOrNull { it.id == ui.selectedShopId }
            val selectedTypes = selected?.let { ui.roomStatuses[it.id] }
            val selectedIdle = selectedTypes?.sumOf { it.idleCount } ?: 0
            val selectedTotal = selectedTypes?.sumOf { it.total } ?: 0
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("空闲洗衣机", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                if (selectedTypes != null && selectedTypes.isNotEmpty()) {
                    Text("$selectedIdle / $selectedTotal 台空闲", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                }
            }
            if (!ui.roomsLoaded && rooms.isEmpty()) {
                Text(
                    if (ui.loading) "正在读取附近洗衣房…" else "附近洗衣房尚未读取",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 6.dp),
                )
            } else if (rooms.isEmpty()) {
                Text(
                    "附近暂时没有查到洗衣房", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 6.dp),
                )
            } else {
                val grouped = rooms.groupBy { laundryAreaOf(it) }
                val areaOrder = listOf("雅苑", "静苑", "馨苑", "怡苑", "其他")
                val areas = areaOrder.filter { grouped.containsKey(it) }
                val selectedArea = selected?.let { laundryAreaOf(it) } ?: areas.first()
                // 书院（片区）选择：默认自动落在最近洗衣订单所属的片区，用户可手动切换
                FlowRow(Modifier.fillMaxWidth().padding(top = 5.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (area in areas) {
                        val active = area == selectedArea
                        Surface(
                            onClick = {
                                val inArea = grouped[area].orEmpty()
                                val target = inArea.firstOrNull { it.id == ui.favoriteShopId } ?: inArea.firstOrNull()
                                if (target != null) { reminderNotice = null; vm.selectShop(target.id) }
                            },
                            shape = RoundedCornerShape(50),
                            color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                        ) {
                            Text(
                                area, fontSize = 12.sp,
                                color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                val areaRooms = grouped[selectedArea].orEmpty()
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    for (room in areaRooms) {
                        val isSelected = room.id == selected?.id
                        val types = ui.roomStatuses[room.id]
                        val idle = types?.sumOf { it.idleCount }
                        val total = types?.sumOf { it.total }
                        Surface(
                            onClick = { reminderNotice = null; vm.selectShop(room.id) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.68f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            room.name, style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                            color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        )
                                        if (room.id == ui.favoriteShopId) {
                                            Spacer(Modifier.width(6.dp))
                                            Text("常用", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (types != null && idle != null && total != null) "空闲 $idle / $total" else "状态未读到",
                                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                if (selected != null) {
                    Spacer(Modifier.height(6.dp))
                    if (selectedTypes == null) {
                        Text(
                            if (ui.loading) "正在读取 ${selected.name} 的机器状态…" else "这间洗衣房的机器状态本次没读到",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else if (selectedTypes.isEmpty()) {
                        Text("平台暂时没有返回这间洗衣房的机器", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        val openTime = selectedTypes.firstNotNullOfOrNull { it.openTime.takeIf { s -> s.isNotBlank() } }
                        val caption = buildString {
                            append(selected.name)
                            if (openTime != null) append(" · 开放 $openTime")
                            if (selectedTypes.size > 1) append(" · ").append(selectedTypes.joinToString("；") { "${it.name} 闲${it.idleCount}/忙${it.workingCount}" })
                        }
                        Text(caption, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 4.dp))
                        if (selectedIdle == 0) {
                            Text("当前没有空闲机器（共 $selectedTotal 台）", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            val freeNames = ui.freeMachines.orEmpty().filter { it.idle }.map { it.name }
                            when {
                                ui.freeMachines == null -> Text(
                                    ui.freeNote ?: if (ui.loading) "正在读取空闲机器编号…" else "空闲机器编号未读到",
                                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                freeNames.isNotEmpty() -> {
                                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        for (name in freeNames.take(24)) {
                                            Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)) {
                                                Text(
                                                    name, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                )
                                            }
                                        }
                                    }
                                    if (freeNames.size > 24) Text("另有 ${freeNames.size - 24} 台空闲", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 3.dp))
                                }
                                else -> Text("空闲数量已读到，但具体空闲编号本次没返回。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }

                    // 可选本机空闲提醒：仅监控当前选中的这一间洗衣房
                    val reminderHere = ui.reminderShopId == selected.id
                    val otherReminder = ui.reminderShopId != null && !reminderHere
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.34f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        if (reminderHere) "空闲提醒已开启" else "空闲时提醒我",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (reminderHere) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        when {
                                            reminderHere -> "已开启；系统省电策略可能延后检查。"
                                            otherReminder -> "开启后将改为提醒「${selected.name}」，并替换当前的「${ui.reminderShopName}」提醒。"
                                            else -> "约每 15 分钟本机只读检查一次，出现空闲时通知；系统省电策略可能延后。"
                                        },
                                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(top = 2.dp),
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Switch(
                                    checked = reminderHere,
                                    onCheckedChange = { want ->
                                        if (!want) {
                                            vm.disableReminder()
                                            reminderNotice = "空闲提醒已关闭"
                                        } else if (LaundryReminder.hasNotificationPermission(context)) {
                                            vm.enableReminderForSelected()
                                            reminderNotice = null
                                        } else {
                                            reminderNotice = null
                                            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        }
                                    },
                                )
                            }
                            if (reminderHere) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text("仅在从无空闲变为有空闲时自动提醒一次", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                                    TextButton(
                                        onClick = { reminderNotice = vm.sendReminderTest() },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                        modifier = Modifier.height(30.dp),
                                    ) { Text("测试通知", fontSize = 12.sp) }
                                }
                            }
                            reminderNotice?.let {
                                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 3.dp))
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            val orders = ui.orders
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f))
                    .clickable { ordersExpanded = !ordersExpanded }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("我的洗衣订单", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Text(
                        when {
                            orders == null -> if (ui.loading) "正在读取…" else "尚未读到"
                            orders.isEmpty() -> "暂无记录"
                            else -> "最近 ${orders.size} 条"
                        },
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f), modifier = Modifier.padding(top = 1.dp),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(if (ordersExpanded) "收起 ▴" else "展开 ▾", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }
            if (ordersExpanded) {
                Spacer(Modifier.height(2.dp))
                val list = orders.orEmpty()
                if (list.isEmpty()) {
                    Text(
                        if (orders == null) "洗衣订单还没读到" else "暂无洗衣订单",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 10.dp),
                    )
                } else {
                    for (o in list.take(10)) LaundryOrderRow(o)
                    if (list.size > 10) Text("仅显示最近 10 条", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    if (showLogin) LaundryLoginDialog(vm, ui, onDismiss = { showLogin = false })
}

/** 当前正在使用的洗衣机：机器/门店/模式 + 官方预计结束时间 + 每秒本地倒计时与进度。 */
@Composable
private fun ActiveWashCard(wash: LaundryActiveWash) {
    val notificationAllowed = LaundryFinishReminder.hasNotificationPermission(LocalContext.current)
    var now by remember(wash) { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(wash) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1_000L)
        }
    }
    fun clean(raw: String): String = raw.trim().takeUnless { it.equals("null", ignoreCase = true) || it.equals("undefined", ignoreCase = true) }.orEmpty()
    val machine = clean(wash.machineName)
    val machineLabel = when {
        machine.isBlank() -> "洗衣机"
        machine.all { it.isDigit() } -> "${machine}号洗衣机"
        else -> machine
    }
    val shop = clean(wash.shopName)
    val mode = clean(wash.modeName).ifBlank { clean(wash.functionName) }.ifBlank { "洗衣" }
    val modeSub = clean(wash.functionName).takeIf { it.isNotBlank() && it != mode }
    val end = wash.endAtMillis
    val remaining = end?.let { it - now }
    val total = if (end != null && wash.startAtMillis != null) (end - wash.startAtMillis).coerceAtLeast(1L) else null
    val fraction = if (end != null && wash.startAtMillis != null) ((now - wash.startAtMillis).coerceIn(0L, end - wash.startAtMillis).toFloat() / total!!.toFloat()).coerceIn(0f, 1f) else null

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.80f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("正在使用的洗衣机", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.weight(1f))
                Pill("官方进行中", MaterialTheme.colorScheme.onPrimaryContainer, MaterialTheme.colorScheme.surface.copy(alpha = 0.55f))
            }
            Spacer(Modifier.height(6.dp))
            Text(machineLabel, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
            if (shop.isNotBlank()) Text(shop, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.padding(top = 1.dp))
            Spacer(Modifier.height(4.dp))
            Text("模式：$mode${if (modeSub != null) " · $modeSub" else ""}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer)

            Spacer(Modifier.height(10.dp))
            if (end == null) {
                Text("正在启动或官方暂未返回预计结束时间", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                wash.markMinutes?.let { Text("官方预计时长约 $it 分钟；拿到预计结束时间后会自动显示倒计时。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.padding(top = 2.dp)) }
            } else {
                Row(verticalAlignment = Alignment.Bottom) {
                    Column(Modifier.weight(1f)) {
                        Text("剩余时间", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        val left = remaining ?: 0L
                        Text(
                            if (left > 0L) LaundryTime.formatRemaining(left) else "00:00",
                            style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        val clock = SimpleDateFormat("HH:mm", Locale.US).format(Date(end))
                        Text("预计 $clock 结束", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text(if (wash.endIsOfficial) "官方预计结束时间" else "按官方时长估算", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
                if (fraction != null) {
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(50)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.60f),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    if ((remaining ?: 0L) > 0L) "倒计时每秒更新，剩余时间以官方预计结束时间为准。"
                    else "预计结束时间已到，正在等待平台确认完成；机器可能处于收尾阶段，若长时间未结束请到官方 App 查看。",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text("官方订单状态：${LaundryProtocol.orderStatusLabel(wash.orderStatus)} · 前台每 15 秒只读核验，完成后自动移除本卡片", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f))
            val reminderText = when {
                end == null -> "拿到官方预计结束时间后会自动安排本机「洗完了」后台提醒。"
                !notificationAllowed -> "系统通知权限未开启：只能在本页看到倒计时，后台不会弹出「洗完了」通知。可在系统设置中允许财院通通知。"
                else -> "已安排本机「洗完了」后台提醒：预计结束时间后联网只读核验，官方确认完成才通知；系统省电策略可能延后。"
            }
            Text(
                reminderText,
                style = MaterialTheme.typography.labelSmall,
                color = if (end != null && !notificationAllowed) AppWarnColor() else MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.88f),
                modifier = Modifier.padding(top = 3.dp),
            )
        }
    }
}

/** 官方订单列表中的待支付订单：提示继续完成同一笔，避免用户重复扫码新建。 */
@Composable
private fun PendingLaundryOrderCard(order: LaundryOrder, onResume: () -> Unit) {
    fun clean(raw: String?): String = raw.orEmpty().trim().takeUnless { it.equals("null", ignoreCase = true) }.orEmpty()
    val machine = clean(order.machineName).ifBlank { "洗衣机" }
    val machineLabel = if (machine.all { it.isDigit() }) "${machine}号洗衣机" else machine
    val priceRaw = clean(order.payPrice).ifBlank { clean(order.markPrice) }
    val price = if (priceRaw.isBlank()) "以官方为准" else LaundryProtocol.displayAmount(priceRaw)
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.78f), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("待支付洗衣订单", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.weight(1f))
                Pill("未支付 · 尚未启动", MaterialTheme.colorScheme.onSecondaryContainer, MaterialTheme.colorScheme.surface.copy(alpha = 0.55f))
            }
            Spacer(Modifier.height(4.dp))
            Text("$machineLabel${if (order.shopName.isNotBlank()) " · ${order.shopName.take(24)}" else ""}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSecondaryContainer)
            Text("${clean(order.machineFunctionName).ifBlank { "洗衣" }} · 待支付 $price", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
            Spacer(Modifier.height(6.dp))
            FilledTonalButton(
                onClick = onResume, shape = RoundedCornerShape(12.dp), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp), modifier = Modifier.height(38.dp),
                colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
            ) { Text("继续完成这笔订单（不重复下单）", fontSize = 13.sp, fontWeight = FontWeight.Bold) }
            Spacer(Modifier.height(3.dp))
            Text("将复用同一笔官方订单；0元模式核验金额后确认，正金额模式调起支付宝。如提示超时或异常，请到胖乖官方 App 处理。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.86f))
        }
    }
}

@Composable
private fun LaundryOrderRow(o: LaundryOrder) {
    Column(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(o.machineName, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            val status = o.orderStatus
            val completed = status == 3
            val running = status == 2
            val refunding = status == 5
            Pill(
                o.statusLabel,
                when {
                    completed || running -> MaterialTheme.colorScheme.onPrimaryContainer
                    refunding -> MaterialTheme.colorScheme.onErrorContainer
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                when {
                    completed || running -> MaterialTheme.colorScheme.primaryContainer
                    refunding -> MaterialTheme.colorScheme.errorContainer
                    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                },
            )
        }
        Spacer(Modifier.height(3.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                o.machineFunctionName.ifBlank { "洗衣服务" },
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                LaundryProtocol.displayAmount(o.payPrice ?: o.markPrice),
                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface,
            )
        }
        val sub = listOfNotNull(o.createTime.takeIf { it.isNotBlank() }, o.shopName.takeIf { it.isNotBlank() && it != o.machineName }).joinToString(" · ")
        if (sub.isNotBlank()) {
            Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun LaundryLoginDialog(vm: LaundryViewModel, ui: LaundryUi, onDismiss: () -> Unit) {
    var phone by remember { mutableStateOf("") }
    var sms by remember { mutableStateOf("") }
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { AppDialogTitle("登录胖乖生活") },
        text = {
            Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "用手机号 + 短信验证码登录胖乖生活，和慧生活798是独立账号。登录令牌会加密保存在本机，下次打开自动恢复；退出登录即清除。",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = phone, onValueChange = { phone = it.filter(Char::isDigit).take(11) },
                    label = { Text("手机号") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    shape = Shapes.field, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(onClick = { vm.sendSms(phone) }, enabled = !ui.sendingSms, shape = Shapes.field, modifier = Modifier.fillMaxWidth()) {
                    Text(if (ui.sendingSms) "发送中…" else "获取短信验证码", fontSize = 13.sp)
                }
                ui.smsNotice?.let {
                    Text(it, fontSize = 12.sp, color = if (ui.smsIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                }
                OutlinedTextField(
                    value = sms, onValueChange = { sms = it.filter(Char::isDigit).take(8) },
                    label = { Text("短信验证码") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = Shapes.field, modifier = Modifier.fillMaxWidth(),
                )
                ui.loginError?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            AppDialogPrimary(if (ui.loggingIn) "登录中…" else "登录并读取", enabled = !ui.loggingIn, onClick = { vm.login(phone, sms) })
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
