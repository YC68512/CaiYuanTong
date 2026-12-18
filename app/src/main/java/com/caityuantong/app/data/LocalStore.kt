package com.caityuantong.app.data

import android.content.Context
import android.util.Log
import com.caityuantong.app.core.AppLog
import com.caityuantong.app.core.SecretStore
import com.caityuantong.app.data.jwxt.JwxtClient
import com.caityuantong.app.data.jwxt.JwxtException
import com.caityuantong.app.data.jwxt.RawCourse
import com.caityuantong.app.data.jwxt.TermSpec
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** 本地持久化的课程（带所属学期与周次）。 */
data class Course(
    val name: String, val teacher: String, val place: String,
    val dayOfWeek: Int, val startPeriod: Int, val endPeriod: Int,
    val weeks: List<Int>, val weeksText: String, val className: String,
    /** 本机稳定标识（用于编辑/删除定位，不来自教务）。 */
    val localId: String = "",
    /** true = 用户手动新增的课程，教务同步不会删除。 */
    val manual: Boolean = false,
    /** true = 对教务原始课程做过本机修改，教务同步不会覆盖。 */
    val edited: Boolean = false,
    /** 被编辑/删除的教务原始课程指纹；仅本机使用。 */
    val originKey: String = "",
)

data class TermInfo(val xnm: Int, val term: Int, val termStart: String) // termStart: "2026-9-1" 或空

data class Timetable(
    val courses: List<Course>,
    val term: TermInfo,
    val studentName: String,
    val updatedAt: Long,
    val rawJson: String = "",
    val studentId: String = "",
    /** 用户手动删除的教务课程指纹；重新同步时继续隐藏这些课程。 */
    val deletedKeys: List<String> = emptyList(),
    /** 最近一次从教务读取到的原始课程快照（未叠加手动编辑），用于恢复单门或全部教务默认；仅本机保存。 */
    val officialCourses: List<Course> = emptyList(),
)

/**
 * 课表本地仓库：JSON 文件（应用私有目录），离线可用。不含任何凭据。
 * 支持按学期保存多份课表：每个学期一个文件 timetables/<xnm>-<term>.json，另记一份当前选中的学期。
 * 旧的单文件 timetable.json 会在读取时自动迁移，不会丢数据。
 */
class TimetableStore(ctx: Context) {
    private val dir = File(ctx.filesDir, "timetables").apply { mkdirs() }
    private val legacy = File(ctx.filesDir, "timetable.json")
    private val currentFile = File(dir, "current.txt")

    private fun fileOf(xnm: Int, term: Int) = File(dir, "$xnm-$term.json")

    /** 某个学期的课表；没有则 null。 */
    fun load(xnm: Int, term: Int): Timetable? {
        val f = fileOf(xnm, term)
        if (f.exists()) return parse(f)
        // 旧版单文件：迁移过来
        if (legacy.exists()) {
            val old = parse(legacy)
            if (old != null && old.term.xnm == xnm && old.term.term == term) return old
        }
        return null
    }

    /** 当前选中的学期 (xnm, term)；没有返回 null。 */
    fun currentTerm(): Pair<Int, Int>? {
        val s = if (currentFile.exists()) currentFile.readText().trim() else ""
        val p = s.split("-")
        if (p.size == 2) {
            val x = p[0].toIntOrNull(); val t = p[1].toIntOrNull()
            if (x != null && t != null) return x to t
        }
        // 迁移旧数据：timetable.json
        if (legacy.exists()) {
            val old = parse(legacy) ?: return null
            save(old)
            return old.term.xnm to old.term.term
        }
        // 或取目录里最新的一份
        val files = dir.listFiles { f -> f.name.matches(Regex("\\d+-\\d+\\.json")) } ?: return null
        val newest = files.maxByOrNull { it.lastModified() } ?: return null
        val p2 = newest.name.removeSuffix(".json").split("-")
        val x = p2.getOrNull(0)?.toIntOrNull(); val t = p2.getOrNull(1)?.toIntOrNull()
        return if (x != null && t != null) { currentFile.writeText("$x-$t"); x to t } else null
    }

