package com.caityuantong.app.ui

import com.caityuantong.app.ui.theme.Shapes

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun waterMoney(v: Double?): String = v?.let { String.format(Locale.US, "%.2f", it) } ?: "未读到"

/** 生活页「直饮水」：慧生活798 只读小助手。 */
@Composable
fun WaterPanel(vm: WaterViewModel, ui: WaterUi) {
    var showLogin by remember { mutableStateOf(false) }
    var recordsExpanded by remember { mutableStateOf(false) }
    LaunchedEffect(ui.loggedIn) { if (ui.loggedIn) showLogin = false }

    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("直饮水", style = MaterialTheme.typography.titleMedium)
                Text("慧生活798 · 只读", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (ui.loggedIn) {
                TextButton(
                    onClick = { vm.logout(); recordsExpanded = false },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    modifier = Modifier.height(32.dp),
                ) { Text("退出", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Pill("只读", MaterialTheme.colorScheme.onPrimaryContainer, MaterialTheme.colorScheme.primaryContainer)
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
                    Text("水卡余额", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(2.dp))
                    val hasBalance = ui.balanceLoaded && ui.balance != null
                    Text(
                        when {
                            hasBalance -> "¥${waterMoney(ui.balance)}"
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
                        Text("更新于 $stamp", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
            ui.error?.let {
                NoticeBox(it, AppWarnColor(), MaterialTheme.colorScheme.surfaceVariant, compact = true)
            }

            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("常用设备", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                ui.devices?.let { Text("${it.size} 台", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            val devices = ui.devices
            when {
                devices == null -> Text(
                    if (ui.loading) "正在读取设备…" else "设备列表未读到",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 6.dp),
                )
                devices.isEmpty() -> Text(
                    "还没有常用设备", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 6.dp),
                )
                else -> {
                    for (d in devices.take(6)) {
                        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(d.name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Spacer(Modifier.width(8.dp))
                            val idle = d.idle
                            val known = d.status != null
                            Pill(
                                d.statusLabel,
                                when { idle -> MaterialTheme.colorScheme.onPrimaryContainer; known -> AppWarnColor(); else -> MaterialTheme.colorScheme.onSurfaceVariant },
                                when { idle -> MaterialTheme.colorScheme.primaryContainer; known -> MaterialTheme.colorScheme.surfaceVariant; else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f) },
                            )
                        }
                    }
                    if (devices.size > 6) {
                        Text("仅显示前 6 台", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            val bills = ui.bills
            // 与一卡通流水、学习通待办一致：消费记录默认收起，点整行展开
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f))
                    .clickable { recordsExpanded = !recordsExpanded }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("水卡消费记录", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Text(
                        when {
                            bills == null -> if (ui.loading) "正在读取…" else "尚未读到"
                            bills.isEmpty() -> "暂无记录"
                            else -> "最近 ${bills.size} 条"
                        },
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f),
                        modifier = Modifier.padding(top = 1.dp),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(if (recordsExpanded) "收起 ▴" else "展开 ▾", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }
            if (recordsExpanded) {
                Spacer(Modifier.height(2.dp))
                val list = bills.orEmpty()
                if (list.isEmpty()) {
                    Text(
                        if (bills == null) "消费记录还没读到" else "暂无消费账单",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 10.dp),
                    )
                } else {
                    for (b in list.take(10)) WaterBillRow(b)
                    if (list.size > 10) {
                        Spacer(Modifier.height(2.dp))
                        Text("仅显示最近 10 条", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }

    if (showLogin) WaterLoginDialog(vm, ui, onDismiss = { showLogin = false })
}

@Composable
private fun WaterBillRow(b: com.caityuantong.app.data.water.WaterBill) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                b.message.ifBlank { "水卡账单" }, style = MaterialTheme.typography.titleSmall,
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                if (b.money != null) "¥${waterMoney(b.money)}" else "金额未读到",
                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                color = if (b.money != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (b.at > 0) {
            Text(
                SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(b.at)),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun WaterLoginDialog(vm: WaterViewModel, ui: WaterUi, onDismiss: () -> Unit) {
    var phone by remember { mutableStateOf("") }
    var graph by remember { mutableStateOf("") }
    var sms by remember { mutableStateOf("") }
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { AppDialogTitle("登录慧生活798") },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "用手机号 + 短信验证码登录；图形验证码请你自己看图输入，不自动识别。登录令牌会加密保存在本机，下次打开自动恢复；退出登录即清除。",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = phone, onValueChange = { phone = it.filter(Char::isDigit).take(11) },
                    label = { Text("手机号") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    shape = Shapes.field, modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = graph, onValueChange = { graph = it.filter(Char::isLetterOrDigit).take(6) },
                        label = { Text("图形验证码") }, singleLine = true,
                        shape = Shapes.field, modifier = Modifier.weight(1f),
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.size(width = 112.dp, height = 42.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center,
                        ) {
                            val bmp = ui.captcha
                            if (ui.captchaLoading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            else if (bmp != null) Image(bmp.asImageBitmap(), contentDescription = "图形验证码", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().height(42.dp))
                            else Text("点换一张", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = { vm.refreshCaptcha(); graph = "" }, enabled = !ui.captchaLoading, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)) {
                            Text("换一张", fontSize = 12.sp)
                        }
                    }
                }
                OutlinedButton(onClick = { vm.sendSms(phone, graph) }, enabled = !ui.sendingSms, shape = Shapes.field, modifier = Modifier.fillMaxWidth()) {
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
