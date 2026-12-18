package com.caityuantong.app.ui

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat

/** 生活页底部「校园立体地图」轻量入口。 */
@Composable
fun CampusMapEntryCard(onOpen: () -> Unit) {
    SectionCard {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onOpen).padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("校园立体地图", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(2.dp))
                Text(
                    "郑东 / 文北双校区 · 搜索定位 · 离线",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text("打开地图 ›", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        }
    }
}

/** 原生 JS 桥接：只暴露返回、复制坐标两个无特权方法，供本地离线 HTML 使用。 */
private class CampusMapBridge(
    private val context: Context,
    private val back: () -> Unit,
) {
    @JavascriptInterface
    fun close() {
        Handler(Looper.getMainLooper()).post { back() }
    }

    @JavascriptInterface
    fun copyText(text: String) {
        Handler(Looper.getMainLooper()).post {
            runCatching {
                val cm = ContextCompat.getSystemService(context, ClipboardManager::class.java)
                    ?: context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("校园地图坐标 JSON", text))
                Toast.makeText(context, "坐标 JSON 已复制", Toast.LENGTH_SHORT).show()
            }
        }
    }
}

/**
 * 校园立体地图（重构为百度搭子 v2 双校区交互原型）：
 * - 使用其自带的郑东/文北两张离线底图与 49 个标注点、搜索定位、分类筛选、收藏、双指缩放、惯性平移、详情卡片；
 * - 已清理「原型/开发调试」文案、补全所有地点简介，保留复制坐标 JSON 但改用原生剪贴板；
 * - 本地打包为 assets/campus_map.html，不加载任何远程 URL、不申请定位权限；
 * - 深色/浅色切换、全屏沉浸模式、收藏与上次校区存在 WebView 本地 localStorage。
 */
@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
@Composable
fun CampusMapScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var webRef by remember { mutableStateOf<WebView?>(null) }
    val currentBack by rememberUpdatedState(onBack)

    // 系统返回键：若详情卡片打开或处于沉浸模式先关掉它，否则离开地图回到生活页
    BackHandler {
        val w = webRef
        if (w == null) currentBack() else {
            w.evaluateJavascript(
                "(function(){var s=document.getElementById('sheet');if(document.body.classList.contains('immersive')){document.body.classList.remove('immersive');return 'handled';}if(s&&s.classList.contains('show')){document.getElementById('sheetClose').click();return 'handled';}return 'exit';})()"
            ) { raw -> if (raw.orEmpty().contains("exit")) currentBack() }
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        AndroidView(
            modifier = Modifier.fillMaxSize().embeddedSecondaryPageInset(),
            factory = { c ->
                WebView(c).apply {
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    setBackgroundColor(android.graphics.Color.TRANSPARENT)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.databaseEnabled = true
                    settings.allowFileAccess = true
                    settings.allowContentAccess = false
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.JELLY_BEAN) {
                        settings.allowFileAccessFromFileURLs = false
                        settings.allowUniversalAccessFromFileURLs = false
                    }
                    settings.javaScriptCanOpenWindowsAutomatically = false
                    settings.setSupportMultipleWindows(false)
                    settings.builtInZoomControls = false
                    settings.displayZoomControls = false
                    settings.cacheMode = WebSettings.LOAD_DEFAULT
                    settings.textZoom = 100
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            // 纯离线单文件：只允许当前本地资产，任何站外跳转/重定向都拦截
                            val u = request?.url?.toString().orEmpty()
                            return !u.startsWith("file:///android_asset/campus_map.html")
                        }
                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) { }
                    }
                    webChromeClient = object : WebChromeClient() {
                        override fun onJsPrompt(view: WebView?, url: String?, message: String?, defaultValue: String?, result: android.webkit.JsPromptResult?): Boolean {
                            // 兼容旧版复制坐标回退：不弹开发者输入框，直接写入原生剪贴板
                            if (!message.isNullOrBlank() && message.contains("复制") && !defaultValue.isNullOrBlank()) {
                                bridgeForPrompt(c, defaultValue)
                                result?.confirm("")
                                return true
                            }
                            return false
                        }
                    }
                    addJavascriptInterface(CampusMapBridge(c) { currentBack() }, "AndroidCampusMap")
                    webRef = this
                    loadUrl("file:///android_asset/campus_map.html")
                }
            },
            update = { },
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            try {
                webRef?.removeJavascriptInterface("AndroidCampusMap")
                webRef?.stopLoading()
                webRef?.removeAllViews()
                webRef?.destroy()
            } catch (_: Exception) { }
            webRef = null
        }
    }
}

private fun bridgeForPrompt(context: Context, text: String) {
    runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("校园地图坐标 JSON", text))
        Toast.makeText(context, "坐标 JSON 已复制", Toast.LENGTH_SHORT).show()
    }
}
