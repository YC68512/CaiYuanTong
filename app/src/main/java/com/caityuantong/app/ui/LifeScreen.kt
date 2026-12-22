package com.caityuantong.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.rememberScrollState
import com.caityuantong.app.ui.theme.Shapes
import com.caityuantong.app.ui.theme.Space
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.caityuantong.app.data.weather.WeatherCode
import com.caityuantong.app.data.weather.WeatherParser
import com.caityuantong.app.data.weather.WeatherTip
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

/** 生活页：天气、一卡通（含官方付款码）、直饮水、洗衣房、快递取件、办事入口，以及底部趣味模块（校园百科 / 校园立体地图）。 */
@Composable
fun LifeScreen(
    weatherVm: WeatherViewModel, expressVm: ExpressViewModel,
    cardVm: CampusCardViewModel = viewModel(),
    waterVm: WaterViewModel = viewModel(),
    laundryVm: LaundryViewModel = viewModel(),
    /** 通知点击传票：每次递增时滚动到洗衣房区域。 */
    openLaundryRequest: Int = 0,
) {
    val wUi by weatherVm.ui.collectAsStateWithLifecycle()
    val eUi by expressVm.ui.collectAsStateWithLifecycle()
    val cUi by cardVm.ui.collectAsStateWithLifecycle()
    val waterUi by waterVm.ui.collectAsStateWithLifecycle()
    val laundryUi by laundryVm.ui.collectAsStateWithLifecycle()
    var showEncyclopedia by rememberSaveable { mutableStateOf(false) }
    var showCampusMap by rememberSaveable { mutableStateOf(false) }
    var showOfficeEntries by rememberSaveable { mutableStateOf(false) }
    var showPayCode by rememberSaveable { mutableStateOf(false) }
    var showCardHistory by rememberSaveable { mutableStateOf(false) }
    var showLaundryScan by rememberSaveable { mutableStateOf(false) }
    var showExpress by rememberSaveable { mutableStateOf(false) }
    var showElectricityWeb by rememberSaveable { mutableStateOf(false) }
    // 滚动位置提升到这里：从百科/地图/办事入口返回时仍停留在生活页底部，不用重新往下滑
    val lifeScroll = rememberScrollState()
    // 通知点击直达洗衣房：记录洗衣房在滚动内容中的偏移，必要时等布局完成后滚动过去。
    var laundryTopPx by remember { mutableStateOf(0f) }
    var pendingLaundryScroll by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun scrollToLaundryIfReady() {
        if (pendingLaundryScroll && laundryTopPx > 0f) {
            pendingLaundryScroll = false
            scope.launch { lifeScroll.animateScrollTo(laundryTopPx.toInt()) }
        }
    }
    LaunchedEffect(openLaundryRequest) {
        if (openLaundryRequest > 0) {
            pendingLaundryScroll = true
            scrollToLaundryIfReady()
        }
    }
    if (showPayCode) {
        CampusCardPayScreen(cardVm, onBack = { showPayCode = false; cardVm.refresh() })
        return
    }
    if (showLaundryScan) {
        LaundryScanScreen(laundryVm, laundryUi, onBack = {
            laundryVm.closeScanScreen()
            showLaundryScan = false
            // 取消/返回后立即刷新一次，待支付与进行中卡片马上反映官方最新状态
            laundryVm.refresh()
        })
        return
    }
    if (showElectricityWeb) {
        CampusElectricityWebScreen(cardVm, onBack = { showElectricityWeb = false; cardVm.refreshElectricity() })
        return
    }
    if (showExpress) {
        ExpressCenterScreen(expressVm, eUi, onBack = { showExpress = false; expressVm.refresh() })
        return
    }
    if (showCardHistory) {
        CampusCardHistoryScreen(cardVm, cUi, onBack = { showCardHistory = false })
        return
    }
    if (showOfficeEntries) {
        OfficeEntriesScreen(onBack = { showOfficeEntries = false })
        return
    }
    if (showEncyclopedia) {
        EncyclopediaScreen(onBack = { showEncyclopedia = false })
        return
    }
    if (showCampusMap) {
        CampusMapScreen(onBack = { showCampusMap = false })
        return
    }
    if (cUi.showWeb) {
        CampusCardWebScreen(cardVm, cUi)
        return
    }
    Column(Modifier.fillMaxWidth().verticalScroll(lifeScroll)) {
        Header(title = "生活")
        // 状态摘要条：三个余额一行看完，不用逐个卡片翻
        WalletStrip(cUi, waterUi, laundryUi)
        WeatherCard(wUi) { weatherVm.refresh() }
        // 高频场景往前放：洗衣房是生活页用得最多的一块（通知点击也定位到这里，锚点逻辑保持不变）
        Box(Modifier.fillMaxWidth().onGloballyPositioned { coords ->
            laundryTopPx = coords.positionInParent().y
            scrollToLaundryIfReady()
        }) {
            LaundryPanel(laundryVm, laundryUi, onOpenScan = { showLaundryScan = true })
        }
        ExpressPanel(eUi, onOpen = { showExpress = true })
        CampusCardPanel(cardVm, cUi, onOpenPay = { showPayCode = true }, onOpenHistory = { showCardHistory = true }, onOpenElectricitySettings = { showElectricityWeb = true })
        WaterPanel(waterVm, waterUi)
        // 低频工具收成宫格，不再和实时状态卡混排
        ToolGrid(
            onOffice = { showOfficeEntries = true },
            onWiki = { showEncyclopedia = true },
            onMap = { showCampusMap = true },
        )
        Spacer(Modifier.height(Space.xxl))
        BottomBarSpacer()
    }
}

