package com.caityuantong.app.data.adjust

import com.caityuantong.app.data.Course
import java.util.UUID

/**
 * 从一条通知文字里识别出的「调课/停课/补课/换教室」建议。
 * 只是建议：通知写法千变万化，识别结果一律要用户在界面上确认或修改后才生效。
 */
data class AdjustProposal(
    val kind: AdjustKind,
    val courseName: String?,
    val fromWeek: Int?, val fromDay: Int?, val fromStart: Int?, val fromEnd: Int?,
    val toWeek: Int?, val toDay: Int?, val toStart: Int?, val toEnd: Int?,
    val toPlace: String = "",
    val warnings: List<String> = emptyList(),
    val sourceTitle: String = "",
    val rawText: String = "",
) {
    fun toAdjustment(): ScheduleAdjustment = ScheduleAdjustment(
        id = UUID.randomUUID().toString(),
        kind = kind, courseName = courseName.orEmpty(),
        source = sourceTitle, note = rawText.take(1500),
        fromWeek = fromWeek, fromDay = fromDay, fromStart = fromStart, fromEnd = fromEnd,
        toWeek = toWeek, toDay = toDay, toStart = toStart, toEnd = toEnd,
        toPlace = toPlace, enabled = true, createdAt = System.currentTimeMillis(),
    )
}

/**
 * 调课/改课通知识别（启发式，纯函数，可离线单测）。只覆盖常见写法：
 *  - 调课：「第15周周四第3-4节的《XX》调到周五第5-6节，教室改为明德楼302」
 *  - 停课：「本周四第3-4节《XX》停课」
 *  - 补课/加课：「第15周周六第1-2节补《XX》，地点：A楼101」
 *  - 换教室：「《XX》本周四教室改为…」
 * 识别不了的内容不会乱猜：尽量给出 warnings，由用户在编辑器里修改。
 */
object NoticeParser {
    private val DAY_RE = Regex("(?:星期|周|礼拜)\\s*([一二三四五六日天1-7])")
    private val WEEK_RE = Regex("第\\s*(\\d{1,2})\\s*周|(本周|这周|下周|上周)")
    private val PERIOD_RE = Regex("第?\\s*(\\d{1,2})\\s*(?:[-—–~～至到]\\s*(\\d{1,2})\\s*)?节")
    private val CHANGE_RE = Regex("调到|调至|调整到|调整至|调整在|调整至|调整到|改到|改至|改在|改为|更改为|更改到|变更为|变更到|换到|换至|移至|移到|安排在")
    private val ROOM_CHANGE_RE = Regex("(?:教室|地点|上课地点|授课地点)\\s*(?:更改为|变更为|调整为|改为|改成|换为|换到|改到|设在|定在|为|是|：|:)\\s*([^\\s，。；,;、!！\\n]{2,24})")
    private val ROOM_VERB_RE = Regex("(?:改到|改在|换到|换至|移到|移至|安排在)\\s*([^\\s，。；,;、!！\\n]{2,24}?(?:教学楼|楼|教室|室|馆|校区|\\d{3,4}))")

    private val CANCEL_RE = Regex("停课|停上|暂停上课|暂停开课|停开|停一次|取消本次|本次停|不上课|暂停一次")
    private val ADD_RE = Regex("补课|加课|补上|增设|增加一次|加一次")
    // 注意：「时间调整」「调整时间」这类说法太泛（图书馆开放时间调整也会命中），不要单独作为调课信号
    private val MOVE_RE = Regex("调课|改课|调至|调到|调整至|调整到|改到|改至|移至|移到|换到周|调到周|上课时间.{0,4}(调整|变更|更改)")
    private val ROOM_RE = Regex("换教室|教室变更|教室调整|教室变动|地点变更|地点调整|地点变动|(?:教室|地点|上课地点|授课地点).{0,4}(?:改为|变更为|调整为|更改为|更换为|换为|改成|换到|改到)")

    /** 通知看起来像不像在讲调课/停课/补课/换教室（用于决定是否显示「带入课表」按钮）。 */
    fun looksLikeAdjustment(text: String): Boolean =
        CANCEL_RE.containsMatchIn(text) || ADD_RE.containsMatchIn(text) || MOVE_RE.containsMatchIn(text) || ROOM_RE.containsMatchIn(text)

