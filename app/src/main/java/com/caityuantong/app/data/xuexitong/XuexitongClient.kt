package com.caityuantong.app.data.xuexitong

import com.caityuantong.app.core.AppLog
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit

data class XtCourse(
    val courseId: String, val classId: String, val cpi: String,
    val name: String, val className: String, val teacher: String,
)

/** 学习通里的一条待办：作业或考试。dueAt 为截止/结束时刻（毫秒），解析不到为 null。 */
data class XtItem(
    val kind: String,          // "homework" / "exam"
    val courseName: String,
    val title: String,
    val dueText: String,       // 页面上的时间原文
    val dueAt: Long?,
    val status: String,
) {
    val finished: Boolean
        get() = listOf("已完成", "已提交", "待批阅", "已批阅", "已批改", "已结束").any { status.contains(it) }

    /** 是否算「已结束」：学校标记完成，或已过截止时间仍未完成。用于把过期旧任务收进下方列表。 */
    fun isEnded(now: Long): Boolean = finished || (dueAt != null && dueAt < now)
}

data class XtNotice(
    val title: String,
    val content: String,
    val sender: String,
    val time: String,
    val isRead: Boolean,
)

/** 解析学习通页面/接口返回（纯函数，可单元测试；取不到就给空，不抛异常）。 */
object XtParser {
    private val TIME_RE = Regex("(\\d{4})-(\\d{2})-(\\d{2})[ T](\\d{2}):(\\d{2})")

