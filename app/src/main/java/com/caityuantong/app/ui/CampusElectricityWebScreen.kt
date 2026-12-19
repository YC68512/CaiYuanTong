package com.caityuantong.app.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.caityuantong.app.core.AppLog
import java.net.URLEncoder

private const val ELECTRICITY_HOST = "yktwx2.huel.edu.cn"
private const val ELECTRICITY_HOME = "https://$ELECTRICITY_HOST/"
private const val ELECTRICITY_URL = "https://$ELECTRICITY_HOST/charge/feeitem/toAppitem?feeitemid=410"

/**
 * 只在财院通内嵌的官方电费页面生效的只读保护：
 * 隐藏“立即缴费/确认缴费/立即支付”按钮并拦截其点击，房间选择、余额和账单明细保持官方原样。
 * 财院通本身也不调用缴费、金额、订单接口。
 */
private val ELECTRICITY_READ_ONLY_JS = """
(function(){
  if (window.__cytReadOnlyHooked) { try { window.__cytHidePay && window.__cytHidePay(); } catch(e){} return; }
  window.__cytReadOnlyHooked = true;
  function isPayText(t){ return t === '立即缴费' || t === '确认缴费' || t === '立即支付'; }
  window.__cytHidePay = function(){
    try {
      var all = document.querySelectorAll('button, a, [role="button"], div, span');
      for (var i=0;i<all.length;i++){
        var el=all[i];
        if (el.children && el.children.length) continue;
        var t=(el.textContent||'').trim();
        if (!isPayText(t)) continue;
        var p=el;
        for (var k=0;k<4 && p.parentElement;k++){
          var par=p.parentElement;
          if ((par.textContent||'').trim() !== t) break;
          p=par;
        }
        p.style.setProperty('display','none','important');
        p.setAttribute('aria-hidden','true');
      }
    } catch(e) {}
  };
  document.addEventListener('click', function(e){
    try {
      var n=e.target;
      while(n && n!==document.body){
        var t=(n.textContent||'').trim();
        if (isPayText(t)) { e.preventDefault(); e.stopImmediatePropagation(); return false; }
        n=n.parentElement;
      }
    } catch(e){}
  }, true);
  try { new MutationObserver(window.__cytHidePay).observe(document.documentElement,{childList:true,subtree:true,characterData:true}); } catch(e){}
  window.__cytHidePay();
  setInterval(window.__cytHidePay, 800);
})();
""".trimIndent()

/**
 * 郑东校区学生宿舍电费官方页面（校内嵌 WebView）。
 * 只用于在财院通内调整“我的房间”（空调/照明）并查看余额；复用本机已加密保存的一卡通会话。
 * 不调用缴费、金额或订单接口；官方页面内的操作仍由用户本人在官方页面完成。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CampusElectricityWebScreen(vm: CampusCardViewModel, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val session = remember { vm.currentSession() }
    var progress by remember { mutableStateOf(5) }
    var error by remember { mutableStateOf<String?>(null) }
    var webRef by remember { mutableStateOf<WebView?>(null) }
    var rewriteCount by remember { mutableStateOf(0) }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize().embeddedSecondaryPageInset()) {
            AppTopBar(
                title = "郑东宿舍电费",
                onBack = onBack,
                actions = {
                    androidx.compose.material3.TextButton(onClick = { error = null; webRef?.reload() }) {
                        androidx.compose.material3.Text("刷新", fontSize = 13.sp)
                    }
                },
            )
            if (session == null) {
                Box(Modifier.fillMaxWidth().padding(16.dp)) {
                    NoticeBox("还没有可用的一卡通会话，请先登录并读取一卡通。", MaterialTheme.colorScheme.onErrorContainer, MaterialTheme.colorScheme.errorContainer)
                }
            } else {
                if (progress in 1..99) LinearProgressIndicator(progress = { progress / 100f }, Modifier.fillMaxWidth())
                error?.let {
                    Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp)) {
                        NoticeBox(it, MaterialTheme.colorScheme.onErrorContainer, MaterialTheme.colorScheme.errorContainer, compact = true)
                    }
                }
                AndroidView(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    factory = { c ->
                        val agent = session.agent.ifBlank { "h5" }
                        val encodedAgent = URLEncoder.encode(agent, "UTF-8")
                        val encodedToken = URLEncoder.encode(session.token, "UTF-8")
                        val authedUrl = "$ELECTRICITY_URL&loginFrom=$encodedAgent&synAccessSource=$encodedAgent&synjones-auth=$encodedToken"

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
                                override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean = true
                            }
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                    val u = request?.url ?: return false
                                    val host = u.host ?: ""
                                    if (host != ELECTRICITY_HOST && !host.endsWith(".huel.edu.cn", ignoreCase = true)) {
                                        error = "已拦截站外跳转：$host"
                                        return true
                                    }
                                    if (u.scheme.equals("http", ignoreCase = true)) {
                                        if (rewriteCount >= 5) {
                                            error = "学校页面反复要求 HTTP 跳转，已停止加载。"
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
                                    if (uri?.host == ELECTRICITY_HOST && uri.path.orEmpty().contains("charge")) {
                                        AppLog.i("宿舍电费：进入官方电费页面")
                                        view?.evaluateJavascript(ELECTRICITY_READ_ONLY_JS, null)
                                        Handler(Looper.getMainLooper()).postDelayed({
                                            if (vm.currentSession() != null) vm.refreshElectricity()
                                        }, 1200)
                                    }
                                }

                                override fun onReceivedError(view: WebView?, request: WebResourceRequest?, webError: android.webkit.WebResourceError?) {
                                    if (request?.isForMainFrame == true) {
                                        val desc = webError?.description?.toString() ?: "网络错误"
                                        error = "网页加载失败：$desc"
                                    }
                                }
                            }
                            loadUrl(authedUrl)
                            webRef = this
                        }
                    },
                    update = { },
                )
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            try { webRef?.stopLoading(); webRef?.removeAllViews(); webRef?.destroy() } catch (_: Exception) { }
            webRef = null
        }
    }
}
