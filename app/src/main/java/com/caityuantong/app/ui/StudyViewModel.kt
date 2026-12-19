package com.caityuantong.app.ui

import android.app.Application
import android.webkit.CookieManager
import android.webkit.WebSettings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.caityuantong.app.core.AppLog
import com.caityuantong.app.core.SecureSessionStore
import com.caityuantong.app.data.TermPrefs
import com.caityuantong.app.data.TimetableStore
import com.caityuantong.app.data.jwxt.AcademicProgress
import com.caityuantong.app.data.jwxt.CreditCategory
import com.caityuantong.app.data.jwxt.ExamItem
import com.caityuantong.app.data.jwxt.GradeItem
import com.caityuantong.app.data.jwxt.JwxtAllFetchScript
import com.caityuantong.app.data.jwxt.JwxtClient
import com.caityuantong.app.data.jwxt.JwxtException
import com.caityuantong.app.data.jwxt.JwxtQueries
import com.caityuantong.app.data.jwxt.JwxtRoomsStore
import com.caityuantong.app.data.jwxt.RoomItem
import com.caityuantong.app.data.jwxt.RoomQuery
import com.caityuantong.app.data.jwxt.SavedRooms
import com.caityuantong.app.data.jwxt.TermSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 学习页的页内标签：成绩、考试、空闲教室。 */
enum class StudyTab(val label: String) { GRADES("成绩"), EXAMS("考试安排"), ROOMS("空闲教室") }

data class StudyUi(
    val tab: StudyTab = StudyTab.GRADES,
    /** 查询的学期：null 表示“全部”（成绩常用）；考试固定查当前学期。 */
    val grades: List<GradeItem>? = null,       // null = 还没查过
    val exams: List<ExamItem>? = null,
    val gradesError: String? = null,
    val examsError: String? = null,
    val showGradesWeb: Boolean = false,
    val showExamsWeb: Boolean = false,
    val parsing: Boolean = false,
    val info: String? = null,
    /** 成绩页可切换学年：默认查当前学期；"ALL" 查全部。 */
    val gradeScope: String = "CURRENT",
    /** 上一次成绩查询被学校的时间限制挡住（不是故障）。 */
    val gradesClosed: Boolean = false,
    /** 是否显示学习通网页（登录/探测）。 */
    val showXuexitongWeb: Boolean = false,
    // ---------------- 教务 · 空闲教室（只读） ----------------
    val roomsQuery: RoomQuery = RoomQuery(),
    val rooms: List<RoomItem>? = null,        // null = 还没查过
    /** 教务报告的总条数（分页没读全时用于提示）。 */
    val roomsTotal: Int? = null,
    val roomsError: String? = null,
    val showRoomsWeb: Boolean = false,
    val roomsQueriedAt: Long = 0L,
    /** 空闲教室结果区域是否已收起（只影响显示）。 */
    val roomsCollapsed: Boolean = false,
    /** 正在用已保存的教务会话自动刷新空闲教室（不打开网页）。 */
    val roomsRefreshing: Boolean = false,
    // ---------------- 教务 · 一次读取全部（成绩+绩点、考试、空闲教室） ----------------
    /** 当前学期成绩缓存（切换「当前学期/全部学期」不必重新登录）。 */
    val gradesCurrent: List<GradeItem>? = null,
    /** 全部学期成绩缓存。 */
    val gradesAll: List<GradeItem>? = null,
    val gradesCurrentClosed: Boolean = false,
    val gradesAllClosed: Boolean = false,
    /** 来自「学生学业情况查询」的官方平均学分绩点；null 表示还没读到（不用估算值冒充）。 */
    val gpaOfficial: Double? = null,
    /** 来自同一官方页面的学分进度、计划课程统计与培养类别。 */
    val academicProgress: AcademicProgress? = null,
    val showJwxtWeb: Boolean = false,
    val jwxtError: String? = null,
    /** 本次统一读取中个别模块未读到时的简短提示。 */
    val jwxtWarnings: List<String> = emptyList(),
    val jwxtLastReadAt: Long = 0L,
)

class StudyViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx = app.applicationContext
    private val secureStore = SecureSessionStore(ctx)
    private val roomsStore = JwxtRoomsStore(ctx)
    private var roomsAutoJob: Job? = null
    private val _ui = MutableStateFlow(StudyUi())
    val ui: StateFlow<StudyUi> = _ui

    init {
        // 空闲教室默认条件：当前教学周、今天、上午第 1-4 节（可在页面上改）
        _ui.value = _ui.value.copy(roomsQuery = defaultRoomQuery())
        // 恢复上次空闲教室结果与条件，打开页面先用缓存展示，过期或条件变化时再自动刷新。
        val saved = roomsStore.load()
        if (saved != null) {
            val parsed = runCatching { JwxtQueries.parseRooms(saved.itemsJson) }.getOrNull()
            if (parsed != null) {
                _ui.value = _ui.value.copy(
                    roomsQuery = saved.query, rooms = parsed, roomsTotal = saved.total ?: parsed.size,
                    roomsQueriedAt = saved.queriedAt,
                )
            }
        }
        // 若此前已在官方 WebView 登录过教务，抓取已有域名 Cookie 供空闲教室自动刷新复用。
        if (secureStore.loadJwxtWebSession() == null) {
            runCatching {
                val cm = CookieManager.getInstance()
                try { cm.flush() } catch (_: Exception) { }
                val cookie = cm.getCookie("https://xk.huel.edu.cn").orEmpty()
                if (cookie.contains("JSESSIONID")) {
                    secureStore.saveJwxtWebSession(cookie, WebSettings.getDefaultUserAgent(ctx))
                }
            }
        }
    }

    /** 保存教务网页会话（JSESSIONID），供空闲教室自动刷新使用；不保存密码。 */
    fun adoptJwxtWebSession(cookieHeader: String, userAgent: String) {
        if (cookieHeader.isBlank() || !cookieHeader.contains("JSESSIONID")) return
        secureStore.saveJwxtWebSession(cookieHeader, userAgent)
        AppLog.i("教务空闲教室：已加密保存网页会话供自动刷新")
    }

    /** 自动刷新空闲教室的最小间隔：30 分钟。进入页面/回到前台超过这个时间就刷新。 */
    private val roomsStaleMs = 30L * 60 * 1000

    /** 用户进入空闲教室标签或回到该页面时调用：有缓存且未过期则只展示缓存；已登录过教务则后台刷新。 */
    fun autoRefreshRoomsIfNeeded() {
        val cur = _ui.value
        if (cur.tab != StudyTab.ROOMS && cur.rooms == null) return
        if (secureStore.loadJwxtWebSession() == null) return
        if (cur.rooms != null && cur.roomsQueriedAt > 0 && System.currentTimeMillis() - cur.roomsQueriedAt < roomsStaleMs) return
        scheduleRoomsAutoRefresh(0)
    }

    /** 条件变化后自动刷新（约 600ms 防抖，避免连续点加减号时反复请求）。 */
    private fun scheduleRoomsAutoRefresh(delayMs: Long) {
        val session = secureStore.loadJwxtWebSession() ?: return
        roomsAutoJob?.cancel()
        roomsAutoJob = viewModelScope.launch {
            if (delayMs > 0) delay(delayMs)
            if (_ui.value.parsing || _ui.value.roomsRefreshing) return@launch
            val q = _ui.value.roomsQuery
            val term = TermPrefs.guess(ctx)
            _ui.update { it.copy(roomsRefreshing = true, roomsError = null) }
            try {
                val json = withContext(Dispatchers.IO) {
                    val client = JwxtClient()
                    client.useWebViewCookies(session.first, session.second)
                    client.fetchEmptyRooms(q, TermSpec(term.xnm, term.term))
                }
                val parsed = withContext(Dispatchers.Default) { JwxtQueries.parseRooms(json) }
                if (parsed == null) {
                    _ui.update { it.copy(roomsRefreshing = false, roomsError = "空闲教室自动刷新返回异常，请点「登录并读取全部」重试。") }
                    return@launch
                }
                val now = System.currentTimeMillis()
                val total = runCatching { org.json.JSONObject(json).optInt("totalCount", parsed.size) }.getOrDefault(parsed.size)
                if (_ui.value.roomsQuery != q) {
                    _ui.update { it.copy(roomsRefreshing = false) }
                    return@launch
                }
                roomsStore.save(SavedRooms(q, term.xnm, term.term, json, total, now))
                _ui.update {
                    it.copy(
                        rooms = parsed, roomsTotal = total, roomsError = null,
                        roomsQueriedAt = now, roomsCollapsed = false, roomsRefreshing = false,
                    )
                }
                AppLog.i("空闲教室自动刷新：完成，${parsed.size} 间，条件=第${q.week}周 周${q.day} 第${q.startPeriod}-${q.endPeriod}节")
            } catch (e: JwxtException.SessionExpired) {
                secureStore.clearJwxtWebSession()
                _ui.update { it.copy(roomsRefreshing = false, roomsError = "空闲教室自动刷新失败：教务登录已失效，请点「登录并读取全部」重新登录。") }
                AppLog.i("空闲教室自动刷新：教务会话已过期")
            } catch (e: Exception) {
                _ui.update { it.copy(roomsRefreshing = false, roomsError = "空闲教室自动刷新失败，请稍后重试或点「登录并读取全部」。") }
                AppLog.w("空闲教室自动刷新失败：${e.javaClass.simpleName}")
            }
        }
    }

    private fun defaultRoomQuery(): RoomQuery {
        val now = System.currentTimeMillis()
        val day = WeekLogic.weekdayIndex(now)
        val term = TermPrefs.guess(ctx)
        val tt = TimetableStore(ctx).load(term.xnm, term.term)
        val start = tt?.term?.termStart?.ifBlank { TermPrefs.knownTermStart(term.xnm, term.term) }.orEmpty()
        val week = WeekLogic.parseDate(start)?.let { WeekLogic.weekNumber(it, now) }?.takeIf { it in 1..25 } ?: 1
        return RoomQuery(week = week, day = day.coerceIn(1, 7), startPeriod = 1, endPeriod = 4)
    }

    fun selectTab(t: StudyTab) = _ui.update { it.copy(tab = t) }
    /** 所有「教务查询」入口统一走同一个登录页、同一次读取：成绩+绩点+考试+空闲教室一次取回。 */
    fun openJwxtWeb() {
        roomsAutoJob?.cancel()
        _ui.update { it.copy(showJwxtWeb = true, jwxtError = null, roomsRefreshing = false) }
    }
    fun closeJwxtWeb() = _ui.update { it.copy(showJwxtWeb = false, parsing = false) }
    fun openGradesWeb() = openJwxtWeb()
    fun closeGradesWeb() = closeJwxtWeb()
    fun openExamsWeb() = openJwxtWeb()
    fun closeExamsWeb() = closeJwxtWeb()
    fun openXuexitongWeb() = _ui.update { it.copy(showXuexitongWeb = true) }
    fun closeXuexitongWeb() = _ui.update { it.copy(showXuexitongWeb = false) }
    fun openRoomsWeb() = openJwxtWeb()
    fun closeRoomsWeb() = closeJwxtWeb()
    /** 展开/收起空闲教室结果（数据仍保留，只是不显示长列表）。 */
    fun toggleRoomsCollapsed() = _ui.update { it.copy(roomsCollapsed = !it.roomsCollapsed) }
    fun consumeInfo() = _ui.update { it.copy(info = null) }

    /** 修改空闲教室筛选条件：旧结果作废（避免把旧条件的结果当成新条件的结果），校验范围。 */
    fun updateRoomQuery(q: RoomQuery) {
        val week = q.week.coerceIn(1, 25)
        val day = q.day.coerceIn(1, 7)
        val start = q.startPeriod.coerceIn(1, 13)
        val end = q.endPeriod.coerceIn(start, 13)
        _ui.update { it.copy(roomsQuery = RoomQuery(week, day, start, end), rooms = null, roomsTotal = null, roomsError = null, roomsQueriedAt = 0L) }
        scheduleRoomsAutoRefresh(600)
    }

    /** 切换成绩范围：CURRENT=当前学期，ALL=全部；用同一次统一读取缓存的两份成绩直接切换，不需要再登录。 */
    fun setGradeScope(scope: String) {
        _ui.update { cur ->
            val useAll = scope == "ALL"
            val cached = if (useAll) cur.gradesAll else cur.gradesCurrent
            cur.copy(
                gradeScope = scope,
                grades = cached ?: cur.grades,
                gradesClosed = if (useAll) cur.gradesAllClosed else cur.gradesCurrentClosed,
                gradesError = null,
            )
        }
    }

    /** 构造在网页里执行的成绩查询 JS。 */
    fun buildGradesJs(): String {
        val term = TermPrefs.guess(ctx)
        val all = _ui.value.gradeScope == "ALL"
        val xnm = if (all) "" else term.xnm.toString()
        val xqm = if (all) "" else com.caityuantong.app.data.jwxt.JwxtClient.termCode(term.term)
        return buildQueryJs("/jwglxt/cjcx/cjcx_cxDgXscj.html?doType=query&gnmkdm=N305005", xnm, xqm)
    }

    /** 构造在网页里执行的考试查询 JS（当前学期）。 */
    fun buildExamsJs(): String {
        val term = TermPrefs.guess(ctx)
        val xqm = com.caityuantong.app.data.jwxt.JwxtClient.termCode(term.term)
        return buildQueryJs("/jwglxt/kwgl/kscx_cxXsksxxIndex.html?doType=query&gnmkdm=N358105", term.xnm.toString(), xqm)
    }

    /** 同源 fetch 只读查询；结果写到 window.__cytResult，状态写到 window.__cytState（loading/done/error）。 */
    private fun buildQueryJs(path: String, xnm: String, xqm: String): String {
        val now = System.currentTimeMillis()
        val body = "xnm=$xnm&xqm=$xqm&_search=false&nd=$now&queryModel.showCount=100&queryModel.currentPage=1&queryModel.sortName=&queryModel.sortOrder=asc&time=0"
        return "(function(){" +
            "window.__cytState='loading';window.__cytResult='';" +
            "fetch('$path',{method:'POST',credentials:'include',headers:{'Content-Type':'application/x-www-form-urlencoded;charset=UTF-8','X-Requested-With':'XMLHttpRequest'},body:'$body'})" +
            ".then(function(r){return r.text();})" +
            ".then(function(t){window.__cytResult=t;window.__cytState='done';})" +
            ".catch(function(e){window.__cytState='error';window.__cytResult=String(e);});" +
            "})();"
    }

    /** 网页里拿到了成绩查询的 JSON 文本。 */
    fun onGradesJson(json: String) {
        _ui.update { it.copy(parsing = true, gradesError = null) }
        viewModelScope.launch {
            val items = withContext(Dispatchers.Default) { JwxtQueries.parseGrades(json) }
            val looksLikeLoginPage = !json.trimStart().startsWith("{")
            if (looksLikeLoginPage) {
                AppLog.w("成绩查询返回非 JSON（可能会话失效）：${json.take(60).replace("\n", " ")}")
                _ui.update { it.copy(parsing = false, gradesError = "教务返回的不是成绩数据（可能会话失效或页面改版）。请重新登录后再试；若仍失败请把诊断日志发给开发者。") }
                return@launch
            }
            AppLog.i("成绩解析：${items.size} 条，范围=${_ui.value.gradeScope}")
            // 0 条时记录响应开头（只记前 160 字符，不含任何个人信息——此时响应通常只是提示文本）
            if (items.isEmpty()) AppLog.i("成绩响应原文开头：${json.take(160).replace("\n", " ")}")
            // 学校在非查询时间可能返回不含 items 的提示（如“不在查询时间”）；把它作为提示说明，而不是说成“没有成绩”
            val closedHint = detectClosedHint(json)
            _ui.update {
                it.copy(parsing = false, grades = items, gradesError = null, showGradesWeb = false,
                    info = when {
                        items.isNotEmpty() -> "成绩已更新（${items.size} 条）"
                        closedHint != null -> closedHint
                        else -> "该学期没有查到成绩记录"
                    },
                    gradesClosed = items.isEmpty() && closedHint != null)
            }
        }
    }

    /**
     * 识别学校“当前不能查询”的提示（不是错误，是学校的时间限制）。
     * 例如教务在非查询时间返回“不在成绩查询时间内”“查询已关闭”等文字。
     */
    private fun detectClosedHint(json: String): String? {
        val t = json
        val keys = listOf("不在查询时间", "不在查询时间范围内", "查询时间", "未到查询时间", "未开放", "已关闭", "不允许查询", "没有权限", "无权限")
        return if (keys.any { t.contains(it) }) {
            val plain = t.replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim()
            "学校当前不允许查询成绩（" + plain.take(60).ifBlank { "不在开放时间内" } + "）。这通常是学校规定的成绩查询时间限制，开放后再查即可。"
        } else null
    }

    /** 网页里拿到了考试查询的 JSON 文本。 */
    fun onExamsJson(json: String) {
        _ui.update { it.copy(parsing = true, examsError = null) }
        viewModelScope.launch {
            val items = withContext(Dispatchers.Default) { JwxtQueries.parseExams(json) }
            if (!json.trimStart().startsWith("{")) {
                AppLog.w("考试查询返回非 JSON（可能会话失效）：${json.take(60).replace("\n", " ")}")
                _ui.update { it.copy(parsing = false, examsError = "教务返回的不是考试数据（可能会话失效或页面改版）。请重新登录后再试。") }
                return@launch
            }
            AppLog.i("考试解析：${items.size} 条")
            _ui.update { it.copy(parsing = false, exams = items, examsError = null, showExamsWeb = false, info = if (items.isEmpty()) "本学期没有查到考试安排（可能尚未发布）" else "考试安排已更新（${items.size} 条）") }
        }
    }

    // ---------------- 教务 · 空闲教室（只读查询） ----------------

    /**
     * 构造在教务网页会话里执行的空闲教室查询 JS。
     * 参考新版正方 V9 的「教室借用/空闲教室」官方页面 queryFunc 参数：
     *  POST /jwglxt/cdjy/cdjy_cxKxcdlb.html?doType=query&gnmkdm=N2155
     *  xnm 学年、xqm 学期代码、xqh_id 校区、zcd 周次位掩码（第 N 周 = 1<<(N-1)）、
     *  xqj 星期（1-7）、jcd 节次位掩码（第 K 节 = 1<<(K-1)）。
     * 校区和学期代码在不同学校/学年可能不同：按候选顺序尝试（先当前学期 + 校区 1），
     * 只到拿到非空 items 为止；返回里带 attempts/detail 方便诊断，不记录任何账号信息。
     * 逐页读取：实测学校每页最多回约 20 条（教务元信息 pageSize=15、totalPage=13），所以请求 rows=20 并最多翻 30 页
     * （同时带 queryModel 分页参数兼容旧版）。每页内容按整条记录去重（同名教室可能在多栋楼里出现，不能按教室名去重）；
     * 若服务端不认 page 导致重复数据会自动停止，返回 pageLog/meta/itemKeys 便于诊断是否完整。
     */
    fun buildRoomsJs(): String {
        val term = TermPrefs.guess(ctx)
        val q = _ui.value.roomsQuery
        val currentXqm = com.caityuantong.app.data.jwxt.JwxtClient.termCode(term.term)
        val xqms = listOf(currentXqm, "12", "3", "16").distinct()
        val xqhs = listOf("1", "2", "01", "02").distinct()
        val zcd = 1 shl (q.week.coerceIn(1, 25) - 1)
        val jcd = ((q.startPeriod - 1) until q.endPeriod.coerceAtMost(13)).fold(0) { acc, bit -> acc or (1 shl bit) }
        val params = org.json.JSONObject().apply {
            put("xnm", term.xnm.toString())
            put("xqms", org.json.JSONArray(xqms))
            put("xqhs", org.json.JSONArray(xqhs))
            put("zcd", zcd); put("xqj", q.day); put("jcd", jcd)
        }.toString()
        return """
(function(){
  window.__cytState='loading'; window.__cytResult='';
  var P=$params;
  var base='/jwglxt/cdjy/cdjy_cxKxcdlb.html?doType=query&gnmkdm=N2155';
  var refer='https://xk.huel.edu.cn/jwglxt/cdjy/cdjy_cxKxcdlb.html?gnmkdm=N2155&layout=default';
  function makeForm(xqm,xqh,page){
    return {zd_fzdm:'N211205-kxcdlb',xnm:P.xnm,xqm:xqm,xqh_id:xqh,jyfs:'0',syr:'',syrxm:'',
      cdmc:'',qszws:'',jszws:'',cdlb_id:'',cdejlb_id:'',cd_id:'',lh:'',cdjylx:'',
      sfbhkc:'',sfkpk:'',sfkjy:'',zcd:String(P.zcd),xqj:String(P.xqj),jcd:String(P.jcd),
      sidx:'cdbh',sord:'asc',page:String(page),rows:'20',
      'queryModel.showCount':'20','queryModel.currentPage':String(page)};
  }
  function sleep(ms){ return new Promise(function(r){ setTimeout(r,ms); }); }
  async function run(){
    var attempts=[]; var lastKeys=''; var lastStatus=0;
    for(var xi=0; xi<P.xqhs.length; xi++){
      for(var mi=0; mi<P.xqms.length; mi++){
        var xqh=P.xqhs[xi], xqm=P.xqms[mi];
        var all=[]; var seen={}; var total=-1; var okJson=false; var stop=false;
        var pageLog=[]; var metaInfo='';
        for(var page=1; page<=30 && !stop; page++){
          var resp, body='';
          try{
            resp=await fetch(base,{method:'POST',credentials:'include',referrer:refer,
              headers:{'Content-Type':'application/x-www-form-urlencoded;charset=UTF-8','X-Requested-With':'XMLHttpRequest'},
              body:new URLSearchParams(makeForm(xqm,xqh,page)).toString()});
            lastStatus=resp.status; body=await resp.text();
          }catch(e){ attempts.push(xqm+'/'+xqh+'/network'); stop=true; break; }
          var data=null;
          try{ data=JSON.parse(body); }catch(e){ data=null; }
          if(!data || typeof data!=='object'){ attempts.push(xqm+'/'+xqh+'/'+lastStatus+'/nonjson'); stop=true; break; }
          lastKeys=Object.keys(data).join(',');
          var arr=Array.isArray(data.items)?data.items:(Array.isArray(data.rows)?data.rows:null);
          if(!arr){ attempts.push(xqm+'/'+xqh+'/'+lastStatus+'/noitems'); stop=true; break; }
          okJson=true;
          pageLog.push(arr.length);
          if(!metaInfo){ metaInfo='pageSize='+data.pageSize+',totalPage='+data.totalPage+',showCount='+data.showCount+',limit='+data.limit+',totalResult='+data.totalResult; }
          if(arr.length===0) break;
          var added=0;
          for(var i=0;i<arr.length;i++){
            var r=arr[i]||{};
            // 不能只用教室名当键：不同教学楼可能有同名教室（如都叫 101）。用整条记录去重，只过滤跨页完全重复的数据。
            var key=JSON.stringify(r);
            if(!seen[key]){ seen[key]=1; all.push(r); added++; }
          }
          var tc=Number(data.totalCount||0); var rc=Number(data.records||0);
          if(tc>0) total=tc; else if(rc>0) total=rc;
          if(added===0) stop=true;
          if(total>0 && all.length>=total) stop=true;
          if(page<30) await sleep(50);
        }
        if(all.length>0){
          window.__cytResult=JSON.stringify({items:all,totalCount:total>0?total:all.length,attempts:attempts.length+1,usedXqm:xqm,usedXqh:xqh,lastKeys:lastKeys,pagesRead:pageLog.length,pageLog:pageLog.join(','),meta:metaInfo,itemKeys:all.length?Object.keys(all[0]).join(','):''});
          window.__cytState='done'; return;
        }
        attempts.push(xqm+'/'+xqh+'/'+lastStatus+(okJson?'/empty':'/bad'));
      }
    }
    window.__cytResult=JSON.stringify({items:[],totalCount:0,attempts:attempts.length,lastKeys:lastKeys,detail:attempts.join(';')});
    window.__cytState='done';
  }
  run().catch(function(e){ window.__cytState='error'; window.__cytResult=String(e); });
})();
        """.trimIndent()
    }

    /** 网页里拿到了空闲教室查询的结果 JSON（可能是我们 JS 汇总后的 items，也兼容原始 items/rows）。 */
    fun onRoomsJson(json: String) {
        _ui.update { it.copy(parsing = true, roomsError = null) }
        viewModelScope.launch {
            val parsed = withContext(Dispatchers.Default) { JwxtQueries.parseRooms(json) }
            if (parsed == null) {
                AppLog.w("空闲教室查询返回非预期内容（长度=${json.length}）：${json.take(120).replace("\n", " ")}")
                _ui.update { it.copy(parsing = false, roomsError = "教务返回的不是空闲教室数据（可能登录已失效、接口改版或当前账号没有查询权限）。请重新登录后再试；若仍失败请把诊断日志发给开发者。") }
                return@launch
            }
            val root = runCatching { org.json.JSONObject(json) }.getOrNull()
            // 教务 totalResult 是原始记录条数，可能包含重复登记；分页是否读全看实际收到的原始条数/页数，
            // 不能拿“去重后的教室数”和 totalResult 直接比较，否则读全了也会被误报成不完整。
            val expectedRaw = root?.optInt("totalCount", -1)?.takeIf { it > 0 } ?: parsed.size
            val pageLog = root?.optString("pageLog").orEmpty()
            val rawRead = pageLog.split(",").mapNotNull { it.trim().toIntOrNull() }.sum()
            val pagesRead = root?.optInt("pagesRead", 0) ?: 0
            val meta = root?.optString("meta").orEmpty()
            val totalPage = Regex("totalPage=(\\d+)").find(meta)?.groupValues?.get(1)?.toIntOrNull()
            val complete = expectedRaw <= 0 || rawRead >= expectedRaw || (totalPage != null && totalPage > 0 && pagesRead >= totalPage)
            val shownTotal = if (complete) parsed.size else expectedRaw
            val q = _ui.value.roomsQuery
            val queriedAt = System.currentTimeMillis()
            val term = TermPrefs.guess(ctx)
            runCatching { roomsStore.save(SavedRooms(q, term.xnm, term.term, json, shownTotal, queriedAt)) }
            AppLog.i("空闲教室查询：第${q.week}周 周${q.day} 第${q.startPeriod}-${q.endPeriod}节，原始记录 $rawRead/$expectedRaw 条（${pagesRead} 页），去重后 ${parsed.size} 间，已读全=$complete，尝试=${root?.optString("attempts").orEmpty()} 使用学期代码=${root?.optString("usedXqm").orEmpty()} 校区代码=${root?.optString("usedXqh").orEmpty()} 字段=${root?.optString("lastKeys").orEmpty()} 每页条数=${pageLog.take(120)} 分页元信息=${meta.take(160)} 字段名=${root?.optString("itemKeys").orEmpty().take(300)} 尝试明细=${root?.optString("detail").orEmpty().take(180)}")
            _ui.update {
                it.copy(
                    parsing = false, rooms = parsed, roomsTotal = shownTotal, roomsError = null,
                    showRoomsWeb = false, roomsQueriedAt = queriedAt, roomsCollapsed = false, roomsRefreshing = false,
                )
            }
        }
    }

    // ---------------- 教务 · 一次读取全部（成绩/绩点 + 考试 + 空闲教室） ----------------

    private data class GradeAttempt(val items: List<GradeItem>?, val closed: Boolean, val note: String)

    /** 构造在同一次已登录网页会话里读取全部教务数据的 JS。 */
    fun buildJwxtAllJs(): String {
        val term = TermPrefs.guess(ctx)
        val q = _ui.value.roomsQuery
        val currentXqm = com.caityuantong.app.data.jwxt.JwxtClient.termCode(term.term)
        val xqms = listOf(currentXqm, "12", "3", "16").distinct()
        val xqhs = listOf("1", "2", "01", "02").distinct()
        val zcd = 1 shl (q.week.coerceIn(1, 25) - 1)
        val jcd = ((q.startPeriod - 1) until q.endPeriod.coerceAtMost(13)).fold(0) { acc, bit -> acc or (1 shl bit) }
        val params = org.json.JSONObject().apply {
            put("xnm", term.xnm.toString())
            put("xqm", currentXqm)
            put("xqms", org.json.JSONArray(xqms))
            put("xqhs", org.json.JSONArray(xqhs))
            put("zcd", zcd); put("xqj", q.day); put("jcd", jcd)
        }
        return JwxtAllFetchScript.build(params.toString())
    }

    private fun parseGradeAttempt(o: org.json.JSONObject?): GradeAttempt {
        if (o == null) return GradeAttempt(null, false, "响应缺失")
        val used = o.optString("used").ifBlank { "无入口" }
        val notes = o.optString("notes")
        val text = o.optString("text")
        if (text.isBlank()) return GradeAttempt(null, false, "$used 未返回数据($notes)")
        val root = runCatching { org.json.JSONObject(text) }.getOrNull()
            ?: return GradeAttempt(null, false, "$used 返回非 JSON($notes)")
        val hint = detectClosedHint(text)
        val arr = root.optJSONArray("items")
            ?: return GradeAttempt(null, hint != null, "$used 无 items 字段($notes)")
        val items = JwxtQueries.parseGrades(text)
        // 只记录成绩条数、入口尝试和学期字段（不记录姓名/学号等个人信息），便于核对学校不同成绩入口的返回结构
        val first = arr.optJSONObject(0)
        val termFields = if (first != null) listOf("xnmc", "xqmmc", "xnm", "xqm", "xn", "xq", "xsxnm", "xsxqm").joinToString("|") { k ->
            val v = if (first.has(k)) first.optString(k).take(20) else "-"
            "$k=$v"
        } else ""
        AppLog.i("统一查询成绩：$used ${items.size} 条，原始 items=${arr.length()}，入口尝试=$notes，首条学期字段[$termFields]，解析学期=${items.firstOrNull()?.termLabel}")
        return GradeAttempt(items, items.isEmpty() && hint != null, "$used ${items.size} 条")
    }

    /** 拿到统一脚本汇总的 JSON 后，一次性更新成绩/绩点、考试、空闲教室三个模块。 */
    fun onJwxtAllJson(json: String) {
        _ui.update { it.copy(parsing = true, jwxtError = null) }
        viewModelScope.launch {
            val root = withContext(Dispatchers.Default) { runCatching { org.json.JSONObject(json) }.getOrNull() }
            if (root == null) {
                AppLog.w("统一教务查询返回非 JSON（长度=${json.length}）：${json.take(100).replace("\n", " ")}")
                _ui.update { it.copy(parsing = false, jwxtError = "教务返回的内容无法识别（可能登录已失效或页面改版）。请重新登录后再试。") }
                return@launch
            }
            val transform = withContext(Dispatchers.Default) { buildJwxtTransform(root) }
            _ui.update(transform)
        }
    }

    private fun buildJwxtTransform(root: org.json.JSONObject): (StudyUi) -> StudyUi {
        val now = System.currentTimeMillis()
        val warnings = ArrayList<String>()

        // 1) 成绩：当前学期 + 全部学期各自尝试两个入口；不合格的保留上次缓存
        val gCur = parseGradeAttempt(root.optJSONObject("gradesCurrent"))
        val gAll = parseGradeAttempt(root.optJSONObject("gradesAll"))
        if (gCur.items == null && gAll.items == null) {
            warnings.add("成绩未读到")
            AppLog.w("统一查询成绩失败：当前[${gCur.note}] 全部[${gAll.note}]")
        } else {
            if (gCur.items == null) warnings.add("当前学期成绩未读到")
            if (gAll.items == null) warnings.add("全部学期成绩未读到")
        }

        // 2) 绩点：来自「学生学业情况查询」顶部统计；识别不到就保留上次官方值，不用估算冒充
        val acObj = root.optJSONObject("academic")
        val acText = acObj?.optString("alertText").orEmpty()
        val fontArr = acObj?.optJSONArray("fonts")
        val fonts = ArrayList<String>()
        if (fontArr != null) for (i in 0 until fontArr.length()) fonts.add(fontArr.optString(i))
        val gpa = JwxtQueries.parseAcademicGpa(acText, fonts)
        val academicReachable = acText.isNotEmpty() || fonts.isNotEmpty()
        // 学业情况页顶部文字开头包含学生姓名，日志只截取「平均学分绩点」之后的统计片段，不记录姓名/学号
        val gpaSnippet = if (acText.contains("平均学分绩点")) "平均学分绩点" + acText.substringAfter("平均学分绩点").take(90) else "无绩点文字(len=${acText.length})"
        AppLog.i("统一查询绩点：status=${acObj?.optInt("status", 0)} htmlLen=${acObj?.optInt("htmlLen", 0)} 统计片段=$gpaSnippet fonts=${fonts.joinToString("|").take(120)} gpa=$gpa")
        val cnArr = acObj?.optJSONArray("creditNodes")
        val rawCreditNodes = ArrayList<CreditCategory>()
        if (cnArr != null) {
            for (i in 0 until cnArr.length()) {
                val n = cnArr.optJSONObject(i) ?: continue
                val req = n.optString("req").toDoubleOrNull()
                val earned = n.optString("earned").toDoubleOrNull()
                val missed = n.optString("missed").toDoubleOrNull()
                if (req != null && earned != null && missed != null) {
                    rawCreditNodes.add(CreditCategory(n.optString("name").trim(), req, earned, missed))
                }
            }
        }
        val progress = JwxtQueries.parseAcademicProgress(acText, fonts, rawCreditNodes)
        val progressHasData = progress.overall != null || progress.categories.isNotEmpty() || progress.plannedTotal != null
        if (academicReachable) {
            AppLog.i("学分进度：${progress.overall?.let { "总要求=${it.required} 已获=${it.earned} 未获=${it.missed}" }.orEmpty()}；类别=${progress.categories.joinToString(" | ") { "${it.name}:${it.earned}/${it.required}未获${it.missed}" }.take(500)}；计划=${progress.plannedTotal} 通过=${progress.plannedPassed} 未通过=${progress.plannedFailed} 未修=${progress.plannedUnread} 在读=${progress.plannedInProgress}")
        }
        if (gpa == null) warnings.add(if (academicReachable) "官方绩点未识别" else "绩点未读到")

        // 3) 考试安排（当前学期）
        val exObj = root.optJSONObject("exams")
        val exText = exObj?.optString("text").orEmpty()
        val exRoot = runCatching { org.json.JSONObject(exText) }.getOrNull()
        val examsParsed: List<ExamItem>? = if (exRoot != null) JwxtQueries.parseExams(exText) else null
        val examsIssue: String? = when {
            exRoot != null -> null
            exText.isBlank() -> "考试安排未读到（${exObj?.optString("error").orEmpty().ifBlank { "无返回" }}）"
            else -> "考试安排返回非 JSON（可能登录已失效或页面改版）"
        }
        if (examsParsed != null) AppLog.i("统一查询考试：${examsParsed.size} 条") else { warnings.add("考试安排未读到"); AppLog.w("统一查询考试失败：$examsIssue") }

        // 4) 空闲教室（沿用原分页完整性核对）
        val roomObj = root.optJSONObject("rooms")
        val roomJson = roomObj?.toString().orEmpty()
        val roomsParsed = if (roomObj != null) JwxtQueries.parseRooms(roomJson) else null
        var shownTotal: Int? = null
        var roomsComplete = false
        if (roomsParsed != null && roomObj != null) {
            val expectedRaw = roomObj.optInt("totalCount", -1).takeIf { it > 0 } ?: roomsParsed.size
            val pageLog = roomObj.optString("pageLog").orEmpty()
            val rawRead = pageLog.split(",").mapNotNull { it.trim().toIntOrNull() }.sum()
            val pagesRead = roomObj.optInt("pagesRead", 0)
            val meta = roomObj.optString("meta").orEmpty()
            val totalPage = Regex("totalPage=(\\d+)").find(meta)?.groupValues?.get(1)?.toIntOrNull()
            roomsComplete = expectedRaw <= 0 || rawRead >= expectedRaw || (totalPage != null && totalPage > 0 && pagesRead >= totalPage)
            shownTotal = if (roomsComplete) roomsParsed.size else expectedRaw
            val q = _ui.value.roomsQuery
            AppLog.i("统一查询空闲教室：第${q.week}周 周${q.day} 第${q.startPeriod}-${q.endPeriod}节，原始 $rawRead/$expectedRaw 条（${pagesRead} 页），去重后 ${roomsParsed.size} 间，已读全=$roomsComplete，尝试=${roomObj.optString("attempts")} 使用学期=${roomObj.optString("usedXqm")} 校区=${roomObj.optString("usedXqh")} 字段=${roomObj.optString("lastKeys")} 分页元信息=${meta.take(160)} 尝试明细=${roomObj.optString("detail").take(180)}")
            if (!roomsComplete) warnings.add("空闲教室分页未读全")
        } else {
            warnings.add("空闲教室未读到")
            AppLog.w("统一查询空闲教室失败：${roomObj?.optString("detail").orEmpty().take(160)}")
        }

        AppLog.i("统一教务查询完成：成绩当前=${gCur.items?.size} 全部=${gAll.items?.size} 官方绩点=$gpa 考试=${examsParsed?.size} 空闲教室=${roomsParsed?.size} 提醒=$warnings")
        val warnSnapshot = warnings.toList()
        return { cur ->
            val gCurItems = gCur.items ?: cur.gradesCurrent
            val gAllItems = gAll.items ?: cur.gradesAll
            val gCurClosed = if (gCur.items != null) gCur.closed else cur.gradesCurrentClosed
            val gAllClosed = if (gAll.items != null) gAll.closed else cur.gradesAllClosed
            // 首次读取若当前学期暂无成绩、而全部学期有记录，自动切到「全部学期」先把真实成绩显示出来；用户仍可随时切回
            val autoAll = cur.gradeScope != "ALL" && cur.jwxtLastReadAt == 0L &&
                gCur.items != null && gCur.items.isEmpty() && !gAllItems.isNullOrEmpty()
            val useAll = cur.gradeScope == "ALL" || autoAll
            val effectiveScope = if (useAll) "ALL" else "CURRENT"
            val displayed = if (useAll) gAllItems else gCurItems
            val displayedClosed = if (useAll) gAllClosed else gCurClosed
            val displayedAttempt = if (useAll) gAll else gCur
            val gradesIssue = if (displayedAttempt.items == null) {
                "本次未读到${if (useAll) "全部学期" else "当前学期"}成绩（${displayedAttempt.note}）。" +
                    if (displayed != null) "已保留上次数据；" else ""
            } else null
            val examsUpdate = examsParsed ?: cur.exams
            val roomsUpdate = roomsParsed ?: cur.rooms
            val info = if (warnSnapshot.isEmpty()) {
                "教务数据已读取：成绩 ${displayed?.size ?: 0} 条 · 考试 ${examsUpdate?.size ?: 0} 条 · 空闲教室 ${roomsUpdate?.size ?: 0} 间"
            } else {
                "教务查询完成，部分未读到：${warnSnapshot.joinToString("、")}"
            }
            cur.copy(
                parsing = false, showJwxtWeb = false, jwxtError = null, gradeScope = effectiveScope,
                gradesCurrent = gCurItems, gradesAll = gAllItems,
                gradesCurrentClosed = gCurClosed, gradesAllClosed = gAllClosed,
                grades = displayed, gradesClosed = displayedClosed, gradesError = gradesIssue,
                gpaOfficial = gpa ?: cur.gpaOfficial,
                academicProgress = if (progressHasData) progress else cur.academicProgress,
                exams = examsUpdate,
                examsError = if (examsParsed != null) null else (examsIssue ?: cur.examsError),
                rooms = roomsUpdate, roomsTotal = if (roomsParsed != null) shownTotal else cur.roomsTotal,
                roomsError = if (roomsParsed != null) null else ("本次未读到空闲教室（可能登录已失效、接口改版或当前账号没有查询权限）。" + if (roomsUpdate != null) "已保留上次数据。" else ""),
                roomsQueriedAt = if (roomsParsed != null) now else cur.roomsQueriedAt,
                roomsCollapsed = if (roomsParsed != null) false else cur.roomsCollapsed,
                jwxtWarnings = warnSnapshot, jwxtLastReadAt = now, info = info,
            )
        }
    }
}

private fun <T> MutableStateFlow<T>.update(fn: (T) -> T) { value = fn(value) }