    fun parseTime(text: String?): Long? {
        val m = TIME_RE.find(text ?: return null) ?: return null
        return try {
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).parse("${m.groupValues[1]}-${m.groupValues[2]}-${m.groupValues[3]} ${m.groupValues[4]}:${m.groupValues[5]}")?.time
        } catch (_: Exception) { null }
    }

    /** 课程列表：channelList[].content.course.data[] */
    fun parseCourses(json: String): List<XtCourse> {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
        val channels = root.optJSONArray("channelList") ?: return emptyList()
        val out = LinkedHashMap<String, XtCourse>()
        for (i in 0 until channels.length()) {
            val ch = channels.optJSONObject(i) ?: continue
            val content = ch.optJSONObject("content") ?: continue
            val classId = content.optString("id").ifBlank { ch.optString("key") }
            if (classId.isBlank()) continue
            val data = content.optJSONObject("course")?.optJSONArray("data") ?: continue
            for (j in 0 until data.length()) {
                val c = data.optJSONObject(j) ?: continue
                val courseId = c.optString("id").ifBlank { c.optString("courseid") }
                val name = c.optString("name").trim()
                if (courseId.isBlank() || name.isEmpty()) continue
                val key = "$courseId:$classId"
                if (out.containsKey(key)) continue
                out[key] = XtCourse(
                    courseId = courseId, classId = classId, cpi = content.optString("cpi"),
                    name = name, className = content.optString("name").trim(),
                    teacher = c.optString("teacherfactor").ifBlank { c.optString("teacherName") }.trim(),
                )
            }
        }
        return out.values.toList()
    }

    /** 课程中间页里找作业列表链接和考试列表链接。 */
    fun pickLink(html: String, pattern: String): String? = Regex(pattern).find(html)?.value

    private fun blocks(html: String): List<String> = Regex("<li[\\s>][\\s\\S]*?</li>").findAll(html).map { it.value }.toList()

    private fun attrTitle(block: String): String? = Regex("<a[^>]*\\btitle=\"([^\"]+)\"").find(block)?.groupValues?.get(1)?.trim()

    /** 作业列表页 HTML：每个 li 里有 标题、截止时间、作业状态。 */
    fun parseHomeworkPage(html: String, courseName: String): List<XtItem> {
        val out = ArrayList<XtItem>()
        for (b in blocks(html)) {
            if (!b.contains("截止时间") || !b.contains("作业状态")) continue
            val title = attrTitle(b) ?: continue
            val dueText = Regex("截止时间：</span>\\s*([0-9]{4}-[0-9]{2}-[0-9]{2}[ T][0-9]{2}:[0-9]{2})").find(b)?.groupValues?.get(1)
            val status = Regex("作业状态：</span>[\\s\\S]*?<strong>\\s*([^<]*?)\\s*</strong>").find(b)?.groupValues?.get(1)?.trim().orEmpty()
            out.add(XtItem("homework", courseName, title, dueText ?: "", parseTime(dueText), status))
        }
        return out
    }

    /** 考试列表页 HTML：每个 li 里有 标题、考试时间（起 至 止）、考试状态。 */
    fun parseExamPage(html: String, courseName: String): List<XtItem> {
        val out = ArrayList<XtItem>()
        for (b in blocks(html)) {
            if (!b.contains("考试时间") || !b.contains("考试状态")) continue
            val title = attrTitle(b) ?: continue
            val m = Regex("考试时间：</span>\\s*([0-9]{4}-[0-9]{2}-[0-9]{2}[ T][0-9]{2}:[0-9]{2})\\s*至\\s*([0-9]{4}-[0-9]{2}-[0-9]{2}[ T][0-9]{2}:[0-9]{2})").find(b) ?: continue
            val start = m.groupValues[1]; val end = m.groupValues[2]
            val status = Regex("考试状态：</span>[\\s\\S]*?<strong>\\s*([^<]*?)\\s*</strong>").find(b)?.groupValues?.get(1)?.trim().orEmpty()
            out.add(XtItem("exam", courseName, title, "$start 至 $end", parseTime(end), status))
        }
        return out
    }

    /**
     * 通知列表 JSON。学习通接口实测顶层是 {notices, status}，notices 可能是数组，也可能是分页对象。
     * 这里兼容：数组 / 对象内的 list/rows/data/items/notices 数组；字段名兼容 title/noticeTitle 等。
     */
    fun parseNotices(json: String): List<XtNotice> {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
        val arr: org.json.JSONArray = extractNoticeArray(root) ?: return emptyList()
        val out = ArrayList<XtNotice>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val title = firstNonBlank(o, "title", "noticeTitle", "name", "subject")
            if (title.isEmpty()) continue
            out.add(XtNotice(
                title = title,
                content = firstNonBlank(o, "content", "noticeContent", "body", "summary"),
                sender = firstNonBlank(o, "createrName", "senderName", "createUserName", "publisher", "sender"),
                time = firstNonBlank(o, "completeTime", "createTime", "publishTime", "sendTime", "time"),
                isRead = o.optString("isread") == "1" || o.optString("isRead") == "1" || o.optBoolean("isread", false) || o.optBoolean("isRead", false) || o.optBoolean("read", false),
            ))
        }
        return out
    }

    private fun extractNoticeArray(root: JSONObject): org.json.JSONArray? {
        for (key in listOf("notices", "data", "list", "rows", "items", "records")) {
            val v = root.opt(key) ?: continue
            if (v is org.json.JSONArray) return v
            if (v is JSONObject) {
                for (inner in listOf("list", "rows", "data", "items", "notices", "records")) {
                    val iv = v.opt(inner)
                    if (iv is org.json.JSONArray) return iv
                }
            }
        }
        return null
    }

    private fun firstNonBlank(o: JSONObject, vararg keys: String): String {
        for (k in keys) {
            val v = o.optString(k).trim()
            if (v.isNotEmpty() && v != "null") return v
        }
        return ""
    }
}

/**
 * 学习通聚合结果的本机缓存（只保存作业/考试/通知的摘要，不含任何 Cookie、密码）。
 * 位置：应用私有目录 xt-cache.json。
 */
class XtCacheStore(ctx: android.content.Context) {
    /**
     * fromLegacy=true：旧版本（0.7.1 及以前）写的缓存。那时部分课程失败也会被当成完整结果保存，
     * 无法确认是否齐全，界面上要提醒用户重新读取一次。
     */
    data class Cache(
        val items: List<XtItem>, val notices: List<XtNotice>, val lastSync: Long,
        val succeeded: Int = 0, val total: Int = 0, val failedCourses: List<String> = emptyList(),
        val noticesFailed: Boolean = false, val scopeLabel: String = "", val fromLegacy: Boolean = false,
    )
    private val file = java.io.File(ctx.filesDir, "xt-cache.json")

