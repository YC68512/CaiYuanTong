package com.caityuantong.app.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.caityuantong.app.data.laundry.LaundryAlipay
import com.caityuantong.app.data.laundry.LaundryGoods
import com.caityuantong.app.data.laundry.LaundrySku
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

private const val OFFICIAL_LAUNDRY_PACKAGE = "com.qiekj.user"
private const val OFFICIAL_LAUNDRY_DOWNLOAD = "https://h5.qiekj.com/download"

/**
 * 洗衣房扫码 → 只读识别机器/模式/标价 → 用户二次确认 → 真实创建待支付订单 → 支付宝官方 SDK 收银台。
 *
 * 安全与资金边界：
 * - 扫机器、看模式价格本身不创建订单、不扣款、不启动机器；
 * - 只有用户点支付宝结算并在确认框再次确认后才创建真实订单；
 * - 创建订单只请求一次，不自动重试；网络结果不明确时提示先查官方订单，避免重复下单；
 * - 取消/失败后只允许继续支付同一个待支付订单，不重复创建；
 * - 支付参数、订单号只存在内存，不写日志、不落盘；不接触支付密码或银行卡；
 * - 正金额订单只走支付宝 SDK，绝不擅自改为余额扣款；
 * - 官方 SKU 标价 0 元时先只读核验官方订单 payPrice 确为 0.00，再用平台 0 元确认（不调支付宝、不扣余额）；
 * - 支付/确认成功后只读核验官方订单状态，不伪造设备已启动。
 */
