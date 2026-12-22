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
import com.caityuantong.app.data.personalization.ThemeMode

private const val CAMPUS_CARD_HOST = "yktwx2.huel.edu.cn"
private const val CAMPUS_CARD_URL = "https://$CAMPUS_CARD_HOST/"

/**
 * 校园一卡通只读查询网页页。
 * 打开学校官方「慧新e校」H5，由用户自己登录；点底部「读取一卡通」后只在当前页面做只读 GET。
 * 不保存密码，不调用充值/挂失/修改接口。登录成功后的令牌加密保存在本机，供付款码和只读查询复用。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CampusCardWebScreen(vm: CampusCardViewModel, ui: CampusCardUi) {
    var progress by remember { mutableStateOf(0) }
    var localError by remember { mutableStateOf<String?>(null) }
    var localHint by remember { mutableStateOf<String?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var httpsRewriteCount by remember { mutableStateOf(0) }
    var probing by remember { mutableStateOf(false) }

    // 系统返回键/手势返回：与顶栏返回一致，关闭本页而不是退出 App
    BackHandler { vm.closeWeb() }

    fun onReadClick() {
        if (ui.loading || probing) return
        val wv = webViewRef ?: run { localHint = "网页还没准备好，请稍后再点。"; return }
        localHint = null; localError = null
        probing = true
        AppLog.i("一卡通：在官方网页会话中发起只读查询")
        wv.evaluateJavascript(vm.buildFetchJs(), null)
        val handler = Handler(Looper.getMainLooper())
        var polls = 0
        val pollTask = object : Runnable {
            override fun run() {
                if (!probing) return
                polls += 1
                if (polls > 40) {
                    probing = false
                    localError = "读取超时，请确认已登录且网络正常后重试。"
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
                                localError = "一卡通返回为空，可能登录已失效，请重新登录后再试。"
                            } else {
                                AppLog.i("一卡通：拿到只读响应，长度=${text.length}")
                                vm.onRawJson(text)
                            }
                        }
                    } else if (state == "error") {
                        probing = false
                        localError = "请求失败，请确认已登录一卡通后再试。"
                    } else {
                        handler.postDelayed(this, 500)
                    }
                }
            }
        }
        handler.postDelayed(pollTask, 900)
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize().embeddedSecondaryPageInset()) {
            AppTopBar(
                title = "校园一卡通",
                subtitle = if (ui.loading) "正在读取…" else "学校官方网页 · 只读 · 登录后点「读取一卡通」",
                backDescription = "关闭并返回",
                onBack = { vm.closeWeb() },
                actions = {
                    TextButton(onClick = { localError = null; localHint = null; webViewRef?.reload() }) { Text("刷新", fontSize = 13.sp) }
                },
            )
            if (ui.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            else if (progress in 1..99) LinearProgressIndicator(progress = { progress / 100f }, Modifier.fillMaxWidth())
            localError?.let { msg -> Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 3.dp)) { NoticeBox(msg, MaterialTheme.colorScheme.onErrorContainer, MaterialTheme.colorScheme.errorContainer) } }
            ui.webError?.let { msg -> Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 3.dp)) { NoticeBox(msg, MaterialTheme.colorScheme.onErrorContainer, MaterialTheme.colorScheme.errorContainer) } }
            localHint?.let { msg -> Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 3.dp)) { NoticeBox(msg, MaterialTheme.colorScheme.onSecondaryContainer, MaterialTheme.colorScheme.secondaryContainer) } }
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
                                    if (host != CAMPUS_CARD_HOST && !host.endsWith(".huel.edu.cn", ignoreCase = true)) {
                                        localError = "只允许访问学校一卡通官方页面（*.huel.edu.cn），已拦截站外地址：$host"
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
                                    progress = 5
                                    localHint = null
                                    AppLog.i("一卡通网页：开始加载 ${(url ?: "").substringBefore("?")}")
                                }
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    progress = 100; httpsRewriteCount = 0
                                    AppLog.i("一卡通网页：加载完成 ${(url ?: "").substringBefore("?")}")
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
                            loadUrl(CAMPUS_CARD_URL)
                            webViewRef = this
                        }
                    },
                    update = { },
                )
            }
            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 12.dp, vertical = 8.dp)) {
                Button(onClick = { onReadClick() }, enabled = !ui.loading && !probing, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(if (ui.loading || probing) "正在读取…" else "读取一卡通", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            try { webViewRef?.stopLoading(); webViewRef?.removeAllViews(); webViewRef?.destroy() } catch (_: Exception) { }
        }
    }
}
