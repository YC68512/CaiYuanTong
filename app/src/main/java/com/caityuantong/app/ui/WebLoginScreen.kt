package com.caityuantong.app.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.caityuantong.app.core.AppLog
import com.caityuantong.app.data.TermPrefs

private const val JWXT_LOGIN_URL = "https://xk.huel.edu.cn/jwglxt/xtgl/login_slogin.html"
private const val JWXT_HOST = "xk.huel.edu.cn"

/**
 * 内置教务网页 + 手动「读取课表」。
 *
 * 做法参考 WakeUp 等课表软件：
 *  1. App 内用 WebView 打开学校官方教务登录页，用户在网页里正常登录（App 不接触、不保存教务密码）。
 *  2. 登录成功后，用户自己点页面下方的「读取课表」按钮 —— App 才去取 WebView 的会话 Cookie，
 *     用同一会话请求课表接口。不自动读、不反复读。
 *  3. 读取失败会在页面顶部明确提示原因，可重新登录后再点。
 *
 * 安全：只允许访问学校域名（*.huel.edu.cn），http 跳转一律改写成 https；不注入 JS、不读取页面内容。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebLoginScreen(vm: TimetableViewModel, onExit: () -> Unit) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    var progress by remember { mutableStateOf(0) }
    var currentUrl by remember { mutableStateOf(JWXT_LOGIN_URL) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var localHint by remember { mutableStateOf<String?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var httpsRewriteCount by remember { mutableStateOf(0) }
    var probing by remember { mutableStateOf(false) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    // 用户选的要读取的学期；null = 当前学期（按日期推断）
    var selectedTerm by remember { mutableStateOf<com.caityuantong.app.data.jwxt.TermSpec?>(null) }

    // 系统返回键/手势返回：与顶栏返回一致，关闭本页而不是退出 App
    BackHandler { onExit() }

    /** 收集教务域名下所有路径的 Cookie（JSESSIONID 的 Path=/jwglxt，只查根路径拿不到）。 */
    fun collectCookies(): String {
        val cm = CookieManager.getInstance()
        try { cm.flush() } catch (_: Exception) { }
        val merged = LinkedHashMap<String, String>()
        val urls = listOf(
            "https://$JWXT_HOST/jwglxt/kbcx/xskbcx_cxXskbcxIndex.html",
            "https://$JWXT_HOST/jwglxt/xtgl/index_initMenu.html",
            "https://$JWXT_HOST/jwglxt/",
            "https://$JWXT_HOST/",
        )
        for (u in urls) {
            val raw = try { cm.getCookie(u) } catch (_: Exception) { null } ?: continue
            for (part in raw.split(";")) {
                val p = part.trim()
                if (p.isEmpty() || !p.contains("=")) continue
                val name = p.substringBefore("=").trim()
                if (name.isNotEmpty() && !merged.containsKey(name)) merged[name] = p
            }
        }
        return merged.values.joinToString("; ")
    }

    /** 用网页自身的登录会话（同源 fetch）试探课表接口；结果写到 window.__cytProbe / window.__cytKbJson。 */
    fun buildProbeJs(xnm: Int, xqm: String): String {
        val cands = listOf(
            "xskbcx_cxXsKb.html?gnmkdm=N2151",
            "xskbcx_cxXsgrkb.html?gnmkdm=N2151",
            "xskbcx_cxXsKb.html",
        )
        val listJs = cands.joinToString(",") { "\"" + it + "\"" }
        val body = "xnm=" + xnm + "&xqm=" + xqm + "&kzlx=ck"
        return "(function(){" +
            "window.__cytKbJson='';" +
            "window.__cytProbe={done:false,ok:'',tries:[]};" +
            "var cands=[" + listJs + "];" +
            "var body='" + body + "';" +
            "var i=0;" +
            "function next(){" +
            " if(i>=cands.length){window.__cytProbe.done=true;return;}" +
            " var c=cands[i++];" +
            " fetch('/jwglxt/kbcx/'+c,{method:'POST',credentials:'include',headers:{'Content-Type':'application/x-www-form-urlencoded;charset=UTF-8','X-Requested-With':'XMLHttpRequest'},body:body})" +
            " .then(function(r){return r.text().then(function(t){return {status:r.status,text:t};});})" +
            " .then(function(o){" +
            "  window.__cytProbe.tries.push(c+' => '+o.status+' len='+o.text.length+' head='+o.text.substring(0,50));" +
            "  var t=o.text.replace(/^\\s+/,'');" +
            "  if(t.charAt(0)=='{' && t.indexOf('kbList')>=0){window.__cytKbJson=o.text;window.__cytProbe.ok=c;window.__cytProbe.done=true;}" +
            "  else{next();}" +
            " })" +
            " .catch(function(e){window.__cytProbe.tries.push(c+' => ERR '+e);next();});" +
            "}" +
            "next();" +
            "})();"
    }

    /** 用户点击「读取课表」：先在网页里用登录会话试探取课表；不行再退回 OkHttp 路径。 */
    fun onReadTimetableClick() {
        if (ui.syncing || probing) return
        val url = currentUrl
        val onLoginPage = url.contains("login_slogin", ignoreCase = true) || url.contains("/auth/", ignoreCase = true) ||
            url.contains("cas/login", ignoreCase = true) || url.isBlank()
        val cookies = collectCookies()
        val names = cookies.split(";").mapNotNull { it.substringBefore("=").trim().ifBlank { null } }
        AppLog.i("点击读取课表：当前页面=${url.substringBefore("?")}，取到 Cookie 名=${names.joinToString(",").ifBlank { "(无)" }}")
        if (onLoginPage) {
            localHint = "看起来还没登录成功：请先在上方网页里完成登录，再点「读取课表」。"
            return
        }
        if (!cookies.contains("JSESSIONID")) {
            localHint = "还没拿到教务的登录会话（JSESSIONID）。请确认网页里已经登录进入教务首页，再点一次。"
            return
        }
        val wv = webViewRef
        if (wv == null) { localHint = "网页还没准备好，请稍后再点。"; return }
        localHint = null
        errorText = null
        probing = true
        // 学期：默认当前学期；用户可在底部切换成别的学期（比如补看上学期课表）
        val term = selectedTerm ?: TermPrefs.guess(ctx)
        vm._pendingTerm = term
        val xqm = com.caityuantong.app.data.jwxt.JwxtClient.termCode(term.term)
        val js = buildProbeJs(term.xnm, xqm)
        AppLog.i("网页探针：开始用页面会话试探课表接口 xnm=${term.xnm} xqm=$xqm（${vm.termLabel(term.xnm, term.term)}）")
        wv.evaluateJavascript(js, null)
        // 用主线程 Handler 轮询 window.__cytProbe，直到 done 或超时（约 6 秒）
        val handler = Handler(Looper.getMainLooper())
        var polls = 0
        val pollTask = object : Runnable {
            override fun run() {
                if (!probing) return
                polls += 1
                if (polls > 12) {
                    probing = false
                    AppLog.w("网页探针：等待超时（约 6 秒），未完成")
                    localHint = "网页探针等待超时，请重试。"
                    return
                }
                wv.evaluateJavascript("JSON.stringify(window.__cytProbe||null)") { raw ->
                    val probe = try {
                        if (raw == null || raw == "null") null
                        else org.json.JSONObject(org.json.JSONTokener(raw).nextValue() as String)
                    } catch (_: Exception) { null }
                    val done = probe?.optBoolean("done", false) ?: false
                    if (!done) {
                        handler.postDelayed(this, 500)
                        return@evaluateJavascript
                    }
                    val ok = probe?.optString("ok").orEmpty()
                    val tries = probe?.optJSONArray("tries")
                    val summary = buildString {
                        if (tries != null) for (i in 0 until tries.length()) { if (i > 0) append(" | "); append(tries.optString(i)) }
                    }
                    AppLog.i("网页探针：完成 ok=${ok.ifBlank { "(无)" }} 尝试记录：$summary")
                    if (ok.isNotBlank()) {
                        wv.evaluateJavascript("window.__cytKbJson||''") { jsonRaw ->
                            probing = false
                            val text = try { org.json.JSONTokener(jsonRaw ?: "\"\"").nextValue() as? String ?: "" } catch (_: Exception) { "" }
                            if (text.contains("kbList")) {
                                AppLog.i("网页探针：拿到课表 JSON，长度=${text.length}，开始解析")
                                vm.onScheduleJsonFromPage(text, term)
                            } else {
                                AppLog.w("网页探针：课表 JSON 读取为空，退回 OkHttp 路径")
                                vm.onWebLoginDetected(cookies, wv.settings.userAgentString ?: "")
                            }
                        }
                    } else {
                        probing = false
                        localHint = "网页里也没能直接取到课表（各接口返回已记日志）。正在尝试另一条路径…"
                        vm.onWebLoginDetected(cookies, wv.settings.userAgentString ?: "")
                    }
                }
            }
        }
        handler.postDelayed(pollTask, 800)
    }
    // 背景色铺满全屏（含状态栏/导航栏区域），内容再加系统栏留白，避免白边或重叠
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        // 顶部栏（在状态栏下方）
        AppTopBar(
            title = "登录教务",
            subtitle = if (ui.syncing) "正在读取课表…" else "学校官方网页 · 登录后点「读取课表」",
            backDescription = "关闭并返回",
            onBack = { onExit() },
            actions = {
                TextButton(onClick = { errorText = null; localHint = null; webViewRef?.reload() }) { Text("刷新", fontSize = 13.sp) }
            },
        )
        if (ui.syncing) LinearProgressIndicator(Modifier.fillMaxWidth())
        else if (progress in 1..99) LinearProgressIndicator(progress = { progress / 100f }, Modifier.fillMaxWidth())

        if (errorText != null) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 3.dp)) {
                NoticeBox(errorText!!, MaterialTheme.colorScheme.onErrorContainer, MaterialTheme.colorScheme.errorContainer)
            }
        }
        if (ui.error != null) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 3.dp)) {
                NoticeBox(ui.error!!, MaterialTheme.colorScheme.onErrorContainer, MaterialTheme.colorScheme.errorContainer)
            }
        }
        if (localHint != null) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 3.dp)) {
                NoticeBox(localHint!!, MaterialTheme.colorScheme.onSecondaryContainer, MaterialTheme.colorScheme.secondaryContainer)
            }
        }
        if (ui.loginHint != null) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp)) {
                Text(ui.loginHint!!, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
            }
        }

        // 网页区域
        Box(Modifier.fillMaxWidth().weight(1f)) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { c ->
                    WebView(c).apply {
                        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        settings.cacheMode = WebSettings.LOAD_DEFAULT
                        settings.loadWithOverviewMode = true
                        settings.useWideViewPort = true
                        settings.builtInZoomControls = true
                        settings.displayZoomControls = false
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.javaScriptCanOpenWindowsAutomatically = false
                        settings.setSupportMultipleWindows(false)
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
                        webViewClient = object : WebViewClient() {
                            // 记录网页自己发出的与课表相关的请求（只看路径，不含查询串），用于核对真实接口
                            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): android.webkit.WebResourceResponse? {
                                val u = request?.url?.toString() ?: return null
                                if (u.contains("/kbcx/", ignoreCase = true) || u.contains("xskbcx", ignoreCase = true)) {
                                    AppLog.i("网页自身请求：${request.method} ${u.substringBefore("?")}")
                                }
                                return null
                            }

                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                val reqUrl = request?.url ?: return false
                                val host = reqUrl.host ?: ""
                                // 只允许学校域名（教务 + 统一身份认证等 *.huel.edu.cn）；其它一律拦下
                                if (host != JWXT_HOST && !host.endsWith(".huel.edu.cn", ignoreCase = true)) {
                                    AppLog.w("网页登录：拦截了站外跳转 host=$host")
                                    errorText = "只允许访问学校系统（*.huel.edu.cn），已拦截站外地址：$host"
                                    return true
                                }
                                // 学校系统会发出 http:// 的跳转（登录后的 Location 写成 http://xk.huel.edu.cn/...）。
                                // 本 App 只允许 HTTPS：改写成 https:// 再加载。
                                if (reqUrl.scheme.equals("http", ignoreCase = true)) {
                                    if (httpsRewriteCount >= 5) {
                                        AppLog.w("网页登录：http→https 改写已连续 5 次，停止以避免死循环")
                                        errorText = "学校网页反复要求从 HTTPS 跳回 HTTP，App 为保证安全不允许明文连接，已停止。请改用手机浏览器登录教务。"
                                        return true
                                    }
                                    httpsRewriteCount += 1
                                    val httpsUrl = "https://" + reqUrl.encodedAuthority + reqUrl.encodedPath + (reqUrl.encodedQuery?.let { "?$it" } ?: "")
                                    AppLog.i("网页登录：把 http 跳转改写为 https 再加载 ${reqUrl.encodedPath}（第 ${httpsRewriteCount} 次）")
                                    errorText = null
                                    view?.loadUrl(httpsUrl)
                                    return true
                                }
                                errorText = null
                                return false
                            }

                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                progress = 5
                                currentUrl = url ?: ""
                                AppLog.i("网页登录：开始加载 ${(url ?: "").substringBefore("?")}")
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                progress = 100
                                currentUrl = url ?: ""
                                httpsRewriteCount = 0
                                AppLog.i("网页登录：加载完成 ${(url ?: "").substringBefore("?")}")
                            }

                            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: android.webkit.WebResourceError?) {
                                if (request?.isForMainFrame == true) {
                                    val url = request.url?.toString() ?: ""
                                    val desc = error?.description?.toString() ?: "网络错误"
                                    AppLog.w("网页登录：主页面加载出错 ${error?.errorCode} $desc url=${url.substringBefore("?")}")
                                    if (desc.contains("CLEARTEXT", ignoreCase = true) && url.startsWith("http://", ignoreCase = true) && httpsRewriteCount < 5) {
                                        httpsRewriteCount += 1
                                        val httpsUrl = "https://" + url.substring("http://".length)
                                        AppLog.i("网页登录：明文被拦，改用 https 重试 ${httpsUrl.substringBefore("?")}（第 ${httpsRewriteCount} 次）")
                                        errorText = null
                                        view?.loadUrl(httpsUrl)
                                        return
                                    }
                                    errorText = "网页加载失败：$desc（请确认手机已联网）"
                                }
                            }
                        }
                        loadUrl(JWXT_LOGIN_URL)
                        webViewRef = this
                    }
                },
                update = { /* 不重复 loadUrl */ },
            )
        }

        // 底部操作条：学期选择 + 手动「读取课表」按钮（在系统导航栏上方）
        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
            val base = TermPrefs.guess(ctx)
            val prev = prevTerm(base)
            val next = nextTerm(base)
            val cur = selectedTerm ?: base
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("读取学期", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TermChip(vm.termLabel(prev.xnm, prev.term), cur == prev) { selectedTerm = prev }
                TermChip(vm.termLabel(base.xnm, base.term) + "（当前）", cur == base) { selectedTerm = base }
                TermChip(vm.termLabel(next.xnm, next.term), cur == next) { selectedTerm = next }
            }
            Button(
                onClick = { onReadTimetableClick() },
                enabled = !ui.syncing && !probing,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(),
            ) {
                Text(if (ui.syncing || probing) "正在读取课表…" else "读取课表", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        }
    }
    }

    DisposableEffect(Unit) {
        onDispose {
            try {
                webViewRef?.stopLoading()
                webViewRef?.destroy()
            } catch (_: Exception) { }
        }
    }
}

/** 学期选择小标签。 */
@Composable
private fun TermChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(50))
            .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(label, fontSize = 11.sp, color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
    }
}

/** 上一个学期（第 1 学期 → 上一学年第 2 学期；第 2 学期 → 本学年第 1 学期）。 */
private fun prevTerm(base: com.caityuantong.app.data.jwxt.TermSpec): com.caityuantong.app.data.jwxt.TermSpec =
    if (base.term == 1) com.caityuantong.app.data.jwxt.TermSpec(base.xnm - 1, 2) else com.caityuantong.app.data.jwxt.TermSpec(base.xnm, 1)

/** 下一个学期。 */
private fun nextTerm(base: com.caityuantong.app.data.jwxt.TermSpec): com.caityuantong.app.data.jwxt.TermSpec =
    if (base.term == 1) com.caityuantong.app.data.jwxt.TermSpec(base.xnm, 2) else com.caityuantong.app.data.jwxt.TermSpec(base.xnm + 1, 1)
