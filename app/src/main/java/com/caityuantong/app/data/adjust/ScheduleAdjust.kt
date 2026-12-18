package com.caityuantong.app.data.adjust

import android.content.Context
import com.caityuantong.app.core.AppLog
import com.caityuantong.app.data.Course
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** 调整类型。 */
enum class AdjustKind(val label: String) {
    MOVE("调课（改时间/地点）"),
    CANCEL("停课"),
    ADD("补课/加课"),
    ROOM("换教室"),
}

/**
 * 一条本地课表调整（只保存在本机，不改动教务系统，也不改教务原始课表数据）。
 * - MOVE：第 fromWeek 周原本的课（fromDay/fromStart 定位）改到 toWeek 的 toDay 第 toStart-toEnd 节，可带新地点。
 * - CANCEL：第 fromWeek 周原本的课停上。
 * - ADD：在 toWeek 的 toDay 第 toStart-toEnd 节增加一次（补课/加课）。
 * - ROOM：fromWeek 为 null 表示每周，否则只改那一周；地点改为 toPlace。
 */
data class ScheduleAdjustment(
    val id: String = UUID.randomUUID().toString(),
    val kind: AdjustKind,
    val courseName: String,
    val source: String = "",
    val note: String = "",
    val fromWeek: Int? = null,
    val fromDay: Int? = null,
    val fromStart: Int? = null,
    val fromEnd: Int? = null,
    val toWeek: Int? = null,
    val toDay: Int? = null,
    val toStart: Int? = null,
    val toEnd: Int? = null,
    val toPlace: String = "",
    val enabled: Boolean = true,
    val createdAt: Long = 0L,
) {
    /** 给人看的一句话说明（用在明细、预览里）。 */
    fun describe(): String {
        val from = describeSlot(fromWeek, fromDay, fromStart, fromEnd, fromWeekNullLabel = "每周")
        val to = describeSlot(toWeek, toDay, toStart, toEnd, fromWeekNullLabel = "")
        val placePart = if (toPlace.isNotBlank()) "，地点：$toPlace" else ""
        return when (kind) {
            AdjustKind.MOVE -> "$courseName：$from → $to$placePart"
            AdjustKind.CANCEL -> "$courseName：$from 停课"
            AdjustKind.ADD -> "$courseName：$to 补课/加课$placePart"
            AdjustKind.ROOM -> "$courseName：$from 教室改为 $toPlace"
        }
    }

    companion object {
        val DAY_NAMES = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

        fun dayLabel(day: Int?): String = day?.let { DAY_NAMES.getOrNull(it - 1) } ?: "?"

        fun periodsLabel(start: Int?, end: Int?): String {
            if (start == null) return ""
            return if (end != null && end != start) "第${start}-${end}节" else "第${start}节"
        }

        fun describeSlot(week: Int?, day: Int?, start: Int?, end: Int?, fromWeekNullLabel: String = ""): String {
            val w = when { week != null -> "第${week}周"; fromWeekNullLabel.isNotBlank() -> fromWeekNullLabel; else -> "" }
            val p = periodsLabel(start, end)
            return listOf(w, if (day != null) dayLabel(day) else "", p).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "（未指定时间）" }
        }
    }
}

/** 合成后的课程块：course 是实际显示/使用的课程；adjustmentIds 记录它来自哪些调整（用于标色和点击修改）。 */
data class ComposedCourse(val course: Course, val adjustmentIds: List<String> = emptyList())

/**
 * 把本地调整叠加到教务原始课表上，得到“生效课表”。纯函数，可单测。
 * 教务原始数据不动；同一门课可叠加多条调整（按顺序生效）。
 */
object ScheduleComposer {
    fun compose(base: List<Course>, adjustments: List<ScheduleAdjustment>): List<ComposedCourse> {
        val active = adjustments.filter { it.enabled }
        val out = ArrayList<ComposedCourse>()
        for (c in base) {
            val relevant = active.filter { normalizeName(it.courseName) == normalizeName(c.name) && affects(c, it) }
            if (relevant.isEmpty()) { out.add(ComposedCourse(c)); continue }

            val weeks = c.weeks.toMutableList()
            var place = c.place
            var wholeBlockChanged = false
            val extra = ArrayList<ComposedCourse>()

            for (a in relevant) {
                when (a.kind) {
                    AdjustKind.ROOM -> {
                        if (a.toPlace.isBlank()) continue
                        if (a.fromWeek == null) {
                            place = a.toPlace; wholeBlockChanged = true
                        } else if (weeks.remove(a.fromWeek)) {
                            extra.add(ComposedCourse(
                                c.copy(weeks = listOf(a.fromWeek), place = a.toPlace, weeksText = "第${a.fromWeek}周（换教室）"),
                                listOf(a.id),
                            ))
                        }
                    }
                    AdjustKind.CANCEL -> {
                        val w = a.fromWeek ?: continue
                        weeks.remove(w)
                    }
                    AdjustKind.MOVE -> {
                        val w = a.fromWeek ?: continue
                        val tw = a.toWeek ?: continue
                        if (!weeks.remove(w)) continue
                        val moved = c.copy(
                            weeks = listOf(tw),
                            dayOfWeek = a.toDay ?: c.dayOfWeek,
                            startPeriod = a.toStart ?: c.startPeriod,
                            endPeriod = a.toEnd ?: c.endPeriod,
                            place = a.toPlace.ifBlank { place },
                            weeksText = "第${tw}周（调课）",
                        )
                        extra.add(ComposedCourse(moved, listOf(a.id)))
                    }
                    AdjustKind.ADD -> {
                        val tw = a.toWeek ?: continue
                        val td = a.toDay ?: continue
                        val added = c.copy(
                            weeks = listOf(tw),
                            dayOfWeek = td,
                            startPeriod = a.toStart ?: c.startPeriod,
                            endPeriod = a.toEnd ?: c.endPeriod,
                            place = a.toPlace.ifBlank { place },
                            weeksText = "第${tw}周（补课/加课）",
                        )
                        extra.add(ComposedCourse(added, listOf(a.id)))
                    }
                }
            }

            val originalChanged = weeks != c.weeks || place != c.place
            if (weeks.isNotEmpty()) {
                val w = weeks.distinct().sorted()
                val text = when {
                    w == c.weeks.distinct().sorted() -> if (place != c.place) c.weeksText + "（地点已调整）" else c.weeksText
                    else -> "第${formatWeeks(w)}周（已调整）"
                }
                out.add(ComposedCourse(
                    c.copy(weeks = w, place = place, weeksText = text),
                    if (wholeBlockChanged) relevant.filter { it.kind == AdjustKind.ROOM }.map { it.id } else emptyList(),
                ))
            }
            out.addAll(extra)
            if (!originalChanged && extra.isEmpty()) { /* 调整未命中任何周次：保持原样 */ }
        }
        return out
    }

