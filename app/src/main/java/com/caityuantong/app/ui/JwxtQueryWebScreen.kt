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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.caityuantong.app.core.AppLog

private const val JWXT_HOST = "xk.huel.edu.cn"
private const val JWXT_LOGIN_URL = "https://$JWXT_HOST/jwglxt/xtgl/login_slogin.html"

/**
 * 教务只读查询（成绩 / 考试）的网页取数页。
 *
 * 思路和课表一致：内置学校官方登录页 → 用户自己登录 → 点底部「读取」按钮
 * → 在当前页面上下文用同源 fetch 调正方只读接口（带登录会话）→ 把 JSON 文本交给回调解析。
 *
 * 只调用只读查询接口，不向教务写任何数据；不保存、不读取用户输入的密码。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun JwxtQueryWebScreen(
    title: String,
    buttonLabel: String,
    /** 返回一段 JS：它负责在页面里发起只读查询，并把结果放到 window.__cytResult（字符串）。 */
    buildFetchJs: () -> String,
    busy: Boolean,
    error: String?,
    onResult: (String) -> Unit,
    onDismissError: () -> Unit,
    onExit: () -> Unit,
    /** 最多轮询多少次（每 0.5 秒一次）。空闲教室要试探校区/学期代码并分页，给更长的等待时间。 */
    timeoutPolls: Int = 16,
    /** 网页加载完成时回传教务 Cookie 串和 WebView UA，用于加密保存并自动刷新空闲教室。 */
    onSession: (cookieHeader: String, userAgent: String) -> Unit = { _, _ -> },
) {
    var progress by remember { mutableStateOf(0) }
    var currentUrl by remember { mutableStateOf(JWXT_LOGIN_URL) }
    var localError by remember { mutableStateOf<String?>(null) }
    var localHint by remember { mutableStateOf<String?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var httpsRewriteCount by remember { mutableStateOf(0) }
    var probing by remember { mutableStateOf(false) }

    // 系统返回键/手势返回：与顶栏返回一致，关闭本页而不是退出 App
    BackHandler { onExit() }

    fun collectCookies(): String {
        val cm = CookieManager.getInstance()
        try { cm.flush() } catch (_: Exception) { }
        val merged = LinkedHashMap<String, String>()
        val urls = listOf(
            "https://$JWXT_HOST/jwglxt/cjcx/cjcx_cxDgXscj.html",
            "https://$JWXT_HOST/jwglxt/kwgl/kscx_cxXsksxxIndex.html",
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

    fun onReadClick() {
        if (busy || probing) return
        val url = currentUrl
        val onLoginPage = url.contains("login_slogin", ignoreCase = true) || url.contains("/auth/", ignoreCase = true) ||
            url.contains("cas/login", ignoreCase = true) || url.isBlank()
        if (onLoginPage) {
            localHint = "看起来还没登录成功：请先在上方网页里完成登录，再点「$buttonLabel」。"
            return
        }
        // 注意：登录后教务可能把我们带到任何页面（首页/成绩页等），只要不是登录页就允许读取；是否真的取到数据由接口返回决定。
        val wv = webViewRef
        if (wv == null) { localHint = "网页还没准备好，请稍后再点。"; return }
        localHint = null; localError = null; onDismissError()
        probing = true
        val js = buildFetchJs()
        AppLog.i("只读查询[$title]：在网页会话中发起请求")
        wv.evaluateJavascript(js, null)
        val handler = Handler(Looper.getMainLooper())
        var polls = 0
        val pollTask = object : Runnable {
            override fun run() {
                if (!probing) return
                polls += 1
                if (polls > timeoutPolls) {
                    probing = false
                    AppLog.w("只读查询[$title]：等待超时")
                    localError = "读取超时，请重试；若一直超时请把诊断日志发给开发者。"
                    return
                }
                wv.evaluateJavascript("(window.__cytState||'') + '|' + ((window.__cytResult||'').length)") { raw ->
                    val s = (raw ?: "\"\"").trim().trim('"')
                    val parts = s.split("|")
                    val state = parts.getOrNull(0) ?: ""
                    if (state == "done") {
                        wv.evaluateJavascript("window.__cytResult||''") { jsonRaw ->
                            probing = false
                            val text = try { org.json.JSONTokener(jsonRaw ?: "\"\"").nextValue() as? String ?: "" } catch (_: Exception) { "" }
                            if (text.isBlank()) {
                                localError = "教务返回为空，可能会话已失效，请重新登录后再点「$buttonLabel」。"
                                return@evaluateJavascript
                            }
                            AppLog.i("只读查询[$title]：拿到响应，长度=${text.length}")
                            onResult(text)
                        }
                    } else if (state == "error") {
                        probing = false
                        localError = "请求失败，请确认已登录教务后再试。"
                    } else {
                        handler.postDelayed(this, 500)
                    }
                }
            }
        }
        handler.postDelayed(pollTask, 900)
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // 本页嵌在主界面 Scaffold 内：顶部/左右由外层处理，这里只给悬浮底栏留出底部空间
        Column(Modifier.fillMaxSize().embeddedSecondaryPageInset()) {
            AppTopBar(
                title = title,
                subtitle = if (busy) "正在解析…" else "学校官方网页 · 登录后点「$buttonLabel」",
                backDescription = "关闭并返回",
                onBack = { onExit() },
                actions = {
                    TextButton(onClick = { localError = null; localHint = null; webViewRef?.reload() }) { Text("刷新", fontSize = 13.sp) }
                },
            )
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            else if (progress in 1..99) LinearProgressIndicator(progress = { progress / 100f }, Modifier.fillMaxWidth())
            if (localError != null) {
                Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 3.dp)) {
                    NoticeBox(localError!!, MaterialTheme.colorScheme.onErrorContainer, MaterialTheme.colorScheme.errorContainer)
                }
            }
            if (error != null) {
                Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 3.dp)) {
                    NoticeBox(error, MaterialTheme.colorScheme.onErrorContainer, MaterialTheme.colorScheme.errorContainer)
                }
            }
            if (localHint != null) {
                Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 3.dp)) {
                    NoticeBox(localHint!!, MaterialTheme.colorScheme.onSecondaryContainer, MaterialTheme.colorScheme.secondaryContainer)
                }
            }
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
                                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                    val reqUrl = request?.url ?: return false
                                    val host = reqUrl.host ?: ""
                                    if (host != JWXT_HOST && !host.endsWith(".huel.edu.cn", ignoreCase = true)) {
                                        localError = "只允许访问学校系统（*.huel.edu.cn），已拦截站外地址：$host"
                                        return true
                                    }
                                    if (reqUrl.scheme.equals("http", ignoreCase = true)) {
                                        if (httpsRewriteCount >= 5) {
                                            localError = "学校网页反复要求从 HTTPS 跳回 HTTP，已停止以保证安全。"
                                            return true
                                        }
                                        httpsRewriteCount += 1
                                        val httpsUrl = "https://" + reqUrl.encodedAuthority + reqUrl.encodedPath + (reqUrl.encodedQuery?.let { "?$it" } ?: "")
                                        localError = null
                                        view?.loadUrl(httpsUrl)
                                        return true
                                    }
                                    localError = null
                                    return false
                                }
                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    progress = 5; currentUrl = url ?: ""
                                    // 页面已经跳转：之前“还没登录成功”的旧提示作废
                                    localHint = null
                                    AppLog.i("只读查询[$title]：开始加载 ${(url ?: "").substringBefore("?")}")
                                }
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    progress = 100; currentUrl = url ?: ""; httpsRewriteCount = 0
                                    AppLog.i("只读查询[$title]：加载完成 ${(url ?: "").substringBefore("?")}")
                                    val host = runCatching { android.net.Uri.parse(url ?: "").host }.getOrNull().orEmpty()
                                    if (host == JWXT_HOST || host.endsWith(".huel.edu.cn", ignoreCase = true)) {
                                        val cookie = collectCookies()
                                        if (cookie.contains("JSESSIONID")) {
                                            onSession(cookie, view?.settings?.userAgentString.orEmpty())
                                        }
                                    }
                                }
                                override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: android.webkit.WebResourceError?) {
                                    if (request?.isForMainFrame == true) {
                                        val u = request.url?.toString() ?: ""
                                        val desc = error?.description?.toString() ?: "网络错误"
                                        if (desc.contains("CLEARTEXT", ignoreCase = true) && u.startsWith("http://", ignoreCase = true) && httpsRewriteCount < 5) {
                                            httpsRewriteCount += 1
                                            view?.loadUrl("https://" + u.substring("http://".length))
                                            return
                                        }
                                        localError = "网页加载失败：$desc（请确认手机已联网）"
                                    }
                                }
                            }
                            loadUrl(JWXT_LOGIN_URL)
                            webViewRef = this
                        }
                    },
                    update = { },
                )
            }
            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 12.dp, vertical = 8.dp)) {
                Button(onClick = { onReadClick() }, enabled = !busy && !probing, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(if (busy || probing) "正在读取…" else buttonLabel, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            try { webViewRef?.stopLoading(); webViewRef?.destroy() } catch (_: Exception) { }
        }
    }
}