/** 校园钱包摘要：一卡通 / 直饮水 / 洗衣余额集中一行；余额为 0 或未读取时弱化，这里只展示、不做任何扣款操作。 */
@Composable
private fun WalletStrip(cardUi: CampusCardUi, waterUi: WaterUi, laundryUi: LaundryUi) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("校园钱包", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("只读 · 以官方为准", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(Space.s))
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            val card = cardUi.summary?.balance
            WalletCell(
                "一卡通",
                if (card != null) "¥" + String.format(Locale.US, "%.2f", card) else "未读取",
                card != null && card <= 0.0,
                Modifier.weight(1f),
            )
            val water = waterUi.balance
            WalletCell(
                "直饮水",
                if (water != null) "¥" + String.format(Locale.US, "%.2f", water) else "未读取",
                water != null && water <= 0.0,
                Modifier.weight(1f),
            )
            val laundry = laundryUi.balance?.takeIf { it.isNotBlank() }
            WalletCell(
                "洗衣",
                if (laundry != null) "¥$laundry" else "未读取",
                laundry != null && laundry.toDoubleOrNull() == 0.0,
                Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun WalletCell(label: String, value: String, muted: Boolean, modifier: Modifier = Modifier) {
    Column(
        modifier.clip(Shapes.tile)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .padding(horizontal = Space.chip, vertical = Space.s),
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(Space.xxs))
        Text(
            value,
            style = MaterialTheme.typography.titleMedium,
            color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f) else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
}

/** 低频工具入口：加新入口时只需要在 [ToolGrid] 的列表里加一行。 */
private data class ToolEntry(val title: String, val subtitle: String, val onClick: () -> Unit)

/** 低频工具宫格：办事入口 / 校园百科 / 立体地图，等宽三列。 */
@Composable
private fun ToolGrid(onOffice: () -> Unit, onWiki: () -> Unit, onMap: () -> Unit) {
    val entries = listOf(
        ToolEntry("办事入口", "官方服务", onOffice),
        ToolEntry("校园百科", "离线速查", onWiki),
        ToolEntry("立体地图", "双校区", onMap),
    )
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Space.page, vertical = Space.s),
        horizontalArrangement = Arrangement.spacedBy(Space.s),
    ) {
        entries.forEach { entry -> ToolTile(entry.title, entry.subtitle, Modifier.weight(1f), entry.onClick) }
    }
}

