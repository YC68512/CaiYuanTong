package com.caityuantong.app.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.ViewGroup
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.caityuantong.app.data.notices.CampusNotice
import com.caityuantong.app.data.notices.NoticeKind
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 学习页的校园公告轻量入口卡：显示官网最新一条，点开进入公开公告列表。 */
@Composable
fun CampusNoticesEntryCard(vm: CampusNoticesViewModel, onOpen: () -> Unit) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val latest = (ui.announcements + ui.academic).maxByOrNull { it.date }
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("校园公告", style = MaterialTheme.typography.titleMedium)
                Text(
                    "学校官网 · 通知公告与学术信息",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onOpen, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp), modifier = Modifier.height(32.dp)) {
                Text("查看全部", fontSize = 13.sp)
                Icon(Icons.Filled.KeyboardArrowRight, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        }
        if (latest != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                latest.title,
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${latest.kind.label} · ${latest.date}",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

/** 校园公告独立列表页：官网通知公告与学术信息，点条目在 App 内查看官方原文。 */
@Composable
fun CampusNoticesScreen(vm: CampusNoticesViewModel, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val ui by vm.ui.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(NoticeKind.ANNOUNCEMENT) }
    var showFavorites by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var opened by remember { mutableStateOf<CampusNotice?>(null) }

    opened?.let { notice ->
        NoticeArticleScreen(notice = notice, onBack = { opened = null })
        return
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().embeddedSecondaryPageInset()) {
            val stamp = if (ui.updatedAt > 0) SimpleDateFormat("HH:mm", Locale.US).format(Date(ui.updatedAt)) else ""
            AppTopBar(
                title = "校园公告",
                subtitle = "学校官网公开信息 · " + if (stamp.isNotBlank()) "更新于 $stamp" else "只读",
                onBack = onBack,
                actions = {
                    TextButton(onClick = { vm.refresh() }, enabled = !ui.loading) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(3.dp))
                        Text(if (ui.loading) "读取中…" else "刷新", fontSize = 13.sp)
                    }
                },
            )
            if (ui.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NoticeKind.values().forEach { kind ->
                    val selected = !showFavorites && tab == kind
                    val count = if (kind == NoticeKind.ANNOUNCEMENT) ui.announcements.size else ui.academic.size
                    Surface(
                        onClick = { tab = kind; showFavorites = false },
                        shape = RoundedCornerShape(50),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    ) {
                        Text(
                            "${kind.label} $count", fontSize = 13.sp,
                            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        )
                    }
                }
                val favSelected = showFavorites
                Surface(
                    onClick = { showFavorites = true },
                    shape = RoundedCornerShape(50),
                    color = if (favSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                ) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Star, contentDescription = null, tint = if (favSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(3.dp))
                        Text(
                            "收藏 ${ui.favorites.size}", fontSize = 13.sp,
                            color = if (favSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = if (favSelected) FontWeight.Bold else FontWeight.Medium,
                        )
                    }
                }
            }
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                placeholder = { Text("搜索标题、讲座人或地点", fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(19.dp)) },
                trailingIcon = if (query.isNotEmpty()) {
                    { IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, contentDescription = "清除搜索", modifier = Modifier.size(18.dp)) } }
                } else null,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp),
            )
            ui.error?.let {
                Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    NoticeBox(it, MaterialTheme.colorScheme.onErrorContainer, MaterialTheme.colorScheme.errorContainer, compact = true)
                }
            }
            val source = if (showFavorites) ui.favorites else if (tab == NoticeKind.ANNOUNCEMENT) ui.announcements else ui.academic
            val keyword = query.trim()
            val list = if (keyword.isBlank()) source else source.filter {
                it.title.contains(keyword, ignoreCase = true) || it.meta.contains(keyword, ignoreCase = true) || it.date.contains(keyword) || it.kind.label.contains(keyword)
            }
            val hasMore = !showFavorites && if (tab == NoticeKind.ANNOUNCEMENT) ui.announcementHasMore else ui.academicHasMore
            val loadingMore = ui.loadingMoreKind == tab
            if (source.isEmpty() && ui.loading && !showFavorites) {
                Box(Modifier.fillMaxWidth().padding(24.dp)) { LoadingText("正在读取学校官网…") }
            } else if (source.isEmpty() && showFavorites) {
                Box(Modifier.fillMaxWidth().padding(24.dp)) {
                    Text("还没有收藏公告。点列表右侧的星标即可收藏，收藏只保存在本机。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else if (source.isEmpty()) {
                Box(Modifier.fillMaxWidth().padding(24.dp)) {
                    Text("暂时没有读到这一栏，点右上角「刷新」重试。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else if (list.isEmpty()) {
                Box(Modifier.fillMaxWidth().padding(24.dp)) {
                    Text("没有找到包含「$keyword」的公告。可以加载更多历史公告再搜，或换一个关键词。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(bottom = 24.dp)) {
                    items(list, key = { it.url + it.kind.name }) { notice ->
                        val favorite = ui.favorites.any { it.url == notice.url }
                        SectionCard {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Row(
                                    Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable { opened = notice }.padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(notice.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                        if (notice.meta.isNotBlank()) {
                                            Spacer(Modifier.height(3.dp))
                                            Text(notice.meta, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                        }
                                        Spacer(Modifier.height(3.dp))
                                        Text(notice.date.ifBlank { "日期见原文" }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Spacer(Modifier.width(4.dp))
                                    Icon(Icons.Filled.KeyboardArrowRight, contentDescription = "查看原文", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                                }
                                IconButton(onClick = { vm.toggleFavorite(notice) }) {
                                    Icon(
                                        Icons.Filled.Star,
                                        contentDescription = if (favorite) "取消收藏" else "收藏",
                                        tint = if (favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }
                        }
                    }
                    if (hasMore) {
                        item(key = "load-more-${tab.name}") {
                            Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                                OutlinedButton(onClick = { vm.loadMore(tab) }, enabled = !loadingMore && ui.loadingMoreKind == null, shape = RoundedCornerShape(12.dp)) {
                                    if (loadingMore) {
                                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                        Spacer(Modifier.width(6.dp))
                                        Text("正在读取下一页…", fontSize = 13.sp)
                                    } else Text("加载更多历史公告", fontSize = 13.sp)
                                }
                            }
                        }
                    } else if (!keyword.isBlank() && source.isNotEmpty()) {
                        item(key = "search-footer-${tab.name}") {
                            Text(
                                "搜索范围：当前已加载的 ${source.size} 条${if (showFavorites) "收藏" else "公告"}", fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 在 App 内阅读学校官网原文；只允许学校域名和学校官方公众号文章。 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun NoticeArticleScreen(notice: CampusNotice, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    var progress by remember { mutableStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var rewriteCount by remember { mutableStateOf(0) }
    var webRef by remember { mutableStateOf<WebView?>(null) }
    val host = remember(notice.url) { runCatching { URI(notice.url).host }.getOrNull().orEmpty() }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().embeddedSecondaryPageInset()) {
            AppTopBar(
                title = "校园公告",
                subtitle = host,
                backDescription = "返回公告列表",
                onBack = onBack,
            )
            if (progress in 1..99) LinearProgressIndicator(progress = { progress / 100f }, Modifier.fillMaxWidth())
            error?.let {
                Box(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                    NoticeBox(it, MaterialTheme.colorScheme.onErrorContainer, MaterialTheme.colorScheme.errorContainer, compact = true)
                }
            }
            AndroidView(
                modifier = Modifier.fillMaxWidth().weight(1f),
                factory = { c ->
                    WebView(c).apply {
                        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = false
                        settings.cacheMode = WebSettings.LOAD_DEFAULT
                        settings.loadWithOverviewMode = true
                        settings.useWideViewPort = true
                        settings.builtInZoomControls = true
                        settings.displayZoomControls = false
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.javaScriptCanOpenWindowsAutomatically = false
                        settings.setSupportMultipleWindows(false)
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                val u = request?.url ?: return false
                                val h = u.host ?: ""
                                val allowed = h.equals("mp.weixin.qq.com", true) || h.endsWith(".huel.edu.cn", true) || h == "huel.edu.cn"
                                if (!allowed) {
                                    error = "已拦截学校官网以外的跳转：$h"
                                    return true
                                }
                                if (u.scheme.equals("http", true)) {
                                    if (rewriteCount >= 4) { error = "学校原文反复要求 HTTP 跳转，已停止加载"; return true }
                                    rewriteCount += 1
                                    view?.loadUrl("https://" + u.encodedAuthority + u.encodedPath + (u.encodedQuery?.let { "?$it" } ?: ""))
                                    return true
                                }
                                error = null
                                return false
                            }
                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) { progress = 5; error = null }
                            override fun onPageFinished(view: WebView?, url: String?) { progress = 100 }
                            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, err: android.webkit.WebResourceError?) {
                                if (request?.isForMainFrame == true) error = "原文加载失败：${err?.description ?: "网络错误"}"
                            }
                        }
                        webRef = this
                        loadUrl(notice.url)
                    }
                },
                update = { },
            )
        }
    }
    DisposableEffect(Unit) {
        onDispose { try { webRef?.stopLoading(); webRef?.destroy() } catch (_: Exception) { } }
    }
}
