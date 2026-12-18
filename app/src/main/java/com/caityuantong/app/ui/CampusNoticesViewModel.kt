package com.caityuantong.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.caityuantong.app.core.AppLog
import com.caityuantong.app.data.notices.CampusNotice
import com.caityuantong.app.data.notices.CampusNoticesClient
import com.caityuantong.app.data.notices.NoticeKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class CampusNoticesUi(
    val loading: Boolean = false,
    val announcements: List<CampusNotice> = emptyList(),
    val academic: List<CampusNotice> = emptyList(),
    val announcementHasMore: Boolean = false,
    val academicHasMore: Boolean = false,
    val loadingMoreKind: NoticeKind? = null,
    val favorites: List<CampusNotice> = emptyList(),
    val updatedAt: Long = 0L,
    val error: String? = null,
)

/** 学校官网公开「通知公告 / 学术信息」聚合：只读公开网页；支持逐页加载、关键词搜索与只读收藏（本机保存公开条目）。 */
class CampusNoticesViewModel(app: Application) : AndroidViewModel(app) {
    private val client = CampusNoticesClient()
    private val prefs = app.getSharedPreferences("cy_notice_favorites_v1", android.content.Context.MODE_PRIVATE)
    private val _ui = MutableStateFlow(CampusNoticesUi(favorites = loadFavorites()))
    val ui: StateFlow<CampusNoticesUi> = _ui
    private var started = false
    private val remaining = mutableMapOf(NoticeKind.ANNOUNCEMENT to emptyList<String>(), NoticeKind.ACADEMIC to emptyList<String>())

    fun ensureLoaded() {
        if (started) return
        started = true
        refresh()
    }

    fun refresh() {
        if (_ui.value.loading) return
        _ui.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            val (a, b) = withContext(Dispatchers.IO) {
                val notices = runCatching { client.fetchPage(client.initialUrl(NoticeKind.ANNOUNCEMENT), NoticeKind.ANNOUNCEMENT) }
                val lectures = runCatching { client.fetchPage(client.initialUrl(NoticeKind.ACADEMIC), NoticeKind.ACADEMIC) }
                notices to lectures
            }
            val errors = ArrayList<String>()
            if (a.isFailure) errors.add("通知公告未读到")
            if (b.isFailure) errors.add("学术信息未读到")
            AppLog.i("校园公告：通知公告 ${a.getOrNull()?.items?.size ?: -1} 条，学术信息 ${b.getOrNull()?.items?.size ?: -1} 条，后续页=${a.getOrNull()?.nextUrls?.size ?: 0}/${b.getOrNull()?.nextUrls?.size ?: 0}")
            if (a.isSuccess) remaining[NoticeKind.ANNOUNCEMENT] = a.getOrNull()?.nextUrls.orEmpty()
            if (b.isSuccess) remaining[NoticeKind.ACADEMIC] = b.getOrNull()?.nextUrls.orEmpty()
            _ui.update { cur ->
                cur.copy(
                    loading = false,
                    announcements = a.getOrNull()?.items ?: cur.announcements,
                    academic = b.getOrNull()?.items ?: cur.academic,
                    announcementHasMore = if (a.isSuccess) remaining[NoticeKind.ANNOUNCEMENT].orEmpty().isNotEmpty() else cur.announcementHasMore,
                    academicHasMore = if (b.isSuccess) remaining[NoticeKind.ACADEMIC].orEmpty().isNotEmpty() else cur.academicHasMore,
                    updatedAt = if (a.isSuccess || b.isSuccess) System.currentTimeMillis() else cur.updatedAt,
                    error = when {
                        errors.isEmpty() -> null
                        cur.updatedAt == 0L -> "学校官网暂时读取不到（${errors.joinToString("、")}），请检查网络后重试。"
                        else -> "本次更新不完整：${errors.joinToString("、")}，下面保留上次结果。"
                    },
                )
            }
        }
    }

    /** 官方列表的下一页（历史公告翻页），只读公开网页。 */
    fun loadMore(kind: NoticeKind) {
        val ui = _ui.value
        if (ui.loading || ui.loadingMoreKind != null) return
        val next = remaining[kind]?.firstOrNull() ?: return
        _ui.update { it.copy(loadingMoreKind = kind, error = null) }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { client.fetchPage(next, kind) } }
            res.fold(
                { page ->
                    val rest = remaining[kind].orEmpty().drop(1)
                    remaining[kind] = rest
                    _ui.update { cur ->
                        val old = if (kind == NoticeKind.ANNOUNCEMENT) cur.announcements else cur.academic
                        val merged = (old + page.items).distinctBy { it.url }
                        cur.copy(
                            loadingMoreKind = null, error = null, updatedAt = System.currentTimeMillis(),
                            announcements = if (kind == NoticeKind.ANNOUNCEMENT) merged else cur.announcements,
                            academic = if (kind == NoticeKind.ACADEMIC) merged else cur.academic,
                            announcementHasMore = if (kind == NoticeKind.ANNOUNCEMENT) rest.isNotEmpty() else cur.announcementHasMore,
                            academicHasMore = if (kind == NoticeKind.ACADEMIC) rest.isNotEmpty() else cur.academicHasMore,
                        )
                    }
                },
                { e ->
                    _ui.update { it.copy(loadingMoreKind = null, error = "加载下一页失败：${e.message ?: "请稍后再试"}") }
                },
            )
        }
    }

    fun toggleFavorite(n: CampusNotice) {
        val next = if (_ui.value.favorites.any { it.url == n.url }) _ui.value.favorites.filterNot { it.url == n.url } else _ui.value.favorites + n
        _ui.update { it.copy(favorites = next) }
        saveFavorites(next)
    }

    private fun loadFavorites(): List<CampusNotice> {
        val raw = prefs.getString("favorites", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val out = ArrayList<CampusNotice>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val kind = runCatching { NoticeKind.valueOf(o.optString("kind")) }.getOrNull() ?: continue
                val url = o.optString("url"); val title = o.optString("title")
                if (url.isBlank() || title.isBlank()) continue
                out.add(CampusNotice(title, o.optString("date"), url, kind, o.optString("meta")))
            }
            out
        }.getOrDefault(emptyList())
    }

    private fun saveFavorites(list: List<CampusNotice>) {
        val arr = JSONArray()
        for (n in list) arr.put(JSONObject().apply {
            put("title", n.title); put("date", n.date); put("url", n.url); put("kind", n.kind.name); put("meta", n.meta)
        })
        prefs.edit().putString("favorites", arr.toString()).apply()
    }
}