    fun save(c: Cache) {
        try {
            val root = JSONObject()
            val ia = org.json.JSONArray()
            for (it in c.items) ia.put(JSONObject().apply {
                put("kind", it.kind); put("course", it.courseName); put("title", it.title)
                put("dueText", it.dueText); put("dueAt", it.dueAt ?: -1L); put("status", it.status)
            })
            val na = org.json.JSONArray()
            for (n in c.notices) na.put(JSONObject().apply {
                put("title", n.title); put("content", n.content); put("sender", n.sender); put("time", n.time); put("isRead", n.isRead)
            })
            root.put("items", ia); root.put("notices", na); root.put("lastSync", c.lastSync)
            root.put("version", 2)
            root.put("succeeded", c.succeeded); root.put("total", c.total)
            root.put("failedCourses", org.json.JSONArray(c.failedCourses))
            root.put("noticesFailed", c.noticesFailed); root.put("scopeLabel", c.scopeLabel)
            val tmp = java.io.File(file.parentFile, "xt-cache.json.tmp")
            tmp.writeText(root.toString())
            tmp.renameTo(file)
        } catch (e: Exception) { com.caityuantong.app.core.AppLog.w("学习通缓存写入失败：${e.message}") }
    }

    fun load(): Cache? {
        if (!file.exists()) return null
        return try {
            val root = JSONObject(file.readText())
            val items = ArrayList<XtItem>()
            root.optJSONArray("items")?.let { a ->
                for (i in 0 until a.length()) {
                    val o = a.optJSONObject(i) ?: continue
                    val due = o.optLong("dueAt", -1L)
                    items.add(XtItem(o.optString("kind"), o.optString("course"), o.optString("title"), o.optString("dueText"), if (due > 0) due else null, o.optString("status")))
                }
            }
            val notices = ArrayList<XtNotice>()
            root.optJSONArray("notices")?.let { a ->
                for (i in 0 until a.length()) {
                    val o = a.optJSONObject(i) ?: continue
                    notices.add(XtNotice(o.optString("title"), o.optString("content"), o.optString("sender"), o.optString("time"), o.optBoolean("isRead", false)))
                }
            }
            val failed = ArrayList<String>()
            root.optJSONArray("failedCourses")?.let { a -> for (i in 0 until a.length()) a.optString(i).takeIf { it.isNotBlank() }?.let { failed.add(it) } }
            val legacy = root.optInt("version", 0) < 2
            Cache(
                items, notices, root.optLong("lastSync", 0),
                succeeded = root.optInt("succeeded", 0), total = root.optInt("total", 0), failedCourses = failed,
                noticesFailed = root.optBoolean("noticesFailed", false), scopeLabel = root.optString("scopeLabel", ""),
                fromLegacy = legacy,
            )
        } catch (e: Exception) { com.caityuantong.app.core.AppLog.w("学习通缓存读取失败：${e.message}"); null }
    }
}

/**
 * 学习通只读客户端：用 WebView 登录后的会话 Cookie，调用学习通网页端自身的只读接口。
 * 只做查询（课程、作业、考试、通知），不提交、不改动任何数据。
 * 学习通有频率风控（错误码 9010）：所有请求串行、每次之间间隔 [THROTTLE_MS]，并且只拉取少量页面。
 */
