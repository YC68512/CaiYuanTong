package com.caityuantong.app.data.jwxt

import org.json.JSONArray
import org.json.JSONObject

/** 一条成绩记录（只挑需要的字段，不保存身份证号等无关信息）。 */
data class GradeItem(
    val courseName: String,
    val teacher: String,
    val credit: String,       // 学分，原文
    val grade: String,        // 成绩（可能是数字或“优秀/良好/及格”）
    val gradePoint: String,   // 绩点，原文
    val courseNature: String, // 课程性质
    val examNature: String,   // 考核性质（考试/考查）
    val termLabel: String,    // 学年学期显示名，如 2026-2027-1
)

/** 一条考试安排。 */
data class ExamItem(
    val courseName: String,
    val teacher: String,
    val examName: String,
    val examTime: String,     // 考试时间（原文）
    val place: String,        // 考场
    val seat: String,         // 座位号
    val campus: String,
)

/** 查询条件：第 week 周、周 day（1=周一）、第 startPeriod 到 endPeriod 节。 */
data class RoomQuery(
    val week: Int = 1,
    val day: Int = 1,
    val startPeriod: Int = 1,
    val endPeriod: Int = 4,
)

/** 一间空闲教室（只保留展示需要的字段）。 */
data class RoomItem(
    val id: String,
    val name: String,
    val building: String,
    val floor: String,
    val seats: Int?,
    val category: String,
    val campus: String,
)

/** 培养方案里的一个学分要求类别（官方学业情况页给出的数字）。 */
data class CreditCategory(
    val name: String,
    val required: Double,
    val earned: Double,
    val missed: Double,
)

/** 教务「学生学业情况查询」页的官方进度摘要。 */
data class AcademicProgress(
    val gpa: Double? = null,
    val plannedTotal: Int? = null,
    val plannedPassed: Int? = null,
    val plannedFailed: Int? = null,
    val plannedUnread: Int? = null,
    val plannedInProgress: Int? = null,
    val outsidePassed: Int? = null,
    val outsideFailed: Int? = null,
    /** 「主修」总要求 / 已获得 / 未获得学分。 */
    val overall: CreditCategory? = null,
    /** 各培养类别（去掉重复抓取、普通班级子节点和全 0 的占位类别）。 */
    val categories: List<CreditCategory> = emptyList(),
)

/**
 * 正方教务只读查询的解析与计算（纯函数，方便单元测试）。
 * 字段名来自新版正方教务的 JSON 返回；不同学校版本可能略有差异，因此全部“取不到就给空”，不抛异常。
 */
object JwxtQueries {

    /** 解析成绩查询接口返回的 JSON。items 为空表示该学期没有成绩记录。 */
    fun parseGrades(jsonText: String): List<GradeItem> {
        val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return emptyList()
        val items: JSONArray = root.optJSONArray("items") ?: return emptyList()
        val out = ArrayList<GradeItem>()
        for (i in 0 until items.length()) {
            val o = items.optJSONObject(i) ?: continue
            val name = o.optString("kcmc").trim().ifBlank { o.optString("jxbmc").trim() }
            if (name.isEmpty()) continue
            out.add(GradeItem(
                courseName = name,
                teacher = o.optString("jsxm").trim().ifBlank { o.optString("jsxx").trim().substringAfterLast("/") },
                credit = o.optString("xf").trim(),
                grade = o.optString("cj").trim().ifBlank { o.optString("bfzcj").trim() },
                gradePoint = o.optString("jd").trim(),
                courseNature = o.optString("kcxzmc").trim().ifBlank { o.optString("kclbmc").trim() },
                examNature = o.optString("ksxz").trim(),
                termLabel = gradeTermLabel(o),
            ))
        }
        return out
    }

