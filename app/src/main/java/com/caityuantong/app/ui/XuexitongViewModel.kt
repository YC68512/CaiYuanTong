package com.caityuantong.app.ui

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.webkit.CookieManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.caityuantong.app.core.AppLog
import com.caityuantong.app.core.SecureSessionStore
import com.caityuantong.app.data.xuexitong.RefreshGate
import com.caityuantong.app.data.xuexitong.XtCacheStore
import com.caityuantong.app.data.xuexitong.XtCourse
import com.caityuantong.app.data.xuexitong.XtItem
import com.caityuantong.app.data.xuexitong.XtNotice
import com.caityuantong.app.data.xuexitong.XtSyncResult
import com.caityuantong.app.data.xuexitong.XuexitongAutoRefresh
import com.caityuantong.app.data.xuexitong.XuexitongSyncEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 学习通扫描范围。学习通里有很多往年课程，默认只读本学期课表里有的课程。 */
enum class XtScope(val label: String) {
    TIMETABLE("本学期课表相关"),
    ALL("全部课程（较慢）"),
}

/** 学习通聚合页状态。 */
data class XuexitongUi(
    val loading: Boolean = false,
    val stage: String = "",                  // 当前进度说明
    val items: List<XtItem>? = null,         // 作业 + 考试（null=还没拉过）
    val notices: List<XtNotice>? = null,
    val courses: List<XtCourse> = emptyList(),
    val error: String? = null,
    val lastSync: Long = 0,
    /** 读取完成后让网页界面自动关闭、回到学习页。 */
    val closeWebRequested: Boolean = false,
    /** 待办/通知结果区域是否已收起（只影响显示，不影响数据）。 */
    val resultsCollapsed: Boolean = false,
    val scope: XtScope = XtScope.TIMETABLE,
    /** 本次/上次读取的结果是否不完整。 */
    val succeeded: Int = 0,
    val total: Int = 0,
    val failedCourses: List<String> = emptyList(),
    val noticesFailed: Boolean = false,
    val scopeLabel: String = "",
    val rateLimited: Boolean = false,
    /** 被频率限制/安全验证中断时的具体说明（为空表示没有发生）。 */
    val abortReason: String = "",
    /** 被要求输入验证码/安全验证（比 9010 更明确）。 */
    val verifyRequired: Boolean = false,
    /** 旧版本（0.7.1 及以前）留下的缓存：当时部分失败也会被当成完整保存，无法确认是否齐全。 */
    val legacyCache: Boolean = false,
)

/**
 * 学习通只读聚合：用 App 内 WebView 登录学习通后的会话 Cookie，拉取课程 → 作业/考试 → 通知。
 * 登录 Cookie 会加密保存在本机，供后台每约 2 小时自动刷新和 App 回到前台超过 90 分钟补读复用。
 * 手动读取和自动刷新共用 XuexitongSyncEngine 与 RefreshGate，不会并发请求。
 */
class XuexitongViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx = app.applicationContext
    private val store = XtCacheStore(ctx)
    private val _ui = MutableStateFlow(XuexitongUi())
    val ui: StateFlow<XuexitongUi> = _ui

    private val updatedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            reloadFromCache()
        }
    }

    init {
        // 启动时加载上次的聚合结果（只保存作业/考试/通知摘要，不含任何凭据）
        val cached = store.load()
        if (cached != null) {
            _ui.value = _ui.value.copy(
                items = cached.items, notices = cached.notices, lastSync = cached.lastSync,
                succeeded = cached.succeeded, total = cached.total, failedCourses = cached.failedCourses,
                noticesFailed = cached.noticesFailed, scopeLabel = cached.scopeLabel, legacyCache = cached.fromLegacy,
            )
            AppLog.i("学习通聚合：已加载上次缓存 ${cached.items.size} 条作业/考试，${cached.notices.size} 条通知，失败 ${cached.failedCourses.size} 门，旧版缓存=${cached.fromLegacy}")
        }
        try {
            ContextCompat.registerReceiver(ctx, updatedReceiver, IntentFilter(XuexitongAutoRefresh.ACTION_XT_UPDATED), ContextCompat.RECEIVER_NOT_EXPORTED)
        } catch (_: Exception) { }
        // 若之前已在官方 WebView 登录过，抓取现有 Cookie 供自动刷新复用（不记录 Cookie 值）。
        runCatching {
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
            if (merged.isNotEmpty()) SecureSessionStore(ctx).saveXuexitongCookie(merged.values.joinToString("; "))
        }
        XuexitongAutoRefresh.ensureScheduled(ctx)
        XuexitongAutoRefresh.onAppForeground(ctx)
    }

    override fun onCleared() {
        try { ctx.unregisterReceiver(updatedReceiver) } catch (_: Exception) { }
        super.onCleared()
    }

    private fun reloadFromCache() {
        val cached = store.load() ?: return
        AppLog.i("学习通聚合：收到后台刷新结果，已更新缓存展示")
        _ui.update { cur ->
            cur.copy(
                loading = false, stage = "", items = cached.items, notices = cached.notices, lastSync = cached.lastSync,
                succeeded = cached.succeeded, total = cached.total, failedCourses = cached.failedCourses,
                noticesFailed = cached.noticesFailed, scopeLabel = cached.scopeLabel, legacyCache = false,
                error = null, rateLimited = false, abortReason = "", verifyRequired = false,
            )
        }
    }

    /** 网页界面关闭后清掉“自动关闭”标记。 */
    fun consumeCloseWeb() = _ui.update { it.copy(closeWebRequested = false) }

    /** 展开/收起待办与通知结果（数据仍保留，只是不显示长列表）。 */
    fun toggleResultsCollapsed() = _ui.update { it.copy(resultsCollapsed = !it.resultsCollapsed) }

    /** 切换扫描范围（下次读取生效）。 */
    fun setScope(s: XtScope) {
        if (!_ui.value.loading) _ui.update { it.copy(scope = s) }
    }

    /** WebView 登录后由网页界面调用；同时保存加密 Cookie 并按需开启自动刷新。 */
    fun onWebLoggedIn(cookieHeader: String) {
        if (_ui.value.loading) return
        if (cookieHeader.isBlank()) {
            _ui.update { it.copy(error = "没有拿到学习通登录会话，请重新登录后再试。") }
            return
        }
        if (!RefreshGate.xtRunning.compareAndSet(false, true)) {
            _ui.update { it.copy(error = "正在自动刷新，请稍候再读取") }
            return
        }
        SecureSessionStore(ctx).saveXuexitongCookie(cookieHeader)
        XuexitongAutoRefresh.ensureScheduled(ctx)
        XuexitongAutoRefresh.clearPause(ctx)
        AppLog.i("学习通聚合：收到网页会话，Cookie 名=${cookieHeader.split(";").mapNotNull { it.substringBefore("=").trim().ifBlank { null } }.joinToString(",").take(120)}")
        val scope = _ui.value.scope
        _ui.update { it.copy(loading = true, error = null, verifyRequired = false, abortReason = "", rateLimited = false, stage = "正在读取课程列表…") }
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    XuexitongSyncEngine(ctx).sync(cookieHeader, scanAll = scope == XtScope.ALL, onStage = { stage ->
                        _ui.update { it.copy(stage = stage) }
                    })
                }
                val now = System.currentTimeMillis()
                when (result) {
                    is XtSyncResult.Ok -> {
                        if (result.rateLimited || result.verifyRequired) XuexitongAutoRefresh.markRateLimited(ctx)
                        _ui.update { cur ->
                            val notices = if (result.noticesFailed) cur.notices.orEmpty() else result.notices
                            store.save(XtCacheStore.Cache(
                                items = result.items, notices = notices, lastSync = now,
                                succeeded = result.succeeded, total = result.total, failedCourses = result.failed,
                                noticesFailed = result.noticesFailed, scopeLabel = result.scopeLabel,
                            ))
                            cur.copy(
                                loading = false, stage = "", items = result.items, notices = notices, courses = result.courses,
                                lastSync = now, error = null, closeWebRequested = true,
                                succeeded = result.succeeded, total = result.total, failedCourses = result.failed,
                                noticesFailed = result.noticesFailed, scopeLabel = result.scopeLabel,
                                rateLimited = result.rateLimited, abortReason = result.abortReason, verifyRequired = result.verifyRequired, legacyCache = false,
                                resultsCollapsed = false,
                            )
                        }
                    }
                    // 失败也自动关掉网页层：回到学习页能看到具体原因，不会停在“正在读取”像卡住
                    is XtSyncResult.Err -> {
                        if (result.rateLimited || result.verifyRequired) XuexitongAutoRefresh.markRateLimited(ctx)
                        _ui.update { cur ->
                            cur.copy(
                                loading = false, stage = "", error = result.message,
                                verifyRequired = result.verifyRequired, rateLimited = result.rateLimited,
                                closeWebRequested = true,
                            )
                        }
                    }
                }
            } finally {
                RefreshGate.xtRunning.set(false)
            }
        }
    }
}

private fun <T> MutableStateFlow<T>.update(fn: (T) -> T) { value = fn(value) }
