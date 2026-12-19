package com.caityuantong.app.data.jwxt

import com.caityuantong.app.core.AppLog
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigInteger
import java.security.KeyFactory
import java.security.spec.RSAPublicKeySpec
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher

/** 教务登录/拉课表过程中可区分给用户的失败类型。 */
sealed class JwxtException(message: String) : Exception(message) {
    /** 学号或密码被教务明确判错 */
    class WrongCredentials(message: String) : JwxtException(message)
    /** 需要验证码/二次验证等人工操作 */
    class NeedVerification(message: String) : JwxtException(message)
    /** 网络、TLS 或超时 */
    class Network(message: String) : JwxtException(message)
    /** 返回了无法识别的内容（系统改版/维护页/解析失败） */
    class Protocol(message: String) : JwxtException(message)
    /** 会话过期，可以重新登录一次 */
    class SessionExpired(message: String) : JwxtException(message)
}

/** 正方教务返回的一条课表块（已按周次、星期、节次拆好）。 */
data class RawCourse(
    val name: String,
    val teacher: String,
    val place: String,
    val dayOfWeek: Int,     // 1=周一 … 7=周日
    val startPeriod: Int,   // 1-based
    val endPeriod: Int,
    val weeks: List<Int>,   // 出现在哪些周次
    val weeksText: String,
    val className: String,
)

data class TermSpec(val xnm: Int, val term: Int) // xnm=入学年如2024，term=1第一学期/2第二学期/3短学期

/**
 * 河南财经政法大学正方教务客户端（xk.huel.edu.cn/jwglxt）。
 *
 * 只有两个对外动作：login() 和 fetchSchedule() / fetchTermStart()。全部只读：不向教务写任何数据。
 * 登录流程参考 f3ngka0/youwu 的正方实现，并针对本校域名/字段做了适配；财院实际返回字段以真机日志为准。
 */