    /** 成绩所属学期显示名：有 xnm/xqm 数字时优先换算（明细入口的 xqmmc 可能只是 "1"）；否则用教务中文名。 */
    private fun gradeTermLabel(o: JSONObject): String {
        val n = o.optString("xnm").trim().ifBlank { o.optString("xn").trim() }
        val q = o.optString("xqm").trim().ifBlank { o.optString("xq").trim() }
        val y = n.toIntOrNull()
        if (y != null && q.isNotEmpty()) {
            val qLabel = when (q) { "3" -> "第一学期"; "12" -> "第二学期"; "16" -> "第三学期"; else -> "第${q}学期" }
            return "$y-${y + 1}学年-$qLabel"
        }
        val xn = o.optString("xnmc").trim()
        val xq = o.optString("xqmmc").trim()
        if (xn.isNotEmpty() || xq.isNotEmpty()) {
            return listOf(xn, xq).filter { it.isNotEmpty() }.joinToString("-")
        }
        return ""
    }

    /**
     * 从「学生学业情况查询」页面提取官方平均学分绩点（GPA）。
     * 输入是页面顶部统计区（#alertBox）的纯文本，以及页面里 font[size='2px'] 的文本列表。
     * 优先识别「平均学分绩点（GPA）：x.xx」文字；找不到时按正方该页面的固定结构取第 3 个 2px 字体数值。
     * 返回 null 表示这次没有可靠读到，不用估算值冒充官方绩点。
     */
    fun parseAcademicGpa(alertText: String, fontTexts: List<String>): Double? {
        val compact = alertText.replace(Regex("\\s+"), "")
        for (pattern in listOf(
            Regex("平均学分绩点(?:[（(]?GPA[）)]?)?[：:=]?([0-9]+(?:\\.[0-9]+)?)"),
            Regex("GPA[：:=]?([0-9]+(?:\\.[0-9]+)?)"),
        )) {
            val v = pattern.find(compact)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
            if (v != null && v in 0.0..10.0) return v
        }
        val fonts = fontTexts.map { it.trim() }.filter { it.isNotEmpty() }
        if (fonts.size >= 3) {
            val v = fonts[2].toDoubleOrNull()
            if (v != null && v in 0.0..10.0) return v
        }
        return null
    }

    /**
     * 解析「学生学业情况查询」页顶部统计文字与培养方案树节点。
     * 树节点在网页脚本里会重复出现，且同一类下还有「普通班级」子节点，这里按名称去重并过滤子节点/全零占位。
     */
    fun parseAcademicProgress(alertText: String, fontTexts: List<String>, nodes: List<CreditCategory>): AcademicProgress {
        val compact = alertText.replace(Regex("\\s+"), "")
        val plan = Regex("计划总课程(\\d+)门[，,；;]*通过(\\d+)门.*?未通过(\\d+)门.*?未修(\\d+)门.*?在读(\\d+)门.*?计划外.*?通过(\\d+)门.*?未通过(\\d+)门").find(compact)
        val byName = LinkedHashMap<String, CreditCategory>()
        for (n in nodes) {
            if (n.name.isBlank() || n.name == "普通班级") continue
            if (n.required <= 0.0 && n.earned <= 0.0 && n.missed <= 0.0) continue
            if (!byName.containsKey(n.name)) byName[n.name] = n
        }
        val all = byName.values.toList()
        val overall = all.firstOrNull { it.name == "主修" }
        val categories = all.filter { it.name != "主修" }
        return AcademicProgress(
            gpa = parseAcademicGpa(alertText, fontTexts),
            plannedTotal = plan?.groupValues?.getOrNull(1)?.toIntOrNull(),
            plannedPassed = plan?.groupValues?.getOrNull(2)?.toIntOrNull(),
            plannedFailed = plan?.groupValues?.getOrNull(3)?.toIntOrNull(),
            plannedUnread = plan?.groupValues?.getOrNull(4)?.toIntOrNull(),
            plannedInProgress = plan?.groupValues?.getOrNull(5)?.toIntOrNull(),
            outsidePassed = plan?.groupValues?.getOrNull(6)?.toIntOrNull(),
            outsideFailed = plan?.groupValues?.getOrNull(7)?.toIntOrNull(),
            overall = overall,
            categories = categories,
        )
    }

