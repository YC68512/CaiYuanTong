package com.caityuantong.app.data.notices

import java.net.URI

enum class NoticeKind(val label: String) { ANNOUNCEMENT("通知公告"), ACADEMIC("学术信息") }

data class CampusNotice(
    val title: String,
    val date: String,
    val url: String,
    val kind: NoticeKind,
    /** 学术讲座的主讲人 / 时间 / 地点（官网列表里给出的那几行）；普通公告为空。 */
    val meta: String = "",
)

data class NoticePage(val items: List<CampusNotice>, val nextUrls: List<String> = emptyList())

/** 解析学校官网公开的通知公告、学术信息列表。仅提取标题、日期、链接和讲座信息，不访问登录内容。 */
object CampusNoticeParser {
    private const val BASE = "https://www.huel.edu.cn/"
    const val URL_ANNOUNCEMENTS = "${BASE}index/tzgg2.htm"
    const val URL_ACADEMIC = "${BASE}xsdt/xsxx.htm"

    fun parse(html: String, baseUrl: String, kind: NoticeKind): List<CampusNotice> {
        val out = LinkedHashMap<String, CampusNotice>()
        if (kind == NoticeKind.ANNOUNCEMENT) {
            val start = Regex("""(?is)<div[^>]*class\s*=\s*["'][^"']*\bzn_list\b[^"']*["'][^>]*>""")
                .find(html)?.range?.last?.plus(1) ?: return emptyList()
            var end = html.indexOf("pb_sys", start)
            if (end < 0) end = html.indexOf("</ul>", start).let { if (it < 0) html.length else it }
            val block = html.substring(start, end)
            for (m in Regex("""(?is)<a\b([^>]*)>(.*?)</a>""").findAll(block)) {
                val attrs = m.groupValues[1]
                val href = attr(attrs, "href") ?: continue
                val rawText = clean(m.groupValues[2])
                val date = DATE.find(rawText)?.value ?: continue
                val innerTitle = rawText.replace(DATE, "").trim()
                val title = clean(attr(attrs, "title").orEmpty()).ifBlank { innerTitle }
                if (title.isBlank()) continue
                val url = resolve(baseUrl, href) ?: continue
                if (url !in out) out[url] = CampusNotice(title, date, url, kind)
            }
        } else {
            // 真正的讲座列表在 <div class="new-list"><ul class="flex"><li data-aos...>；页面顶部导航也用了相似的 ul 样式
            val listStart = Regex("""(?is)<div[^>]*class\s*=\s*["'][^"']*\bnew-list\b[^"']*["'][^>]*>""")
                .find(html)?.range?.last?.plus(1) ?: return emptyList()
            val ulStart = html.indexOf("<ul", listStart).let { if (it < 0) listStart else it }
            val ulEnd = html.indexOf("</ul>", ulStart).let { if (it < 0) html.length else it }
            val block = html.substring(listStart, ulEnd)
            for (m in Regex("""(?is)<li\b[^>]*>(.*?)</li>""").findAll(block)) {
                val li = m.groupValues[1]
                val am = Regex("""(?is)<a\b([^>]*)>(.*?)</a>""").find(li) ?: continue
                val attrs = am.groupValues[1]
                val href = attr(attrs, "href") ?: continue
                val url = resolve(baseUrl, href) ?: continue
                val inner = am.groupValues[2]
                val h3 = Regex("""(?is)<h3\b[^>]*>(.*?)</h3>""").find(inner)?.groupValues?.get(1)
                val title = clean(attr(attrs, "title").orEmpty()).ifBlank { clean(h3.orEmpty()) }
                if (title.isBlank()) continue
                val dateBlock = Regex("""(?is)<div[^>]*class\s*=\s*["'][^"']*\bdate\b[^"']*["'][^>]*>(.*?)</div>""").find(inner)?.groupValues?.get(1).orEmpty()
                val day = Regex("""(?is)<span[^>]*>\s*(\d{1,2})\s*</span>""").find(dateBlock)?.groupValues?.get(1)
                val ym = Regex("""(\d{4})\s*-\s*(\d{1,2})""").find(clean(dateBlock))
                val date = when {
                    ym != null && day != null -> String.format(java.util.Locale.US, "%s-%02d-%02d", ym.groupValues[1], ym.groupValues[2].toInt(), day.toInt())
                    ym != null -> String.format(java.util.Locale.US, "%s-%02d", ym.groupValues[1], ym.groupValues[2].toInt())
                    else -> ""
                }
                val details = Regex("""(?is)<p[^>]*class\s*=\s*["'][^"']*\bl1\b[^"']*["'][^>]*>(.*?)</p>""").findAll(inner)
                    .map { clean(it.groupValues[1]) }.filter { it.isNotBlank() }.take(3).toList()
                val meta = details.joinToString(" · ")
                if (url !in out) out[url] = CampusNotice(title, date, url, kind, meta)
            }
        }
        return out.values.sortedByDescending { it.date }
    }