class JwxtClient(
    private val baseUrl: String = DEFAULT_BASE,
    private val baseClient: OkHttpClient = defaultHttpClient(),
) {
    private var session: OkHttpClient? = null
    private var loggedInAccount: String = ""

    /**
     * 用 WebView 登录后拿到的 Cookie（"JSESSIONID=...; route=..." 形式）建立会话。
     * 这是当前的主路径：App 内嵌教务官方登录页，用户自己在网页里登录，App 复用网页会话取课表。
     */
    fun useWebViewCookies(cookieHeader: String, webViewUserAgent: String = "") {
        val base = baseUrl.toHttpUrlOrNull() ?: throw JwxtException.Network("教务地址不合法")
        val jar = object : CookieJar {
            private val cookies: List<Cookie> = cookieHeader.split(";").mapNotNull { part ->
                val p = part.trim()
                if (p.isEmpty() || !p.contains("=")) null
                else Cookie.parse(base, p.substringBefore("=").trim() + "=" + p.substringAfter("=").trim())
            }
            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {}
            override fun loadForRequest(url: HttpUrl): List<Cookie> =
                cookies.filter { it.matches(url) }
        }
        val builder = baseClient.newBuilder().cookieJar(jar)
        if (webViewUserAgent.isNotBlank()) {
            webViewUa = webViewUserAgent
            builder.addInterceptor { chain ->
                chain.proceed(chain.request().newBuilder().header("User-Agent", webViewUserAgent).build())
            }
        }
        session = builder.build()
        loggedInAccount = "webview"
        AppLog.i("已用 WebView 会话建立教务客户端：Cookie 名=${cookieHeader.split(";").mapNotNull { it.substringBefore("=").trim().ifBlank { null } }.joinToString(",")}，UA=${if (webViewUserAgent.isNotBlank()) "沿用 WebView" else "默认"}")
    }

    /** 后续接口使用的 UA：如果来自 WebView，就沿用 WebView 的 UA。 */
    @Volatile
    private var webViewUa: String = ""

    private class InMemoryCookieJar : CookieJar {
        private val store = ArrayList<Cookie>()
        @Synchronized
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            for (c in cookies) {
                store.removeAll { it.name == c.name && it.domain == c.domain && it.path == c.path }
                if (c.expiresAt > System.currentTimeMillis()) store.add(c)
            }
            if (cookies.isNotEmpty()) {
                // 只记 Cookie 名，不记值
                AppLog.i("教务 Cookie 更新：${cookies.joinToString(",") { it.name }}（当前共 ${store.size} 个）")
            }
        }
        @Synchronized
        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val now = System.currentTimeMillis()
            store.removeAll { it.expiresAt <= now }
            return store.filter { it.matches(url) }
        }
        @Synchronized
        fun names(): List<String> = store.map { it.name }
    }

    private data class HttpResult(val finalUrl: String, val status: Int, val body: String, val location: String? = null)

    /**
     * 执行一次请求，并把“阶段名 + 实际 URL 的方案/主机/路径 + 响应码”写进日志，方便定位。
     * 只记录地址与状态，不记录请求体（登录表单里有敏感内容）与响应正文。
     */
    private fun exec(client: OkHttpClient, req: Request, stage: String, timeoutMs: Int? = null): HttpResult {
        val c = if (timeoutMs == null) client else client.newBuilder()
            .callTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS).build()
        val u = req.url
        AppLog.i("教务请求[$stage] ${req.method} ${u.scheme}://${u.host}${u.encodedPath}")
        try {
            c.newCall(req).execute().use { r ->
                val body = r.body?.string().orEmpty()
                val fu = r.request.url
                AppLog.i("教务响应[$stage] HTTP ${r.code} ${fu.scheme}://${fu.host}${fu.encodedPath} 长度=${body.length}")
                // 只记录重定向目标的 scheme/host/path（不记查询串，避免泄露会话参数）
                r.header("Location")?.let { loc ->
                    val redacted = loc.replace(Regex("\\?.*$"), "?…")
                    AppLog.i("教务响应[$stage] Location=$redacted")
                    if (u.scheme == "https" && loc.startsWith("http://", ignoreCase = true)) {
                        AppLog.w("教务响应[$stage] 服务器要求从 HTTPS 重定向到 HTTP；已拒绝跟随以保护凭据")
                    }
                }
                return HttpResult(fu.toString(), r.code, body, r.header("Location"))
            }
        } catch (e: javax.net.ssl.SSLException) {
            AppLog.w("教务请求[$stage] TLS 失败: ${e.message}")
            throw JwxtException.Network("与教务系统的 HTTPS 连接失败：${e.message ?: e.javaClass.simpleName}")
        } catch (e: java.net.SocketTimeoutException) {
            AppLog.w("教务请求[$stage] 超时")
            throw JwxtException.Network("连接教务系统超时")
        } catch (e: java.net.UnknownHostException) {
            AppLog.w("教务请求[$stage] DNS 失败")
            throw JwxtException.Network("无法解析教务系统域名（请确认手机已联网）")
        } catch (e: java.io.IOException) {
            val raw = e.message ?: e.javaClass.simpleName
            if (raw.contains("CLEARTEXT", ignoreCase = true)) {
                AppLog.e("教务请求[$stage] 被判定为明文流量而被系统拦截：$raw")
                throw JwxtException.Network("请求[$stage] 被系统判定为明文流量并拦截：$raw（该阶段 URL 本应为 HTTPS，需查是否发生了到 HTTP 的重定向）")
            }
            AppLog.w("教务请求[$stage] 网络异常: ${e.javaClass.simpleName}: $raw")
            throw JwxtException.Network("网络错误[$stage]：$raw")
        }
    }

    /** 1) 登录。成功后保留会话（Cookie）用于后续课表请求；失败抛对应 JwxtException。 */
    fun login(account: String, password: String) {
        val user = account.trim()
        if (user.isEmpty() || password.isEmpty()) throw JwxtException.WrongCredentials("学号和密码不能为空")
        val jar = InMemoryCookieJar()
        val client = baseClient.newBuilder().cookieJar(jar).build()
        val loginUrl = "$baseUrl/xtgl/login_slogin.html"
        val ua = DESKTOP_UA

        // 取登录页（拿 csrftoken 和初始 Cookie）
        val page = exec(client, Request.Builder().url(loginUrl).header("User-Agent", ua).get().build(), "1-登录页")
        if (page.status != 200) throw JwxtException.Protocol("教务登录页返回 HTTP ${page.status}")
        if (page.finalUrl.contains("cas/login", ignoreCase = true) || page.body.contains("统一身份认证", ignoreCase = true) && !page.body.contains("id=\"csrftoken\"") && !page.body.contains("name=\"csrftoken\"")) {
            throw JwxtException.Protocol("教务登录被重定向到了统一身份认证（CAS），当前只看得到登录页：${page.finalUrl.take(120)}")
        }
        val csrf = extractCsrfToken(page.body) ?: throw JwxtException.Protocol("登录页里找不到 csrftoken 字段")
        // 登录页提示（例如验证码/系统公告），有就保留原文
        val tipsPage = extractElementText(page.body, "tips")
        if (tipsPage.contains("验证码")) throw JwxtException.NeedVerification(tipsPage)

        // 取 RSA 公钥
        val now = System.currentTimeMillis()
        val keyUrl = "$baseUrl/xtgl/login_getPublicKey.html?time=$now&_=$now"
        val keyResp = exec(client, Request.Builder().url(keyUrl).header("User-Agent", ua)
            .header("Accept", "application/json, text/javascript, */*; q=0.01")
            .header("X-Requested-With", "XMLHttpRequest").header("Referer", loginUrl).get().build(), "2-公钥")
        if (keyResp.status != 200) throw JwxtException.Protocol("教务公钥接口返回 HTTP ${keyResp.status}")
        val pub = runCatching { JSONObject(keyResp.body) }.getOrNull()
            ?: throw JwxtException.Protocol("教务公钥响应不是 JSON（登录流程可能改了）")
        val modulus = pub.optString("modulus").trim()
        val exponent = pub.optString("exponent").trim()
        if (modulus.isEmpty() || exponent.isEmpty()) throw JwxtException.Protocol("教务公钥响应缺少 modulus/exponent")
        val encrypted = encryptRsaPassword(password, modulus, exponent)

        val form = FormBody.Builder().add("csrftoken", csrf).add("yhm", user).add("mm", encrypted).build()
        // 不自动跟随重定向：需要先看到服务器的 Location 和它有没有下发新 Cookie。
        val followDisabled = baseClient.newBuilder().cookieJar(jar).followRedirects(false).build()
        val post = exec(followDisabled, Request.Builder().url("$baseUrl/xtgl/login_slogin.html?time=$now")
            .header("User-Agent", ua).header("Referer", loginUrl).post(form).build(), "3-提交登录")

        // 判断结果：提示、仍停在登录页且有登录表单 → 失败
        val tips = extractElementText(post.body, "tips")
        val hasLoginForm = Regex("name\\s*=\\s*[\"']yhm[\"']").containsMatchIn(post.body)
        val tipsLower = tips.lowercase()
        if (tips.isNotEmpty() && (tipsLower.contains("密码") || tipsLower.contains("验证码") || tipsLower.contains("用户") || tipsLower.contains("登录") || tipsLower.contains("失败") || tipsLower.contains("错误"))) {
            if (tipsLower.contains("验证码")) throw JwxtException.NeedVerification(tips)
            throw JwxtException.WrongCredentials(tips)
        }
        if (post.status == 200 && hasLoginForm) {
            throw JwxtException.WrongCredentials(tips.ifBlank { "教务仍停在登录页：学号或密码可能不对" })
        }
        AppLog.i("登录提交后：HTTP ${post.status}，响应长度=${post.body.length}，Location=${(post.location ?: "").replace(Regex("\\?.*$"), "?…")}，Cookie=${jar.names().joinToString(",").ifBlank { "(无)" }}")

        // 关键点：本校教务的登录成功响应是 302，但 Location 写的是 http:// 开头的同一登录地址。
        // 直接按 http 跟随会把会话暴露在明文上；不跟随又到不了登录后的落地页。
        // 做法：同样路径改成 https 再访问一次，让服务器在 HTTPS 上把登录后的页面发给我们。
        val loc = post.location
        if (post.status in 300..399 && !loc.isNullOrBlank()) {
            val httpsLoc = when {
                loc.startsWith("http://", ignoreCase = true) && loc.contains("xk.huel.edu.cn") -> "https://" + loc.substring("http://".length)
                loc.startsWith("/") -> "https://xk.huel.edu.cn$loc"
                else -> loc
            }
            AppLog.i("登录重定向落到（HTTPS 化）：${httpsLoc.replace(Regex("\\?.*$"), "?…")}，尝试访问登录后落地页")
        }

        // 用同一会话访问登录后的主菜单页，确认会话真的建立了（仍是登录页 = 没登进去）
        val menu = exec(client, Request.Builder().url("$baseUrl/xtgl/index_initMenu.html")
            .header("User-Agent", ua).header("Referer", loginUrl).get().build(), "3b-登录校验")
        val menuIsLoginPage = menu.finalUrl.contains("login_slogin", ignoreCase = true) ||
            (menu.location ?: "").contains("login_slogin", ignoreCase = true) ||
            Regex("name\\s*=\\s*[\"']yhm[\"']").containsMatchIn(menu.body)
        AppLog.i("登录后访问主菜单页：HTTP ${menu.status}，落到登录页=$menuIsLoginPage，响应长度=${menu.body.length}，Cookie=${jar.names().joinToString(",").ifBlank { "(无)" }}")
        if (menuIsLoginPage || menu.status >= 400 || menu.body.isEmpty()) {
            throw JwxtException.WrongCredentials(
                "教务未建立登录会话（提交后又被导回登录页）。原因可能是这次提交没有被受理，" +
                    "或账号被要求验证码/二次验证。请先用手机浏览器登录教务确认；" +
                    "若浏览器能正常登录，请把「我的→诊断日志」发给开发者。")
        }
        // 成功：落掉会话
        session = client
        loggedInAccount = user
    }

    /** 2) 拉取课表原始 JSON（正方的 kbList 结构），返回解析后的课程 + 学期信息原文。 */
    data class ScheduleFetch(
        val courses: List<RawCourse>,
        val rawJson: String,
        val studentName: String = "",
        val studentId: String = "",
    )

    fun fetchSchedule(account: String, term: TermSpec): ScheduleFetch {
        val client = session ?: throw JwxtException.SessionExpired("还没登录教务")
        val user = account.trim()
        val xqm = termCode(term.term)
        val ua = webViewUa.ifBlank { DESKTOP_UA }
        val su = if (user.isNotBlank()) "&su=${java.net.URLEncoder.encode(user, "UTF-8")}" else ""
        val url = "$baseUrl/kbcx/xskbcx_cxXsKb.html?gnmkdm=N2151$su"
        val form = FormBody.Builder().add("xnm", term.xnm.toString()).add("xqm", xqm).add("kzlx", "ck").build()
        val r = exec(client, Request.Builder().url(url).header("User-Agent", ua)
            .header("Referer", "$baseUrl/kbcx/xskbcx_cxXsKb.html?gnmkdm=N2151")
            .header("X-Requested-With", "XMLHttpRequest").post(form).build(), "4-课表")
        val text = r.body.trim()
        if (text.startsWith("{") && text.contains("kbList")) {
            val root = JSONObject(text)
            val xsxx = root.optJSONObject("xsxx")
            val name = xsxx?.optString("XM")?.trim().orEmpty()
            val sid = xsxx?.optString("XH")?.trim().orEmpty()
            return ScheduleFetch(parseRawSchedule(text), text, name, sid)
        }
        val tips = extractElementText(r.body, "tips")
        if (tips.isNotBlank()) throw JwxtException.SessionExpired("教务说：$tips")
        if (r.finalUrl.contains("login_slogin", ignoreCase = true)) throw JwxtException.SessionExpired("教务会话已过期")
        if (text.startsWith("{") && (text.contains("xsxx") || text.contains("kbList"))) {
            // 空课表：{} 或 {"kbList":[]}
            return ScheduleFetch(emptyList(), text)
        }
        val brief = r.body.take(80).replace("\n", " ").trim()
        throw JwxtException.SessionExpired("课表接口返回 HTTP ${r.status}，内容：${brief.ifBlank { "(空)" }}")
    }

    /** 3) 可选：从教务首页/校历接口尝试解析开学日期；解析不到返回空串（界面会请用户手动设置）。 */
    fun fetchTermStart(term: TermSpec): String {
        val client = session ?: return ""
        for (path in CALENDAR_PATHS) {
            try {
                val r = exec(client, Request.Builder().url("$baseUrl$path").header("User-Agent", webViewUa.ifBlank { DESKTOP_UA }).get().build(), "5-校历", timeoutMs = 9000)
                val m = CAL_RE.find(r.body) ?: continue
                val year = m.groupValues[1].toIntOrNull() ?: continue
                val tn = m.groupValues[3].toIntOrNull() ?: continue
                if (year == term.xnm && tn == term.term) return m.groupValues[4]
            } catch (_: Exception) { continue }
        }
        return ""
    }

    /**
     * 只读：查询某个学期的成绩。复用当前网页登录会话，不向教务写任何数据。
     * 接口：POST /cjcx/cjcx_cxDgXscj.html?doType=query&gnmkdm=N305005（新版正方）。
     * 返回原始 items JSON 文本；若会话失效或返回异常，抛 JwxtException.SessionExpired / Protocol。
     */
    fun fetchGrades(term: TermSpec): String {
        val client = session ?: throw JwxtException.SessionExpired("还没登录教务")
        val ua = webViewUa.ifBlank { DESKTOP_UA }
        val xqm = termCode(term.term)
        val now = System.currentTimeMillis()
        val url = "$baseUrl/cjcx/cjcx_cxDgXscj.html?doType=query&gnmkdm=N305005"
        val form = FormBody.Builder()
            .add("xnm", term.xnm.toString()).add("xqm", xqm)
            .add("_search", "false").add("nd", now.toString())
            .add("queryModel.showCount", "100").add("queryModel.currentPage", "1")
            .add("queryModel.sortName", "").add("queryModel.sortOrder", "asc").add("time", "0")
            .build()
        val r = exec(client, Request.Builder().url(url).header("User-Agent", ua)
            .header("Referer", "$baseUrl/cjcx/cjcx_cxDgXscj.html?gnmkdm=N305005")
            .header("X-Requested-With", "XMLHttpRequest").post(form).build(), "6-成绩")
        return checkedQueryJson(r, "成绩")
    }

    /** 只读：查询某个学期的考试安排。接口：POST /kwgl/kscx_cxXsksxxIndex.html?doType=query&gnmkdm=N358105。 */
    fun fetchExams(term: TermSpec): String {
        val client = session ?: throw JwxtException.SessionExpired("还没登录教务")
        val ua = webViewUa.ifBlank { DESKTOP_UA }
        val xqm = termCode(term.term)
        val now = System.currentTimeMillis()
        val url = "$baseUrl/kwgl/kscx_cxXsksxxIndex.html?doType=query&gnmkdm=N358105"
        val form = FormBody.Builder()
            .add("xnm", term.xnm.toString()).add("xqm", xqm)
            .add("_search", "false").add("nd", now.toString())
            .add("queryModel.showCount", "100").add("queryModel.currentPage", "1")
            .add("queryModel.sortName", "").add("queryModel.sortOrder", "asc").add("time", "0")
            .build()
        val r = exec(client, Request.Builder().url(url).header("User-Agent", ua)
            .header("Referer", "$baseUrl/kwgl/kscx_cxXsksxxIndex.html?gnmkdm=N358105")
            .header("X-Requested-With", "XMLHttpRequest").post(form).build(), "7-考试")
        return checkedQueryJson(r, "考试")
    }

    /**
     * 只读：查询空闲教室（自动刷新使用）。复用当前网页会话；
     * 按官方页面相同规则试探校区/学期代码并分页，返回合并后的 {"items":[...],"totalCount":N} JSON。
     * 不调用任何写接口。
     */
    fun fetchEmptyRooms(query: RoomQuery, term: TermSpec): String {
        val client = session ?: throw JwxtException.SessionExpired("还没登录教务")
        val ua = webViewUa.ifBlank { DESKTOP_UA }
        val xqms = listOf(termCode(term.term), "12", "3", "16").distinct()
        val xqhs = listOf("1", "2", "01", "02").distinct()
        val zcd = 1 shl (query.week.coerceIn(1, 25) - 1)
        val jcd = ((query.startPeriod - 1) until query.endPeriod.coerceAtMost(13)).fold(0) { acc, bit -> acc or (1 shl bit) }
        val refer = "$baseUrl/jwglxt/cdjy/cdjy_cxKxcdlb.html?gnmkdm=N2155&layout=default"
        val url = "$baseUrl/jwglxt/cdjy/cdjy_cxKxcdlb.html?doType=query&gnmkdm=N2155"
        var sawValidJson = false
        for (xqh in xqhs) {
            for (xqm in xqms) {
                val all = JSONArray()
                val seen = HashSet<String>()
                var total = -1
                var stop = false
                for (page in 1..30) {
                    if (stop) break
                    val form = FormBody.Builder()
                        .add("zd_fzdm", "N211205-kxcdlb").add("xnm", term.xnm.toString()).add("xqm", xqm).add("xqh_id", xqh)
                        .add("jyfs", "0").add("syr", "").add("syrxm", "").add("cdmc", "").add("qszws", "").add("jszws", "")
                        .add("cdlb_id", "").add("cdejlb_id", "").add("cd_id", "").add("lh", "").add("cdjylx", "")
                        .add("sfbhkc", "").add("sfkpk", "").add("sfkjy", "")
                        .add("zcd", zcd.toString()).add("xqj", query.day.toString()).add("jcd", jcd.toString())
                        .add("sidx", "cdbh").add("sord", "asc").add("page", page.toString()).add("rows", "20")
                        .add("queryModel.showCount", "20").add("queryModel.currentPage", page.toString())
                        .build()
                    val r = try {
                        exec(
                            client,
                            Request.Builder().url(url).header("User-Agent", ua).header("Referer", refer)
                                .header("X-Requested-With", "XMLHttpRequest").post(form).build(),
                            "8-空闲教室",
                        )
                    } catch (e: Exception) {
                        stop = true
                        break
                    }
                    if (r.finalUrl.contains("login_slogin", ignoreCase = true) || (r.body.contains("login_slogin") && !r.body.trim().startsWith("{"))) {
                        throw JwxtException.SessionExpired("教务会话已过期")
                    }
                    val obj = runCatching { JSONObject(r.body) }.getOrNull()
                    if (obj == null) {
                        stop = true
                        break
                    }
                    val arr = obj.optJSONArray("items") ?: obj.optJSONArray("rows")
                    if (arr == null) {
                        stop = true
                        break
                    }
                    sawValidJson = true
                    if (arr.length() == 0) break
                    var added = 0
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i) ?: continue
                        val key = item.toString()
                        if (seen.add(key)) {
                            all.put(item)
                            added += 1
                        }
                    }
                    val tc = obj.optString("totalCount").toIntOrNull() ?: obj.optInt("totalCount", 0)
                    val rc = obj.optString("records").toIntOrNull() ?: obj.optInt("records", 0)
                    if (tc > 0) total = tc else if (rc > 0) total = rc
                    if (added == 0) stop = true
                    if (total > 0 && all.length() >= total) stop = true
                    if (page < 30) runCatching { Thread.sleep(50) }
                }
                if (all.length() > 0) {
                    return JSONObject().put("items", all).put("totalCount", if (total > 0) total else all.length()).toString()
                }
            }
        }
        if (!sawValidJson) throw JwxtException.Network("空闲教室接口没有返回有效数据")
        return JSONObject().put("items", JSONArray()).put("totalCount", 0).toString()
    }

    private fun checkedQueryJson(r: HttpResult, what: String): String {
        val text = r.body.trim()
        if (text.startsWith("{") && (text.contains("\"items\"") || text.contains("\"totalResult\"") || text.contains("\"totalSize\""))) return text
        val tips = extractElementText(r.body, "tips")
        if (tips.isNotBlank()) throw JwxtException.SessionExpired("教务说：$tips")
        if (r.finalUrl.contains("login_slogin", ignoreCase = true)) throw JwxtException.SessionExpired("教务会话已过期")
        val brief = r.body.take(80).replace("\n", " ").trim()
        throw JwxtException.SessionExpired("$what 接口返回 HTTP ${r.status}，内容：${brief.ifBlank { "(空)" }}")
    }

    /** 供诊断日志使用：不包含任何凭据。 */
    fun debugSummary(): String = "JwxtClient(base=$baseUrl, loggedIn=${session != null})"

    companion object {
        const val DEFAULT_BASE = "https://xk.huel.edu.cn/jwglxt"
        const val DESKTOP_UA = "Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/62.0.3202.89 Safari/537.36"
        private val CALENDAR_PATHS = listOf("/xtgl/index_cxAreaFive.html", "/xtgl/index_cxAreaFive.html?localeKey=zh_CN")
        private val CAL_RE = Regex("(\\d{4})-(\\d{4})学年\\s*(\\d+)\\s*学期\\s*[（(]\\s*(\\d{4}-\\d{1,2}-\\d{1,2})\\s*至")

        private val CSRF_INPUT_RE = Regex("<input[^>]*?(?:id|name)\\s*=\\s*[\"']csrftoken[\"'][^>]*>", RegexOption.IGNORE_CASE)
        private val ATTR_VALUE_RE = Regex("value\\s*=\\s*[\"']([^\"']*)[\"']")
        private val TIPS_RE = Regex("<([a-z0-9]+)[^>]*\\bid\\s*=\\s*[\"']tips[\"'][^>]*>(.*?)</\\1>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        private val HTML_TAG_RE = Regex("<[^>]+>")
        private val DIGITS_RE = Regex("\\d+")

        fun extractCsrfToken(html: String): String? {
            val tag = CSRF_INPUT_RE.find(html)?.value ?: return null
            val v = ATTR_VALUE_RE.find(tag)?.groupValues?.getOrNull(1)?.trim()
            return v?.takeIf { it.isNotEmpty() }
        }

        /** 取 id 匹配的元素的内部文本（去标签、解基本实体、压空白）。 */
        fun extractElementText(html: String, id: String): String {
            val re = Regex("<([a-z0-9]+)[^>]*\\bid\\s*=\\s*[\"']${Regex.escape(id)}[\"'][^>]*>(.*?)</\\1>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            val inner = re.find(html)?.groupValues?.getOrNull(2) ?: return ""
            return decodeBasicEntities(inner.replace(HTML_TAG_RE, " "))
        }

        private fun decodeBasicEntities(s: String): String = s
            .replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<")
            .replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'")
            .replace(Regex("\\s+"), " ").trim()

        /** 正方登录密码加密：RSA/ECB/PKCS1Padding，公钥为 Base64 编码的 modulus/exponent。 */
        fun encryptRsaPassword(password: String, modulusB64: String, exponentB64: String): String {
            val decoder = Base64.getDecoder()
            val modulus = BigInteger(1, decoder.decode(modulusB64.trim()))
            val exponent = BigInteger(1, decoder.decode(exponentB64.trim()))
            val key = KeyFactory.getInstance("RSA").generatePublic(RSAPublicKeySpec(modulus, exponent))
            val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            return Base64.getEncoder().encodeToString(cipher.doFinal(password.toByteArray(Charsets.UTF_8)))
        }

        fun termCode(term: Int): String = when (term) { 1 -> "3"; 2 -> "12"; 3 -> "16"; else -> "3" }

        /** 把正方的周次文本 ("1,2,5-16周单周" / "3-5,7" 等) 解析为周次列表。 */
        fun parseWeeks(text: String?): List<Int> {
            val s = text?.trim().orEmpty()
            if (s.isEmpty()) return emptyList()
            val out = sortedSetOf<Int>()
            for (partRaw in s.split(Regex("[,，;；、\\s]+"))) {
                val part = partRaw.trim()
                if (part.isEmpty()) continue
                // 去掉 “周”“单周”“双周”“(单)”“(双)” 等文字后再取数字
                val odd = part.contains("单")
                val even = part.contains("双")
                val cleaned = part.replace(Regex("[\u4e00-\u9fa5]+"), " ").replace(Regex("[（）()]"), " ")
                val nums = DIGITS_RE.findAll(cleaned).mapNotNull { it.value.toIntOrNull() }.toList()
                if (nums.isEmpty()) continue
                val start = nums.min()
                val end = nums.max()
                if (end - start > 30) continue // 明显不像周次范围，跳过防止异常数据
                for (w in start..end) {
                    if (w <= 0) continue
                    if (odd && w % 2 == 0) continue
                    if (even && w % 2 == 1) continue
                    out.add(w)
                }
            }
            return out.toList()
        }

        /** "1-2节" / "3-4" / "3,4" / "1-2,5-6" → 多个 (起,止) 节次。 */
        fun parseSections(text: String?): List<Pair<Int, Int>> {
            val s = text?.trim().orEmpty()
            if (s.isEmpty()) return emptyList()
            val out = ArrayList<Pair<Int, Int>>()
            val cleaned = s.replace("节", "").replace("第", "")
            for (chunk in cleaned.split(Regex("[,，;；、]"))) {
                val nums = DIGITS_RE.findAll(chunk).mapNotNull { it.value.toIntOrNull() }.filter { it in 1..15 }.toList()
                if (nums.isEmpty()) continue
                out.add(nums.min() to nums.max())
            }
            return out
        }

        /** 解析正方课表 JSON 为 RawCourse 列表。容错：未知字段忽略，不丢已知课程。 */
        fun parseRawSchedule(jsonText: String): List<RawCourse> {
            val root = JSONObject(jsonText)
            val kb = root.optJSONArray("kbList") ?: return emptyList()
            val merged = LinkedHashMap<String, RawCourse>()
            for (i in 0 until kb.length()) {
                val o = kb.optJSONObject(i) ?: continue
                val name = o.optString("kcmc").trim()
                if (name.isEmpty()) continue
                val day = parseWeekday(o.optString("xqj").trim().ifEmpty { o.optString("xqjmc") }) ?: continue
                val weeksText = o.optString("zcd").trim()
                val weeks = parseWeeks(weeksText)
                if (weeks.isEmpty()) continue
                val rawJc = o.optString("jcs").trim().ifEmpty { o.optString("jc").trim() }
                val sections = parseSections(rawJc)
                if (sections.isEmpty()) continue
                val place = o.optString("cdmc").trim()
                val teacher = o.optString("xm").trim()
                val jxbmc = o.optString("jxbmc").trim()
                val cxbj = o.optString("cxbj").trim()
                val kcxz = o.optString("kcxzmc").trim().ifEmpty { o.optString("kcxz").trim() }
                val isRetake = cxbj == "1" || cxbj.contains("重修") || kcxz.contains("重修") || jxbmc.contains("重修")
                val className = if (isRetake && !jxbmc.contains("重修")) (if (jxbmc.isNotEmpty()) "$jxbmc 重修" else "重修") else jxbmc
                for ((start, end) in sections) {
                    val key = "$name|$day|$start|$end|$place|$teacher|$className"
                    val prev = merged[key]
                    if (prev == null) {
                        merged[key] = RawCourse(name, teacher, place, day, start, end, weeks, weeksText, className)
                    } else {
                        merged[key] = prev.copy(weeks = (prev.weeks + weeks).distinct().sorted())
                    }
                }
            }
            return merged.values.sortedWith(compareBy({ it.dayOfWeek }, { it.startPeriod }, { it.endPeriod }, { it.name }))
        }

        /** 支持 "1" "周一"/"星期一" 等写法，返回 1..7。 */
        fun parseWeekday(text: String): Int? {
            val t = text.trim()
            if (t.isEmpty()) return null
            val digit = Regex("[1-7]").find(t)?.value?.toIntOrNull()
            if (digit != null) return digit
            val cn = mapOf('一' to 1, '二' to 2, '三' to 3, '四' to 4, '五' to 5, '六' to 6, '日' to 7, '天' to 7)
            for ((ch, n) in cn) if (t.contains(ch)) return n
            return null
        }

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS).writeTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true).followSslRedirects(false) // 不允许 HTTPS 被降级重定向到 HTTP（防密码走明文）
            .build()
    }
}
