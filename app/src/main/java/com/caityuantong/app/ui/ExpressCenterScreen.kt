package com.caityuantong.app.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.caityuantong.app.data.express.ExpressParcel
import com.caityuantong.app.data.express.ParcelStatus
import com.caityuantong.app.express.ExpressNotificationAccess
import com.caityuantong.app.ui.theme.Shapes
import com.caityuantong.app.ui.theme.Space
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class ExpressSection(val label: String) {
    PENDING("待取件"),
    TRANSIT("运输中"),
    ARCHIVED("已签收"),
    IDENTITY("身份码"),
}

private data class OfficialIdentity(
    val appName: String,
    val packageName: String,
    val uris: List<String>,
)

private val TAOBAO_IDENTITY = OfficialIdentity(
    appName = "淘宝",
    packageName = "com.taobao.taobao",
    uris = listOf(
        "taobao://m.taobao.com/tbopen/index.html?h5Url=https://pages-fast.m.taobao.com/wow/z/uniapp/1011717/last-mile-fe/end-collect-platform/identity-code",
    ),
)

// 淘宝内菜鸟驿站小程序首页（含搜索框、待取件列表和底部身份码入口），不是身份码页。
private val TAOBAO_CAINIAO_HOME = OfficialIdentity(
    appName = "淘宝",
    packageName = "com.taobao.taobao",
    uris = listOf(
        "taobao://m.taobao.com/tbopen/index.html?h5Url=https%3A%2F%2Fpages-fast.m.taobao.com%2Fwow%2Fz%2Funiapp%2F1100333%2Flast-mile-fe%2Fm-end-school-tab%2Fhome",
        "tbopen://m.taobao.com/tbopen/index.html?h5Url=https%3A%2F%2Fpages-fast.m.taobao.com%2Fwow%2Fz%2Funiapp%2F1100333%2Flast-mile-fe%2Fm-end-school-tab%2Fhome",
    ),
)

private val PINDUODUO_IDENTITY = OfficialIdentity(
    appName = "拼多多",
    packageName = "com.xunmeng.pinduoduo",
    uris = listOf(
        "pinduoduo://com.xunmeng.pinduoduo/mdkd/package?tab=ID_CODE&entry_source=11",
        "pinduoduo://com.xunmeng.pinduoduo/mdkd/package?tab=ID_CODE",
    ),
)

/**
 * 快递中心：生活页里的「快递取件」点进来。
 *  - 待取件：显示通知/手动解析出的取件码；
 *  - 运输中、已签收：只展示本机收到的通知聚合出的最新状态，不查询完整物流轨迹；
 *  - 身份码：只提供淘宝/拼多多官方 App 的快捷入口，动态身份码由官方 App 生成和展示，财院通不读取、不保存。
 */
@Composable
fun ExpressCenterScreen(vm: ExpressViewModel, ui: ExpressUi, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    var section by remember { mutableStateOf(ExpressSection.PENDING) }
    var showAdd by remember { mutableStateOf(false) }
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

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().embeddedSecondaryPageInset()) {
            AppTopBar(title = "快递中心", onBack = onBack)
            ExpressSectionTabs(selected = section, onSelect = { section = it })
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Space.page),
            ) {
                when (section) {
                    ExpressSection.PENDING -> PendingSection(vm, ui, ctx, listenerEnabled, onAdd = { showAdd = true })
                    ExpressSection.TRANSIT -> TransitSection(vm, ui, ctx, listenerEnabled, onAdd = { showAdd = true })
                    ExpressSection.ARCHIVED -> ArchivedSection(vm, ui)
                    ExpressSection.IDENTITY -> IdentitySection(ctx)
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showAdd) {
        AddExpressDialog(vm, onDismiss = { showAdd = false })
    }
}

