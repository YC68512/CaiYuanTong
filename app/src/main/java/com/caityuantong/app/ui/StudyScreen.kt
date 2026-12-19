package com.caityuantong.app.ui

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.List
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.caityuantong.app.data.jwxt.CreditCategory
import com.caityuantong.app.data.jwxt.GradeItem
import com.caityuantong.app.data.jwxt.JwxtQueries
import com.caityuantong.app.data.jwxt.ExamItem
import com.caityuantong.app.data.adjust.AdjustProposal
import com.caityuantong.app.data.adjust.NoticeParser
import com.caityuantong.app.data.xuexitong.XtItem
import com.caityuantong.app.data.xuexitong.XtNotice
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 学习模块：教务只读查询（成绩、考试安排）。
 * 手势约定同课程页：固定头部 + 内容区；这里只有页内标签的点击，没有横向滑动，不会和底部导航冲突。
 */
@Composable
fun StudyScreen(
    vm: StudyViewModel = viewModel(),
    xtVm: XuexitongViewModel = viewModel(),
    ttVm: TimetableViewModel = viewModel(),
    noticesVm: CampusNoticesViewModel = viewModel(),
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val xtUi by xtVm.ui.collectAsStateWithLifecycle()
    val ttUi by ttVm.ui.collectAsStateWithLifecycle()
    var showNotices by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { noticesVm.ensureLoaded() }
    if (showNotices) {
        CampusNoticesScreen(noticesVm, onBack = { showNotices = false })
        return
    }
    val scrollState = rememberScrollState()
    // 调课通知 → 识别结果 → 编辑器确认，才会写入本机课表调整
    var noticeProposal by remember { mutableStateOf<AdjustProposal?>(null) }
    val ttCourses = ttUi.timetable?.courses.orEmpty()
    val studyWeek: Int? = remember(ttUi.termStartInput, ttUi.timetable?.term?.termStart) {
        val ts = WeekLogic.parseDate(ttUi.termStartInput.ifBlank { ttUi.timetable?.term?.termStart.orEmpty() })
        ts?.let { WeekLogic.weekNumber(it, System.currentTimeMillis()) }?.takeIf { it >= 1 }
    }
    // 学习通面板在最上方：读取完成后不滚动（以前滚到底会把用户带到下面的教务区域）。
    // 只在切换到学习通标签时回到顶部，让用户看到刚读到的结果。
    // 成绩/绩点、考试安排、空闲教室共用同一个登录会话，一次「读取全部」同时取回
    if (ui.showJwxtWeb) {
        JwxtQueryWebScreen(
            title = "查询教务数据", buttonLabel = "读取全部",
            buildFetchJs = { vm.buildJwxtAllJs() },
            busy = ui.parsing, error = ui.jwxtError,
            onResult = { vm.onJwxtAllJson(it) }, onDismissError = { vm.openJwxtWeb() },
            onExit = { vm.closeJwxtWeb() },
            timeoutPolls = 180,
            onSession = { cookie, ua -> vm.adoptJwxtWebSession(cookie, ua) },
        )
        return
    }
    if (ui.showXuexitongWeb) {
        XuexitongWebScreen(vm = xtVm, onExit = { vm.closeXuexitongWeb() })
        return
    }

    Column(Modifier.fillMaxWidth().verticalScroll(scrollState)) {
        Header(title = "学习")
        // 校园公告放最上面：不用穿过整列学习通待办才能看到学校通知
        CampusNoticesEntryCard(noticesVm, onOpen = { showNotices = true })
        // 学习通聚合：打开学习页就能看到待交作业/考试/通知
        XuexitongPanel(vm, xtVm, xtUi, onNoticeAdjust = { n ->
            if (ttCourses.isEmpty()) {
                ttVm.showMessage("还没有本学期课表，请先到「课程」页同步教务课表，再带入调课通知")
            } else {
                val p = NoticeParser.parse(n.title + "\n" + n.content, ttCourses, studyWeek, sourceTitle = n.title)
                if (p != null) noticeProposal = p
                else ttVm.showMessage("这条通知没识别出具体的调课信息，可以到课表页「调课调整」里手动填写")
            }
        })
        // 分区标题与上方保持一致：只用加粗标题，不再加单独的竖条
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("教务查询", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
        }
        // 统一入口：登录一次并点一次，成绩、绩点、考试、空闲教室一起读取
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val status = if (ui.jwxtLastReadAt > 0) {
                "上次读取 " + SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ui.jwxtLastReadAt))
            } else "尚未读取"
            Text(status, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = { vm.openJwxtWeb() }, enabled = !ui.parsing,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                modifier = Modifier.height(38.dp),
            ) {
                Text(
                    // 只有一个刷新入口：平时是「读取全部」，出错时才变成「重试」，不再到处放重复按钮
                    when {
                        ui.parsing -> "读取中…"
                        ui.jwxtError != null -> "重试"
                        ui.jwxtLastReadAt > 0 -> "重新读取全部"
                        else -> "一键读取全部"
                    },
                    fontSize = 13.sp,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)).padding(2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            StudyTab.values().forEach { t ->
                val selected = ui.tab == t
                Box(
                    Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                        .background(if (selected) MaterialTheme.colorScheme.surface else Color.Transparent)
                        .clickable { vm.selectTab(t) }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        t.label,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, fontSize = 12.5.sp,
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        if (ui.jwxtWarnings.isNotEmpty()) {
            Box(Modifier.padding(horizontal = 16.dp)) {
                NoticeBox(
                    "本次读取提示：" + ui.jwxtWarnings.joinToString(" · "),
                    AppWarnColor(), MaterialTheme.colorScheme.surfaceVariant, compact = true,
                )
            }
            Spacer(Modifier.height(4.dp))
        }
        when (ui.tab) {
            StudyTab.GRADES -> GradesPanel(vm, ui)
            StudyTab.EXAMS -> ExamsPanel(vm, ui)
            StudyTab.ROOMS -> EmptyRoomsPanel(vm, ui)
        }
        Spacer(Modifier.height(24.dp))
        BottomBarSpacer()
    }
    noticeProposal?.let { p ->
        AdjustEditorDialog(
            initial = p.toAdjustment(), courses = ttCourses,
            title = "带入课表 · 确认调整", confirmLabel = "应用到课表",
            onDismiss = { noticeProposal = null },
            onConfirm = { adj -> ttVm.addAdjustment(adj); noticeProposal = null },
        )
    }
}

@Composable
private fun XuexitongPanel(vm: StudyViewModel, xtVm: XuexitongViewModel, ui: XuexitongUi, onNoticeAdjust: (XtNotice) -> Unit) {
    SectionCard {
        val notComplete = ui.failedCourses.isNotEmpty() || ui.noticesFailed
        val scopeNote = ui.scopeLabel.ifBlank { "本学期课表相关" }
        var showReadOptions by remember { mutableStateOf(false) }
        val syncText = when {
            ui.loading -> ui.stage.ifBlank { "正在读取…" }
            ui.lastSync > 0 -> "上次读取 " + java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.US).format(java.util.Date(ui.lastSync))
            else -> "还没读取过"
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("学习通", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                // 同步状态压成一枚轻量胶囊：是否读到最新一眼可见，不再铺一整行小字
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    val warnSync = !ui.loading && (notComplete || ui.legacyCache)
                    Box(
                        Modifier.clip(RoundedCornerShape(50))
                            .background(if (warnSync) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            syncText,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (warnSync) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (warnSync && ui.total > 0) {
                        Text("${ui.succeeded}/${ui.total} 门", style = MaterialTheme.typography.labelSmall, color = AppWarnColor())
                    }
                }
            }
            FilledTonalButton(
                onClick = { vm.openXuexitongWeb() }, enabled = !ui.loading,
                shape = RoundedCornerShape(12.dp), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.primary,
                ),
                modifier = Modifier.height(36.dp),
            ) {
                Text(
                    when { ui.items == null -> "登录学习通"; ui.verifyRequired -> "打开网页验证"; else -> "重新读取" },
                    fontSize = 13.sp, fontWeight = FontWeight.Bold,
                )
            }
        }
        // 读取设置默认收起：扫描范围、读取范围说明都属于「偶尔要改」的项，不占首屏
        Spacer(Modifier.height(2.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { showReadOptions = !showReadOptions }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "读取设置 · $scopeNote",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (showReadOptions) "收起 ▴" else "展开 ▾",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
            )
        }
        if (showReadOptions) {
            if (!ui.loading) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("扫描范围", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    XtScope.values().forEach { s ->
                        ScopeChip(s.label, ui.scope == s) { xtVm.setScope(s) }
                    }
                }
            }
            if (ui.lastSync > 0) {
                Text(
                    "上次读取：" + java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.US).format(java.util.Date(ui.lastSync)) +
                        if (ui.legacyCache) " · 缓存较旧，可重新读取" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (ui.legacyCache) AppWarnColor() else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        if (ui.error != null) {
            Spacer(Modifier.height(4.dp))
            NoticeBox(ui.error!!, MaterialTheme.colorScheme.onErrorContainer, MaterialTheme.colorScheme.errorContainer, compact = true)
        }
        if (ui.verifyRequired && !ui.loading) {
            Spacer(Modifier.height(4.dp))
            Text("请先在官方网页完成安全验证，再点「重新读取」。", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (notComplete && !ui.loading && ui.items != null) {
            Spacer(Modifier.height(4.dp))
            val msg = buildString {
                append("只读到 ${ui.succeeded}/${ui.total} 门")
                if (ui.failedCourses.isNotEmpty()) append("，${ui.failedCourses.size} 门未读到")
                if (ui.noticesFailed) append("，通知未读取")
                append("；结果可能不全，稍后再试。")
            }
            // 提示条颜色改由主题提供：深色模式下不再出现浅黄底深棕字这种「亮底压在暗色页面上」的问题
            NoticeBox(msg, AppWarnColor(), MaterialTheme.colorScheme.surfaceVariant, compact = true)
        }
        if (ui.loading) {
            Spacer(Modifier.height(6.dp)); LoadingText(ui.stage.ifBlank { "正在读取学习通（只读）…" })
        }
        val items = ui.items
        if (items != null) {
            var showAllPending by remember { mutableStateOf(false) }
            var showDone by remember { mutableStateOf(false) }
            val now = System.currentTimeMillis()
            // 上方只放仍需处理的：未完成且未过截止时间；已完成或已过期未完成的都归入下方「已完成 / 已结束」
            // 同一条目被重复抓到时不重复铺开：只保留一条并注明原始条数（仅展示层，不改数据）
            val pending = foldDuplicates(items.filter { !it.isEnded(now) }.sortedWith(compareBy({ it.dueAt ?: Long.MAX_VALUE }, { it.title })))
            val done = foldDuplicates(items.filter { it.isEnded(now) }.sortedWith(compareByDescending<XtItem> { it.dueAt ?: Long.MIN_VALUE }.thenByDescending { it.finished }))
            val urgent = pending.count { it.item.dueAt != null && it.item.dueAt - now < 7L * 24 * 3600 * 1000 }
            val overdueEnded = done.count { !it.item.finished && it.item.dueAt != null && it.item.dueAt < now }
            // 整行可点的展开/收起区：比小号文字链更直观，收起时也直接看到待办摘要
            val noticeCount = ui.notices.orEmpty().size
            Spacer(Modifier.height(6.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f))
                    .clickable { xtVm.toggleResultsCollapsed() }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("待办与通知", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    if (ui.resultsCollapsed) {
                        val summary = buildString {
                            append("待完成 ${pending.size} 项")
                            if (urgent > 0) append(" · 7 天内截止 $urgent")
                            if (done.isNotEmpty()) append(" · 已结束 ${done.size}")
                            if (noticeCount > 0) append(" · 通知 $noticeCount 条")
                        }
                        Text(summary, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f), modifier = Modifier.padding(top = 1.dp))
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    if (ui.resultsCollapsed) "展开 ▾" else "收起 ▴",
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary,
                )
            }
            if (!ui.resultsCollapsed) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("待完成（${pending.size}）", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                    if (urgent > 0) Text("7 天内截止 $urgent", style = MaterialTheme.typography.labelSmall, color = AppWarnColor())
                }
                Spacer(Modifier.height(2.dp))
                if (pending.isEmpty()) Text("没有待完成的作业或考试", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                // 首屏只铺最近 3 条临近截止的，其余点开再看：把注意力留给「马上要交的」
                val shownPending = if (showAllPending) pending else pending.take(3)
                for (f in shownPending) XtItemRow(f.item, dupCount = f.duplicates)
                if (pending.size > 3) {
                    TextButton(onClick = { showAllPending = !showAllPending }) {
                        Text(if (showAllPending) "收起" else "展开全部 ${pending.size} 条", fontSize = 13.sp)
                    }
                }
                if (done.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    TextButton(onClick = { showDone = !showDone }) {
                        Text(
                            (if (showDone) "收起" else "展开") + "已完成 / 已结束（${done.size}）" +
                                if (overdueEnded > 0) " · 含过期 $overdueEnded" else "",
                            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    // 展开后显示全部已结束项（含过期未完成的旧作业）；折叠状态不占空间
                    if (showDone) for (f in done) XtItemRow(f.item, muted = true, dupCount = f.duplicates)
                }
                val notices = ui.notices.orEmpty()
                if (notices.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text("通知（${notices.size}）", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    for (n in notices.take(12)) {
                        val noticeText = n.title + "\n" + n.content
                        val adjustCandidate = NoticeParser.looksLikeAdjustment(noticeText)
                        Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                            Text((if (!n.isRead) "● " else "") + n.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            val sub = listOfNotNull(n.sender.takeIf { it.isNotBlank() }, n.time.takeIf { it.isNotBlank() }).joinToString(" · ")
                            if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (n.content.isNotBlank() && adjustCandidate) {
                                Text(n.content.take(140), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            }
                            if (adjustCandidate) {
                                TextButton(
                                    onClick = { onNoticeAdjust(n) },
                                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp),
                                ) { Text("识别到调课相关通知 · 带入课表", fontSize = 12.sp) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 同一门课 + 同一标题 + 同一截止时间的条目视为重复。 */
private data class XtFold(val item: XtItem, val duplicates: Int)

private fun foldDuplicates(list: List<XtItem>): List<XtFold> {
    val index = HashMap<String, Int>()
    val out = ArrayList<XtFold>()
    for (x in list) {
        val key = "${x.kind}|${x.courseName.trim()}|${x.title.trim()}|${x.dueAt ?: x.dueText.trim()}"
        val at = index[key]
        if (at == null) {
            index[key] = out.size
            out.add(XtFold(x, 0))
        } else {
            out[at] = out[at].copy(duplicates = out[at].duplicates + 1)
        }
    }
    return out
}

@Composable
private fun XtItemRow(it: XtItem, muted: Boolean = false, dupCount: Int = 0) {
    val kind = if (it.kind == "exam") "考试" else "作业"
    val now = System.currentTimeMillis()
    val dueColor = when {
        it.dueAt == null -> MaterialTheme.colorScheme.onSurfaceVariant
        it.dueAt < now -> AppDangerColor()
        it.dueAt - now < 3L * 24 * 3600 * 1000 -> AppWarnColor()
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val overdue = it.dueAt != null && it.dueAt < now && !it.finished
    val hours = it.dueAt?.let { (it - now) / 3_600_000L }
    // 倒计时徽章：只对「未结束且 7 天内」的条目显示，久远的不制造焦虑
    val badge = when {
        muted || it.dueAt == null -> null
        overdue || (hours != null && hours <= 0) -> "已过期"
        hours != null && hours < 24 -> "剩 ${maxOf(hours, 1)} 小时"
        hours != null && hours < 24 * 7 -> "剩 ${hours / 24} 天"
        else -> null
    }
    val badgeBg = when {
        overdue -> MaterialTheme.colorScheme.errorContainer
        hours != null && hours < 72 -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val badgeFg = if (overdue) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Text(
                "[$kind] ${it.title}",
                style = MaterialTheme.typography.titleSmall,
                color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (badge != null) {
                Spacer(Modifier.width(6.dp))
                Box(Modifier.clip(RoundedCornerShape(50)).background(badgeBg).padding(horizontal = 6.dp, vertical = 1.dp)) {
                    Text(badge, fontSize = 10.sp, color = badgeFg, fontWeight = FontWeight.Medium, maxLines = 1)
                }
            }
        }
        val duePart = when {
            it.dueText.isNotBlank() -> (if (it.dueAt != null) "截止 ${it.dueText}" else it.dueText) + if (overdue) "（已过期）" else ""
            else -> "未注明截止时间"
        }
        val sub = listOfNotNull(it.courseName.takeIf { it.isNotBlank() }, duePart, it.status.takeIf { it.isNotBlank() }).joinToString(" · ")
        if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.labelSmall, color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else dueColor, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (dupCount > 0) {
            Text(
                "同一条目重复 ${dupCount + 1} 次，已合并显示",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 教务空状态：用主题色单色线条图标代替彩色 Emoji，和整体扁平蓝色系一致。 */
@Composable
private fun StudyEmptyState(icon: ImageVector, title: String, body: String) {
    Column(
        Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier.size(60.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
        }
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun GradesPanel(vm: StudyViewModel, ui: StudyUi) {
    val grades = ui.grades
    SectionCard {
        Text("成绩与绩点", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            ScopeChip("当前学期", ui.gradeScope == "CURRENT") { vm.setGradeScope("CURRENT") }
            ScopeChip("全部学期", ui.gradeScope == "ALL") { vm.setGradeScope("ALL") }
        }
        if (ui.gradesError != null) {
            Spacer(Modifier.height(8.dp))
            NoticeBox(ui.gradesError!!, MaterialTheme.colorScheme.onErrorContainer, MaterialTheme.colorScheme.errorContainer)
        }
        when {
            grades == null -> StudyEmptyState(Icons.Filled.List, "还没有读取成绩", "点「一键读取全部」读取。")
            grades.isEmpty() -> if (ui.gradesClosed) {
                StudyEmptyState(Icons.Filled.DateRange, "当前不在成绩查询开放时间", "学校开放后再点「重新读取全部」。")
            } else {
                StudyEmptyState(Icons.Filled.List, "没有查到成绩记录", "当前范围暂无成绩，可切到「全部学期」查看。")
            }
            else -> {
                Spacer(Modifier.height(8.dp))
                // 汇总：官方绩点来自「学生学业情况查询」；没读到时才用成绩列表加权估算并明确标注
                val officialGpa = ui.gpaOfficial
                val estimatedGpa = JwxtQueries.weightedGpa(grades)
                val credits = JwxtQueries.earnedCredits(grades)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (officialGpa != null) "教务平均绩点" else "估算加权绩点", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text((officialGpa ?: estimatedGpa)?.let { String.format(Locale.US, "%.2f", it) } ?: "—", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("已获学分", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(String.format(Locale.US, "%.1f", credits), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("课程数", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${grades.size}", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    if (officialGpa != null) "绩点来自教务「学生学业情况查询」；摘要学分为当前成绩列表统计。"
                    else "官方绩点未读到，当前为按成绩列表估算。",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                // 官方培养方案学分进度（同一学业情况页）：总体 + 各课程类别
                val ap = ui.academicProgress
                if (ap != null && (ap.overall != null || ap.categories.isNotEmpty() || ap.plannedTotal != null)) {
                    Spacer(Modifier.height(10.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("官方学分进度", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                        ap.overall?.let {
                            Text("${creditText(it.earned)} / ${creditText(it.required)} 学分", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    ap.overall?.let { o ->
                        val ratio = if (o.required > 0.0) (o.earned / o.required).coerceIn(0.0, 1.0) else 0.0
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { ratio.toFloat() },
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        )
                        Spacer(Modifier.height(4.dp))
                        Row {
                            Text("已获得 ${creditText(o.earned)} 学分", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                            Text("未获得 ${creditText(o.missed)} 学分", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    ap.plannedTotal?.let { total ->
                        Spacer(Modifier.height(6.dp))
                        val parts = listOfNotNull(
                            ap.plannedPassed?.let { "通过 $it" }, ap.plannedFailed?.let { "未通过 $it" },
                            ap.plannedInProgress?.let { "在读 $it" }, ap.plannedUnread?.let { "未修 $it" },
                        ).joinToString(" · ")
                        Text("计划内课程 $total 门：$parts", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                        if (ap.outsidePassed != null && ap.outsideFailed != null) {
                            Text("计划外：通过 ${ap.outsidePassed} 门 · 未通过 ${ap.outsideFailed} 门", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (ap.categories.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text("培养类别", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(2.dp))
                        for (cat in ap.categories) CreditCategoryRow(cat)
                    }
                }
            }
        }
    }
    if (grades.isNullOrEmpty()) return

    // 按学期分组列出
    val grouped = grades.groupBy { it.termLabel.ifBlank { "未知学期" } }
    for ((term, list) in grouped) {
        SectionCard {
            Text(term, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(6.dp))
            for (g in list) GradeRow(g)
        }
    }
}

private fun creditText(v: Double): String =
    if (kotlin.math.abs(v - kotlin.math.round(v)) < 0.0001) kotlin.math.round(v).toInt().toString()
    else String.format(Locale.US, "%.1f", v)

@Composable
private fun CreditCategoryRow(cat: CreditCategory) {
    val ratio = if (cat.required > 0.0) (cat.earned / cat.required).coerceIn(0.0, 1.0) else 0.0
    Column(Modifier.fillMaxWidth().padding(top = 7.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(cat.name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
            Text(
                "${creditText(cat.earned)} / ${creditText(cat.required)} 学分",
                style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(Modifier.height(3.dp))
        LinearProgressIndicator(
            progress = { ratio.toFloat() },
            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(50)),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
        )
        val status = when {
            cat.missed <= 0.0001 || cat.earned >= cat.required -> "已完成"
            cat.earned <= 0.0001 -> "未开始 · 待修 ${creditText(cat.missed)} 学分"
            else -> "进行中 · 未获得 ${creditText(cat.missed)} 学分"
        }
        Text(status, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
private fun ScopeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(50))
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 5.dp),
    ) {
        Text(label, fontSize = 12.sp, color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
    }
}

@Composable
private fun GradeRow(g: GradeItem) {
    val gradeNum = g.grade.toDoubleOrNull()
    val gradeColor = when {
        g.grade.contains("不及格") || g.grade == "0" -> AppDangerColor()
        gradeNum != null && gradeNum < 60 -> AppDangerColor()
        else -> MaterialTheme.colorScheme.onSurface
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(g.courseName, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val sub = listOfNotNull(
                g.teacher.takeIf { it.isNotBlank() },
                g.credit.takeIf { it.isNotBlank() }?.let { "$it 学分" },
                g.courseNature.takeIf { it.isNotBlank() },
                g.gradePoint.takeIf { it.isNotBlank() }?.let { "绩点 $it" },
            ).joinToString(" · ")
            if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(10.dp))
        Text(g.grade.ifBlank { "—" }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = gradeColor)
    }
}

@Composable
private fun ExamsPanel(vm: StudyViewModel, ui: StudyUi) {
    val exams = ui.exams
    SectionCard {
        Text("考试安排（当前学期）", style = MaterialTheme.typography.titleMedium)
        if (ui.examsError != null) {
            Spacer(Modifier.height(8.dp))
            NoticeBox(ui.examsError!!, MaterialTheme.colorScheme.onErrorContainer, MaterialTheme.colorScheme.errorContainer)
        }
        when {
            exams == null -> StudyEmptyState(Icons.Filled.DateRange, "还没有读取考试安排", "点「一键读取全部」获取。")
            exams.isEmpty() -> StudyEmptyState(Icons.Filled.DateRange, "本学期暂无考试安排", "学校发布后可重新读取。")
            else -> {
                Spacer(Modifier.height(4.dp))
                for (e in exams) ExamRow(e)
            }
        }
    }
}

@Composable
private fun ExamRow(e: ExamItem) {
    Column(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
        Text(e.courseName, style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(2.dp))
        if (e.examTime.isNotBlank()) Text("时间：${e.examTime}", style = MaterialTheme.typography.bodyMedium)
        val place = listOfNotNull(
            e.campus.takeIf { it.isNotBlank() }, e.place.takeIf { it.isNotBlank() }?.let { "考场 $it" },
            e.seat.takeIf { it.isNotBlank() }?.let { "座位 $it" },
        ).joinToString(" · ")
        if (place.isNotBlank()) Text("地点：$place", style = MaterialTheme.typography.bodyMedium)
        val sub = listOfNotNull(e.examName.takeIf { it.isNotBlank() }, e.teacher.takeIf { it.isNotBlank() }).joinToString(" · ")
        if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