    /** 解析列表页底部的分页链接（按官网显示顺序返回后续页 URL，不含当前首页）。 */
    fun parsePageLinks(html: String, baseUrl: String): List<String> {
        val start = html.indexOf("class=\"p_pages\"")
        if (start < 0) return emptyList()
        val end = html.indexOf("</div>", start).let { if (it < 0) html.length else it }
        val block = html.substring(start, end)
        val out = LinkedHashSet<String>()
        val anchors = Regex("""(?is)<a\b[^>]*href\s*=\s*["']([^"']+)["'][^>]*>(.*?)</a>""").findAll(block)
            .map { m -> val href = decodeEntities(m.groupValues[1]).trim(); val label = m.groupValues[2].replace(Regex("<[^>]+>"), "").trim(); href to label.toIntOrNull() }
            .toList()
        // 博达网站分页只画出前几个数字和末页；按“第2页”的链接数字递减推导中间所有页。例：xsxx/34→…→xsxx/1
        val first = anchors.firstOrNull { it.second == 2 }
        val lastLabel = anchors.mapNotNull { it.second }.maxOrNull()
        val pattern = Regex("""^(.+/)?(\d+)\.htm$""")
        val pm = first?.first?.let { pattern.matchEntire(it) }
        if (first != null && lastLabel != null && lastLabel >= 2 && pm != null) {
            val prefix = pm.groupValues[1]
            val firstNum = pm.groupValues[2].toInt()
            for (label in 2..lastLabel) {
                val num = firstNum - (label - 2)
                if (num < 1) break
                val raw = "$prefix$num.htm"
                val u = runCatching { URI(baseUrl).resolve(raw.replace(" ", "%20")).toString() }.getOrNull() ?: continue
                if (u != baseUrl && u.startsWith("https://www.huel.edu.cn/")) out.add(u)
            }
            return out.toList()
        }
        for ((href, _) in anchors) {
            val u = runCatching { URI(baseUrl).resolve(href.replace(" ", "%20")).toString() }.getOrNull() ?: continue
            if (u != baseUrl && u.startsWith("https://www.huel.edu.cn/") && !out.contains(u)) out.add(u)
        }
        return out.toList()
    }

    private fun attr(attrs: String, name: String): String? =
        Regex("""(?is)\b${Regex.escape(name)}\s*=\s*["']([^"']*)["']""").find(attrs)?.groupValues?.get(1)?.let { decodeEntities(it) }?.trim()?.takeIf { it.isNotEmpty() }

    private fun clean(html: String): String {
        val noTags = html.replace(Regex("""(?is)<[^>]+>"""), " ")
        return decodeEntities(noTags).replace('\u00A0', ' ').replace(Regex("""\s+"""), " ").trim()
    }

    private fun decodeEntities(s: String): String {
        var t = s.replace("&nbsp;", " ").replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
            .replace("&lt;", "<").replace("&gt;", ">")
        t = Regex("""&#x([0-9a-fA-F]+);""").replace(t) { m -> m.groupValues[1].toIntOrNull(16)?.let { String(Character.toChars(it)) } ?: m.value }
        t = Regex("""&#(\d+);""").replace(t) { m -> m.groupValues[1].toIntOrNull()?.let { String(Character.toChars(it)) } ?: m.value }
        return t
    }

    private fun resolve(baseUrl: String, href: String): String? {
        val h = decodeEntities(href).trim()
        if (h.isBlank() || h.startsWith("javascript:", true) || h.startsWith("#")) return null
        return runCatching {
            val u = URI(baseUrl).resolve(h.replace(" ", "%20"))
            val scheme = u.scheme?.lowercase()
            if (scheme == "http" || scheme == "https") u.toString() else null
        }.getOrNull()
    }

    private val DATE = Regex("""\b20\d{2}-\d{2}-\d{2}\b""")
}

/** 只读访问学校官网公开页面，不需要登录、不携带任何账号信息。 */
class CampusNoticesClient {
    private val client = okhttp3.OkHttpClient.Builder()
        .connectTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
        .callTimeout(14, java.util.concurrent.TimeUnit.SECONDS)
        .build()

    fun initialUrl(kind: NoticeKind): String = if (kind == NoticeKind.ANNOUNCEMENT) CampusNoticeParser.URL_ANNOUNCEMENTS else CampusNoticeParser.URL_ACADEMIC

    fun fetchPage(url: String, kind: NoticeKind): NoticePage {
        val req = okhttp3.Request.Builder().url(url)
            .header("User-Agent", "CaiYuanTong/Android (campus public notices reader)")
            .header("Accept", "text/html,application/xhtml+xml")
            .get().build()
        client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw java.io.IOException("学校官网 HTTP ${r.code}")
            val body = r.body?.string().orEmpty()
            if (body.isBlank()) throw java.io.IOException("学校官网返回为空")
            val finalUrl = r.request.url.toString()
            return NoticePage(CampusNoticeParser.parse(body, finalUrl, kind), CampusNoticeParser.parsePageLinks(body, finalUrl))
        }
    }
}
