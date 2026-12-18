package com.caityuantong.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.caityuantong.app.core.AppLog
import com.caityuantong.app.data.TimetableStore
import com.caityuantong.app.data.xuexitong.XtCacheStore
import com.caityuantong.app.data.xuexitong.XtCourse
import com.caityuantong.app.data.xuexitong.XtItem
import com.caityuantong.app.data.xuexitong.XtNotice
import com.caityuantong.app.data.xuexitong.XuexitongClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 学习通扫描范围。学习通里有很多往年课程，默认只读本学期课表里有的课程。 */
enum class XtScope(val label: String) {
    TIMETABLE("本学期课表相关"),
    ALL("全部课程（较慢）"),
}

/** 学习通聚合页状态。 */
data class XuexitongUi(
    val loading: Boolean = false,
    val stage: String = "",                  // 当前进度说明
    val items: List<XtItem>? = null,         // 作业 + 考试（null=还没拉过）
    val notices: List<XtNotice>? = null,
    val courses: List<XtCourse> = emptyList(),
    val error: String? = null,
    val lastSync: Long = 0,
    /** 读取完成后让网页界面自动关闭、回到学习页。 */
    val closeWebRequested: Boolean = false,
    /** 待办/通知结果区域是否已收起（只影响显示，不影响数据）。 */
    val resultsCollapsed: Boolean = false,
    val scope: XtScope = XtScope.TIMETABLE,
    /** 本次/上次读取的结果是否不完整。 */
    val succeeded: Int = 0,
    val total: Int = 0,
    val failedCourses: List<String> = emptyList(),
    val noticesFailed: Boolean = false,
    val scopeLabel: String = "",
    val rateLimited: Boolean = false,
    /** 被频率限制/安全验证中断时的具体说明（为空表示没有发生）。 */
    val abortReason: String = "",
    /** 被要求输入验证码/安全验证（比 9010 更明确）。 */
    val verifyRequired: Boolean = false,
    /** 旧版本（0.7.1 及以前）留下的缓存：当时部分失败也会被当成完整保存，无法确认是否齐全。 */
    val legacyCache: Boolean = false,
)

/**
 * 学习通只读聚合：用 App 内 WebView 登录学习通后的会话 Cookie，拉取课程 → 作业/考试 → 通知。
 * 只读、单线程、节流（见 XuexitongClient.THROTTLE_MS）；不提交、不改动学习通里的任何数据。
 * 默认只扫描与「当前课表」能对应上的课程，减少请求量和触发风控的概率。
 */
class XuexitongViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx = app.applicationContext
    private val store = XtCacheStore(ctx)
    private val _ui = MutableStateFlow(XuexitongUi())
    val ui: StateFlow<XuexitongUi> = _ui

    init {
        // 启动时加载上次的聚合结果（只保存作业/考试/通知摘要，不含任何凭据）
        val cached = store.load()
        if (cached != null) {
            _ui.value = _ui.value.copy(
                items = cached.items, notices = cached.notices, lastSync = cached.lastSync,
                succeeded = cached.succeeded, total = cached.total, failedCourses = cached.failedCourses,
                noticesFailed = cached.noticesFailed, scopeLabel = cached.scopeLabel, legacyCache = cached.fromLegacy,
            )
            AppLog.i("学习通聚合：已加载上次缓存 ${cached.items.size} 条作业/考试，${cached.notices.size} 条通知，失败 ${cached.failedCourses.size} 门，旧版缓存=${cached.fromLegacy}")
        }
    }

    /** 网页界面关闭后清掉“自动关闭”标记。 */
    fun consumeCloseWeb() = _ui.update { it.copy(closeWebRequested = false) }

    /** 展开/收起待办与通知结果（数据仍保留，只是不显示长列表）。 */
    fun toggleResultsCollapsed() = _ui.update { it.copy(resultsCollapsed = !it.resultsCollapsed) }

    /** 切换扫描范围（下次读取生效）。 */
    fun setScope(s: XtScope) {
        if (!_ui.value.loading) _ui.update { it.copy(scope = s) }
    }

    /** WebView 登录后由网页界面调用。 */
    fun onWebLoggedIn(cookieHeader: String) {
        if (_ui.value.loading) return
        if (cookieHeader.isBlank()) {
            _ui.update { it.copy(error = "没有拿到学习通登录会话，请重新登录后再试。") }
            return
        }
        AppLog.i("学习通聚合：收到网页会话，Cookie 名=${cookieHeader.split(";").mapNotNull { it.substringBefore("=").trim().ifBlank { null } }.joinToString(",").take(120)}")
        val scope = _ui.value.scope
        _ui.update { it.copy(loading = true, error = null, verifyRequired = false, abortReason = "", rateLimited = false, stage = "正在读取课程列表…") }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { doSync(cookieHeader, scope) }
            _ui.update { cur ->
                when (result) {
                    is SyncResult.Ok -> {
                        val notices = if (result.noticesFailed) cur.notices.orEmpty() else result.notices
                        val now = System.currentTimeMillis()
                        store.save(XtCacheStore.Cache(
                            items = result.items, notices = notices, lastSync = now,
                            succeeded = result.succeeded, total = result.total, failedCourses = result.failed,
                            noticesFailed = result.noticesFailed, scopeLabel = result.scopeLabel,
                        ))
                        cur.copy(
                            loading = false, stage = "", items = result.items, notices = notices, courses = result.courses,
                            lastSync = now, error = null, closeWebRequested = true,
                            succeeded = result.succeeded, total = result.total, failedCourses = result.failed,
                            noticesFailed = result.noticesFailed, scopeLabel = result.scopeLabel,
                            rateLimited = result.rateLimited, abortReason = result.abortReason, verifyRequired = result.verifyRequired, legacyCache = false,
                            resultsCollapsed = false,
                        )
                    }
                    // 失败也自动关掉网页层：回到学习页能看到具体原因，不会停在“正在读取”像卡住
                    is SyncResult.Err -> cur.copy(loading = false, stage = "", error = result.message, verifyRequired = result.verifyRequired, closeWebRequested = true)
                }
            }
        }
    }

    private sealed class SyncResult {
        data class Ok(
            val courses: List<XtCourse>, val items: List<XtItem>, val notices: List<XtNotice>,
            val succeeded: Int, val total: Int, val failed: List<String>,
            val noticesFailed: Boolean, val scopeLabel: String, val rateLimited: Boolean,
            val abortReason: String = "", val verifyRequired: Boolean = false,
        ) : SyncResult()
        data class Err(val message: String, val verifyRequired: Boolean = false) : SyncResult()
    }

    /** 读取当前课表（用户选中的学期）的课程名，用来匹配学习通课程。 */
    private fun timetableNames(): List<String>? = try {
        val s = TimetableStore(ctx)
        val term = s.currentTerm()
        if (term == null) null else s.load(term.first, term.second)?.courses?.map { it.name }?.distinct()
    } catch (e: Exception) {
        AppLog.w("学习通聚合：读取本地课表失败：${e.message}")
        null
    }

    private fun doSync(cookie: String, scope: XtScope): SyncResult {
        val client = XuexitongClient(cookie)
        return try {
            val courses = client.fetchCourses()
            AppLog.i("学习通聚合：课程总数=${courses.size}")
            if (courses.isEmpty()) return SyncResult.Err("没有读到学习通课程列表（可能登录已失效，或页面结构有变）。")

            val ttNames = timetableNames()
            val active: List<XtCourse>
            val mode: String
            when {
                scope == XtScope.TIMETABLE && !ttNames.isNullOrEmpty() -> {
                    active = courses.filter { XuexitongClient.matchTimetableCourse(it.name, ttNames) != null }
                    mode = "本学期课表匹配 ${active.size}/${courses.size} 门"
                    AppLog.i("学习通聚合：按本学期课表过滤，$mode；匹配到：${active.joinToString("、") { it.name }}")
                    val unmatched = courses.filter { c -> active.none { it.courseId == c.courseId && it.classId == c.classId } }
                    AppLog.i("学习通聚合：未匹配（跳过不读）的课程：${unmatched.joinToString("、") { it.name }.take(600)}")
                    if (active.isEmpty()) {
                        AppLog.w("学习通聚合：没有课程能匹配本学期课表，停止读取")
                        return SyncResult.Err("学习通里的课程名和本学期课表都对不上，这次没有读取。可以切到「全部课程（较慢）」再试，或先确认课表是不是当前学期。")
                    }
                }
                scope == XtScope.TIMETABLE -> {
                    active = courses
                    mode = "全部 ${courses.size} 门（本地没有课表，无法按学期过滤）"
                    AppLog.i("学习通聚合：本地没有课表，扫描$mode")
                }
                else -> {
                    active = courses
                    mode = "全部 ${courses.size} 门"
                    AppLog.i("学习通聚合：用户选择全部课程，扫描$mode")
                }
            }

            val total = active.size
            val collected = ArrayList<XtItem>()
            val failed = ArrayList<String>()
            var succeeded = 0
            var abortedByRateLimit = false
            var abortReason = ""
            var verifyRequired = false
            for ((idx, c) in active.withIndex()) {
                if (abortedByRateLimit) {
                    // 已经触发风控：剩余课程不再请求，如实记为未读取
                    failed.add(c.name)
                    continue
                }
                _ui.update { it.copy(stage = "正在读取学习通：${idx + 1} / $total 门课程…") }
                try {
                    val got = client.fetchCourseItems(c)
                    collected.addAll(got)
                    succeeded += 1
                    AppLog.i("学习通聚合：课程「${c.name}」作业/考试 ${got.size} 条（成功 $succeeded/$total）")
                } catch (e: XuexitongClient.XtError) {
                    failed.add(c.name)
                    AppLog.w("学习通聚合：课程「${c.name}」读取失败：${e.message}")
                    if (e.rateLimited) {
                        abortedByRateLimit = true
                        if (abortReason.isBlank()) abortReason = e.message ?: ""
                        if (e.verify) verifyRequired = true
                        AppLog.w("学习通聚合：触发频率限制/安全验证，停止本次剩余课程（已成功 $succeeded 门，未读取 ${total - succeeded} 门）")
                    }
                } catch (e: Exception) {
                    failed.add(c.name)
                    AppLog.w("学习通聚合：课程「${c.name}」读取失败：${e.message}")
                }
            }
            if (succeeded == 0) {
                return SyncResult.Err(if (abortedByRateLimit) (abortReason.ifBlank { "学习通限制了请求频率，这次一门课也没读到。请过一段时间再点「重新读取」。" }) else "这次没有读到任何课程的作业/考试，请稍后再试。")
            }

            var noticesFailed = false
            var notices: List<XtNotice> = emptyList()
            if (abortedByRateLimit) {
                noticesFailed = true
                AppLog.w("学习通聚合：已触发频率限制，本次不再请求通知")
            } else {
                _ui.update { it.copy(stage = "正在读取通知…") }
                try {
                    notices = client.fetchNotices()
                } catch (e: Exception) {
                    noticesFailed = true
                    AppLog.w("学习通聚合：通知读取失败：${e.message}")
                }
            }
            AppLog.i("学习通聚合：完成（$mode），成功 $succeeded/$total 门，失败/未读 ${failed.size} 门，共 ${collected.size} 条作业/考试，${notices.size} 条通知，通知失败=$noticesFailed")
            if (failed.isNotEmpty()) AppLog.w("学习通聚合：本次未读到的课程：${failed.joinToString("、")}")
            return SyncResult.Ok(courses, collected, notices, succeeded, total, failed, noticesFailed, mode, abortedByRateLimit, abortReason, verifyRequired)
        } catch (e: XuexitongClient.XtError) {
            AppLog.w("学习通聚合：${e.message}")
            SyncResult.Err(e.message ?: "学习通请求失败", e.verify)
        } catch (e: Exception) {
            AppLog.e("学习通聚合：异常", e)
            SyncResult.Err("读取学习通失败：${e.javaClass.simpleName}: ${e.message}")
        }
    }
}

private fun <T> MutableStateFlow<T>.update(fn: (T) -> T) { value = fn(value) }