@Composable
private fun ExpressSectionTabs(selected: ExpressSection, onSelect: (ExpressSection) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Space.page, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        ExpressSection.values().forEach { item ->
            val active = item == selected
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                    .background(if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                    .clickable { onSelect(item) }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    item.label,
                    fontSize = 13.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun NotificationAccessCard(listenerEnabled: Boolean) {
    val ctx = LocalContext.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 6.dp),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("自动聚合快递通知", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    if (listenerEnabled) "已开启" else "未开启",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (listenerEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = { ExpressNotificationAccess.openSettings(ctx) }) {
                Text(if (listenerEnabled) "管理" else "去开启", fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun UiMessage(ui: ExpressUi) {
    ui.message?.let { msg ->
        NoticeBox(
            msg,
            if (ui.messageIsError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
            if (ui.messageIsError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
            compact = true,
        )
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun ExpressEmpty(icon: String, title: String) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 30.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(icon, fontSize = 40.sp)
        Spacer(Modifier.height(8.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun PendingSection(
    vm: ExpressViewModel,
    ui: ExpressUi,
    ctx: Context,
    listenerEnabled: Boolean,
    onAdd: () -> Unit,
) {
    val pending = ui.parcels.filter { !it.picked && it.status == ParcelStatus.PENDING_PICKUP && it.pickupCode.isNotBlank() }
        .sortedByDescending { it.updatedAt }
    NotificationAccessCard(listenerEnabled)
    UiMessage(ui)
    if (pending.isEmpty()) {
        ExpressEmpty("📦", "还没有待取件")
    } else {
        pending.forEach { PendingCard(it, vm, ctx) }
    }
    Spacer(Modifier.height(6.dp))
    OutlineButton("粘贴取件或物流通知", Modifier.fillMaxWidth(), onClick = onAdd)
}

@Composable
private fun TransitSection(
    vm: ExpressViewModel,
    ui: ExpressUi,
    ctx: Context,
    listenerEnabled: Boolean,
    onAdd: () -> Unit,
) {
    val transit = ui.parcels.filter {
        !it.picked && (it.status == ParcelStatus.IN_TRANSIT ||
            (it.status == ParcelStatus.PENDING_PICKUP && it.pickupCode.isBlank()))
    }.sortedByDescending { it.updatedAt }
    NotificationAccessCard(listenerEnabled)
    UiMessage(ui)
    if (transit.isEmpty()) {
        ExpressEmpty("🚚", "没有运输中的快递")
    } else {
        transit.forEach { TransitCard(it, vm, ctx) }
    }
    Spacer(Modifier.height(6.dp))
    OutlineButton("粘贴取件或物流通知", Modifier.fillMaxWidth(), onClick = onAdd)
}

@Composable
private fun ArchivedSection(vm: ExpressViewModel, ui: ExpressUi) {
    val ctx = LocalContext.current
    val archived = ui.parcels.filter { it.picked || it.status == ParcelStatus.SIGNED || it.status == ParcelStatus.RETURNED }
        .sortedByDescending { it.updatedAt }
    UiMessage(ui)
    if (archived.isEmpty()) {
        ExpressEmpty("✅", "还没有已签收或已取件的记录")
    } else {
        archived.forEach { ArchivedCard(it, vm, ctx) }
    }
}

@Composable
private fun PendingCard(p: ExpressParcel, vm: ExpressViewModel, ctx: Context) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Pill(p.company, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
            Spacer(Modifier.width(6.dp))
            Text(p.status.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.weight(1f))
            Text(formatExpressTime(p.updatedAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            p.pickupCode,
            fontSize = 30.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.2.sp,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            "取件地点：" + p.station.ifBlank { "未注明" },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        if (p.carrier.isNotBlank() && p.carrier != p.company) {
            Spacer(Modifier.height(2.dp))
            Text("承运：" + p.carrier, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (p.deadline.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(p.deadline, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                onClick = { copyExpressText(ctx, "取件码", p.pickupCode) },
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
            ) { Text("复制取件码", fontSize = 13.sp) }
            TextButton(
                onClick = { vm.togglePicked(p.id) },
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
            ) { Text("标记已取", fontSize = 13.sp) }
            Spacer(Modifier.weight(1f))
            TextButton(
                onClick = { vm.remove(p.id) },
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
            ) { Text("删除", fontSize = 13.sp, color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun TransitCard(p: ExpressParcel, vm: ExpressViewModel, ctx: Context) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Pill(p.company, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
            Spacer(Modifier.width(6.dp))
            Text(
                if (p.pickupCode.isBlank() && p.status == ParcelStatus.PENDING_PICKUP) "待查取件码" else p.status.label,
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.weight(1f))
            Text(formatExpressTime(p.updatedAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(6.dp))
        if (p.pickupCode.isBlank()) {
            Text(
                "还没有取件码",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(4.dp))
        }
        Text(
            if (p.trackingNo.isNotBlank()) "运单号：${p.trackingNo}" else "运单号：未识别",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (p.carrier.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text("承运：" + p.carrier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(4.dp))
        Text(p.statusNote.ifBlank { p.status.note }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        if (p.source.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text("来源：" + p.source, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (p.trackingNo.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            OutlineButton(
                "复制单号并去菜鸟查取件码",
                Modifier.fillMaxWidth(),
                onClick = {
                    copyExpressText(ctx, "运单号", p.trackingNo)
                    openCainiaoEntry(ctx)
                },
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            TextButton(
                onClick = { vm.remove(p.id) },
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
            ) { Text("删除", fontSize = 13.sp, color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun ArchivedCard(p: ExpressParcel, vm: ExpressViewModel, ctx: Context) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.22f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Pill(p.company, muted, MaterialTheme.colorScheme.surfaceVariant)
            Spacer(Modifier.width(6.dp))
            Text(p.status.label, style = MaterialTheme.typography.labelSmall, color = muted)
            Spacer(Modifier.weight(1f))
            Text(formatExpressTime(p.updatedAt), style = MaterialTheme.typography.labelSmall, color = muted)
        }
        if (p.pickupCode.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(p.pickupCode, fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = muted)
        }
        if (p.station.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text("取件地点：" + p.station, style = MaterialTheme.typography.bodyMedium, color = muted, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        if (p.trackingNo.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text("运单号：" + p.trackingNo, style = MaterialTheme.typography.bodySmall, color = muted)
        }
        Spacer(Modifier.height(2.dp))
        Text(p.statusNote.ifBlank { p.status.note }, style = MaterialTheme.typography.bodySmall, color = muted)
        if (p.source.isNotBlank()) {
            Text("来源：" + p.source, style = MaterialTheme.typography.labelSmall, color = muted)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (p.pickupCode.isNotBlank() && (p.picked || p.status == ParcelStatus.SIGNED)) {
                TextButton(
                    onClick = { vm.togglePicked(p.id) },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                ) { Text("恢复待取", fontSize = 13.sp) }
            }
            Spacer(Modifier.weight(1f))
            TextButton(
                onClick = { vm.remove(p.id) },
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
            ) { Text("删除", fontSize = 13.sp, color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun IdentitySection(ctx: Context) {
    Text("官方身份码", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
    Spacer(Modifier.height(8.dp))
    IdentityCard(ctx, TAOBAO_IDENTITY)
    Spacer(Modifier.height(8.dp))
    IdentityCard(ctx, PINDUODUO_IDENTITY)
}

@Composable
private fun IdentityCard(ctx: Context, entry: OfficialIdentity) {
    val installed = isAppInstalled(ctx, entry.packageName)
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(entry.appName + " · 驿站身份码", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(10.dp))
            PrimaryButton(
                text = if (installed) "一键打开${entry.appName}身份码" else "未安装${entry.appName}",
                modifier = Modifier.fillMaxWidth(),
                enabled = installed,
                onClick = { openOfficialIdentity(ctx, entry) },
            )
        }
    }
}

private fun isAppInstalled(ctx: Context, packageName: String): Boolean = try {
    ctx.packageManager.getLaunchIntentForPackage(packageName) != null
} catch (_: Exception) {
    false
}

private fun tryStartActivity(ctx: Context, intent: Intent): Boolean = try {
    ctx.startActivity(intent)
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
} catch (_: Exception) {
    false
}

private fun openOfficialIdentity(ctx: Context, entry: OfficialIdentity) {
    for (uri in entry.uris) {
        val withPackage = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).apply {
            setPackage(entry.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (tryStartActivity(ctx, withPackage)) return
        val withoutPackage = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (tryStartActivity(ctx, withoutPackage)) return
    }
    val launch = try { ctx.packageManager.getLaunchIntentForPackage(entry.packageName) } catch (_: Exception) { null }
    if (launch != null) {
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (tryStartActivity(ctx, launch)) {
            Toast.makeText(ctx, "已打开${entry.appName}，请按平时的方式进入驿站身份码", Toast.LENGTH_LONG).show()
            return
        }
    }
    Toast.makeText(ctx, "未安装${entry.appName}，请先安装官方 App", Toast.LENGTH_LONG).show()
}

private fun openCainiaoEntry(ctx: Context) {
    // 优先直达淘宝里的菜鸟驿站小程序首页；失败才退回打开官方 App 首页。
    for (uri in TAOBAO_CAINIAO_HOME.uris) {
        val withPackage = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).apply {
            setPackage(TAOBAO_CAINIAO_HOME.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (tryStartActivity(ctx, withPackage)) return
        val withoutPackage = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (tryStartActivity(ctx, withoutPackage)) return
    }
    for (pkg in listOf("com.taobao.taobao", "com.cainiao.wireless")) {
        val launch = try { ctx.packageManager.getLaunchIntentForPackage(pkg) } catch (_: Exception) { null }
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (tryStartActivity(ctx, launch)) return
        }
    }
    Toast.makeText(ctx, "未安装淘宝或菜鸟 App", Toast.LENGTH_LONG).show()
}

private fun copyExpressText(ctx: Context, label: String, value: String) {
    try {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, value))
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(ctx, "已复制$label", Toast.LENGTH_SHORT).show()
        }
    } catch (_: Exception) {
        Toast.makeText(ctx, "复制失败，请长按手动复制", Toast.LENGTH_SHORT).show()
    }
}

private fun formatExpressTime(ms: Long): String =
    if (ms <= 0L) "" else SimpleDateFormat("MM-dd HH:mm", Locale.US).format(Date(ms))

@Composable
private fun AddExpressDialog(vm: ExpressViewModel, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { AppDialogTitle("粘贴取件或物流通知") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it; error = null },
                    placeholder = { Text("粘贴取件短信、物流通知或运单号文字", fontSize = 12.sp) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp),
                    textStyle = MaterialTheme.typography.bodyMedium,
                    shape = Shapes.field,
                )
                TextButton(
                    onClick = {
                        try {
                            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            val s = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
                            if (s.isBlank()) error = "剪贴板里现在没有文字" else { text = s; error = null }
                        } catch (_: Exception) {
                            error = "读取剪贴板失败，请长按输入框手动粘贴"
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp),
                ) { Text("从剪贴板读取", fontSize = 13.sp) }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp) }
            }
        },
        confirmButton = {
            AppDialogPrimary("识别并添加", onClick = {
                if (vm.addFromText(text)) onDismiss()
                else error = "没识别到取件码或运单号"
            })
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