    /** 保存某个学期的课表，并设为当前选中。 */
    fun save(t: Timetable) {
        val f = fileOf(t.term.xnm, t.term.term)
        val tmp = File(dir, "${t.term.xnm}-${t.term.term}.json.tmp")
        tmp.writeText(serialize(t).toString())
        tmp.renameTo(f)
        currentFile.writeText("${t.term.xnm}-${t.term.term}")
    }

    /** 设为当前选中的学期（不改变内容）。 */
    fun select(xnm: Int, term: Int) { currentFile.writeText("$xnm-$term") }

    /** 已保存的学期列表（按学年、学期倒序）。 */
    fun terms(): List<Pair<Int, Int>> {
        val out = ArrayList<Pair<Int, Int>>()
        dir.listFiles { f -> f.name.matches(Regex("\\d+-\\d+\\.json")) }?.forEach { f ->
            val p = f.name.removeSuffix(".json").split("-")
            val x = p.getOrNull(0)?.toIntOrNull(); val t = p.getOrNull(1)?.toIntOrNull()
            if (x != null && t != null) out.add(x to t)
        }
        // 旧单文件也列出来
        if (legacy.exists()) parse(legacy)?.let { out.add(it.term.xnm to it.term.term) }
        return out.distinct().sortedWith(compareByDescending<Pair<Int, Int>> { it.first }.thenByDescending { it.second })
    }

    /** 清空所有学期的课表。 */
    fun clearAll() {
        dir.listFiles { f -> f.name.endsWith(".json") }?.forEach { it.delete() }
        if (currentFile.exists()) currentFile.delete()
        if (legacy.exists()) legacy.delete()
    }

    private fun courseJson(c: Course): JSONObject = JSONObject().apply {
        put("name", c.name); put("teacher", c.teacher); put("place", c.place)
        put("day", c.dayOfWeek); put("start", c.startPeriod); put("end", c.endPeriod)
        put("weeks", JSONArray(c.weeks)); put("weeksText", c.weeksText); put("className", c.className)
        put("localId", c.localId); put("manual", c.manual); put("edited", c.edited); put("originKey", c.originKey)
    }

    private fun parseCourse(o: JSONObject): Course {
        val weeks = ArrayList<Int>()
        o.optJSONArray("weeks")?.let { w -> for (k in 0 until w.length()) weeks.add(w.getInt(k)) }
        return Course(
            o.optString("name"), o.optString("teacher"), o.optString("place"),
            o.optInt("day"), o.optInt("start"), o.optInt("end"), weeks,
            o.optString("weeksText"), o.optString("className"),
            localId = o.optString("localId").ifBlank { java.util.UUID.randomUUID().toString() },
            manual = o.optBoolean("manual", false),
            edited = o.optBoolean("edited", false),
            originKey = o.optString("originKey"),
        )
    }

    private fun serialize(t: Timetable): JSONObject {
        val root = JSONObject()
        val jc = JSONArray()
        for (c in t.courses) jc.put(courseJson(c))
        val jo = JSONArray()
        for (c in t.officialCourses) jo.put(courseJson(c))
        root.put("courses", jc)
        root.put("officialCourses", jo)
        root.put("deletedKeys", JSONArray(t.deletedKeys))
        root.put("xnm", t.term.xnm); root.put("term", t.term.term); root.put("termStart", t.term.termStart)
        root.put("studentName", t.studentName); root.put("studentId", t.studentId); root.put("updatedAt", t.updatedAt)
        return root
    }

    private fun parse(file: File): Timetable? {
        return try {
            val root = JSONObject(file.readText())
            val arr = root.optJSONArray("courses") ?: JSONArray()
            val courses = ArrayList<Course>()
            for (i in 0 until arr.length()) courses.add(parseCourse(arr.getJSONObject(i)))
            val deleted = ArrayList<String>()
            root.optJSONArray("deletedKeys")?.let { arr -> for (i in 0 until arr.length()) arr.optString(i).takeIf { it.isNotBlank() }?.let(deleted::add) }
            val official = ArrayList<Course>()
            root.optJSONArray("officialCourses")?.let { arr -> for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { official.add(parseCourse(it)) } }
            Timetable(courses, TermInfo(root.optInt("xnm"), root.optInt("term"), root.optString("termStart")),
                root.optString("studentName"), root.optLong("updatedAt"), studentId = root.optString("studentId"), deletedKeys = deleted, officialCourses = official)
        } catch (e: Exception) { AppLog.e("读取本地课表失败", e); null }
    }
}

