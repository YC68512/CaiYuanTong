package com.caityuantong.app.ui

import com.caityuantong.app.ui.theme.Shapes

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.caityuantong.app.data.express.ExpressParcel
import com.caityuantong.app.express.ExpressNotificationAccess
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 生活页里的「快递取件」：
 *  - 手动粘贴/读取剪贴板里的取件文字 → 本地识别取件码、平台、驿站、截止提示；
 *  - 可选开启通知使用权后，自动读取菜鸟/拼多多/京东/顺丰四家 App 的取件通知；
 *  - 只存本机，不联网、不上传，不保存通知原文。
 */
@Composable
fun ExpressPanel(vm: ExpressViewModel, ui: ExpressUi) {
    val ctx = LocalContext.current
    var showAdd by remember { mutableStateOf(false) }
    var showPicked by remember { mutableStateOf(false) }
    var listenerEnabled by remember { mutableStateOf(ExpressNotificationAccess.isEnabled(ctx)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                listenerEnabled = ExpressNotificationAccess.isEnabled(ctx)
                vm.refresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val pending = ui.parcels.filter { !it.picked }
    val picked = ui.parcels.filter { it.picked }

    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("快递取件", style = MaterialTheme.typography.titleMedium)
            }
            if (pending.isNotEmpty()) Pill("${pending.size} 件待取", Color(0xFFB3631A), Color(0xFFFFF1D6))
        }

        // 有取件码时优先展示取件码、地点和快递公司
        if (pending.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            for (p in pending) ParcelCard(p, ctx, vm)
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlineButton("添加取件通知") { showAdd = true }
            }
        } else {
            Spacer(Modifier.height(4.dp))
            Text("还没有取件信息", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            PrimaryButton("粘贴取件通知") { showAdd = true }
            Spacer(Modifier.height(4.dp))
            Text("支持菜鸟 / 驿站 / 丰巢 / 快递柜等取件短信", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        if (ui.message != null) {
            Spacer(Modifier.height(6.dp))
            NoticeBox(
                ui.message,
                if (ui.messageIsError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                if (ui.messageIsError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
                compact = true,
            )
        }

        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f))
        Spacer(Modifier.height(8.dp))
        // 自动读取是辅助功能：用独立浅色设置条与主操作分开
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("自动读取快递通知", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        if (listenerEnabled) "已开启" else "未开启（可选）",
                        style = MaterialTheme.typography.labelSmall, color = if (listenerEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = { ExpressNotificationAccess.openSettings(ctx) }) { Text(if (listenerEnabled) "管理" else "去开启", fontSize = 13.sp) }
            }
        }
    }

    if (picked.isNotEmpty()) {
        SectionCard {
            TextButton(onClick = { showPicked = !showPicked }, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp)) {
                Text((if (showPicked) "收起" else "展开") + "已取件 / 已归档（${picked.size}）" + if (showPicked) " ▴" else " ▾", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (showPicked) for (p in picked) ParcelCard(p, ctx, vm, muted = true)
        }
    }

    if (showAdd) {
        AddExpressDialog(vm, onDismiss = { showAdd = false })
    }
}

@Composable
private fun ParcelCard(p: ExpressParcel, ctx: Context, vm: ExpressViewModel, muted: Boolean = false) {
    val fg = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
    Column(
        Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (muted) 0.22f else 0.42f))
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Pill(p.company, if (muted) Color(0xFF5F6B7A) else Color(0xFF1F5FBF), if (muted) Color(0xFFE3E8EF) else Color(0xFFE3EDFF))
            Spacer(Modifier.width(6.dp))
            Text(if (muted) "已取件" else "待取件", style = MaterialTheme.typography.labelSmall, color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFFB3631A))
            Spacer(Modifier.weight(1f))
            Text(
                SimpleDateFormat("MM-dd HH:mm", Locale.US).format(Date(p.createdAt)),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            p.pickupCode, fontSize = 24.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp,
            color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            "取件地点：" + p.station.ifBlank { "未注明" },
            style = MaterialTheme.typography.bodyMedium, color = fg, maxLines = 3, overflow = TextOverflow.Ellipsis,
        )
        if (p.deadline.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(p.deadline, style = MaterialTheme.typography.labelSmall, color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFFB3631A), maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                onClick = {
                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("取件码", p.pickupCode))
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                        Toast.makeText(ctx, "已复制取件码", Toast.LENGTH_SHORT).show()
                    }
                },
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
            ) { Text("复制取件码", fontSize = 13.sp) }
            TextButton(
                onClick = { vm.togglePicked(p.id) },
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
            ) { Text(if (muted) "恢复待取" else "标记已取", fontSize = 13.sp) }
            Spacer(Modifier.weight(1f))
            TextButton(
                onClick = { vm.remove(p.id) },
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
            ) { Text("删除", fontSize = 13.sp, color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun AddExpressDialog(vm: ExpressViewModel, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { AppDialogTitle("粘贴取件通知") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = text, onValueChange = { text = it; error = null },
                    placeholder = { Text("粘贴取件短信或通知内容", fontSize = 12.sp) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp), textStyle = MaterialTheme.typography.bodyMedium,
                    shape = Shapes.field,
                )
                TextButton(onClick = {
                    try {
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val s = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
                        if (s.isBlank()) error = "剪贴板里现在没有文字" else { text = s; error = null }
                    } catch (_: Exception) { error = "读取剪贴板失败，请长按输入框手动粘贴" }
                }, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp)) { Text("从剪贴板读取", fontSize = 13.sp) }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp) }
            }
        },
        confirmButton = {
            AppDialogPrimary("识别并添加", onClick = {
                if (vm.addFromText(text)) onDismiss() else error = "没识别到取件码。请确认粘贴的是包含取件码的取件通知；原文不会被保存。"
            })
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