    /**
     * @param courses 当前学期课表里的课程（用来认课程名、补全缺失的节次）
     * @param currentWeek 当前教学周（用来解释「本周/下周」；不知道就传 null，会留空并提示）
     * @return 不是调课类通知时返回 null
     */
    fun parse(text: String, courses: List<Course>, currentWeek: Int?, sourceTitle: String = ""): AdjustProposal? {
        val raw = text.trim()
        if (raw.isEmpty() || !looksLikeAdjustment(raw)) return null
        val warnings = ArrayList<String>()

        val hasCancel = CANCEL_RE.containsMatchIn(raw)
        val hasAdd = ADD_RE.containsMatchIn(raw)
        val hasMove = MOVE_RE.containsMatchIn(raw) || (dayMatches(raw).size >= 2 && PERIOD_RE.containsMatchIn(raw))
        val hasRoom = ROOM_RE.containsMatchIn(raw) || ROOM_CHANGE_RE.containsMatchIn(raw)
        val kind = when {
            hasCancel && !hasMove -> AdjustKind.CANCEL
            hasAdd && !hasCancel && !hasMove -> AdjustKind.ADD
            hasMove -> AdjustKind.MOVE
            hasRoom -> AdjustKind.ROOM
            else -> return null
        }

        // ---- 课程名：在通知里找你课表上真实存在的课程名（最长优先） ----
        val matched = courses.map { it.name }.distinct()
            .filter { norm(it).isNotEmpty() && norm(raw).contains(norm(it)) }
            .maxByOrNull { norm(it).length }
        if (matched == null) warnings.add("没在通知里认出你课表里的课程，请手动选择")

        val blocks = if (matched != null) courses.filter { it.name == matched } else emptyList()

        // ---- 地点 ----
        val place = (ROOM_CHANGE_RE.find(raw)?.groupValues?.getOrNull(1)
            ?: ROOM_VERB_RE.find(raw)?.groupValues?.getOrNull(1)
            ?: "").trim().trimEnd('。', '，', '；', '.', ',')
        val backToClassroom = Regex("教室上课|返校上课|线下上课").containsMatchIn(raw)

        if (kind == AdjustKind.ROOM) {
            val wk = weekToken(raw, currentWeek, warnings)
            val day = dayMatches(raw).firstOrNull()?.let { dayValue(it) }
            if (place.isBlank()) warnings.add("没找到新教室，请填写地点")
            if (wk == null && Regex("本周|下周|上周|第\\s*\\d+\\s*周").containsMatchIn(raw)) warnings.add("没看懂周次，请填写周次（不填 = 每周）")
            if (day != null) warnings.add("识别到具体星期，但换教室目前按整门课（或整周）生效，请确认")
            return AdjustProposal(
                kind = kind, courseName = matched,
                fromWeek = wk, fromDay = null, fromStart = null, fromEnd = null,
                toWeek = null, toDay = null, toStart = null, toEnd = null,
                toPlace = place, warnings = warnings, sourceTitle = sourceTitle, rawText = raw,
            )
        }

        if (kind == AdjustKind.CANCEL || kind == AdjustKind.ADD) {
            val wk = weekToken(raw, currentWeek, warnings)
            val day = dayMatches(raw).firstOrNull()?.let { dayValue(it) }
            val period = PERIOD_RE.find(raw)
            var start = period?.groupValues?.get(1)?.toIntOrNull()
            var end = period?.groupValues?.getOrNull(2)?.toIntOrNull() ?: start
            // 用课表补全缺失信息
            if (blocks.isNotEmpty()) {
                val sameDay = if (day != null) blocks.filter { it.dayOfWeek == day } else blocks
                if (day == null && blocks.map { it.dayOfWeek }.distinct().size == 1) {
                    // 留空由编辑器选择更稳妥，不擅自定星期
                }
                if (start == null) {
                    val starts = sameDay.map { it.startPeriod to it.endPeriod }.distinct()
                    if (starts.size == 1) { start = starts[0].first; end = starts[0].second; warnings.add("通知没写节次，已按课表预填") }
                }
            }
            val usedWeek = if (wk != null) wk else currentWeek?.also { warnings.add("通知没写明周次，已按当前第 $it 周预填，请确认") }
            if (usedWeek == null) warnings.add("没确定是第几周，请填写周次")
            if (day == null) warnings.add("没找到星期，请选择")
            if (start == null) warnings.add("没找到节次，请填写")
            val tailPlace = if (kind == AdjustKind.ADD) place else ""
            return if (kind == AdjustKind.CANCEL) {
                AdjustProposal(kind, matched, usedWeek, day, start, end, null, null, null, null, "", warnings, sourceTitle, raw)
            } else {
                AdjustProposal(kind, matched, null, null, null, null, usedWeek, day, start, end, tailPlace, warnings, sourceTitle, raw)
            }
        }

        // ---- MOVE：以「调到/改到/调整到…」为界，界前是原时间，界后是新时间 ----
        val change = CHANGE_RE.find(raw)
        val before: String
        val after: String
        if (change != null) {
            before = raw.substring(0, change.range.first)
            after = raw.substring(change.range.last + 1)
        } else {
            // 没有明显动词：取一个时间范围当作变化（「周四调到周五」通常有动词；这里兜底）
            val down = dayMatches(raw)
            if (down.size >= 2) { before = raw.substring(0, down[1].range.first); after = raw.substring(down[1].range.first) }
            else { before = raw; after = "" }
        }
        val daysBefore = dayMatches(before)
        val daysAfter = dayMatches(after)
        val perBefore = PERIOD_RE.find(before)
        val perAfter = PERIOD_RE.find(after)

        var fromDay = daysBefore.firstOrNull()?.let { dayValue(it) }
        var toDay = daysAfter.firstOrNull()?.let { dayValue(it) }
        // 只有一个星期、或者星期写在界外（如「周四的课调到周五」正常；「本周四调至周五」正常）
        if (fromDay == null && toDay == null) {
            val all = dayMatches(raw)
            when (all.size) {
                1 -> { fromDay = dayValue(all[0]); toDay = fromDay }
                in 2..99 -> { fromDay = dayValue(all[0]); toDay = dayValue(all[1]) }
            }
        }
        if (fromDay == null && toDay != null) fromDay = toDay
        if (toDay == null && fromDay != null) toDay = fromDay

        var fromWeek = weekToken(before, currentWeek, warnings, quiet = true)
        var toWeek = weekToken(after, currentWeek, warnings, quiet = true)
        if (fromWeek == null) fromWeek = weekToken(raw, currentWeek, warnings, quiet = true, onlyFirst = true).let { if (it != null) it else null }
        // 上面把整句的第一周次当作原周次；若界后有自己的周次就用界后的
        if (fromWeek == null && toWeek == null) {
            if (currentWeek != null) {
                fromWeek = currentWeek; toWeek = currentWeek
                warnings.add("通知没写明周次，已按当前第 $currentWeek 周预填，请确认")
            } else warnings.add("没确定是第几周，请填写周次")
        }
        if (fromWeek == null) fromWeek = toWeek
        if (toWeek == null) toWeek = fromWeek

        var fromStart = perBefore?.groupValues?.get(1)?.toIntOrNull()
        var fromEnd = perBefore?.groupValues?.getOrNull(2)?.toIntOrNull() ?: fromStart
        var toStart = perAfter?.groupValues?.get(1)?.toIntOrNull()
        var toEnd = perAfter?.groupValues?.getOrNull(2)?.toIntOrNull() ?: toStart
        if (fromStart == null && toStart == null) {
            val allPeriods = PERIOD_RE.findAll(raw).toList()
            if (allPeriods.size == 1) {
                // 只写了一个时间：可能只改星期而节次不变，或只改节次而星期不变
                if (daysBefore.isNotEmpty() && daysAfter.isNotEmpty()) {
                    fromStart = allPeriods[0].groupValues[1].toIntOrNull()
                    fromEnd = allPeriods[0].groupValues.getOrNull(2)?.toIntOrNull() ?: fromStart
                    toStart = fromStart; toEnd = fromEnd
                } else {
                    fromStart = allPeriods[0].groupValues[1].toIntOrNull()
                    fromEnd = allPeriods[0].groupValues.getOrNull(2)?.toIntOrNull() ?: fromStart
                }
            }
        }
        if (toStart == null && fromStart != null) { toStart = fromStart; toEnd = fromEnd }
        if (fromStart == null && toStart != null) { fromStart = toStart; fromEnd = toEnd }

        // 用课表补全缺失的星期/节次/原结束节
        if (blocks.isNotEmpty()) {
            val byDay = if (fromDay != null) blocks.filter { it.dayOfWeek == fromDay } else blocks
            if (fromDay == null && blocks.map { it.dayOfWeek }.distinct().size == 1) {
                fromDay = blocks[0].dayOfWeek
                if (toDay == null) toDay = fromDay
            }
            if (fromStart == null) {
                val starts = byDay.map { it.startPeriod to it.endPeriod }.distinct()
                if (starts.size == 1) {
                    fromStart = starts[0].first; fromEnd = starts[0].second
                    if (toStart == null) { toStart = fromStart; toEnd = fromEnd }
                    warnings.add("通知没写清原节次，已按课表预填")
                }
            }
            val match = blocks.firstOrNull { (fromDay == null || it.dayOfWeek == fromDay) && (fromStart == null || it.startPeriod == fromStart) }
            if (match != null && fromStart != null && fromDay != null) {
                // 原节次匹配到课表课程块：如果原结束节缺失用它的
                if (fromEnd == null || fromEnd < fromStart) fromEnd = match.endPeriod
                if (toStart == fromStart && (toEnd == null || toEnd < toStart)) toEnd = fromEnd
            }
        }
        if (toEnd == null || (toStart != null && toEnd < toStart)) toEnd = toStart
        if (fromEnd == null || (fromStart != null && fromEnd < fromStart)) fromEnd = fromStart

        if (fromDay == null) warnings.add("没识别到原来的星期，请选择")
        if (toDay == null) warnings.add("没识别到调整后的星期，请选择")
        if (fromStart == null) warnings.add("没识别到原来的节次，请填写")
        if (toStart == null) warnings.add("没识别到调整后的节次，请填写")

        var newPlace = place
        if (newPlace.isBlank() && backToClassroom) {
            warnings.add("通知提到恢复线下上课，但没写具体教室，请填写或留空沿用原教室")
        }
        return AdjustProposal(
            kind = kind, courseName = matched,
            fromWeek = fromWeek, fromDay = fromDay, fromStart = fromStart, fromEnd = fromEnd,
            toWeek = toWeek, toDay = toDay, toStart = toStart, toEnd = toEnd,
            toPlace = newPlace, warnings = warnings.distinct(), sourceTitle = sourceTitle, rawText = raw,
        )
    }