/** 教务账号设置：只存学号（或让用户选是否记住密码）。密码单独加密存放。 */
object AccountPrefs {
    private const val PREF = "cy_account_v1"
    fun getStudentId(ctx: Context): String = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString("studentId", "") ?: ""
    fun setStudentId(ctx: Context, v: String) = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString("studentId", v).apply()
    fun getRemember(ctx: Context): Boolean = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean("remember", false)
    fun setRemember(ctx: Context, v: Boolean) = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean("remember", v).apply()
    const val KEY_PASSWORD = "jwxt.password"
    fun savePassword(ctx: Context, pwd: String) = SecretStore.put(ctx, KEY_PASSWORD, pwd)
    fun loadPassword(ctx: Context): String = SecretStore.get(ctx, KEY_PASSWORD) ?: ""
    fun clearPassword(ctx: Context) = SecretStore.remove(ctx, KEY_PASSWORD)

    // 校园网功能已整体移除；这里只保留清理旧版本可能留下的本地凭据的入口，避免隐私残留。
    private const val PREF_NET = "cy_campusnet_v1"
    private const val KEY_NET_PASSWORD_LEGACY = "campusnet.password"

    /** 清除本机可能保存过的旧版凭据（含已移除功能留下的数据）；不删课表缓存。 */
    fun clearAllCredentials(ctx: Context) {
        clearPassword(ctx); setRemember(ctx, false)
        SecretStore.remove(ctx, KEY_NET_PASSWORD_LEGACY)
        ctx.getSharedPreferences(PREF_NET, Context.MODE_PRIVATE).edit().clear().apply()
    }
}

/** 当前学期设置（手动可改）。xnm=学年起始年（如 2026 表示 2026-2027 学年）。 */
object TermPrefs {
    private const val PREF = "cy_term_v1"
    fun getStart(ctx: Context): String = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString("termStart", "") ?: ""
    fun setStart(ctx: Context, v: String) = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString("termStart", v).apply()
    fun getXnm(ctx: Context): Int = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getInt("xnm", 0)
    fun setXnm(ctx: Context, v: Int) = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putInt("xnm", v).apply()
    fun getTerm(ctx: Context): Int = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getInt("term", 1)
    fun setTerm(ctx: Context, v: Int) = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putInt("term", v).apply()

    /**
     * 内置校历：各学期第 1 周的周一日期（来自学校官方通知/校历，用户可在界面上改）。
     * 目前只收录已核实的学期：2026-2027 学年第一学期，2026-09-07（周一）开始上课
     * （校党政办〔2026〕12号：9 月 7 日（星期一）上课；重修通知亦以 9 月 7 日为第一周）。
     * 查不到就返回空串，界面会请用户手动设置。
     */
    fun knownTermStart(xnm: Int, term: Int): String = when {
        xnm == 2026 && term == 1 -> "2026-09-07"
        else -> ""
    }

    /**
     * 推断当前学期：默认按自然月粗估（财院通常 9 月秋季学期、3 月春季学期，仅供参考，用户可改）。
     * 高亮当前日期所在的周由用户设置的开学日期计算。
     */
    fun guess(ctx: Context): TermSpec {
        val savedX = getXnm(ctx); val savedT = getTerm(ctx)
        if (savedX > 0) return TermSpec(savedX, savedT)
        val cal = java.util.Calendar.getInstance()
        val y = cal.get(java.util.Calendar.YEAR); val m = cal.get(java.util.Calendar.MONTH) + 1
        return if (m >= 8 || m <= 1) TermSpec(if (m == 1) y - 1 else y, 1) else TermSpec(y - 1, 2)
    }
}