class XuexitongClient(private val cookieHeader: String) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).writeTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true).build()

    private val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    /** 全局节流：所有请求（含并发线程）共用，保证任意两次请求至少间隔 [THROTTLE_MS]。 */
    private val throttleLock = Any()
    private var lastRequestAt = 0L

    private fun throttle() {
        synchronized(throttleLock) {
            val wait = THROTTLE_MS - (System.currentTimeMillis() - lastRequestAt)
            if (wait > 0) Thread.sleep(wait)
            lastRequestAt = System.currentTimeMillis()
        }
    }

    /** 触发风控（9010）后，全局进入冷却：冷却结束前所有线程都等待，不再继续打服务器。 */
    @Volatile private var cooldownUntil = 0L

    private fun isRateLimited(body: String): Boolean {
        val t = body.trim()
        if (t.startsWith("{") && (t.contains("\"notices\"") || t.contains("\"items\"") || t.contains("\"channelList\"") || t.contains("\"data\""))) return false
        return t == "9010" || (t.contains("9010") && t.length < 200) || t.contains("请求过于频繁") || t.contains("访问过于频繁") || t.contains("操作过于频繁")
    }

    /** 学习通反爬验证页/验证码要求（invalid_verify、antispiderShowVerify 等）。 */
    private fun needsVerify(body: String): Boolean {
        val t = body.trim()
        if (t.length > 2000) return false
        return t.contains("invalid_verify") || t.contains("antispiderShowVerify") || t.contains("请输入验证码") || t.contains("verify_path")
    }

    /** 只描述反爬响应的类型，不把响应里的 IP 等信息写进日志。 */
    private fun verifyKind(body: String): String = when {
        body.contains("invalid_verify") -> "invalid_verify（需要验证码）"
        body.contains("antispiderShowVerify") -> "antispider（安全验证页）"
        else -> "需要安全验证"
    }

    private fun waitCooldown() {
        while (true) {
            val left = cooldownUntil - System.currentTimeMillis()
            if (left <= 0) return
            Thread.sleep(minOf(left, 1000L))
        }
    }

    /** 请求一次；遇到 9010 时全局冷却并退避重试（最多 3 次）。 */
    private fun requestOnce(method: String, url: String, referer: String, form: Map<String, String>?): String {
        var attempt = 0
        while (true) {
            waitCooldown()
            throttle()
            val builder = Request.Builder().url(url).header("User-Agent", UA).header("Cookie", cookieHeader)
                .header("Referer", referer)
            val req = if (method == "POST") {
                val fb = FormBody.Builder()
                for ((k, v) in form.orEmpty()) fb.add(k, v)
                builder.header("Accept", "application/json, text/javascript, */*; q=0.01")
                    .header("X-Requested-With", "XMLHttpRequest").post(fb.build()).build()
            } else {
                builder.header("Accept", "text/html,application/xhtml+xml,application/json,*/*;q=0.8")
                    .header("X-Requested-With", "XMLHttpRequest").get().build()
            }
            var retry = false
            client.newCall(req).execute().use { r ->
                val body = r.body?.string().orEmpty()
                AppLog.i("学习通查询：$method ${r.request.url.host}${r.request.url.encodedPath} => HTTP ${r.code} 长度=${body.length}")
                if (needsVerify(body)) {
                    // 已经进入“要验证码”的状态：重试只会继续打服务器，立刻停止本次读取，交给用户稍后再试。
                    AppLog.w("学习通查询：服务器要求安全验证（${verifyKind(body)}），停止本次读取")
                    throw XtError("学习通要求安全验证（${verifyKind(body)}），已停止读取。请不要反复重试；通常等一段时间（可能几十分钟到几小时）会自动解除，也可以在官方网页里按提示完成验证后再试。", rateLimited = true, verify = true)
                }
                if (r.code == 9010 || isRateLimited(body)) {
                    attempt += 1
                    // 冷却时间递增：4s、8s、16s（全局生效，所有线程一起停）
                    val cool = 4000L shl (attempt - 1)
                    cooldownUntil = System.currentTimeMillis() + cool
                    AppLog.w("学习通查询：触发频率限制（第 $attempt 次），全局冷却 ${cool / 1000} 秒后重试")
                    if (attempt >= 3) throw XtError("学习通提示请求过于频繁（9010），已停止本次读取。请过几分钟再点「重新读取」，已读到的课程会保留。", rateLimited = true)
                    retry = true
                } else {
                    return body
                }
            }
            if (retry) continue
        }
    }

    private fun get(url: String, referer: String): String = requestOnce("GET", url, referer, null)

    private fun post(url: String, referer: String, form: Map<String, String>): String = requestOnce("POST", url, referer, form)

    /** rateLimited=true 表示被学习通频率限制（9010）或安全验证拦下，本次应停止继续请求。 */
    class XtError(message: String, val rateLimited: Boolean = false, val verify: Boolean = false) : Exception(message)

    fun fetchCourses(): List<XtCourse> {
        val body = get("https://mooc1-api.chaoxing.com/mycourse/backclazzdata?view=json&rss=1", "https://i.chaoxing.com/base")
        val list = XtParser.parseCourses(body)
        if (list.isEmpty()) {
            // 诊断：不记录响应原文（里面可能带 IP、验证链接等），只记录类型/字段名
            val t = body.trim()
            val kind = when {
                needsVerify(body) -> verifyKind(body)
                t.startsWith("<") -> "HTML 页面（可能登录已失效或需要验证）"
                t.startsWith("{") -> "JSON 但未解析出课程，字段=${runCatching { JSONObject(t).keys().asSequence().toList().joinToString(",") }.getOrDefault("?")}"
                else -> "非 JSON 文本，长度=${t.length}"
            }
            AppLog.w("学习通查询：课程列表未解析出课程：$kind")
        }
        return list
    }

    /** 一门课的作业与考试。先打开课程中间页拿带签名的链接，再请求列表页（最多 2 页）。 */
    fun fetchCourseItems(course: XtCourse): List<XtItem> {
        val middle = "https://mooc1.chaoxing.com/visit/stucoursemiddle?courseid=${course.courseId}&clazzid=${course.classId}" +
            (if (course.cpi.isNotBlank()) "&cpi=${course.cpi}" else "")
        val page = get(middle, "https://i.chaoxing.com/base")
        val out = ArrayList<XtItem>()
        val work = XtParser.pickLink(page, "/work/getAllWork\\?[^\"'\\s]+")
        if (work != null) out.addAll(fetchPaged(work, middle) { XtParser.parseHomeworkPage(it, course.name) })
        val exam = XtParser.pickLink(page, "/exam/test\\?[^\"'\\s]+")
        if (exam != null) out.addAll(fetchPaged(exam, middle) { XtParser.parseExamPage(it, course.name) })
        return out
    }

    private fun fetchPaged(link: String, referer: String, parse: (String) -> List<XtItem>): List<XtItem> {
        val url = if (link.startsWith("http")) link else "https://mooc1.chaoxing.com$link"
        val html = get(url, referer)
        val items = ArrayList(parse(html))
        // 多页时尝试第 2 页（学习通列表分页参数为 page）
        val total = Regex("showPage\\(\\s*\\d+\\s*,\\s*(\\d+)").find(html)?.groupValues?.get(1)?.toIntOrNull() ?: 1
        if (total > 1) {
            val sep = if (url.contains("?")) "&" else "?"
            val second = get("$url${sep}page=2", referer)
            items.addAll(parse(second))
        }
        return items
    }

    fun fetchNotices(): List<XtNotice> {
        val referer = "https://notice.chaoxing.com/pc/notice/myNotice"
        val body = post("https://notice.chaoxing.com/pc/notice/getNoticeList", referer,
            mapOf("type" to "", "notice_type" to "", "lastValue" to "", "sort" to "", "pageNum" to "1", "pageSize" to "30"))
        // 诊断：只记结构与字段名，不记正文内容，用于适配返回格式
        runCatching {
            val root = JSONObject(body)
            val topKeys = root.keys().asSequence().toList().joinToString(",")
            val noticesVal = root.opt("notices")
            val desc = when (noticesVal) {
                is org.json.JSONArray -> "notices数组 len=${noticesVal.length()} 首项字段=${noticesVal.optJSONObject(0)?.keys()?.asSequence()?.toList()?.joinToString(",")}"
                is JSONObject -> "notices对象 字段=${noticesVal.keys().asSequence().toList().joinToString(",")}"
                null -> "notices为空"
                else -> "notices=${noticesVal.javaClass.simpleName}"
            }
            AppLog.i("学习通通知响应结构：顶层字段=[$topKeys] $desc status=${root.optString("status")}")
        }
        return XtParser.parseNotices(body)
    }

    companion object {
        /**
         * 任意两次请求之间的最小间隔（毫秒）。实测 150ms 并发 3 线程会在约 14 秒内触发学习通 9010 风控；
         * 单线程 + 600ms 间隔（约每秒 1.6 个请求）配合“只扫描本学期课程”（约 14 门 × 3 ≈ 42 个请求），
         * 约 25–30 秒完成，且远低于之前触发风控的请求速率。
         * 触发 9010 时还会全局冷却退避重试（见 requestOnce）。
         */
        const val THROTTLE_MS = 600L

        /** 并发线程数：实测并发会触发风控，固定单线程顺序请求。 */
        const val WORKERS = 1

        /**
         * 把学习通课程名与课表课程名做匹配：去掉括号补充说明、空白，取包含关系。
         * 例：学习通「概率论与数理统计（26秋）」↔ 课表「概率论与数理统计」；
         *     学习通「数学分析」↔ 课表「数学分析(Ⅲ)」。
         * 返回 null 表示没有匹配（该课程不在本学期课表里，跳过不扫描以省请求）。
         */
        fun matchTimetableCourse(xtName: String, timetableNames: List<String>): String? {
            fun norm(s: String) = s.replace(Regex("[（(][^）)]*[）)]"), "").replace(Regex("\\s+"), "").trim()
            val a = norm(xtName)
            if (a.isEmpty()) return null
            for (t in timetableNames) {
                val b = norm(t)
                if (b.isEmpty()) continue
                if (a == b || a.contains(b) || b.contains(a)) return t
            }
            return null
        }
    }
}
