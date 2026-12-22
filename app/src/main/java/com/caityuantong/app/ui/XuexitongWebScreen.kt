package com.caityuantong.app.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.caityuantong.app.core.AppLog

private const val XUEXITONG_LOGIN_URL = "https://i.chaoxing.com"

/** 学习通（超星）相关域名：登录页、资源、接口等。 */
private val XUEXITONG_HOST_SUFFIXES = listOf(
    "chaoxing.com", "xuexitong.com", "chaoxing.cn", "cld.pt", "sslibrary.com", "chaoxing.org",
)

private fun isXuexitongHost(host: String): Boolean =
    XUEXITONG_HOST_SUFFIXES.any { host.equals(it, ignoreCase = true) || host.endsWith(".$it", ignoreCase = true) }

/**
 * 学习通网页登录（探测版）。
 *
 * 目的：和教务一样，App 内用 WebView 打开学习通官方网页，由用户自己登录（App 不接触、不保存密码）；
 * 登录后，本页会记录页面发出的数据请求（只看 URL 的域名+路径，不含查询参数与内容），
 * 用来确认「待交作业、未完成测验、近期考试、课程公告」分别来自哪些只读接口。
 * 目前只做观察与记录，不改动学习通里的任何数据。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun XuexitongWebScreen(vm: XuexitongViewModel, onExit: () -> Unit) {
    val ui by vm.ui.collectAsStateWithLifecycle()

    // 系统返回键/手势返回：与顶栏返回一致，关闭本页而不是退出 App
    BackHandler { onExit() }

    // 读取完成后自动关闭网页层、回到学习页看结果
    androidx.compose.runtime.LaunchedEffect(ui.closeWebRequested) {
        if (ui.closeWebRequested) { vm.consumeCloseWeb(); onExit() }
    }
    var progress by remember { mutableStateOf(0) }
    var currentUrl by remember { mutableStateOf(XUEXITONG_LOGIN_URL) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var loggedIn by remember { mutableStateOf(false) }
    var requestCount by remember { mutableStateOf(0) }
    var xhrLines by remember { mutableStateOf<List<String>>(emptyList()) }
    var rewriteCount by remember { mutableStateOf(0) }

    fun looksLoggedIn(url: String): Boolean {
        val u = url.lowercase()
        if (u.contains("passport") || u.contains("/login") || u.contains("sso") || u.contains("cas")) return false
        return isXuexitongHost(android.net.Uri.parse(url).host ?: "")
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // 本页嵌在主界面 Scaffold 内：顶部/左右由外层处理，这里只给悬浮底栏留出底部空间
        Column(Modifier.fillMaxSize().embeddedSecondaryPageInset()) {
            AppTopBar(
                title = "学习通",
                subtitle = if (loggedIn) "已登录 · 只读取作业 / 考试 / 通知" else "官方网页 · 请用你自己的学习通账号登录",
                backDescription = "关闭并返回",
                onBack = { onExit() },
                actions = {
                    TextButton(onClick = { errorText = null; webViewRef?.reload() }) { Text("刷新", fontSize = 13.sp) }
                },
            )
            if (progress in 1..99) LinearProgressIndicator(progress = { progress / 100f }, Modifier.fillMaxWidth())
            if (errorText != null) {
                Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 3.dp)) {
                    NoticeBox(errorText!!, MaterialTheme.colorScheme.onErrorContainer, MaterialTheme.colorScheme.errorContainer)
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
                            // 学习通网页版（fe.chaoxing.com/front/webim 等）是桌面宽度布局，没有做手机适配。
                            // 让它按桌面宽度渲染，再整体缩放到手机屏幕宽度：用桌面 UA + 宽视口 + overview 缩放。
                            settings.userAgentString = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
                            settings.loadWithOverviewMode = true
                            settings.useWideViewPort = true
                            settings.textZoom = 100
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.javaScriptCanOpenWindowsAutomatically = true
                            settings.setSupportMultipleWindows(true)
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                    val reqUrl = request?.url ?: return false
                                    val host = reqUrl.host ?: ""
                                    if (!isXuexitongHost(host)) {
                                        AppLog.w("学习通网页：拦截了站外跳转 host=$host")
                                        errorText = "只允许访问学习通相关页面，已拦截站外地址：$host"
                                        return true
                                    }
                                    // 学习通登录成功后跳转地址常是 http://（如 http://i.chaoxing.com/base）。
                                    // App 只允许 HTTPS：把学习通域名的 http 跳转改写为 https 再加载。
                                    if (reqUrl.scheme.equals("http", ignoreCase = true)) {
                                        if (rewriteCount >= 6) {
                                            AppLog.w("学习通网页：http→https 改写已连续 6 次，停止")
                                            errorText = "学习通页面反复要求从 HTTPS 跳回 HTTP，为保证安全已停止。"
                                            return true
                                        }
                                        rewriteCount += 1
                                        val httpsUrl = "https://" + reqUrl.encodedAuthority + reqUrl.encodedPath + (reqUrl.encodedQuery?.let { "?$it" } ?: "")
                                        AppLog.i("学习通网页：把 http 跳转改写为 https 再加载 ${reqUrl.encodedPath}（第 ${rewriteCount} 次）")
                                        errorText = null
                                        view?.loadUrl(httpsUrl)
                                        return true
                                    }
                                    errorText = null
                                    return false
                                }
                                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                                    // 只观察 XHR/fetch 类数据请求（GET/POST 非静态资源），记录方法 + 域名 + 路径（去掉查询串）
                                    try {
                                        val u = request?.url ?: return null
                                        val path = u.path ?: ""
                                        if (path.contains("/static/") || path.matches(Regex(".*\\.(js|css|png|jpg|jpeg|gif|webp|svg|woff2?|ttf|ico)$", RegexOption.IGNORE_CASE))) return null
                                        if (request.method.equals("GET", true) || request.method.equals("POST", true)) {
                                            val line = "${request.method} ${u.host}$path"
                                            val now = System.currentTimeMillis()
                                            if (now - lastLogAt > 250 || lastLogged != line) {
                                                lastLogAt = now; lastLogged = line
                                                AppLog.i("学习通请求：$line")
                                                requestCount += 1
                                                if (xhrLines.size < 80) xhrLines = xhrLines + line
                                            }
                                        }
                                    } catch (_: Exception) { }
                                    return null
                                }
                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    progress = 5; currentUrl = url ?: ""
                                    AppLog.i("学习通网页：开始加载 ${(url ?: "").substringBefore("?")}")
                                }
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    progress = 100; currentUrl = url ?: ""
                                    val u = url ?: ""
                                    AppLog.i("学习通网页：加载完成 ${u.substringBefore("?")}")
                                    if (!loggedIn && looksLoggedIn(u) && u.startsWith("https://", ignoreCase = true)) {
                                        loggedIn = true
                                        AppLog.i("学习通网页：看起来已登录（当前页面 ${u.substringBefore("?")}），准备读取只读数据")
                                        // 取学习通域名的 Cookie 交给聚合逻辑（只读查询）
                                        val cm = CookieManager.getInstance()
                                        try { cm.flush() } catch (_: Exception) { }
                                        val hosts = listOf("https://i.chaoxing.com", "https://mooc1.chaoxing.com", "https://mooc1-api.chaoxing.com", "https://notice.chaoxing.com", "https://mooc2-ans.chaoxing.com", "https://kb.chaoxing.com")
                                        val merged = LinkedHashMap<String, String>()
                                        for (h in hosts) {
                                            val raw = try { cm.getCookie(h) } catch (_: Exception) { null } ?: continue
                                            for (part in raw.split(";")) {
                                                val p = part.trim()
                                                if (p.isEmpty() || !p.contains("=")) continue
                                                val name = p.substringBefore("=").trim()
                                                if (name.isNotEmpty() && !merged.containsKey(name)) merged[name] = p
                                            }
                                        }
                                        if (merged.isNotEmpty()) {
                                            val header = merged.values.joinToString("; ")
                                            AppLog.i("学习通网页：取到 Cookie 名=${merged.keys.joinToString(",").take(150)}")
                                            vm.onWebLoggedIn(header)
                                        } else {
                                            AppLog.w("学习通网页：已登录但没取到 Cookie")
                                        }
                                    }
                                }
                                override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: android.webkit.WebResourceError?) {
                                    if (request?.isForMainFrame == true) {
                                        val u = request.url?.toString() ?: ""
                                        val desc = error?.description?.toString() ?: "网络错误"
                                        AppLog.w("学习通网页：主页面加载出错 ${error?.errorCode} $desc url=${u.substringBefore("?")}")
                                        // 明文被拦：把学习通域名的 http 地址改成 https 重试
                                        if (desc.contains("CLEARTEXT", ignoreCase = true) && u.startsWith("http://", ignoreCase = true) && rewriteCount < 6) {
                                            rewriteCount += 1
                                            val httpsUrl = "https://" + u.substring("http://".length)
                                            AppLog.i("学习通网页：明文被拦，改用 https 重试 ${httpsUrl.substringBefore("?")}")
                                            errorText = null
                                            view?.loadUrl(httpsUrl)
                                            return
                                        }
                                        errorText = "页面加载失败：$desc（请确认手机已联网）"
                                    }
                                }
                            }
                            loadUrl(XUEXITONG_LOGIN_URL)
                            webViewRef = this
                        }
                    },
                    update = { },
                )
            }
            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text(
                    when {
                        ui.loading -> ui.stage.ifBlank { "正在读取学习通数据（只读）…" }
                        loggedIn -> "已登录，正在读取作业 / 考试 / 通知（只读，已限制请求频率）。"
                        else -> "在以上网页里用你的学习通账号登录（手机号/学号/验证码均可）。App 不保存你的学习通密码。"
                    },
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            try { webViewRef?.stopLoading(); webViewRef?.destroy() } catch (_: Exception) { }
        }
    }
}

private var lastLogAt = 0L
private var lastLogged = ""
