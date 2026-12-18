package com.caityuantong.app.data

import java.security.MessageDigest
import java.util.UUID

/**
 * 手动课表编辑的纯逻辑（可单测）：
 * - 手动新增的课程 manual=true，重新同步教务时保留；
 * - 修改过的教务课程 edited=true 并保留 originKey，重新同步时用修改后的版本；
 * - 删除的教务课程把 originKey 记入 deletedKeys，重新同步时继续隐藏，直到用户手动重新添加/恢复；
 * - 所有修改只写本机课表文件，不写教务系统。
 */
object CourseEditLogic {
    fun originKey(c: Course): String {
        val raw = listOf(
            c.name.trim(), c.teacher.trim(), c.place.trim(), c.dayOfWeek.toString(),
            c.startPeriod.toString(), c.endPeriod.toString(),
            c.weeks.distinct().sorted().joinToString(","), c.className.trim(),
        ).joinToString("\u0001")
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { String.format(java.util.Locale.US, "%02x", it) }.take(24)
    }

    fun ensureIds(courses: List<Course>): List<Course> =
        courses.map { if (it.localId.isBlank()) it.copy(localId = UUID.randomUUID().toString()) else it }

    /** 重新同步官方课表后合并本机修改：保留手动新增、已编辑、已删除的教务课程。 */
    fun mergeOnSync(official: List<Course>, existing: Timetable?): List<Course> {
        if (existing == null) return ensureIds(official)
        val old = ensureIds(existing.courses)
        val deleted = existing.deletedKeys.toSet()
        val editedByOrigin = old.filter { it.edited && !it.manual && it.originKey.isNotBlank() }.associateBy { it.originKey }
        val manualCourses = old.filter { it.manual }
        val out = ArrayList<Course>()
        val seenOrigin = HashSet<String>()
        for (raw in official) {
            val key = originKey(raw)
            if (key in deleted) continue
            if (!seenOrigin.add(key)) continue
            val edited = editedByOrigin[key]
            if (edited != null) {
                out.add(edited)
            } else {
                val previous = old.firstOrNull { !it.manual && !it.edited && originKey(it) == key }
                out.add(raw.copy(localId = previous?.localId?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()))
            }
        }
        // 教务这次没返回、但用户修改过的课程：保留本机修改版本，避免读取漏项把手动修正弄丢
        for (edited in editedByOrigin.values) {
            if (edited.originKey !in seenOrigin && edited.originKey !in deleted && out.none { it.localId == edited.localId }) out.add(edited)
        }
        // 手动新增的课程始终保留
        for (m in manualCourses) if (out.none { it.localId == m.localId }) out.add(m)
        return out
    }

    fun add(base: Timetable, draft: Course): Timetable {
        val item = draft.copy(
            localId = UUID.randomUUID().toString(), manual = true, edited = false, originKey = "",
            weeks = draft.weeks.distinct().sorted(),
        )
        return base.copy(courses = base.courses + item)
    }

    fun update(base: Timetable, edited: Course): Timetable {
        val old = base.courses.firstOrNull { it.localId == edited.localId } ?: return base
        val updated = edited.copy(
            localId = old.localId,
            manual = old.manual,
            edited = !old.manual,
            originKey = if (old.manual) "" else old.originKey.ifBlank { originKey(old) },
            weeks = edited.weeks.distinct().sorted(),
        )
        return base.copy(courses = base.courses.map { if (it.localId == old.localId) updated else it })
    }

    fun delete(base: Timetable, localId: String): Timetable {
        val old = base.courses.firstOrNull { it.localId == localId } ?: return base
        val deleted = if (old.manual) base.deletedKeys else {
            val key = old.originKey.ifBlank { originKey(old) }
            (base.deletedKeys + key).distinct()
        }
        return base.copy(courses = base.courses.filter { it.localId != localId }, deletedKeys = deleted)
    }

    /** 校验一门课是否可保存；返回 null 表示通过，否则给用户看的原因。 */
    fun validate(c: Course): String? {
        if (c.name.isBlank()) return "请填写课程名称"
        if (c.name.length > 80) return "课程名称太长了（最多80字）"
        if (c.teacher.length > 80) return "老师姓名太长了（最多80字）"
        if (c.place.length > 80) return "地点太长了（最多80字）"
        if (c.dayOfWeek !in 1..7) return "请选择星期一到星期日"
        if (c.startPeriod !in 1..13 || c.endPeriod !in 1..13) return "节次请选择 1-13 节"
        if (c.startPeriod > c.endPeriod) return "开始节次不能晚于结束节次"
        if (c.weeks.isEmpty()) return "请填写上课周次，例如 1-16 或 1-15单周"
        if (c.weeks.any { it !in 1..25 }) return "周次请填 1-25 之间的数字"
        return null
    }

    /** 人类可读的周次文本，如 1-16,18。 */
    fun weeksLabel(weeks: List<Int>): String = "第" + com.caityuantong.app.data.adjust.ScheduleComposer.formatWeeks(weeks) + "周"

    data class EditSummary(val manual: Int, val edited: Int, val hidden: Int) {
        val total: Int get() = manual + edited + hidden
    }

    fun summary(t: Timetable): EditSummary = EditSummary(
        manual = t.courses.count { it.manual },
        edited = t.courses.count { !it.manual && it.edited },
        hidden = t.deletedKeys.size,
    )

    /** 可恢复的教务原始课程列表（按指纹去重）。 */
    fun officialByKey(t: Timetable): Map<String, Course> = t.officialCourses.associateBy { originKey(it) }

    /** 单门恢复为教务原始版本（已修改的课程替换回原始；已隐藏的课程重新显示）。 */
    fun restoreOfficialCourse(base: Timetable, key: String): Timetable {
        val raw = officialByKey(base)[key] ?: return base
        val target = base.courses.firstOrNull { it.originKey == key }
        val id = target?.localId?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
        val restored = raw.copy(localId = id, manual = false, edited = false, originKey = "")
        val without = base.courses.filterNot { it.originKey == key }
        return base.copy(courses = without + restored, deletedKeys = base.deletedKeys - key)
    }

    /** 全部恢复教务默认：去掉手动新增、撤销所有修改与隐藏，回到最近一次同步的教务原始课表。 */
    fun restoreAllOfficial(base: Timetable): Timetable {
        if (base.officialCourses.isEmpty()) return base
        val idByKey = HashMap<String, String>()
        for (c in base.courses) {
            val k = if (c.manual) "" else c.originKey.ifBlank { originKey(c) }
            if (k.isNotBlank()) idByKey.putIfAbsent(k, c.localId)
        }
        val restored = base.officialCourses.map { raw ->
            val key = originKey(raw)
            raw.copy(localId = idByKey[key]?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString(), manual = false, edited = false, originKey = "")
        }
        return base.copy(courses = restored, deletedKeys = emptyList())
    }
}
