package com.caityuantong.app.ui

/**
 * 河南财经政法大学现行作息时间（2026 年 9 月教务部《教务系统使用指南》公布的作息表；
 * 自 2025-2026 学年春季学期起执行：下午从第 6 节 13:30 开始，晚间为第 11-13 节）。
 * 若学校以后调整，改这里即可。单独放在纯 Kotlin 文件里，桌面小部件排期和单元测试也能直接用。
 */
internal val PERIOD_TIMES: Map<Int, Pair<String, String>> = mapOf(
    1 to ("08:00" to "08:45"),
    2 to ("08:55" to "09:40"),
    3 to ("09:55" to "10:40"),
    4 to ("10:50" to "11:35"),
    5 to ("11:45" to "12:30"),
    6 to ("13:30" to "14:15"),
    7 to ("14:25" to "15:10"),
    8 to ("15:25" to "16:10"),
    9 to ("16:20" to "17:05"),
    10 to ("17:15" to "18:00"),
    11 to ("19:00" to "19:45"),
    12 to ("19:50" to "20:35"),
    13 to ("20:40" to "21:25"),
)

private fun clockMinutes(text: String): Int? {
    val parts = text.split(":")
    if (parts.size != 2) return null
    val h = parts[0].toIntOrNull() ?: return null
    val m = parts[1].toIntOrNull() ?: return null
    return h * 60 + m
}

/**
 * 把「现在几点」换算成课表网格中的纵向进度（第 1 节顶部 = 0，第 maxPeriod 节底部 = maxPeriod）。
 * 在上课时间内按该节实际起止时间线性插值；课间落在两节交界处；不在今天已显示的节次范围内返回 null。
 */
internal fun periodGridProgress(nowMinutes: Int, maxPeriod: Int = 13): Float? {
    if (maxPeriod < 1) return null
    var lastEnd: Int? = null
    for (p in 1..maxPeriod) {
        val pair = PERIOD_TIMES[p] ?: continue
        val start = clockMinutes(pair.first) ?: continue
        val end = clockMinutes(pair.second) ?: continue
        lastEnd = end
        if (p == 1 && nowMinutes < start) return null
        if (nowMinutes < end) {
            if (nowMinutes < start) return (p - 1).toFloat()
            return (p - 1) + ((nowMinutes - start).toFloat() / (end - start).coerceAtLeast(1))
        }
    }
    if (nowMinutes < 0 || lastEnd == null || nowMinutes >= lastEnd) return null
    return null
}

/** 课表块里的课程名精简：只对明显冗长的说明性括号（如「（含统计学，基于R）」）去掉，保留「大学英语B(Ⅲ)」这类级别标识。 */
object CourseNameFormatter {
    private val bracket = Regex("[（(]([^（）()]*)[）)]")
    fun shortForBlock(name: String): String {
        val original = name.trim()
        if (original.isEmpty()) return original
        val stripped = bracket.replace(original) { m ->
            val inner = m.groupValues[1].trim()
            val descriptive = inner.length >= 4 || inner.contains('含') || inner.contains("基于") ||
                inner.contains('，') || inner.contains(',') || inner.contains('、') || inner.contains('；') || inner.contains(';')
            if (descriptive) "" else m.value
        }
        val cleaned = stripped.replace(Regex("\\s+"), " ").trim()
        return cleaned.ifBlank { original }
    }
}