@Composable
private fun ToolTile(title: String, subtitle: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(Shapes.tile).background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = Space.m, vertical = Space.m),
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1)
        Spacer(Modifier.height(Space.xxs))
        Text(
            subtitle,
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 郑州天气卡片：只做展示和手动刷新；失败保留上次缓存并说明，不编造数据。 */
@Composable
private fun WeatherCard(ui: WeatherUi, onRefresh: () -> Unit) {
    SectionCard {
        val w = ui.weather
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("郑州 · 今日天气", style = MaterialTheme.typography.titleSmall)
                Text(
                    when {
                        w != null -> "当前 ${w.desc}" + if (w.isDay) "" else " · 夜间"
                        ui.loading -> "正在获取天气…"
                        else -> "暂无天气数据"
                    },
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (w != null) Text(w.emoji, fontSize = 38.sp)
            else if (ui.loading) Text("⏳", fontSize = 28.sp)
        }
        if (w != null) {
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text("${Math.round(w.tempC)}°", fontSize = 38.sp, lineHeight = 42.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.padding(bottom = 3.dp)) {
                    if (w.todayMinC != null && w.todayMaxC != null) {
                        Text("今日 ${Math.round(w.todayMinC)}° ~ ${Math.round(w.todayMaxC)}°", style = MaterialTheme.typography.titleMedium)
                    }
                    if (w.rainProb != null) {
                        Text("降水概率 ${w.rainProb}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            val details = listOfNotNull(
                w.feelsLikeC?.let { "体感 ${WeatherParser.tempText(it)}" },
                w.humidity?.let { "湿度 ${it}%" },
                w.windKmh?.let { String.format(Locale.US, "风速 %.1f km/h", it) },
            ).joinToString(" · ")
            if (details.isNotBlank()) Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                shape = Shapes.field,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    WeatherTip.suggest(w),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                )
            }
            val future = w.daily.drop(1).take(3)
            if (future.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                    future.forEachIndexed { index, d ->
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(forecastDayLabel(index, d.date), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(2.dp))
                            Text(WeatherCode.emoji(d.code, true), fontSize = 20.sp)
                            val lo = d.minC?.let { Math.round(it) }
                            val hi = d.maxC?.let { Math.round(it) }
                            Text(
                                if (lo != null && hi != null) "$lo° ~ $hi°" else (lo ?: hi)?.let { "$it°" } ?: "—",
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface,
                            )
                            val desc = WeatherCode.describe(d.code) + if ((d.rainProb ?: 0) >= 30) " · 雨${d.rainProb}%" else ""
                            Text(desc, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                    }
                }
            }
        }
        if (ui.error != null) {
            Spacer(Modifier.height(4.dp))
            NoticeBox(ui.error, MaterialTheme.colorScheme.onSecondaryContainer, MaterialTheme.colorScheme.secondaryContainer, compact = true)
        }
        Spacer(Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            val stamp = if (ui.updatedAt > 0) SimpleDateFormat("HH:mm", Locale.US).format(Date(ui.updatedAt)) else ""
            Text(
                if (ui.updatedAt > 0) "更新于 $stamp" + if (ui.fromCache) " · 缓存" else "" else "",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onRefresh, enabled = !ui.loading,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier.height(32.dp),
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (ui.loading) "获取中…" else if (w == null) "获取天气" else "刷新", fontSize = 12.sp)
            }
        }
    }
}

private fun forecastDayLabel(index: Int, date: String): String = when (index) {
    0 -> "明天"
    1 -> "后天"
    else -> runCatching {
        val d = LocalDate.parse(date)
        listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")[d.dayOfWeek.value - 1]
    }.getOrElse { date.takeLast(5) }
}