    /** 解析考试安排接口返回的 JSON。 */
    fun parseExams(jsonText: String): List<ExamItem> {
        val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return emptyList()
        val items: JSONArray = root.optJSONArray("items") ?: return emptyList()
        val out = ArrayList<ExamItem>()
        for (i in 0 until items.length()) {
            val o = items.optJSONObject(i) ?: continue
            val name = o.optString("kcmc").trim()
            if (name.isEmpty()) continue
            out.add(ExamItem(
                courseName = name,
                teacher = o.optString("jsxx").trim(),
                examName = o.optString("ksmc").trim(),
                examTime = o.optString("kssj").trim(),
                place = o.optString("cdmc").trim(),
                seat = o.optString("zwh").trim(),
                campus = o.optString("xqmc").trim(),
            ))
        }
        return out
    }

    /**
     * 解析空闲教室接口的 JSON。
     * 兼容正方不同版本的字段名：列表可能是 items / rows；教室名 cdmc / jsmc；教学楼 jxlmc / jasm / jasmc；
     * 座位数 zws / czrs / zss。返回 null 表示响应里根本没有列表（非 JSON、登录失效或接口变化）；
     * 返回空列表表示接口正常但该条件下没有空闲教室。
     */
    fun parseRooms(jsonText: String): List<RoomItem>? {
        val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return null
        val arr = root.optJSONArray("items") ?: root.optJSONArray("rows") ?: return null
        val out = ArrayList<RoomItem>()
        val seen = HashSet<String>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val name = firstText(o, "cdmc", "jsmc", "roomName", "room_name", "name")
            if (name.isEmpty()) continue
            val id = firstText(o, "cd_id", "cdid", "jsid", "id").ifBlank { name }
            val building = firstText(o, "jxlmc", "jasmc", "jasm", "jxl", "building")
            val floor = firstText(o, "lh", "lch", "floor")
            val seats = firstText(o, "zws", "czrs", "zss", "capacity").let { s ->
                s.toIntOrNull() ?: Regex("\\d+").find(s)?.value?.toIntOrNull()
            }
            val category = firstText(o, "cdlbmc", "cdlb", "roomType", "type")
            val campus = firstText(o, "xqmc", "campusName", "campus")
            // 不同教学楼可能有同名教室（甚至同名同层）；只有所有展示字段都相同才视为重复。
            val key = "$id|$name|$building|$floor|${seats ?: ""}|$category|$campus"
            if (!seen.add(key)) continue
            out.add(RoomItem(id = id, name = name, building = building, floor = floor, seats = seats, category = category, campus = campus))
        }
        return out
    }

    private fun firstText(o: JSONObject, vararg keys: String): String {
        for (k in keys) {
            if (!o.has(k) || o.isNull(k)) continue
            val v = o.optString(k).trim()
            if (v.isNotEmpty() && v != "null") return v
        }
        return ""
    }

    /**
     * 加权平均绩点：(Σ 绩点×学分) / Σ 学分，只统计绩点和学分都是数字的课程。
     * 绩点为 0 且成绩为“不及格”等非数字成绩的课也计入（绩点为0的学分仍进分母，符合多数学校算法；
     * 若学校规则不同，这里只是参考值，界面会同时给出原始绩点列）。
     */
    fun weightedGpa(items: List<GradeItem>): Double? {
        var sumPointCredit = 0.0
        var sumCredit = 0.0
        for (g in items) {
            val credit = g.credit.toDoubleOrNull() ?: continue
            val gp = g.gradePoint.toDoubleOrNull() ?: continue
            if (credit <= 0) continue
            sumPointCredit += gp * credit
            sumCredit += credit
        }
        if (sumCredit <= 0.0) return null
        return sumPointCredit / sumCredit
    }

    /** 已获学分：成绩不是“不及格/0/缺考/作弊/取消”等的课程学分之和（只统计学分可解析的）。 */
    fun earnedCredits(items: List<GradeItem>): Double {
        var sum = 0.0
        for (g in items) {
            val credit = g.credit.toDoubleOrNull() ?: continue
            val grade = g.grade.trim()
            val failed = grade.isEmpty() || grade == "0" || grade.contains("不及格") || grade.contains("缺考") ||
                grade.contains("作弊") || grade.contains("取消") || grade.contains("无效") || grade.contains("未通过")
            if (!failed) sum += credit
        }
        return sum
    }
}
