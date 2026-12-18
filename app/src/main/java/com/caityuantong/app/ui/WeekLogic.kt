package com.caityuantong.app.ui

import java.util.Calendar
import java.util.Locale
import kotlin.math.floor

/** 课表相关纯函数：周次计算、日期定位，可单元测试。 */
object WeekLogic {
    /**
     * 把 "2026-9-1" / "2026/09/01" 解析为 当天 00:00 的毫秒；失败返回 null。
     */
    fun parseDate(text: String): Long? {
        val m = Regex("(\\d{4})[-/.年](\\d{1,2})[-/.月](\\d{1,2})").find(text.trim()) ?: return null
        val y = m.groupValues[1].toIntOrNull() ?: return null
        val mo = m.groupValues[2].toIntOrNull() ?: return null
        val d = m.groupValues[3].toIntOrNull() ?: return null
        if (mo !in 1..12 || d !in 1..31) return null
        val c = Calendar.getInstance()
        c.isLenient = false
        return try {
            c.set(y, mo - 1, d, 0, 0, 0); c.set(Calendar.MILLISECOND, 0); c.timeInMillis
        } catch (_: Exception) { null }
    }

    /** 开学日期所在周（周一为一周开始）的周一 00:00。 */
    fun mondayOfWeek(ts: Long): Long {
        val c = Calendar.getInstance()
        c.timeInMillis = ts
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
        val dow = c.get(Calendar.DAY_OF_WEEK) // Sunday=1..Saturday=7
        val offset = if (dow == Calendar.SUNDAY) -6 else Calendar.MONDAY - dow
        c.add(Calendar.DAY_OF_YEAR, offset)
        return c.timeInMillis
    }

    /**
     * 第 1 周的周一 = 开学日期所在周的周一（与多数高校一致：开学那天在哪个自然周就属于第1周）。
     * 返回 (today 相对第1周周一的天数 - 周次等)。今天距离开学第几周：1-based，可为 0 或负数（还没开学）。
     */
    fun weekNumber(termStartTs: Long, nowTs: Long): Int {
        val firstMonday = mondayOfWeek(termStartTs)
        val todayMonday = mondayOfWeek(nowTs)
        val diffDays = Math.round((todayMonday - firstMonday) / 86_400_000.0)
        return 1 + floor(diffDays / 7.0).toInt()
    }

    /** 给定 now 所在周，相对于第 1 周是第几周（1-based）；today 周一用的。 */
    fun weekdayIndex(nowTs: Long): Int {
        val c = Calendar.getInstance(); c.timeInMillis = nowTs
        return when (c.get(Calendar.DAY_OF_WEEK)) {
            Calendar.MONDAY -> 1; Calendar.TUESDAY -> 2; Calendar.WEDNESDAY -> 3; Calendar.THURSDAY -> 4
            Calendar.FRIDAY -> 5; Calendar.SATURDAY -> 6; else -> 7
        }
    }

    /**
     * 这一周的周一日期（用于周视图顶部显示区间），返回 "M月d日" 之类的。
     */
    fun weekRangeLabel(termStartTs: Long, week: Int): String {
        val firstMonday = mondayOfWeek(termStartTs)
        val c = Calendar.getInstance()
        c.timeInMillis = firstMonday
        c.add(Calendar.DAY_OF_YEAR, (week - 1) * 7)
        val mon = "${c.get(Calendar.MONTH) + 1}月${c.get(Calendar.DAY_OF_MONTH)}日"
        c.add(Calendar.DAY_OF_YEAR, 6)
        val sun = "${c.get(Calendar.MONTH) + 1}月${c.get(Calendar.DAY_OF_MONTH)}日"
        return "$mon – $sun"
    }

    fun todayLabel(nowTs: Long = System.currentTimeMillis()): String {
        val c = Calendar.getInstance(); c.timeInMillis = nowTs
        val dow = arrayOf("周日", "周一", "周二", "周三", "周四", "周五", "周六")[c.get(Calendar.DAY_OF_WEEK) - 1]
        return "${c.get(Calendar.MONTH) + 1}月${c.get(Calendar.DAY_OF_MONTH)}日 $dow"
    }

    fun greeting(nowTs: Long = System.currentTimeMillis()): String {
        val h = Calendar.getInstance().apply { timeInMillis = nowTs }.get(Calendar.HOUR_OF_DAY)
        return when (h) { in 5..10 -> "早上好"; in 11..13 -> "中午好"; in 14..17 -> "下午好"; in 18..22 -> "晚上好"; else -> "夜深了" }
    }

    /** 把开学日期格式化为 "2026-09-01"。 */
    fun formatYmd(ts: Long): String {
        val c = Calendar.getInstance(); c.timeInMillis = ts
        return String.format(Locale.US, "%04d-%02d-%02d", c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
    }

    /** 解析学期首字符串（如 "2026-2027学年1" 等由教务/用户设置）。MVP 只显示周次和日期区间。 */
}
