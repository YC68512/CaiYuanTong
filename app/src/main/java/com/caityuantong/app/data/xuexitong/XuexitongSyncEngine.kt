package com.caityuantong.app.data.xuexitong

import android.content.Context
import com.caityuantong.app.core.AppLog
import com.caityuantong.app.data.TimetableStore

sealed class XtSyncResult {
    data class Ok(
        val courses: List<XtCourse>, val items: List<XtItem>, val notices: List<XtNotice>,
        val succeeded: Int, val total: Int, val failed: List<String>,
        val noticesFailed: Boolean, val scopeLabel: String, val rateLimited: Boolean,
        val abortReason: String = "", val verifyRequired: Boolean = false,
    ) : XtSyncResult()

    data class Err(
        val message: String,
        val verifyRequired: Boolean = false,
        val rateLimited: Boolean = false,
    ) : XtSyncResult()
}

/**
 * 学习通只读聚合引擎：供手动读取和后台定时刷新共用。
 * 只使用传入的 WebView Cookie；只读、单线程、每次请求间节流；不保存任何密码。
 */
class XuexitongSyncEngine(private val ctx: Context) {
    fun sync(cookie: String, scanAll: Boolean, onStage: (String) -> Unit = {}): XtSyncResult {
        val client = XuexitongClient(cookie)
        return try {
            val courses = client.fetchCourses()
            AppLog.i("学习通聚合：课程总数=${courses.size}")
            if (courses.isEmpty()) return XtSyncResult.Err("没有读到学习通课程列表（可能登录已失效，或页面结构有变）。")

            val ttNames = timetableNames()
            val active: List<XtCourse>
            val mode: String
            when {
                !scanAll && !ttNames.isNullOrEmpty() -> {
                    active = courses.filter { XuexitongClient.matchTimetableCourse(it.name, ttNames) != null }
                    mode = "本学期课表匹配 ${active.size}/${courses.size} 门"
                    AppLog.i("学习通聚合：按本学期课表过滤，$mode")
                    val unmatched = courses.filter { c -> active.none { it.courseId == c.courseId && it.classId == c.classId } }
                    AppLog.i("学习通聚合：未匹配（跳过不读）的课程：${unmatched.joinToString("、") { it.name }.take(600)}")
                    if (active.isEmpty()) {
                        AppLog.w("学习通聚合：没有课程能匹配本学期课表，停止读取")
                        return XtSyncResult.Err("学习通里的课程名和本学期课表都对不上，这次没有读取。可以切到「全部课程（较慢）」再试，或先确认课表是不是当前学期。")
                    }
                }
                !scanAll -> {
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
                    failed.add(c.name)
                    continue
                }
                onStage("正在读取学习通：${idx + 1} / $total 门课程…")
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
                return XtSyncResult.Err(
                    if (abortedByRateLimit) (abortReason.ifBlank { "学习通限制了请求频率，这次一门课也没读到。" })
                    else "这次没有读到任何课程的作业/考试，请稍后再试。",
                    verifyRequired = verifyRequired,
                    rateLimited = abortedByRateLimit,
                )
            }

            var noticesFailed = false
            var notices: List<XtNotice> = emptyList()
            if (abortedByRateLimit) {
                noticesFailed = true
                AppLog.w("学习通聚合：已触发频率限制，本次不再请求通知")
            } else {
                onStage("正在读取通知…")
                try {
                    notices = client.fetchNotices()
                } catch (e: Exception) {
                    noticesFailed = true
                    AppLog.w("学习通聚合：通知读取失败：${e.message}")
                }
            }
            AppLog.i("学习通聚合：完成（$mode），成功 $succeeded/$total 门，失败/未读 ${failed.size} 门，共 ${collected.size} 条作业/考试，${notices.size} 条通知，通知失败=$noticesFailed")
            if (failed.isNotEmpty()) AppLog.w("学习通聚合：本次未读到的课程：${failed.joinToString("、")}")
            return XtSyncResult.Ok(courses, collected, notices, succeeded, total, failed, noticesFailed, mode, abortedByRateLimit, abortReason, verifyRequired)
        } catch (e: XuexitongClient.XtError) {
            AppLog.w("学习通聚合：${e.message}")
            XtSyncResult.Err(e.message ?: "学习通请求失败", e.verify, e.rateLimited)
        } catch (e: Exception) {
            AppLog.e("学习通聚合：异常", e)
            XtSyncResult.Err("读取学习通失败：${e.javaClass.simpleName}: ${e.message}")
        }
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
}