    /** 把周次压缩成 "1-4,6,8-10" 这样的文本。 */
    fun formatWeeks(weeks: List<Int>): String {
        val w = weeks.distinct().sorted()
        if (w.isEmpty()) return ""
        val parts = ArrayList<String>()
        var start = w[0]; var prev = w[0]
        for (i in 1 until w.size) {
            val cur = w[i]
            if (cur == prev + 1) { prev = cur; continue }
            parts.add(if (start == prev) "$start" else "$start-$prev")
            start = cur; prev = cur
        }
        parts.add(if (start == prev) "$start" else "$start-$prev")
        return parts.joinToString(",")
    }

    private fun affects(c: Course, a: ScheduleAdjustment): Boolean {
        if (a.fromDay != null && a.fromDay != c.dayOfWeek) return false
        if (a.fromStart != null && a.fromStart != c.startPeriod) return false
        return true
    }

    fun normalizeName(s: String): String = s.replace(Regex("\\s+"), "").lowercase()
}

/** 调整的本机存储：每学期一个文件 files/adjustments/<xnm>-<term>.json。只存调整，不含任何凭据。 */
class AdjustmentStore(ctx: Context) {
    private val dir = File(ctx.filesDir, "adjustments").apply { mkdirs() }

    private fun fileOf(xnm: Int, term: Int) = File(dir, "$xnm-$term.json")

    fun load(xnm: Int, term: Int): List<ScheduleAdjustment> {
        val f = fileOf(xnm, term)
        if (!f.exists()) return emptyList()
        return try {
            val root = JSONObject(f.readText())
            val arr = root.optJSONArray("adjustments") ?: return emptyList()
            val out = ArrayList<ScheduleAdjustment>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(fromJson(o))
            }
            out
        } catch (e: Exception) {
            AppLog.w("读取本地调课调整失败：${e.message}")
            emptyList()
        }
    }

    fun save(xnm: Int, term: Int, list: List<ScheduleAdjustment>) {
        try {
            val arr = JSONArray()
            for (a in list) arr.put(toJson(a))
            val root = JSONObject().put("adjustments", arr)
            val f = fileOf(xnm, term)
            val tmp = File(dir, "$xnm-$term.json.tmp")
            tmp.writeText(root.toString())
            tmp.renameTo(f)
        } catch (e: Exception) {
            AppLog.w("保存本地调课调整失败：${e.message}")
        }
    }

    fun clearAll() {
        dir.listFiles { f -> f.name.endsWith(".json") }?.forEach { it.delete() }
    }

    private fun toJson(a: ScheduleAdjustment): JSONObject = JSONObject().apply {
        put("id", a.id); put("kind", a.kind.name); put("courseName", a.courseName)
        put("source", a.source); put("note", a.note)
        put("fromWeek", a.fromWeek ?: JSONObject.NULL); put("fromDay", a.fromDay ?: JSONObject.NULL)
        put("fromStart", a.fromStart ?: JSONObject.NULL); put("fromEnd", a.fromEnd ?: JSONObject.NULL)
        put("toWeek", a.toWeek ?: JSONObject.NULL); put("toDay", a.toDay ?: JSONObject.NULL)
        put("toStart", a.toStart ?: JSONObject.NULL); put("toEnd", a.toEnd ?: JSONObject.NULL)
        put("toPlace", a.toPlace); put("enabled", a.enabled); put("createdAt", a.createdAt)
    }

    private fun fromJson(o: JSONObject): ScheduleAdjustment = ScheduleAdjustment(
        id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
        kind = runCatching { AdjustKind.valueOf(o.optString("kind")) }.getOrDefault(AdjustKind.MOVE),
        courseName = o.optString("courseName"),
        source = o.optString("source"), note = o.optString("note"),
        fromWeek = optIntOrNull(o, "fromWeek"), fromDay = optIntOrNull(o, "fromDay"),
        fromStart = optIntOrNull(o, "fromStart"), fromEnd = optIntOrNull(o, "fromEnd"),
        toWeek = optIntOrNull(o, "toWeek"), toDay = optIntOrNull(o, "toDay"),
        toStart = optIntOrNull(o, "toStart"), toEnd = optIntOrNull(o, "toEnd"),
        toPlace = o.optString("toPlace"), enabled = o.optBoolean("enabled", true), createdAt = o.optLong("createdAt", 0L),
    )

    private fun optIntOrNull(o: JSONObject, key: String): Int? =
        if (!o.has(key) || o.isNull(key)) null else o.optInt(key, -1).takeIf { it >= 0 }
}