    private fun dayValue(m: MatchResult): Int = when (val c = m.groupValues.getOrNull(1) ?: "") {
        "一", "1" -> 1; "二", "2" -> 2; "三", "3" -> 3; "四", "4" -> 4
        "五", "5" -> 5; "六", "6" -> 6; "日", "天", "七", "7" -> 7
        else -> c.toIntOrNull() ?: 0
    }.coerceIn(1, 7)

    private fun dayMatches(s: String): List<MatchResult> = DAY_RE.findAll(s).filter { it.groupValues[1].isNotBlank() }.toList()

    /**
     * 取文本里的周次。「第15周」→15；「本周/这周」→currentWeek；「下周」→+1；「上周」→-1。
     * quiet=true 时不添加 warning。onlyFirst=true 只取第一个周次信息。
     */
    private fun weekToken(s: String, currentWeek: Int?, warnings: MutableList<String>, quiet: Boolean = false, onlyFirst: Boolean = false): Int? {
        val matches = WEEK_RE.findAll(s).toList()
        if (matches.isEmpty()) return null
        val list = if (onlyFirst) listOf(matches[0]) else matches
        for (m in list) {
            val num = m.groupValues.getOrNull(1)?.toIntOrNull()
            if (num != null) return num
            when (m.groupValues.getOrNull(2)) {
                "本周", "这周" -> { if (currentWeek != null) return currentWeek else if (!quiet) warnings.add("通知写的是「本周」，但当前不在教学周，请填写周次") }
                "下周" -> { if (currentWeek != null) return currentWeek + 1 else if (!quiet) warnings.add("通知写的是「下周」，但当前不在教学周，请填写周次") }
                "上周" -> { if (currentWeek != null) return currentWeek - 1 else if (!quiet) warnings.add("通知写的是「上周」，但当前不在教学周，请填写周次") }
            }
        }
        return null
    }

    /** 和课表匹配用的归一化：去掉括号补充说明（如「(Ⅲ)」「（26秋）」）、空白，转小写。 */
    fun norm(s: String): String = s.replace(Regex("[（(][^）)]*[）)]"), "").replace(Regex("\\s+"), "").lowercase()
}
