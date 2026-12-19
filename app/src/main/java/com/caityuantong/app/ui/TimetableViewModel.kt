package com.caityuantong.app.ui

import android.app.Application
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.caityuantong.app.core.AppLog
import com.caityuantong.app.core.SecureSessionStore
import com.caityuantong.app.data.AccountPrefs
import com.caityuantong.app.data.Course
import com.caityuantong.app.data.CourseEditLogic
import com.caityuantong.app.data.TermInfo
import com.caityuantong.app.data.TermPrefs
import com.caityuantong.app.data.Timetable
import com.caityuantong.app.data.TimetableStore
import com.caityuantong.app.data.adjust.AdjustmentStore
import com.caityuantong.app.data.adjust.ScheduleAdjustment
import com.caityuantong.app.data.jwxt.JwxtClient
import com.caityuantong.app.data.jwxt.JwxtException
import com.caityuantong.app.data.jwxt.TermSpec
import com.caityuantong.app.reminder.ClassReminderScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 课表页面状态。 */
data class TimetableUi(
    val loaded: Boolean = false,        // 是否已从本地盘读过
    val timetable: Timetable? = null,   // null = 还没同步过
    val syncing: Boolean = false,       // 正在用网页会话取课表
    val error: String? = null,          // 最近一次同步失败原因（人话）
    val errorKind: SyncErrorKind? = null,
    val showWebLogin: Boolean = false,  // 是否显示内置教务登录网页
    val termStartInput: String = "",
    val infoMessage: String? = null,    // 一次性提示
    val loginHint: String? = null,      // 登录网页上的状态提示
)

enum class SyncErrorKind { NEED_LOGIN, NETWORK, PROTOCOL, SESSION_EXPIRED, OTHER }

/**
 * 课表数据流（当前主路径）：
 *   用户点「登录教务并同步」→ App 内嵌教务官方登录页（WebView）→ 用户在网页里自己登录
 *   → 检测到已离开登录页 → 取 WebView 的 Cookie（JSESSIONID 等）
 *   → 用同一 Cookie 以 HTTPS 请求教务课表接口 → 解析入库。
 * App 不接触、不保存教务密码。
 */
class TimetableViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx = app.applicationContext
    private val store = TimetableStore(ctx)
    private val adjStore = AdjustmentStore(ctx)
    private val prefs get() = ctx.getSharedPreferences("cy_ui_v1", android.content.Context.MODE_PRIVATE)

    private val _ui = MutableStateFlow(TimetableUi())
    val ui: StateFlow<TimetableUi> = _ui

    /** 当前查看学期的本地课表调整（来自学习通通知或手动粘贴，只存在本机，不改教务数据）。 */
    private val _adjustments = MutableStateFlow<List<ScheduleAdjustment>>(emptyList())
    val adjustments: StateFlow<List<ScheduleAdjustment>> = _adjustments
    private val _selectedWeek = MutableStateFlow(1)
    val selectedWeek: StateFlow<Int> = _selectedWeek
    private val _showWeekend = MutableStateFlow(true)
    val showWeekend: StateFlow<Boolean> = _showWeekend
    private val _hideEvening = MutableStateFlow(false)
    val hideEvening: StateFlow<Boolean> = _hideEvening

    private val main = Handler(Looper.getMainLooper())

    /** 已保存的学期列表（用于学期切换）。 */
    private val _terms = MutableStateFlow<List<Pair<Int, Int>>>(emptyList())
    val terms: StateFlow<List<Pair<Int, Int>>> = _terms

    /** 正在查看/同步的学期；null 表示用“当前学期”（按日期推断）。 */
    private val _viewingTerm = MutableStateFlow<Pair<Int, Int>?>(null)
    val viewingTerm: StateFlow<Pair<Int, Int>?> = _viewingTerm

    init {
        _showWeekend.value = prefs.getBoolean("showWeekend", true)
        _hideEvening.value = prefs.getBoolean("hideEvening", false)
        val cur = store.currentTerm()
        val saved = cur?.let { store.load(it.first, it.second) }
        val ts = saved?.term?.termStart?.ifBlank { null } ?: TermPrefs.getStart(ctx)
        _ui.value = _ui.value.copy(loaded = true, timetable = saved, termStartInput = ts)
        _terms.value = store.terms()
        if (saved != null) {
            _viewingTerm.value = saved.term.xnm to saved.term.term
            _adjustments.value = adjStore.load(saved.term.xnm, saved.term.term)
            if (ts.isBlank()) applyCalendarDefault(saved)   // 老数据没开学日期：用内置校历补上
            computeCurrentWeek(_ui.value.termStartInput)?.let { _selectedWeek.value = it.coerceAtLeast(1) } ?: run { _selectedWeek.value = 1 }
            AppLog.i("已加载本地课表：${saved.courses.size} 条课程, 学期=${saved.term.xnm}-${saved.term.term}, updatedAt=${saved.updatedAt}")
        }
    }

    /** 切换到已保存的另一个学期；若该学期还没保存过，则清空显示并提示去同步。 */
    fun switchTerm(xnm: Int, term: Int) {
        val t = store.load(xnm, term)
        if (t == null) {
            _ui.update { it.copy(infoMessage = "还没有 $xnm-$xnm+${term} 的课表，点「重新同步」选择该学期后再读取") }
            return
        }
        store.select(xnm, term)
        ClassReminderScheduler.rescheduleIfEnabled(ctx)
        _viewingTerm.value = xnm to term
        _adjustments.value = adjStore.load(xnm, term)
        _ui.update { it.copy(timetable = t, termStartInput = t.term.termStart.ifBlank { TermPrefs.knownTermStart(xnm, term) }) }
        computeCurrentWeek(_ui.value.termStartInput)?.let { _selectedWeek.value = it.coerceAtLeast(1) }
        AppLog.i("切换到学期 $xnm-$term：${t.courses.size} 条课程")
    }

    /** 学期显示名，如 2026-2027 第 1 学期。 */
    fun termLabel(xnm: Int, term: Int): String = when (term) { 1 -> "$xnm-${xnm + 1} 第 1 学期"; 2 -> "$xnm-${xnm + 1} 第 2 学期"; 3 -> "$xnm-${xnm + 1} 第 3 学期"; else -> "$xnm-$term" }

    /**
     * 若课表里还没有开学日期，用内置校历的默认值补上（并保存），让「当前第几周」立即可用。
     * 返回是否补了。
     */
    private fun applyCalendarDefault(t: Timetable): Boolean {
        if (t.term.termStart.isNotBlank() || _ui.value.termStartInput.isNotBlank()) return false
        val guess = TermPrefs.knownTermStart(t.term.xnm, t.term.term)
        if (guess.isBlank()) return false
        TermPrefs.setStart(ctx, guess)
        val updated = t.copy(term = t.term.copy(termStart = guess))
        store.save(updated)
        ClassReminderScheduler.rescheduleIfEnabled(ctx)
        _ui.update { it.copy(timetable = updated, termStartInput = guess, infoMessage = "已按学校校历设置第 1 周周一为 $guess（可在课程页修改）") }
        AppLog.i("开学日期为空：按内置校历填入 $guess（学期 ${t.term.xnm}-${t.term.xnm + 1} 第 ${t.term.term} 学期）")
        computeCurrentWeek(guess)?.let { if (it >= 1) _selectedWeek.value = it }
        return true
    }

    fun setShowWeekend(v: Boolean) { _showWeekend.value = v; prefs.edit().putBoolean("showWeekend", v).apply() }
    fun setHideEvening(v: Boolean) { _hideEvening.value = v; prefs.edit().putBoolean("hideEvening", v).apply() }
    fun selectWeek(w: Int) { _selectedWeek.value = w.coerceAtLeast(1) }

    fun openWebLogin() = _ui.update { it.copy(showWebLogin = true, loginHint = null, error = null, errorKind = null) }
    fun closeWebLogin() = _ui.update { it.copy(showWebLogin = false, loginHint = null) }
    fun setLoginHint(msg: String?) = _ui.update { it.copy(loginHint = msg) }
    fun updateTermStart(v: String) = _ui.update { it.copy(termStartInput = v) }
    fun consumeInfo() = _ui.update { it.copy(infoMessage = null) }
    fun dismissError() = _ui.update { it.copy(error = null, errorKind = null) }

    /** 当前周次：根据开学日期算；没有就 null。 */
    fun computeCurrentWeek(termStart: String): Int? {
        val ts = WeekLogic.parseDate(termStart) ?: return null
        return WeekLogic.weekNumber(ts, System.currentTimeMillis())
    }

    fun saveTermStart() {
        val s = _ui.value.termStartInput.trim()
        val ts = WeekLogic.parseDate(s)
        if (ts == null) {
            _ui.update { it.copy(infoMessage = "开学日期格式不对，请写成 2026-09-01 这样") }
            return
        }
        TermPrefs.setStart(ctx, s)
        val t = _ui.value.timetable
        if (t != null) {
            val updated = t.copy(term = t.term.copy(termStart = s))
            store.save(updated); ClassReminderScheduler.rescheduleIfEnabled(ctx); _ui.update { it.copy(timetable = updated, infoMessage = "开学日期已保存") }
        } else _ui.update { it.copy(infoMessage = "开学日期已保存") }
        computeCurrentWeek(s)?.let { if (it >= 1) _selectedWeek.value = it }
    }

    /**
     * 由内置登录网页在检测到“已登录”后调用。
     * @param cookieHeader WebView 中该教务域名的 Cookie 串（JSESSIONID 等）
     * @param userAgent    WebView 当前的 User-Agent，后续接口沿用同一个，避免会话绑定 UA 导致失效
     */
    fun onWebLoginDetected(cookieHeader: String, userAgent: String) {
        if (_ui.value.syncing) return
        if (cookieHeader.isBlank() || !cookieHeader.contains("JSESSIONID")) {
            _ui.update { it.copy(loginHint = "网页已跳转，但还没拿到教务会话 Cookie，请稍等或再点一次登录") }
            return
        }
        AppLog.i("手动读取课表：用网页会话取课表（Cookie 名：${cookieHeader.split(";").mapNotNull { it.substringBefore("=").trim().ifBlank { null } }.joinToString(",")}）")
        runCatching { SecureSessionStore(ctx).saveJwxtWebSession(cookieHeader, userAgent) }
        _ui.update { it.copy(syncing = true, loginHint = "正在读取课表…", error = null, errorKind = null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { doSyncWithCookies(cookieHeader, userAgent) }
            _ui.update { cur ->
                when (result) {
                    is SyncOutcome.Success -> cur.copy(
                        syncing = false, timetable = result.timetable, error = null, errorKind = null,
                        showWebLogin = false, loginHint = null, infoMessage = "课表已更新（${result.timetable.courses.size} 条）",
                    )
                    is SyncOutcome.Fail -> cur.copy(syncing = false, error = result.message, errorKind = result.kind, loginHint = null)
                }
            }
        }
    }

    /**
     * 网页探针在当前页面上下文（带登录会话）拿到了课表 JSON 时调用。
     * 解析逻辑与 OkHttp 路径共用 JwxtClient.parseRawSchedule。
     */
    fun onScheduleJsonFromPage(jsonText: String, requestedTerm: TermSpec? = null) {
        if (_ui.value.syncing) return
        val term = requestedTerm ?: _pendingTerm ?: TermPrefs.guess(ctx)
        viewModelScope.launch {
            val ok = withContext(Dispatchers.Default) {
                try {
                    val root = org.json.JSONObject(jsonText)
                    if (!root.has("kbList")) return@withContext false
                    val xsxx = root.optJSONObject("xsxx")
                    val raw = JwxtClient.parseRawSchedule(jsonText)
                    val prev = _ui.value.timetable
                    val termStart = _ui.value.termStartInput.trim().ifBlank { prev?.term?.termStart ?: "" }
                        .ifBlank { TermPrefs.knownTermStart(term.xnm, term.term) }
                    val studentId = xsxx?.optString("XH")?.trim().orEmpty().ifBlank { prev?.studentId ?: "" }
                    val official = raw.map { Course(it.name, it.teacher, it.place, it.dayOfWeek, it.startPeriod, it.endPeriod, it.weeks, it.weeksText, it.className) }
                    val existing = store.load(term.xnm, term.term) ?: prev?.takeIf { it.term.xnm == term.xnm && it.term.term == term.term }
                    val merged = CourseEditLogic.mergeOnSync(official, existing)
                    val tt = Timetable(
                        courses = merged,
                        term = TermInfo(term.xnm, term.term, termStart),
                        studentName = xsxx?.optString("XM")?.trim().orEmpty(),
                        updatedAt = System.currentTimeMillis(),
                        studentId = studentId,
                        deletedKeys = existing?.deletedKeys.orEmpty(),
                        officialCourses = official,
                    )
                    store.save(tt)
                    main.post { ClassReminderScheduler.rescheduleIfEnabled(ctx) }
                    _terms.value = store.terms()
                    _viewingTerm.value = term.xnm to term.term
                    _adjustments.value = adjStore.load(term.xnm, term.term)
                    if (studentId.isNotBlank()) AccountPrefs.setStudentId(ctx, studentId)
                    if (termStart.isNotBlank()) { TermPrefs.setStart(ctx, termStart); TermPrefs.setXnm(ctx, term.xnm); TermPrefs.setTerm(ctx, term.term) }
                    computeCurrentWeek(termStart)?.let { main.post { _selectedWeek.value = it.coerceAtLeast(1) } }
                    AppLog.i("网页探针课表解析成功：课程块=${tt.courses.size}，学生=${tt.studentName.ifBlank { "(未返回)" }}，学号尾号=${studentId.takeLast(2)}，开学日期=${termStart.ifBlank { "未设置" }}")
                    _ui.update { it.copy(syncing = false, timetable = tt, error = null, errorKind = null, showWebLogin = false, loginHint = null,
                        termStartInput = termStart.ifBlank { it.termStartInput },
                        infoMessage = "课表已更新（${tt.courses.size} 条）") }
                    true
                } catch (e: Exception) {
                    AppLog.e("解析网页探针课表 JSON 失败", e)
                    false
                }
            }
            if (!ok) AppLog.w("网页探针返回的 JSON 不含 kbList 或解析失败，继续尝试其它方式")
        }
    }

    private sealed class SyncOutcome {
        data class Success(val timetable: Timetable) : SyncOutcome()
        data class Fail(val message: String, val kind: SyncErrorKind) : SyncOutcome()
    }

    private fun doSyncWithCookies(cookieHeader: String, userAgent: String): SyncOutcome {
        val client = JwxtClient()
        try {
            client.useWebViewCookies(cookieHeader, userAgent)
        } catch (e: Exception) {
            AppLog.e("用网页会话建立客户端失败", e)
            return SyncOutcome.Fail("用网页会话建立客户端失败：${e.message}", SyncErrorKind.OTHER)
        }
        val term = TermPrefs.guess(ctx)
        AppLog.i("请求课表 xnm=${term.xnm} term=${term.term}")
        val fetched = try {
            client.fetchSchedule("", term)
        } catch (e: JwxtException.SessionExpired) {
            AppLog.w("课表请求：会话未被教务认可：${e.message}")
            return SyncOutcome.Fail("教务说：${e.message ?: "会话无效"}。请重新点「登录教务并同步」，在内置网页里重新登录一次。", SyncErrorKind.SESSION_EXPIRED)
        } catch (e: JwxtException.Network) {
            AppLog.e("课表请求网络错误", e)
            return SyncOutcome.Fail(e.message ?: "网络错误", SyncErrorKind.NETWORK)
        } catch (e: Exception) {
            AppLog.e("课表请求异常", e)
            return SyncOutcome.Fail("课表获取失败：${e.javaClass.simpleName}: ${e.message}", SyncErrorKind.OTHER)
        }
        val courses = fetched.courses
        AppLog.i("教务返回课表课程块数=${courses.size}")
        val termStartFromServer = try { client.fetchTermStart(term) } catch (_: Exception) { "" }
        if (termStartFromServer.isNotEmpty()) AppLog.i("从教务解析到开学日期=$termStartFromServer") else AppLog.i("未能从教务自动解析开学日期，使用本地设置")

        val prev = _ui.value.timetable
        val termStart = termStartFromServer.ifBlank { _ui.value.termStartInput.trim().ifBlank { prev?.term?.termStart ?: "" } }
            .ifBlank { TermPrefs.knownTermStart(term.xnm, term.term) }
        val studentId = fetched.studentId.ifBlank { prev?.studentId ?: "" }
        val official = courses.map { Course(it.name, it.teacher, it.place, it.dayOfWeek, it.startPeriod, it.endPeriod, it.weeks, it.weeksText, it.className) }
        val existing = store.load(term.xnm, term.term) ?: prev?.takeIf { it.term.xnm == term.xnm && it.term.term == term.term }
        val merged = CourseEditLogic.mergeOnSync(official, existing)
        val tt = Timetable(
            courses = merged,
            term = TermInfo(term.xnm, term.term, termStart),
            studentName = fetched.studentName,
            updatedAt = System.currentTimeMillis(),
            studentId = studentId,
            deletedKeys = existing?.deletedKeys.orEmpty(),
            officialCourses = official,
        )
        store.save(tt)
        main.post { _adjustments.value = adjStore.load(term.xnm, term.term); ClassReminderScheduler.rescheduleIfEnabled(ctx) }
        if (termStart.isNotBlank()) TermPrefs.setStart(ctx, termStart)
        TermPrefs.setXnm(ctx, term.xnm); TermPrefs.setTerm(ctx, term.term)
        if (studentId.isNotBlank()) AccountPrefs.setStudentId(ctx, studentId)
        computeCurrentWeek(termStart)?.let { main.post { _selectedWeek.value = it.coerceAtLeast(1) } }
        AppLog.i("课表同步完成：保存 ${tt.courses.size} 条课程，开学日期=${termStart.ifBlank { "未设置" }}")
        return SyncOutcome.Success(tt)
    }

    // ---------------- 手动课表编辑（只写本机，不改教务） ----------------

    /** 没有课表时也允许手动新建：按当前推断学期创建一份空课表，后续同步会与手动课程合并。 */
    private fun ensureTimetableForManual(): Timetable {
        _ui.value.timetable?.let { return it }
        val term = TermPrefs.guess(ctx)
        val termStart = _ui.value.termStartInput.trim().ifBlank { TermPrefs.knownTermStart(term.xnm, term.term) }
        val t = Timetable(
            courses = emptyList(), term = TermInfo(term.xnm, term.term, termStart),
            studentName = "", updatedAt = System.currentTimeMillis(), studentId = AccountPrefs.getStudentId(ctx),
        )
        store.save(t)
        _terms.value = store.terms()
        _viewingTerm.value = term.xnm to term.term
        _adjustments.value = adjStore.load(term.xnm, term.term)
        _ui.update { it.copy(timetable = t, termStartInput = termStart, error = null, errorKind = null) }
        AppLog.i("课表手动编辑：创建本机空课表，学期=${term.xnm}-${term.term}")
        return t
    }

    fun addManualCourse(draft: Course): Boolean {
        val err = CourseEditLogic.validate(draft)
        if (err != null) { _ui.update { it.copy(infoMessage = err) }; return false }
        val base = ensureTimetableForManual()
        val updated = CourseEditLogic.add(base, draft)
        store.save(updated)
        ClassReminderScheduler.rescheduleIfEnabled(ctx)
        _ui.update { it.copy(timetable = updated, infoMessage = "已手动添加课程：${draft.name}（仅本机，不改教务）") }
        AppLog.i("课表手动编辑：新增手动课程，当前共 ${updated.courses.size} 门（仅本机）")
        return true
    }

    fun updateCourse(edited: Course): Boolean {
        val err = CourseEditLogic.validate(edited)
        if (err != null) { _ui.update { it.copy(infoMessage = err) }; return false }
        val base = _ui.value.timetable ?: return false
        val updated = CourseEditLogic.update(base, edited)
        store.save(updated)
        ClassReminderScheduler.rescheduleIfEnabled(ctx)
        _ui.update { it.copy(timetable = updated, infoMessage = "课程修改已保存（仅本机，不改教务）") }
        AppLog.i("课表手动编辑：修改课程，当前共 ${updated.courses.size} 门（仅本机）")
        return true
    }

    fun deleteCourse(localId: String): Boolean {
        val base = _ui.value.timetable ?: return false
        val target = base.courses.firstOrNull { it.localId == localId } ?: return false
        val updated = CourseEditLogic.delete(base, localId)
        store.save(updated)
        ClassReminderScheduler.rescheduleIfEnabled(ctx)
        _ui.update { it.copy(timetable = updated, infoMessage = "已从本机课表删除：${target.name}（不改教务）") }
        AppLog.i("课表手动编辑：删除${if (target.manual) "手动" else "教务"}课程，当前共 ${updated.courses.size} 门，已隐藏教务项=${updated.deletedKeys.size}（仅本机）")
        return true
    }

    /** 单门恢复为最近一次同步的教务原始版本（需有教务原始快照）。 */
    fun restoreOfficialCourse(key: String): Boolean {
        val base = _ui.value.timetable ?: return false
        val updated = CourseEditLogic.restoreOfficialCourse(base, key)
        if (updated == base) {
            _ui.update { it.copy(infoMessage = "还没有这门课的教务原始数据，请先重新同步一次教务课表") }
            return false
        }
        store.save(updated)
        ClassReminderScheduler.rescheduleIfEnabled(ctx)
        _ui.update { it.copy(timetable = updated, infoMessage = "已恢复为教务原始课程") }
        AppLog.i("课表手动编辑：单门恢复教务原始，当前共 ${updated.courses.size} 门，已隐藏教务项=${updated.deletedKeys.size}")
        return true
    }

    /** 全部恢复教务默认：清除手动新增/修改/隐藏，回到最近一次同步的原始课表。 */
    fun restoreAllOfficialCourses(): Boolean {
        val base = _ui.value.timetable ?: return false
        if (base.officialCourses.isEmpty()) {
            _ui.update { it.copy(infoMessage = "本机还没有保存教务原始课表，请先重新同步一次教务课表") }
            return false
        }
        val updated = CourseEditLogic.restoreAllOfficial(base)
        store.save(updated)
        ClassReminderScheduler.rescheduleIfEnabled(ctx)
        _ui.update { it.copy(timetable = updated, infoMessage = "已恢复教务默认课表，手动修改已清除") }
        AppLog.i("课表手动编辑：全部恢复教务默认，当前共 ${updated.courses.size} 门")
        return true
    }

    // ---------------- 本地课表调整（只读教务数据之上的“本机叠加层”） ----------------

    private fun adjTerm(): Pair<Int, Int>? = _ui.value.timetable?.term?.let { it.xnm to it.term }?.takeIf { it.first > 0 && it.second > 0 }

    private fun saveAdjustments(term: Pair<Int, Int>, list: List<ScheduleAdjustment>) {
        adjStore.save(term.first, term.second, list)
        _adjustments.value = list
        ClassReminderScheduler.rescheduleIfEnabled(ctx)
    }

    /** 新增一条调整（来自通知识别或手动粘贴）。 */
    fun addAdjustment(a: ScheduleAdjustment) {
        val term = adjTerm()
        if (term == null) { _ui.update { it.copy(infoMessage = "还没有课表，请先登录教务同步课表") }; return }
        val item = if (a.createdAt > 0) a else a.copy(createdAt = System.currentTimeMillis())
        saveAdjustments(term, _adjustments.value.filter { it.id != item.id } + item)
        AppLog.i("课表调整：新增 ${item.kind} ${item.courseName}（仅本机）")
        _ui.update { it.copy(infoMessage = "已带入课表：${item.describe()}（可点「调整」查看或撤销）") }
    }

    /** 修改一条已有调整（保留原 id 和创建时间）。 */
    fun updateAdjustment(a: ScheduleAdjustment) {
        val term = adjTerm() ?: return
        val list = _adjustments.value.map { if (it.id == a.id) a else it }
        saveAdjustments(term, list)
        _ui.update { it.copy(infoMessage = "调整已更新：${a.describe()}") }
    }

    fun setAdjustmentEnabled(id: String, enabled: Boolean) {
        val term = adjTerm() ?: return
        val list = _adjustments.value.map { if (it.id == id) it.copy(enabled = enabled) else it }
        saveAdjustments(term, list)
    }

    fun removeAdjustment(id: String) {
        val term = adjTerm() ?: return
        val target = _adjustments.value.firstOrNull { it.id == id }
        val list = _adjustments.value.filter { it.id != id }
        saveAdjustments(term, list)
        _ui.update { it.copy(infoMessage = target?.let { "已撤销调整：${it.describe()}" } ?: "已撤销调整") }
        AppLog.i("课表调整：撤销一条本地调整")
    }

    /** 在任意页面弹一条一次性提示（走全局 Snackbar）。 */
    fun showMessage(msg: String) = _ui.update { it.copy(infoMessage = msg) }

    /** 清空本地缓存（不影响账号设置）。 */
    fun clearTimetable() {
        store.clearAll()
        adjStore.clearAll()
        _adjustments.value = emptyList()
        ClassReminderScheduler.rescheduleIfEnabled(ctx)
        _terms.value = emptyList()
        _viewingTerm.value = null
        _ui.update { it.copy(timetable = null, infoMessage = "本地课表已清空") }
    }

    /** 本次“读取课表”要请求的学期（由网页登录页在点按钮时设置）；null 表示当前学期。 */
    @Volatile
    var _pendingTerm: TermSpec? = null
}

private fun <T> MutableStateFlow<T>.update(fn: (T) -> T) { value = fn(value) }
