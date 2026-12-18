package com.caityuantong.app.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import kotlinx.coroutines.delay
import org.json.JSONObject

private const val CARD_PAY_HOST = "yktwx2.huel.edu.cn"
private const val CARD_PAY_URL = "https://$CARD_PAY_HOST/plat/campusCode"
private const val CARD_PAY_HOME = "https://$CARD_PAY_HOST/"
private const val CARD_PAY_ORIGIN = "https://$CARD_PAY_HOST"

/**
 * 一卡通「校园码 / 付款码」：只在学校的官方 H5 内显示，由官方页面实时生成和刷新二维码。
 *
 * 安全边界：
 * - 复用本机 Keystore 加密保存的一卡通会话，只在 WebView 的 sessionStorage 中带入登录态；
 * - App 自身不读取、不解析、不生成、不保存、不记录任何二维码内容或付款码数据；
 * - 学校官方页面会在其 WebView localStorage 暂存条码刷新缓存；进入前和退出时清除官方站点 WebView 存储；
 * - 付款码页开启 FLAG_SECURE，禁止截屏/录屏；关闭页面立即清除标记并销毁 WebView；
 * - 屏蔽网页 console 输出，避免官方调试日志把码内容写进 logcat；
 * - 只允许学校 *.huel.edu.cn 的 HTTPS 页面，不调用任何充值/挂失/改密/扣款接口。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CampusCardPayScreen(vm: CampusCardViewModel, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val activity = remember(ctx) { ctx.findActivity() }
    var webRef by remember { mutableStateOf<WebView?>(null) }
    var progress by remember { mutableStateOf(5) }
    var hint by remember { mutableStateOf<String?>(null) }
    var injected by remember { mutableStateOf(false) }
    var rewriteCount by remember { mutableStateOf(0) }
    val session = remember { vm.currentSession() }

    DisposableEffect(activity) {
        try { activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE) } catch (_: Exception) { }
        // 进入前清掉官方页面上次可能留在 WebView localStorage 的条码缓存；原生加密会话不受影响。
        runCatching { WebStorage.getInstance().deleteOrigin(CARD_PAY_ORIGIN) }
        onDispose {
            try { activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) } catch (_: Exception) { }
            try {
                webRef?.evaluateJavascript("(function(){try{localStorage.removeItem('barcode');localStorage.removeItem('payInfoId');sessionStorage.clear();}catch(e){}})()", null)
                webRef?.stopLoading()
                webRef?.removeAllViews()
                webRef?.destroy()
            } catch (_: Exception) { }
            webRef = null
            // 官方校园码页会把条码刷新缓存写到 localStorage['barcode']；退出时清空该官方站点 WebView 存储。
            runCatching { WebStorage.getInstance().deleteOrigin(CARD_PAY_ORIGIN) }
            AppLog.i("一卡通付款码：已关闭并清除官方站点 WebView 存储")
        }
    }

    // 若官方页面因令牌过期让用户重新登录，登录后自动把新令牌同步到本机加密会话，后续付款码和只读查询无需再登录。
    // 只读取 sessionStorage 的 access_token/agentType，不读取、不记录任何二维码或支付参数。
    LaunchedEffect(Unit) {
        while (true) {
            delay(2000L)
            val w = webRef ?: continue
            w.evaluateJavascript(
                "(function(){try{return JSON.stringify({t:sessionStorage.getItem('access_token')||'',a:sessionStorage.getItem('agentType')||''});}catch(e){return '';}})()"
            ) { raw ->
                val info = runCatching {
                    val text = org.json.JSONTokener(raw ?: "\"\"").nextValue() as? String ?: ""
                    if (text.isBlank()) null else JSONObject(text)
                }.getOrNull()
                if (info != null) vm.adoptOfficialWebSession(info.optString("t"), info.optString("a"))
            }
        }
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize().embeddedSecondaryPageInset()) {
            AppTopBar(
                title = "校园付款码",
                subtitle = "学校官方页面 · 实时生成",
                backDescription = "关闭付款码",
                onBack = onBack,
                actions = {
                    TextButton(onClick = {
                        hint = null
                        webRef?.loadUrl(CARD_PAY_URL)
                    }) { Text("付款码", fontSize = 13.sp) }
                },
            )
            Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 3.dp)) {
                NoticeBox(
                    "付款码由学校官方页面实时生成，仅限本人当面使用。请勿截图、录屏或转发；本 App 不读取、不保存二维码。",
                    AppWarnColor(), MaterialTheme.colorScheme.surfaceVariant, compact = true,
                )
            }
            if (session == null) {
                Box(Modifier.fillMaxWidth().padding(16.dp)) {
                    NoticeBox("还没有可用的一卡通会话。请先返回生活页，点「校园一卡通」登录并读取一次。", MaterialTheme.colorScheme.onErrorContainer, MaterialTheme.colorScheme.errorContainer)
                }
            } else {
                if (progress in 1..99) LinearProgressIndicator(progress = { progress / 100f }, Modifier.fillMaxWidth())
                hint?.let {
                    Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp)) {
                        NoticeBox(it, MaterialTheme.colorScheme.onSecondaryContainer, MaterialTheme.colorScheme.secondaryContainer, compact = true)
                    }
                }
                AndroidView(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    factory = { c ->
                        val agent = session.agent.ifBlank { "h5" }
                        val tokenLiteral = JSONObject.quote(session.token)
                        val agentLiteral = JSONObject.quote(agent)
                        val injectAndEnter = "(function(){try{" +
                            "sessionStorage.setItem('access_token',$tokenLiteral);" +
                            "sessionStorage.setItem('agentType',$agentLiteral);" +
                            "sessionStorage.setItem('synjonesAgent',$agentLiteral);" +
                            "window.location.replace('$CARD_PAY_URL');" +
                            "}catch(e){}})()"

                        WebView(c).apply {
                            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.databaseEnabled = true
                            settings.cacheMode = WebSettings.LOAD_DEFAULT
                            settings.loadWithOverviewMode = true
                            settings.useWideViewPort = true
                            settings.builtInZoomControls = false
                            settings.displayZoomControls = false
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.javaScriptCanOpenWindowsAutomatically = false
                            settings.setSupportMultipleWindows(false)
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)

                            webChromeClient = object : WebChromeClient() {
                                // 官方付款码页会把二维码调试信息写到 console；这里全部丢弃，不进入 logcat。
                                override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean = true
                            }
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                    val u = request?.url ?: return false
                                    val host = u.host ?: ""
                                    if (host != CARD_PAY_HOST && !host.endsWith(".huel.edu.cn", ignoreCase = true)) {
                                        hint = "已拦截学校官方页面以外的跳转：$host"
                                        return true
                                    }
                                    if (u.scheme.equals("http", ignoreCase = true)) {
                                        if (rewriteCount >= 5) {
                                            hint = "学校页面反复要求 HTTP 跳转，已停止加载。"
                                            return true
                                        }
                                        rewriteCount += 1
                                        view?.loadUrl("https://" + u.encodedAuthority + u.encodedPath + (u.encodedQuery?.let { "?$it" } ?: ""))
                                        return true
                                    }
                                    return false
                                }

                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    progress = 8
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    progress = 100
                                    val uri = runCatching { Uri.parse(url ?: "") }.getOrNull()
                                    val path = uri?.path.orEmpty()
                                    if (uri?.host == CARD_PAY_HOST && !injected) {
                                        injected = true
                                        AppLog.i("一卡通付款码：已带入本机会话，进入学校官方校园码页")
                                        view?.evaluateJavascript(injectAndEnter, null)
                                        val w = view
                                        Handler(Looper.getMainLooper()).postDelayed({
                                            if (w == null) return@postDelayed
                                            // 只检查路径、标题和图形元素数量，不读取任何二维码内容。
                                            w.evaluateJavascript(
                                                "(function(){try{return JSON.stringify({path:location.pathname,title:document.title,graphics:document.querySelectorAll('canvas').length+[].filter.call(document.images,function(i){return (i.src||'').indexOf('data:image')===0;}).length});}catch(e){return '';}})()"
                                            ) { raw ->
                                                val info = runCatching { JSONObject(org.json.JSONTokener(raw ?: "\"\"").nextValue() as? String ?: "") }.getOrNull()
                                                if (info != null) {
                                                    val p = info.optString("path")
                                                    val title = info.optString("title").take(40)
                                                    val graphics = info.optInt("graphics", 0)
                                                    AppLog.i("一卡通付款码：官方页面状态 path=$p title=$title 图形元素=$graphics")
                                                    if (p.contains("login") || p.contains("Login")) {
                                                        hint = "登录状态可能已失效。请在下方学校官方页面重新登录，完成后点右上角「付款码」重试。"
                                                    } else if (p.contains("campusCode") && graphics > 0) {
                                                        hint = null
                                                    }
                                                }
                                            }
                                        }, 2500)
                                    } else if (uri?.host == CARD_PAY_HOST && path.contains("login", ignoreCase = true)) {
                                        hint = "登录状态可能已失效。请在下方学校官方页面重新登录，完成后点右上角「付款码」重试。"
                                    }
                                    AppLog.i("一卡通付款码：页面加载完成 host=${uri?.host.orEmpty()} path=$path")
                                }

                                override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: android.webkit.WebResourceError?) {
                                    if (request?.isForMainFrame == true) {
                                        val u = request.url?.toString().orEmpty()
                                        val desc = error?.description?.toString() ?: "网络错误"
                                        if (desc.contains("CLEARTEXT", ignoreCase = true) && u.startsWith("http://") && rewriteCount < 5) {
                                            rewriteCount += 1
                                            view?.loadUrl("https://" + u.substring("http://".length))
                                            return
                                        }
                                        hint = "官方页面加载失败：$desc。请检查网络后重试。"
                                    }
                                }
                            }
                            webRef = this
                            loadUrl(CARD_PAY_HOME)
                        }
                    },
                    update = { },
                )
                Text(
                    "如学校要求支付密码或二次验证，请只在官方页面内完成；本 App 不接触、不记录。",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                )
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