@Composable
fun LaundryScanScreen(vm: LaundryViewModel, ui: LaundryUi, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val activity = remember(ctx) { ctx.findActivityOrNull() }
    val scan = ui.scan
    val pay = scan.pay
    var cameraMessage by remember { mutableStateOf<String?>(null) }
    var selectedSkuId by remember(scan.goods?.id) { mutableStateOf<Int?>(null) }
    var showPayConfirm by remember { mutableStateOf(false) }
    val selectedSku = scan.modes?.firstOrNull { it.skuId == selectedSkuId }
    val safeBack: () -> Unit = { if (!pay.phase.busy) onBack() else cameraMessage = "正在处理支付宝支付或核验订单，请稍候几秒；不会自动重复扣款。" }
    BackHandler(onBack = safeBack)
    val options = remember {
        ScanOptions().apply {
            setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            setPrompt("对准洗衣机上的胖乖二维码")
            setBeepEnabled(false)
            setOrientationLocked(true)
            // 库自带 CaptureActivity 默认横屏；改用本 App 固定竖屏的扫码 Activity。
            setCaptureActivity(PortraitCaptureActivity::class.java)
            setBarcodeImageEnabled(false)
        }
    }
    val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        // 只把本次扫码文本直接交给 ViewModel 在内存中提取设备参数；不显示、不保存、不记录原文。
        // 用户取消扫码时保留上一次已识别的预览。
        val raw = result.contents
        if (raw != null) {
            cameraMessage = null
            vm.onQrScanned(raw)
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            cameraMessage = null
            scanner.launch(options)
        } else {
            cameraMessage = "未授予相机权限，无法扫码。可在系统设置里允许财院通使用相机，再回来重试。"
        }
    }
    // 首次准备真实支付前，顺带申请通知权限：拒绝不影响付款，只影响「洗完了」提醒，并提供系统设置引导。
    fun noticePermissionNow(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    var askedNoticePermission by remember { mutableStateOf(false) }
    var noticeGranted by remember { mutableStateOf(noticePermissionNow()) }
    val noticePermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        noticeGranted = granted
    }
    fun ensureNoticePermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (!askedNoticePermission && !noticePermissionNow()) {
            askedNoticePermission = true
            noticePermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    fun startScan() {
        if (!ui.loggedIn || !pay.canRescan) return
        cameraMessage = null
        vm.resetScan()
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            scanner.launch(options)
        } else {
            permission.launch(Manifest.permission.CAMERA)
        }
    }
    val officialInstalled = remember(ctx) { ctx.packageManager.getLaunchIntentForPackage(OFFICIAL_LAUNDRY_PACKAGE) != null }
    val warn = AppWarnColor()
    val selectedIsFree = isZeroNumber(selectedSku?.price)

    // 预支付参数就绪后只消费一次，交给支付宝官方 SDK。参数和 SDK 结果原文都不打印、不保存。
    // 重要：key 只能用每次请求递增的 requestId，不能把 phase 作为 key！
    // consumePayRequest() 会把 phase 从 READY_FOR_SDK 改成 LAUNCHING；若 phase 参与 key，
    // Compose 会重组并取消正在等待 PayTask.payV2 返回的协程，导致支付成功却永远收不到结果、卡在“正在调起”。
    LaunchedEffect(pay.requestId) {
        if (pay.phase == LaundryPayPhase.READY_FOR_SDK) {
            val param = vm.consumePayRequest(pay.requestId)
            if (param != null && activity != null) {
                // SDK 自身是阻塞式调用，放在 IO；NonCancellable 保证等待支付宝返回期间不会因普通重组取消。
                val result = withContext(Dispatchers.IO + NonCancellable) { LaundryAlipay.pay(activity, param) }
                vm.onAlipaySdkFinished(result.getOrNull(), result.isFailure)
            } else {
                vm.onAlipaySdkFinished(null, sdkError = true)
            }
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().embeddedSecondaryPageInset()) {
            AppTopBar(
                title = "洗衣房扫码结算",
                subtitle = "查模式与标价 · 付费走支付宝 · 0元平台确认",
                backDescription = "返回洗衣房",
                onBack = safeBack,
                backEnabled = !pay.phase.busy,
            )
            if (!ui.loggedIn) {
                Box(Modifier.fillMaxWidth().padding(16.dp)) {
                    NoticeBox("还没有可用的胖乖生活登录。请先返回生活页登录洗衣房，再扫码识别机器。", MaterialTheme.colorScheme.onErrorContainer, MaterialTheme.colorScheme.errorContainer)
                }
            } else {
                LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item(key = "notice") {
                        NoticeBox(
                            "扫机器、看模式和价格是免费的只读查询。只有你在确认框再次确认后，才会创建真实订单：付费模式通过支付宝官方 SDK 调起收银台，由你本人核对并付款；官方标价 0 元的模式无需支付宝，会先核验官方应付金额确为 0.00，再走平台 0 元确认直接尝试启动，不扣余额。支付/确认成功后平台可能直接启动机器。",
                            warn, MaterialTheme.colorScheme.surfaceVariant, compact = true,
                        )
                    }
                    if (!noticeGranted) {
                        item(key = "notice-permission") {
                            NoticeBox(
                                "系统通知权限未开启：洗衣启动后仍可在生活页看到倒计时，但离开 App 后不会弹出「洗完了」提醒。点下方可去系统设置允许财院通通知；不会影响支付和洗衣。",
                                warn, MaterialTheme.colorScheme.surfaceVariant, compact = true,
                            )
                        }
                        item(key = "notice-permission-action") {
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                            putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        })
                                    }.onFailure { Toast.makeText(ctx, "无法打开通知设置，请手动到系统设置中允许财院通通知", Toast.LENGTH_LONG).show() }
                                },
                                shape = RoundedCornerShape(12.dp),
                            ) { Text("打开通知设置", fontSize = 13.sp) }
                        }
                    }
                    item(key = "scan") {
                        SectionCard {
                            Text("第一步 · 扫描机身二维码", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                when {
                                    pay.phase == LaundryPayPhase.SUCCESS -> "本次订单已确认。如需再洗一桶或换机器，请重新扫描并重新核对价格，不会自动续费。"
                                    pay.phase.busy -> "支付宝支付/订单核验处理中，暂不能切换机器。"
                                    pay.lockedToOrder -> "当前有待确认的订单。如要扫另一台机器，请先确认该订单结果或到官方 App 处理。"
                                    else -> "二维码在洗衣机机身上；读取机器身份、模式和标价本身不会下单或扣钱。"
                                },
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp),
                            )
                            Spacer(Modifier.height(8.dp))
                            FilledTonalButton(
                                onClick = { startScan() }, enabled = !scan.scanning && pay.canRescan,
                                shape = RoundedCornerShape(12.dp), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp), modifier = Modifier.height(40.dp),
                                colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer),
                            ) {
                                if (scan.scanning) {
                                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(6.dp))
                                    Text("正在识别这台机器…", fontSize = 13.sp)
                                } else Text(if (scan.goods != null) "重新扫描另一台机器" else "打开相机扫描二维码", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    cameraMessage?.let { msg ->
                        item(key = "camera-error") { NoticeBox(msg, MaterialTheme.colorScheme.onErrorContainer, MaterialTheme.colorScheme.errorContainer, compact = true) }
                    }
                    scan.error?.let { msg ->
                        item(key = "scan-error") { NoticeBox(msg, MaterialTheme.colorScheme.onErrorContainer, MaterialTheme.colorScheme.errorContainer, compact = true) }
                    }
                    scan.goods?.let { goods ->
                        item(key = "goods-${goods.id}") { RecognizedGoodsCard(goods) }
                        when {
                            scan.loadingModes -> item(key = "modes-loading") {
                                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text("正在读取官方可选模式与标价…", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            scan.modes == null && scan.error != null -> item(key = "modes-retry") {
                                Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
                                    OutlinedButton(onClick = { vm.retryScanModes() }, shape = RoundedCornerShape(12.dp)) {
                                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("重试读取模式与价格", fontSize = 13.sp)
                                    }
                                }
                            }
                            scan.modes != null -> {
                                val modes = scan.modes
                                item(key = "modes-title") {
                                    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 2.dp)) {
                                        Text("第二步 · 选择你想用的模式", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                        Text("点选仅作预览；创建订单前还会再次展示机器、模式和价格请你确认。标价/时长以平台返回原文为准，优惠与可用性以支付宝结算页为准。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
                                    }
                                }
                                if (modes.isEmpty()) {
                                    item(key = "modes-empty") {
                                        NoticeBox("官方暂未返回可选模式。这台机器可能暂无可售套餐或平台调整了接口，请打开胖乖生活官方 App 查看。", warn, MaterialTheme.colorScheme.surfaceVariant, compact = true)
                                    }
                                } else {
                                    items(modes, key = { it.skuId }) { sku ->
                                        SkuOptionRow(
                                            sku, selected = sku.skuId == selectedSkuId, enabled = !pay.lockedToOrder,
                                            onSelect = { selectedSkuId = sku.skuId },
                                        )
                                    }
                                }
                            }
                        }
                        item(key = "checkout") {
                            AlipayCheckoutSection(
                                pay = pay, selectedSku = selectedSku, locked = pay.lockedToOrder,
                                freeSelected = selectedIsFree,
                                onPay = { ensureNoticePermission(); showPayConfirm = true },
                                onRetryPrepay = { vm.retryPendingPrepay() },
                                onRecheck = { vm.recheckPendingOrder() },
                                onOfficialApp = { openOfficialLaundry(ctx, officialInstalled) },
                            )
                        }
                    }
                    if (scan.goods == null && pay.phase != LaundryPayPhase.IDLE) {
                        item(key = "resume-official-pending") {
                            PendingResumePaymentSection(
                                pay = pay,
                                onRetry = { vm.retryPendingPrepay() },
                                onRecheck = { vm.recheckPendingOrder() },
                                onOfficialApp = { openOfficialLaundry(ctx, officialInstalled) },
                            )
                        }
                    }
                    item(key = "privacy-foot") {
                        Text(
                            "隐私与资金说明：扫码时相机只在本机识别，不上传画面；设备参数仅用于官方只读查询与建单，不显示、不保存、不记录二维码原文。支付宝支付参数与订单标识只在内存短暂使用，不保存支付密码、银行卡或支付凭据，不记日志；关闭 App 即清除本次状态。取消/失败后继续支付只会复用同一待支付订单。",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }
    }

    if (showPayConfirm) {
        val goods = scan.goods
        if (goods != null && selectedSku != null && !pay.phase.busy && !pay.orderCreated) {
            val modeName = officialPlainText(selectedSku.name, 40)
            val priceText = officialPrice(selectedSku)
            AppAlertDialog(
                onDismissRequest = { showPayConfirm = false },
                title = { AppDialogTitle(if (selectedIsFree) "确认启动 0 元${modeName}？" else "确认支付并启动洗衣机？") },
                text = {
                    Column {
                        Text("机器：${officialPlainText(goods.name, 50)}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        val org = officialPlainText(goods.orgName, 80)
                        if (org.isNotBlank()) Text(org, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(8.dp))
                        Text("模式：$modeName", style = MaterialTheme.typography.bodyMedium)
                        Text("官方标价：${priceText.ifBlank { "以支付宝结算页为准" }}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(10.dp))
                        NoticeBox(
                            if (selectedIsFree) "这个模式官方标价为 0 元，不需要也不会调起支付宝。点击确认后会创建真实订单，先向胖乖只读核验官方应付金额确为 0.00，再提交平台 0 元确认；不扣余额，也没有支付密码步骤。平台可能直接启动机器，请核对机器名称与模式。"
                            else "点击确认后会创建真实订单并调起支付宝官方收银台。此时尚未扣款，只有你本人在支付宝确认付款才会扣款；支付成功后平台可能直接启动这台机器。请再次核对机器名称与模式；如机器不对或非遗漏，请不要付款。",
                            warn, MaterialTheme.colorScheme.surfaceVariant, compact = true,
                        )
                    }
                },
                confirmButton = {
                    AppDialogPrimary(if (selectedIsFree) "确认启动（0 元）" else "确认并调起支付宝", onClick = {
                        showPayConfirm = false
                        vm.beginAlipayPayment(goods, selectedSku)
                    })
                },
                dismissButton = { TextButton(onClick = { showPayConfirm = false }) { Text("再想想") } },
            )
        } else {
            // 状态已变化（例如已有待支付订单），关闭确认框，避免重复下单。
            LaunchedEffect(pay.phase, pay.orderCreated) { showPayConfirm = false }
        }
    }
}

@Composable
private fun AlipayCheckoutSection(
    pay: LaundryPayUi,
    selectedSku: LaundrySku?,
    locked: Boolean,
    freeSelected: Boolean,
    onPay: () -> Unit,
    onRetryPrepay: () -> Unit,
    onRecheck: () -> Unit,
    onOfficialApp: () -> Unit,
) {
    SectionCard {
        val isFreeUi = if (pay.orderCreated) pay.freeOrder else freeSelected
        Text(if (isFreeUi) "第三步 · 0 元模式确认" else "第三步 · 支付宝结算", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Text(
            if (isFreeUi) "0 元模式无需支付宝、不扣余额。确认后会先只读核验官方订单应付金额确为 0.00，再提交平台 0 元确认并核验订单状态；核验不通过不会调用任何扣款接口。"
            else "正金额订单仅通过支付宝官方 SDK 在本 App 内调起收银台；财院通不接触你的支付密码、银行卡或支付宝账号凭据，也不会自动代付或擅自改用余额扣款。",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp),
        )
        if (selectedSku == null) {
            Spacer(Modifier.height(6.dp))
            Text("先在上方选择一个模式，这里会显示确认结算入口。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@SectionCard
        }
        val priceText = officialPrice(selectedSku)
        Spacer(Modifier.height(6.dp))
        Text("已选：${officialPlainText(selectedSku.name, 40)}${if (priceText.isNotBlank()) " · $priceText" else ""}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        when (pay.phase) {
            LaundryPayPhase.CREATING, LaundryPayPhase.PREPAYING, LaundryPayPhase.READY_FOR_SDK, LaundryPayPhase.LAUNCHING, LaundryPayPhase.CONFIRMING -> {
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(17.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(pay.message ?: "正在处理支付…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
            LaundryPayPhase.SUCCESS -> NoticeBox(
                pay.message ?: "支付成功，官方订单已确认。",
                MaterialTheme.colorScheme.onPrimaryContainer, MaterialTheme.colorScheme.primaryContainer, compact = true,
            )
            LaundryPayPhase.FAILED, LaundryPayPhase.UNKNOWN -> NoticeBox(
                pay.message ?: "支付尚未完成，请先查看官方订单，不要重复付款。",
                if (pay.phase == LaundryPayPhase.UNKNOWN) MaterialTheme.colorScheme.onErrorContainer else AppWarnColor(),
                if (pay.phase == LaundryPayPhase.UNKNOWN) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant, compact = true,
            )
            LaundryPayPhase.IDLE -> Text(
                if (freeSelected) "点下方按钮还会弹出确认框；0 元模式不调支付宝、不扣余额，确认后核验官方金额为 0.00 再提交平台启动。"
                else "点下方按钮后还会弹出确认框；确认后才创建订单并调起支付宝，付款前请核对金额。",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (!locked && selectedSku != null) {
            Spacer(Modifier.height(10.dp))
            FilledTonalButton(
                onClick = onPay,
                shape = RoundedCornerShape(12.dp), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp), modifier = Modifier.height(44.dp).fillMaxWidth(),
                colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
            ) { Text(if (freeSelected) "确认 0 元启动（不调支付宝）" else "支付宝结算（真实下单）", fontSize = 15.sp, fontWeight = FontWeight.Bold) }
        }
        if (pay.canRetry && pay.phase == LaundryPayPhase.FAILED) {
            Spacer(Modifier.height(10.dp))
            FilledTonalButton(
                onClick = onRetryPrepay,
                shape = RoundedCornerShape(12.dp), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp), modifier = Modifier.height(44.dp).fillMaxWidth(),
                colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
            ) { Text(if (pay.freeOrder) "重试 0 元确认（同一订单，不扣余额）" else "继续支付此订单（不重复下单）", fontSize = 14.sp, fontWeight = FontWeight.Bold) }
        }
        if (pay.phase == LaundryPayPhase.UNKNOWN && pay.orderCreated) {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onRecheck, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(5.dp))
                Text("只读核验官方订单状态", fontSize = 13.sp)
            }
        }
        if (pay.orderCreated && !pay.phase.busy) {
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = onOfficialApp, contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp)) {
                Text("支付异常？打开胖乖生活官方 App 查看/处理订单 ›", fontSize = 12.sp)
            }
            Text(
                if (pay.freeOrder) "0 元模式请以官方订单状态为准；若未启动请到官方 App 查看订单，本页重试只会对同一订单再做0元核验/确认，不会扣余额。"
                else "跳转官方 App 不会自动带入本页订单；请以官方订单列表和支付宝账单为准。切勿为同一笔支付重复付款。",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 从官方待支付订单恢复支付时的状态卡：只复用同一订单，不重新下单。 */
@Composable
private fun PendingResumePaymentSection(pay: LaundryPayUi, onRetry: () -> Unit, onRecheck: () -> Unit, onOfficialApp: () -> Unit) {
    SectionCard {
        Text(if (pay.freeOrder) "正在恢复 · 0 元订单确认" else "正在恢复 · 待支付订单", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Text(
            "已从胖乖官方订单列表找到这笔待支付订单。这里只对同一订单重新获取支付参数/核验0元金额，不会创建第二笔订单。",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp),
        )
        Spacer(Modifier.height(8.dp))
        when (pay.phase) {
            LaundryPayPhase.CREATING, LaundryPayPhase.PREPAYING, LaundryPayPhase.READY_FOR_SDK, LaundryPayPhase.LAUNCHING, LaundryPayPhase.CONFIRMING -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(17.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(pay.message ?: "正在处理…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
            }
            LaundryPayPhase.SUCCESS -> NoticeBox(pay.message ?: "订单已确认成功。", MaterialTheme.colorScheme.onPrimaryContainer, MaterialTheme.colorScheme.primaryContainer, compact = true)
            LaundryPayPhase.FAILED, LaundryPayPhase.UNKNOWN -> NoticeBox(
                pay.message ?: "订单尚未确认，请勿重复付款。",
                if (pay.phase == LaundryPayPhase.UNKNOWN) MaterialTheme.colorScheme.onErrorContainer else AppWarnColor(),
                if (pay.phase == LaundryPayPhase.UNKNOWN) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant, compact = true,
            )
            LaundryPayPhase.IDLE -> {}
        }
        if (pay.canRetry && pay.phase == LaundryPayPhase.FAILED) {
            Spacer(Modifier.height(10.dp))
            FilledTonalButton(
                onClick = onRetry, shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp), modifier = Modifier.fillMaxWidth().height(44.dp),
                colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
            ) { Text(if (pay.freeOrder) "重试 0 元确认（同一订单）" else "继续支付此订单（不重复下单）", fontSize = 14.sp, fontWeight = FontWeight.Bold) }
        }
        if (pay.phase == LaundryPayPhase.UNKNOWN && pay.orderCreated) {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onRecheck, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(5.dp)); Text("只读核验官方订单状态", fontSize = 13.sp)
            }
        }
        if (!pay.phase.busy) {
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = onOfficialApp, contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp)) { Text("打开胖乖生活官方 App 查看/处理订单 ›", fontSize = 12.sp) }
            if (pay.phase == LaundryPayPhase.SUCCESS) Text("已确认成功，可按左上角返回洗衣房；进行中的洗衣会显示在生活页。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun RecognizedGoodsCard(g: LaundryGoods) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("已识别机器", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                Text(officialPlainText(g.name, 60), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 2.dp))
            }
            Pill("官方机器", MaterialTheme.colorScheme.onPrimaryContainer, MaterialTheme.colorScheme.primaryContainer)
        }
        val org = officialPlainText(g.orgName, 80)
        if (org.isNotBlank()) Text(org, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
        val cat = officialPlainText(g.categoryName, 40)
        if (cat.isNotBlank()) Text("类型：$cat", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
        if (g.serviceTelephone.isNotBlank() && g.serviceTelephone.all { it.isDigit() || it == '-' || it == '+' || it == ' ' }) {
            Text("官方服务电话：${g.serviceTelephone}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
        }
        Text("支付前请再次核对上面的机器名称；本 App 在付款确认前不会解锁或启动设备。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun SkuOptionRow(sku: LaundrySku, selected: Boolean, enabled: Boolean, onSelect: () -> Unit) {
    val name = officialPlainText(sku.name, 40)
    val feature = officialPlainText(sku.feature, 120)
    val price = officialPrice(sku)
    val promo = buildList {
        val discount = sku.discountPrice.trim()
        val vip = sku.vipDiscountPrice.trim()
        if (discount.isNotBlank() && discount != sku.price.trim()) add("优惠价 ${withYuanIfNumber(discount)}")
        if (vip.isNotBlank() && vip != sku.price.trim() && vip != discount) add("会员价 ${withYuanIfNumber(vip)}")
    }.joinToString(" · ")
    Surface(
        onClick = { if (enabled) onSelect() },
        enabled = enabled,
        shape = RoundedCornerShape(20.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        tonalElevation = if (selected) 0.dp else 1.dp,
        shadowElevation = if (selected) 0.dp else 1.dp,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = selected, onClick = { if (enabled) onSelect() }, enabled = enabled)
            Column(Modifier.weight(1f).padding(vertical = 2.dp)) {
                Text(name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface)
                if (feature.isNotBlank() && feature != name) {
                    Text(feature, style = MaterialTheme.typography.bodySmall, color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
                }
                Text(
                    if (selected) "已选择预览（尚未下单）" else if (!enabled) "当前订单处理中，暂不可切换" else "点选仅作预览，确认后才下单",
                    style = MaterialTheme.typography.labelSmall, color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 3.dp),
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(price.ifBlank { "价格以官方为准" }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary)
                if (promo.isNotBlank()) Text(promo, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}

private fun officialPlainText(raw: String, max: Int): String =
    raw.replace(Regex("""<[^>]*>"""), " ").replace("&nbsp;", " ").replace(Regex("""\s+"""), " ").trim().take(max)

private fun withYuanIfNumber(raw: String): String {
    val s = raw.trim()
    return if (Regex("""^\d+(\.\d+)?$""").matches(s)) "¥$s" else s
}

private fun isZeroNumber(raw: String?): Boolean {
    val s = raw?.trim()?.removePrefix("¥")?.removePrefix("￥")?.replace(",", "") ?: return false
    if (!Regex("""^\d+(\.\d+)?$""").matches(s)) return false
    return runCatching { java.math.BigDecimal(s).compareTo(java.math.BigDecimal.ZERO) == 0 }.getOrDefault(false)
}

private fun officialPrice(sku: LaundrySku): String {
    val p = officialPlainText(sku.price, 24)
    if (p.isBlank()) return ""
    val withSymbol = if (p.any { it.isDigit() } && !p.contains("¥") && !p.contains("￥") && !p.contains("元")) "¥$p" else p
    val unit = officialPlainText(sku.unit, 12)
    if (unit.isBlank() || withSymbol.contains(unit)) return withSymbol
    // 学校接口当前 unit 返回纯数字（如 25、35、5），单位含义是分钟；其他文字单位原样展示。
    val unitLabel = if (unit.all { it.isDigit() }) "$unit 分钟" else unit
    return "$withSymbol · 约 $unitLabel"
}

private tailrec fun Context.findActivityOrNull(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivityOrNull()
    else -> null
}

private fun openOfficialLaundry(ctx: Context, installed: Boolean) {
    try {
        if (installed) {
            val launch = ctx.packageManager.getLaunchIntentForPackage(OFFICIAL_LAUNDRY_PACKAGE)
            if (launch != null) {
                ctx.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            }
        }
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(OFFICIAL_LAUNDRY_DOWNLOAD)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        Toast.makeText(ctx, "请在官方 App 内查看并处理订单", Toast.LENGTH_LONG).show()
    } catch (_: Exception) {
        Toast.makeText(ctx, "没有可用的浏览器或官方 App，请手动打开胖乖生活", Toast.LENGTH_LONG).show()
    }
}
