package com.caityuantong.app

import com.caityuantong.app.data.adjust.AdjustKind
import com.caityuantong.app.data.adjust.ScheduleAdjustment
import com.caityuantong.app.data.adjust.ScheduleComposer
import com.caityuantong.app.data.jwxt.JwxtClient
import com.caityuantong.app.data.laundry.isLaundryService
import com.caityuantong.app.data.laundry.laundryAreaOf
import com.caityuantong.app.data.laundry.laundryRoomOrder
import com.caityuantong.app.ui.LaundryPayPhase
import com.caityuantong.app.ui.LaundryPayUi
import com.caityuantong.app.ui.canRescan
import com.caityuantong.app.ui.lockedToOrder
import com.caityuantong.app.ui.WeekLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 纯 JVM 单元测试：不联网、不碰真账号。 */
class UnitTests {
    @Test fun parseWeeksHandlesCommonPatterns() {
        assertEquals((1..16).toList(), JwxtClient.parseWeeks("1-16周"))
        assertEquals((1..16).filter { it % 2 == 1 }, JwxtClient.parseWeeks("1-16周单周"))
        assertEquals((2..16).filter { it % 2 == 0 }, JwxtClient.parseWeeks("2-16双周"))
        assertEquals(listOf(1, 2, 3, 5, 7), JwxtClient.parseWeeks("1-3,5,7"))
        assertTrue(JwxtClient.parseWeeks("").isEmpty())
    }

    @Test fun parseSectionsHandlesRangesAndLists() {
        assertEquals(listOf(1 to 2), JwxtClient.parseSections("1-2节"))
        assertEquals(listOf(3 to 4, 7 to 8), JwxtClient.parseSections("3-4,7-8"))
        assertTrue(JwxtClient.parseSections("").isEmpty())
    }

    @Test fun parseWeekday() {
        assertEquals(1, JwxtClient.parseWeekday("1"))
        assertEquals(3, JwxtClient.parseWeekday("周三"))
        assertEquals(7, JwxtClient.parseWeekday("星期日"))
        assertNull(JwxtClient.parseWeekday(""))
    }

    @Test fun extractCsrfAndTips() {
        val html = """<input type="hidden" id="csrftoken" name="csrftoken" value="abc123">"""
        assertEquals("abc123", JwxtClient.extractCsrfToken(html))
        val tips = """<div id="tips" class="tips">用户名或密码错误！</div>"""
        assertEquals("用户名或密码错误！", JwxtClient.extractElementText(tips, "tips"))
    }

    @Test fun parseRawScheduleFromZhengfangJson() {
        val json = Fixtures.text("jwxt_schedule.json")
        val courses = JwxtClient.parseRawSchedule(json)
        assertEquals(3, courses.size)
        val math = courses.first { it.name == "高等数学" }
        assertEquals(1, math.dayOfWeek); assertEquals(1, math.startPeriod); assertEquals(2, math.endPeriod)
        assertEquals((1..16).toList(), math.weeks); assertEquals("教科楼201", math.place); assertEquals("张三", math.teacher)
        val eng = courses.first { it.name == "大学英语" }
        assertEquals((1..8).toList() + (10..16).toList(), eng.weeks)
        val pe = courses.first { it.name == "体育" }
        assertEquals((2..16).filter { it % 2 == 0 }, pe.weeks)
        assertTrue(pe.className.contains("重修"))
    }

    @Test fun weekLogicFromTermStart() {
        val start = WeekLogic.parseDate("2026-09-07")!!
        assertNotNull(start)
        // 2026-09-07 是周一；当天是第1周第1天
        assertEquals(1, WeekLogic.weekNumber(start, WeekLogic.parseDate("2026-09-07")!!))
        assertEquals(1, WeekLogic.weekNumber(start, WeekLogic.parseDate("2026-09-13")!!)) // 周日仍第1周
        assertEquals(2, WeekLogic.weekNumber(start, WeekLogic.parseDate("2026-09-14")!!))
        assertEquals(16, WeekLogic.weekNumber(start, WeekLogic.parseDate("2026-12-21")!!))
        assertEquals(0, WeekLogic.weekNumber(start, WeekLogic.parseDate("2026-09-02")!!)) // 开学前
        assertEquals(1, WeekLogic.weekdayIndex(WeekLogic.parseDate("2026-09-07")!!))
        assertEquals(7, WeekLogic.weekdayIndex(WeekLogic.parseDate("2026-09-13")!!))
    }

    @Test fun dateParsingRejectsGarbage() {
        assertNull(WeekLogic.parseDate("2026-13-40"))
        assertNull(WeekLogic.parseDate("not a date"))
        assertEquals("2026-09-07", WeekLogic.formatYmd(WeekLogic.parseDate("2026/9/7")!!))
    }

    // ---------------- 学习通解析（离线样例，不联网） ----------------
    @Test fun xtParseCourses() {
        val json = Fixtures.text("xt_courses.json")
        val cs = com.caityuantong.app.data.xuexitong.XtParser.parseCourses(json)
        assertEquals(2, cs.size)
        assertEquals("4004", cs[0].courseId); assertEquals("2002", cs[0].classId); assertEquals("3003", cs[0].cpi)
        assertEquals("数据结构", cs[0].name); assertEquals("刘老师", cs[0].teacher)
    }

    @Test fun xtParseHomeworkPage() {
        val html = Fixtures.text("xt_homework.html")
        val items = com.caityuantong.app.data.xuexitong.XtParser.parseHomeworkPage(html, "数据结构")
        assertEquals(2, items.size)
        assertEquals("第一章作业", items[0].title); assertEquals("homework", items[0].kind)
        assertTrue(items[0].dueAt != null); assertTrue(!items[0].finished); assertTrue(items[1].finished)
        assertEquals("2026-12-20 23:59", items[0].dueText)
    }

    @Test fun xtParseExamPage() {
        val html = """<ul><li><a title="期末考试">x</a><p><span>考试时间：</span>2027-01-05 09:00 至 2027-01-05 11:00</p><p><span>考试状态：</span><strong>未开始</strong></p></li></ul>"""
        val items = com.caityuantong.app.data.xuexitong.XtParser.parseExamPage(html, "数据结构")
        assertEquals(1, items.size); assertEquals("exam", items[0].kind); assertEquals("期末考试", items[0].title)
        assertEquals("2027-01-05 09:00 至 2027-01-05 11:00", items[0].dueText); assertTrue(!items[0].finished)
        assertTrue(items[0].dueAt != null)
    }

    @Test fun xtParseNotices() {
        val json = Fixtures.text("xt_notices.json")
        val ns = com.caityuantong.app.data.xuexitong.XtParser.parseNotices(json)
        assertEquals(2, ns.size); assertEquals("关于调课的通知", ns[0].title); assertTrue(!ns[0].isRead); assertTrue(ns[1].isRead)
    }

    @Test fun xtMatchTimetableCourse() {
        fun m(a: String, b: List<String>) = com.caityuantong.app.data.xuexitong.XuexitongClient.matchTimetableCourse(a, b)
        val tt = listOf("概率论与数理统计", "数学分析(Ⅲ)", "Python项目开发实践", "大学英语B(Ⅲ)", "数据结构")
        assertEquals("概率论与数理统计", m("概率论与数理统计（26秋）", tt))
        assertEquals("数学分析(Ⅲ)", m("数学分析", tt))
        assertEquals("Python项目开发实践", m("Python项目开发实践", tt))
        assertEquals("大学英语B(Ⅲ)", m("大学英语B（Ⅲ）", tt))
        // 不在本学期课表里的往年课不匹配
        assertEquals(null, m("离散数学", tt))
        assertEquals(null, m("C语言程序设计", tt))
        assertEquals(null, m("", tt))
    }

    @Test fun xtParseNoticesObjectShape() {
        // 顶层 notices 是对象、内部再套数组的情况
        val json = """{"notices":{"list":[{"noticeTitle":"调课","noticeContent":"周四调周五","senderName":"教务处","publishTime":"2026-12-15 10:00","isRead":true}]},"status":"ok"}"""
        val ns = com.caityuantong.app.data.xuexitong.XtParser.parseNotices(json)
        assertEquals(1, ns.size); assertEquals("调课", ns[0].title); assertEquals("周四调周五", ns[0].content); assertTrue(ns[0].isRead)
    }

    @Test fun xtParserToleratesGarbage() {
        assertTrue(com.caityuantong.app.data.xuexitong.XtParser.parseCourses("not json").isEmpty())
        assertTrue(com.caityuantong.app.data.xuexitong.XtParser.parseNotices("<html>login</html>").isEmpty())
        assertTrue(com.caityuantong.app.data.xuexitong.XtParser.parseHomeworkPage("", "x").isEmpty())
    }

    // ---------------- 课表调整：调课通知识别 + 叠加合成（离线） ----------------
    private fun course(name: String, day: Int, start: Int, end: Int, weeks: List<Int>, place: String = "原教室") =
        com.caityuantong.app.data.Course(name, "某老师", place, day, start, end, weeks, "1-16周", "教学班")

    private val adjustCourses = listOf(
        course("概率论与数理统计", 4, 3, 4, (1..16).toList()),
        course("数据结构", 4, 3, 4, (1..16).toList()),
    )

    @Test fun noticeParseMoveWithNewRoom() {
        val text = "调课通知：因老师出差，第15周周四第3-4节的《概率论与数理统计》调到第15周周五第5-6节，教室改为明德楼302。"
        val p = com.caityuantong.app.data.adjust.NoticeParser.parse(text, adjustCourses, 15, "调课通知")!!
        assertEquals(com.caityuantong.app.data.adjust.AdjustKind.MOVE, p.kind)
        assertEquals("概率论与数理统计", p.courseName)
        assertEquals(15, p.fromWeek); assertEquals(4, p.fromDay); assertEquals(3, p.fromStart); assertEquals(4, p.fromEnd)
        assertEquals(15, p.toWeek); assertEquals(5, p.toDay); assertEquals(5, p.toStart); assertEquals(6, p.toEnd)
        assertEquals("明德楼302", p.toPlace)
    }

    @Test fun noticeParseCancelUsesCurrentWeek() {
        val text = "停课通知：本周四第3-4节《数据结构》停课一次，请同学们注意。"
        val p = com.caityuantong.app.data.adjust.NoticeParser.parse(text, adjustCourses, 15)!!
        assertEquals(com.caityuantong.app.data.adjust.AdjustKind.CANCEL, p.kind)
        assertEquals("数据结构", p.courseName)
        assertEquals(15, p.fromWeek); assertEquals(4, p.fromDay); assertEquals(3, p.fromStart); assertEquals(4, p.fromEnd)
    }

    @Test fun noticeParseMakeupClass() {
        val text = "补课通知：数据结构定于第15周周六第1-2节补课，地点：A楼101。"
        val p = com.caityuantong.app.data.adjust.NoticeParser.parse(text, adjustCourses, 15)!!
        assertEquals(com.caityuantong.app.data.adjust.AdjustKind.ADD, p.kind)
        assertEquals("数据结构", p.courseName)
        assertEquals(15, p.toWeek); assertEquals(6, p.toDay); assertEquals(1, p.toStart); assertEquals(2, p.toEnd)
        assertEquals("A楼101", p.toPlace)
    }

    @Test fun noticeParseRoomChange() {
        val text = "教室变更通知：《数据结构》第15周周四第3-4节的课教室改为明德楼302。"
        val p = com.caityuantong.app.data.adjust.NoticeParser.parse(text, adjustCourses, 15)!!
        assertEquals(com.caityuantong.app.data.adjust.AdjustKind.ROOM, p.kind)
        assertEquals("数据结构", p.courseName)
        assertEquals(15, p.fromWeek); assertEquals("明德楼302", p.toPlace)
    }

    @Test fun noticeParseUnknownCourseLeavesWarningAndInfersFromTimetable() {
        // 通知没写课程名：不能乱认课程，但时间照常识别，交给用户选课
        val text = "调课通知：第15周周四第3-4节的课调到周五第5-6节。"
        val p = com.caityuantong.app.data.adjust.NoticeParser.parse(text, adjustCourses, 15)!!
        assertNull(p.courseName)
        assertTrue(p.warnings.any { it.contains("课程") })
        assertEquals(15, p.fromWeek); assertEquals(4, p.fromDay); assertEquals(3, p.fromStart); assertEquals(4, p.fromEnd)
        assertEquals(15, p.toWeek); assertEquals(5, p.toDay); assertEquals(5, p.toStart); assertEquals(6, p.toEnd)
    }

    @Test fun noticeParserIgnoresOrdinaryNotice() {
        val text = "关于举办冬季运动会的通知：请各班同学踊跃报名，本周五下午停课参加开幕式。"
        // 含“停课”会识别为停课类候选，但信息不全时必须给出 warnings 而不是假装完整
        val p = com.caityuantong.app.data.adjust.NoticeParser.parse(text, adjustCourses, 15)
        if (p != null) assertTrue(p.warnings.isNotEmpty())
        assertNull(com.caityuantong.app.data.adjust.NoticeParser.parse("图书馆开放时间调整通知", adjustCourses, 15))
        assertNull(com.caityuantong.app.data.adjust.NoticeParser.parse("", adjustCourses, 15))
    }

    @Test fun composerMoveCancelAddRoom() {
        val base = course("数据结构", 1, 1, 2, listOf(1, 2, 3, 4), "原教室")
        val move = ScheduleAdjustment(id = "m", kind = AdjustKind.MOVE, courseName = "数据结构", fromWeek = 2, fromDay = 1, fromStart = 1, fromEnd = 2, toWeek = 2, toDay = 3, toStart = 3, toEnd = 4, toPlace = "A101")
        val moved = ScheduleComposer.compose(listOf(base), listOf(move))
        assertEquals(2, moved.size)
        val original = moved.first { it.adjustmentIds.isEmpty() }.course
        assertEquals(listOf(1, 3, 4), original.weeks); assertEquals(1, original.dayOfWeek)
        val changed = moved.first { it.adjustmentIds.isNotEmpty() }.course
        assertEquals(listOf(2), changed.weeks); assertEquals(3, changed.dayOfWeek); assertEquals(3, changed.startPeriod); assertEquals(4, changed.endPeriod); assertEquals("A101", changed.place)

        val cancel = ScheduleAdjustment(id = "c", kind = AdjustKind.CANCEL, courseName = "数据结构", fromWeek = 3, fromDay = 1, fromStart = 1, fromEnd = 2)
        val canceled = ScheduleComposer.compose(listOf(base), listOf(cancel))
        assertEquals(1, canceled.size); assertEquals(listOf(1, 2, 4), canceled[0].course.weeks); assertTrue(canceled[0].adjustmentIds.isEmpty())

        val add = ScheduleAdjustment(id = "a", kind = AdjustKind.ADD, courseName = "数据结构", toWeek = 5, toDay = 6, toStart = 1, toEnd = 2, toPlace = "B203")
        val added = ScheduleComposer.compose(listOf(base), listOf(add))
        assertEquals(2, added.size)
        assertEquals(listOf(1, 2, 3, 4), added[0].course.weeks)
        val extra = added.first { it.adjustmentIds.contains("a") }.course
        assertEquals(listOf(5), extra.weeks); assertEquals(6, extra.dayOfWeek); assertEquals("B203", extra.place)

        val roomWeek = ScheduleAdjustment(id = "r", kind = AdjustKind.ROOM, courseName = "数据结构", fromWeek = 2, toPlace = "C301")
        val roomed = ScheduleComposer.compose(listOf(base), listOf(roomWeek))
        assertEquals(2, roomed.size)
        val oldPart = roomed.first { it.adjustmentIds.isEmpty() }.course
        assertEquals(listOf(1, 3, 4), oldPart.weeks); assertEquals("原教室", oldPart.place)
        val newPart = roomed.first { it.adjustmentIds.contains("r") }.course
        assertEquals(listOf(2), newPart.weeks); assertEquals("C301", newPart.place)

        val roomAll = ScheduleAdjustment(id = "ra", kind = AdjustKind.ROOM, courseName = "数据结构", toPlace = "D404")
        val all = ScheduleComposer.compose(listOf(base), listOf(roomAll))
        assertEquals(1, all.size); assertEquals("D404", all[0].course.place); assertEquals(listOf(1, 2, 3, 4), all[0].course.weeks)

        // 停用/其他课程的调整不生效
        val off = ScheduleComposer.compose(listOf(base), listOf(move.copy(enabled = false)))
        assertEquals(1, off.size); assertTrue(off[0].adjustmentIds.isEmpty()); assertEquals(listOf(1, 2, 3, 4), off[0].course.weeks)
        val other = ScheduleComposer.compose(listOf(base), listOf(move.copy(courseName = "概率论与数理统计")))
        assertEquals(1, other.size); assertEquals(listOf(1, 2, 3, 4), other[0].course.weeks)
    }

    @Test fun formatWeeksAndDescribe() {
        assertEquals("1-3,5,7-8", com.caityuantong.app.data.adjust.ScheduleComposer.formatWeeks(listOf(8, 1, 2, 3, 5, 7, 2)))
        val a = com.caityuantong.app.data.adjust.ScheduleAdjustment(kind = com.caityuantong.app.data.adjust.AdjustKind.MOVE, courseName = "数据结构", fromWeek = 15, fromDay = 4, fromStart = 3, fromEnd = 4, toWeek = 15, toDay = 5, toStart = 5, toEnd = 6, toPlace = "明德楼302")
        assertTrue(a.describe().contains("周四 第3-4节"))
        assertTrue(a.describe().contains("周五 第5-6节"))
        assertTrue(a.describe().contains("明德楼302"))
    }

    // ---------------- 郑州天气（Open-Meteo 返回样例，离线解析） ----------------
    @Test fun weatherParseCurrentAndDaily() {
        val json = """{"latitude":34.75,"longitude":113.625,"current":{"time":"2026-12-16T21:00","interval":900,"temperature_2m":-0.2,"relative_humidity_2m":67,"apparent_temperature":-3.1,"is_day":0,"weather_code":0,"wind_speed_10m":5.4},"daily":{"time":["2026-12-16"],"temperature_2m_max":[2.9],"temperature_2m_min":[-4.3],"precipitation_probability_max":[0]}}"""
        val w = com.caityuantong.app.data.weather.WeatherParser.parse(json)
        assertNotNull(w)
        w!!
        assertEquals(-0.2, w.tempC, 0.0001); assertEquals(-3.1, w.feelsLikeC!!, 0.0001)
        assertEquals(67, w.humidity); assertEquals(5.4, w.windKmh!!, 0.0001)
        assertEquals(0, w.code); assertTrue(!w.isDay)
        assertEquals(2.9, w.todayMaxC!!, 0.0001); assertEquals(-4.3, w.todayMinC!!, 0.0001)
        assertEquals(0, w.rainProb)
        assertEquals("晴", w.desc); assertEquals("🌙", w.emoji)
    }

    @Test fun weatherParserToleratesMissingOptionalAndGarbage() {
        val minimal = """{"current":{"temperature_2m":12.3}}"""
        val w = com.caityuantong.app.data.weather.WeatherParser.parse(minimal)
        assertNotNull(w)
        assertTrue(w!!.feelsLikeC == null && w.humidity == null && w.windKmh == null && w.todayMaxC == null && w.todayMinC == null && w.rainProb == null)
        assertTrue(w.isDay) // 没给 is_day 默认白天
        assertNull(com.caityuantong.app.data.weather.WeatherParser.parse("not json"))
        assertNull(com.caityuantong.app.data.weather.WeatherParser.parse("""{"current":{}}"""))
        assertNull(com.caityuantong.app.data.weather.WeatherParser.parse("""{"daily":{"temperature_2m_max":[2.9]}}"""))
        assertNull(com.caityuantong.app.data.weather.WeatherParser.parse("<html>error</html>"))
    }

    @Test fun weatherCodeTextsAndTemperatureFormatting() {
        assertEquals("小雨", com.caityuantong.app.data.weather.WeatherCode.describe(61))
        assertEquals("雷阵雨", com.caityuantong.app.data.weather.WeatherCode.describe(95))
        assertEquals("☀️", com.caityuantong.app.data.weather.WeatherCode.emoji(0, true))
        assertEquals("☁️", com.caityuantong.app.data.weather.WeatherCode.emoji(3, true))
        assertEquals("🌧️", com.caityuantong.app.data.weather.WeatherCode.emoji(61, true))
        assertEquals("❄️", com.caityuantong.app.data.weather.WeatherCode.emoji(71, true))
        assertEquals("⛈️", com.caityuantong.app.data.weather.WeatherCode.emoji(95, true))
        assertEquals("-0.2°C", com.caityuantong.app.data.weather.WeatherParser.tempText(-0.2))
        assertEquals("2°C", com.caityuantong.app.data.weather.WeatherParser.tempText(2.0))
        assertEquals("12.5°C", com.caityuantong.app.data.weather.WeatherParser.tempText(12.5))
        assertTrue(com.caityuantong.app.data.weather.WeatherCode.describe(12345).isNotBlank())
    }

    // ---------------- 学期周次总览：每周日期范围按校历第 1 周周一推算 ----------------
    @Test fun semesterOverviewWeekRanges() {
        val start = WeekLogic.parseDate("2026-09-07")!!
        assertEquals("9月7日 – 9月13日", WeekLogic.weekRangeLabel(start, 1))
        assertEquals("12月14日 – 12月20日", WeekLogic.weekRangeLabel(start, 15))
        // 跨年周：周一在 12 月、周日在次年 1 月
        assertEquals("12月28日 – 1月3日", WeekLogic.weekRangeLabel(start, 17))
        assertEquals("2026-09-07", WeekLogic.formatYmd(WeekLogic.mondayOfWeek(start)))
        // 第 15 周周三（2026-12-16）确实落在该范围内
        assertEquals(15, WeekLogic.weekNumber(start, java.util.Calendar.getInstance().apply { set(2026, 11, 16, 12, 0, 0) }.timeInMillis))
    }

    // ---------------- 上课提醒排期（离线，固定日期/时间；不真正调用闹钟） ----------------
    private fun atTime(y: Int, mo: Int, d: Int, h: Int, mi: Int): Long =
        java.util.Calendar.getInstance().apply { set(y, mo - 1, d, h, mi, 0); set(java.util.Calendar.MILLISECOND, 0) }.timeInMillis

    private val reminderCourses = listOf(
        course("篮球班", 1, 1, 2, (1..16).toList(), "东体育场"),
        course("数据结构", 3, 6, 7, (1..16).toList(), "明德楼302"),
        course("单双周课程", 3, 8, 9, listOf(1, 3, 5, 7, 9, 11, 13, 15), "A101"),
    )

    @Test fun reminderPlansNextClassWithLeadTime() {
        val now = atTime(2026, 12, 16, 0, 0) // 周三 00:00
        val list = com.caityuantong.app.data.reminder.ReminderPlanner.upcoming(reminderCourses, "2026-09-07", emptyList(), now, 15, 1)
        assertEquals(2, list.size)
        val first = list[0]
        assertEquals("数据结构", first.courseName)
        assertEquals("明德楼302", first.place)
        assertEquals("第6-7节", first.periods)
        assertEquals("13:30", first.startHm); assertEquals("15:10", first.endHm)
        assertEquals(atTime(2026, 12, 16, 13, 30), first.startAt)
        assertEquals(atTime(2026, 12, 16, 13, 15), first.triggerAt)
        val second = list[1]
        assertEquals("单双周课程", second.courseName)
        assertEquals(atTime(2026, 12, 16, 15, 25), second.startAt)
        assertEquals(atTime(2026, 12, 16, 15, 10), second.triggerAt)
    }

    @Test fun reminderLeadChangesTriggerAndMissedTriggerSkipped() {
        val now = atTime(2026, 12, 16, 0, 0)
        val lead5 = com.caityuantong.app.data.reminder.ReminderPlanner.upcoming(reminderCourses.dropLast(1), "2026-09-07", emptyList(), now, 5, 1)
        assertEquals(atTime(2026, 12, 16, 13, 25), lead5.single().triggerAt)
        val lead30 = com.caityuantong.app.data.reminder.ReminderPlanner.upcoming(reminderCourses.dropLast(1), "2026-09-07", emptyList(), now, 30, 1)
        assertEquals(atTime(2026, 12, 16, 13, 0), lead30.single().triggerAt)
        // 13:20 时，13:30 的课提前 15 分钟应在 13:15 提醒，已经过了：不补发、不提醒
        val tooLate = com.caityuantong.app.data.reminder.ReminderPlanner.upcoming(reminderCourses.dropLast(1), "2026-09-07", emptyList(), atTime(2026, 12, 16, 13, 20), 15, 1)
        assertTrue(tooLate.isEmpty())
        // 13:10 时，同一节课的 13:15 提醒还没到，应保留
        val justInTime = com.caityuantong.app.data.reminder.ReminderPlanner.upcoming(reminderCourses.dropLast(1), "2026-09-07", emptyList(), atTime(2026, 12, 16, 13, 10), 15, 1)
        assertEquals(1, justInTime.size); assertEquals(atTime(2026, 12, 16, 13, 15), justInTime[0].triggerAt)
    }

    @Test fun reminderFollowsAdjustmentsAndWeeks() {
        val now = atTime(2026, 12, 16, 0, 0)
        // 停掉第 15 周周三的数据结构：只剩单双周课程
        val cancel = ScheduleAdjustment(id = "c", kind = AdjustKind.CANCEL, courseName = "数据结构", fromWeek = 15, fromDay = 3, fromStart = 6, fromEnd = 7)
        val only = com.caityuantong.app.data.reminder.ReminderPlanner.upcoming(reminderCourses, "2026-09-07", listOf(cancel), now, 15, 1)
        assertEquals(listOf("单双周课程"), only.map { it.courseName })
        // 补课：第 15 周周三第 10-11 节（17:15 开始）加一次课，提前 15 分钟即 17:00 提醒
        val add = ScheduleAdjustment(id = "a", kind = AdjustKind.ADD, courseName = "篮球班", toWeek = 15, toDay = 3, toStart = 10, toEnd = 11, toPlace = "东体育馆")
        val withAdd = com.caityuantong.app.data.reminder.ReminderPlanner.upcoming(reminderCourses, "2026-09-07", listOf(add), now, 15, 1)
        val extra = withAdd.first { it.courseName == "篮球班" }
        assertEquals(atTime(2026, 12, 16, 17, 15), extra.startAt); assertEquals(atTime(2026, 12, 16, 17, 0), extra.triggerAt)
        assertEquals("东体育馆", extra.place)
        // 第 16 周是双周：单双周课程不提醒；下周一篮球班应在范围内
        val nextWeek = com.caityuantong.app.data.reminder.ReminderPlanner.upcoming(reminderCourses, "2026-09-07", emptyList(), atTime(2026, 12, 23, 0, 0), 15, 1)
        assertEquals(listOf("数据结构"), nextWeek.map { it.courseName })
        val twoDays = com.caityuantong.app.data.reminder.ReminderPlanner.upcoming(reminderCourses, "2026-09-07", emptyList(), atTime(2026, 12, 20, 22, 0), 15, 2)
        assertEquals(listOf("篮球班"), twoDays.map { it.courseName })
        assertEquals(atTime(2026, 12, 21, 8, 0), twoDays[0].startAt); assertEquals(atTime(2026, 12, 21, 7, 45), twoDays[0].triggerAt)
    }

    @Test fun reminderHandlesMissingOrBeforeTerm() {
        val now = atTime(2026, 12, 16, 0, 0)
        assertTrue(com.caityuantong.app.data.reminder.ReminderPlanner.upcoming(reminderCourses, "", emptyList(), now, 15, 7).isEmpty())
        assertTrue(com.caityuantong.app.data.reminder.ReminderPlanner.upcoming(emptyList(), "2026-09-07", emptyList(), now, 15, 7).isEmpty())
        // 开学前 7 天之内但如果只看 3 天范围（9/1–9/3）还没到 9/7 开学，不应提醒
        assertTrue(com.caityuantong.app.data.reminder.ReminderPlanner.upcoming(reminderCourses, "2026-09-07", emptyList(), atTime(2026, 9, 1, 0, 0), 15, 3).isEmpty())
        val week1 = com.caityuantong.app.data.reminder.ReminderPlanner.upcoming(reminderCourses, "2026-09-07", emptyList(), atTime(2026, 9, 6, 22, 0), 15, 2)
        assertEquals("篮球班", week1.first().courseName); assertEquals(atTime(2026, 9, 7, 7, 45), week1.first().triggerAt)
    }

    // ---------------- 空闲教室解析（兼容正方不同版本的字段名） ----------------
    @Test fun parseRoomsHandlesItemsShape() {
        val json = """{"items":[{"cd_id":"R1","cdmc":"明德楼302","jxlmc":"明德楼","lh":"3","zws":"60","cdlbmc":"普通教室","xqmc":"郑东校区","xqh_id":"1"},{"cd_id":"R2","cdmc":"教1-405","jxlmc":"教1楼","lh":"4","zws":80,"cdlbmc":"多媒体教室","xqmc":"郑东校区"}],"totalCount":2}"""
        val rooms = com.caityuantong.app.data.jwxt.JwxtQueries.parseRooms(json)
        assertNotNull(rooms); rooms!!
        assertEquals(2, rooms.size)
        assertEquals("明德楼302", rooms[0].name); assertEquals("明德楼", rooms[0].building); assertEquals("3", rooms[0].floor)
        assertEquals(60, rooms[0].seats); assertEquals("普通教室", rooms[0].category); assertEquals("郑东校区", rooms[0].campus)
        assertEquals(80, rooms[1].seats)
    }

    @Test fun parseRoomsHandlesRowsAliasesAndDedup() {
        val json = """{"rows":[{"jsmc":"A楼101","jasm":"A楼","czrs":"120座","xqmc":"校区一"},{"jsmc":"A楼101","jasm":"A楼","czrs":"120","xqmc":"校区一"},{"roomName":"B楼202","building":"B楼","capacity":"45","type":"机房","campusName":"校区二"}]}"""
        val rooms = com.caityuantong.app.data.jwxt.JwxtQueries.parseRooms(json)
        assertNotNull(rooms); rooms!!
        assertEquals(2, rooms.size)
        assertEquals("A楼101", rooms[0].name); assertEquals("A楼", rooms[0].building); assertEquals(120, rooms[0].seats)
        assertEquals("B楼202", rooms[1].name); assertEquals(45, rooms[1].seats); assertEquals("机房", rooms[1].category); assertEquals("校区二", rooms[1].campus)
    }

    @Test fun parseRoomsEmptyAndInvalid() {
        val empty = com.caityuantong.app.data.jwxt.JwxtQueries.parseRooms("""{"items":[],"totalCount":0,"attempts":16}""")
        assertNotNull(empty); assertTrue(empty!!.isEmpty())
        val rowsEmpty = com.caityuantong.app.data.jwxt.JwxtQueries.parseRooms("""{"rows":[]}""")
        assertNotNull(rowsEmpty); assertTrue(rowsEmpty!!.isEmpty())
        assertNull(com.caityuantong.app.data.jwxt.JwxtQueries.parseRooms("not json"))
        assertNull(com.caityuantong.app.data.jwxt.JwxtQueries.parseRooms("<html>login</html>"))
        assertNull(com.caityuantong.app.data.jwxt.JwxtQueries.parseRooms("""{"error":"no permission"}"""))
        // 列表里的项缺教室名：跳过而不是编一个
        val skipped = com.caityuantong.app.data.jwxt.JwxtQueries.parseRooms("""{"items":[{"cd_id":"x","zws":"30"},{"cdmc":"有名字的教室","zws":"bad"}]}""")
        assertNotNull(skipped); assertEquals(1, skipped!!.size); assertEquals("有名字的教室", skipped[0].name); assertNull(skipped[0].seats)
        // 不同教学楼的同名教室必须都保留（不能只按教室名去重）
        val sameName = com.caityuantong.app.data.jwxt.JwxtQueries.parseRooms("""{"items":[{"jsmc":"101","jasm":"A楼","zws":50},{"jsmc":"101","jasm":"B楼","zws":60}]}""")
        assertNotNull(sameName); assertEquals(2, sameName!!.size)
        assertEquals("A楼", sameName[0].building); assertEquals("B楼", sameName[1].building)
    }

    // ---------------- 快递取件通知解析（离线样例，不联网、不连平台账号） ----------------
    @Test fun expressParseCainiaoStationAndDeadline() {
        val text = "【菜鸟驿站】您的包裹已到东苑菜鸟驿站，请凭取件码 12-3-4567 于今日20:00前取件。"
        val p = com.caityuantong.app.data.express.ExpressParser.parse(text, "com.cainiao.wireless", "菜鸟通知")
        assertNotNull(p); p!!
        assertEquals("菜鸟", p.company); assertEquals("12-3-4567", p.pickupCode)
        assertTrue(p.station.contains("东苑菜鸟驿站")); assertTrue(p.deadline.contains("前取件")); assertEquals("菜鸟通知", p.source)
    }

    @Test fun expressParsePinduoduoAndJingdong() {
        val pdd = com.caityuantong.app.data.express.ExpressParser.parse(
            "您的包裹已到达多多驿站（大学城店），取件码：8-2-3023，请尽快取件。", "com.xunmeng.pinduoduo", "拼多多通知")
        assertNotNull(pdd); pdd!!
        assertEquals("拼多多", pdd.company); assertEquals("8-2-3023", pdd.pickupCode)
        assertTrue(pdd.station.contains("多多驿站")); assertTrue(pdd.deadline.contains("尽快取件"))

        val jd = com.caityuantong.app.data.express.ExpressParser.parse(
            "【京东快递】您的快递已到京东快递柜，取件码：A1-02-3456，请前往领取。", "com.jingdong.app.mall", "京东通知")
        assertNotNull(jd); jd!!
        assertEquals("京东", jd.company); assertEquals("A1-02-3456", jd.pickupCode); assertTrue(jd.station.contains("京东快递柜"))
    }

    @Test fun expressParseSfAndUnlabeledPingCode() {
        val sf = com.caityuantong.app.data.express.ExpressParser.parse(
            "顺丰速运：您的快件已存放至丰巢快递柜，取货码 12345678，请于明天12点前领取。", "com.sf.activity", "顺丰通知")
        assertNotNull(sf); sf!!
        assertEquals("顺丰", sf.company); assertEquals("12345678", sf.pickupCode); assertEquals("丰巢快递柜", sf.station)
        assertTrue(sf.deadline.contains("前领取"))

        val plain = com.caityuantong.app.data.express.ExpressParser.parse("凭 6-3-2104 到菜鸟驿站领取包裹")
        assertNotNull(plain); plain!!
        assertEquals("菜鸟", plain.company); assertEquals("6-3-2104", plain.pickupCode); assertEquals("菜鸟驿站", plain.station)
        assertEquals("手动粘贴", plain.source)
    }

    @Test fun expressParseAddressLabelAndAlternateCodeFormats() {
        val p = com.caityuantong.app.data.express.ExpressParser.parse(
            "取件地址：郑州市金水区XX路京东快递站\n取件码：7788-1234\n请于今晚21:00前领取")
        assertNotNull(p); p!!
        assertEquals("京东", p.company); assertEquals("7788-1234", p.pickupCode)
        assertEquals("郑州市金水区XX路京东快递站", p.station)
        val bracket = com.caityuantong.app.data.express.ExpressParser.parse("【取件码】88-16-2301，兔喜生活，凭码取件")
        assertNotNull(bracket); assertEquals("88-16-2301", bracket!!.pickupCode)
        val pin = com.caityuantong.app.data.express.ExpressParser.parse("凭取件码 5566 到妈妈驿站取件")
        assertNotNull(pin); assertEquals("5566", pin!!.pickupCode); assertTrue(pin.station.contains("妈妈驿站"))
    }

    @Test fun expressParserRejectsTextWithoutValidPickupCode() {
        val parser = com.caityuantong.app.data.express.ExpressParser
        assertNull(parser.parse("您的快递已到达驿站，请及时取件"))
        assertNull(parser.parse("取件码：暂无"))
        assertNull(parser.parse("取件码：2026-12-16")) // 日期不是取件码
        assertNull(parser.parse(""))
        assertNull(parser.parse("<html>login</html>"))
    }

    @Test fun expressCompanyForPackageOnlyFourPlatforms() {
        val f = com.caityuantong.app.data.express.ExpressParser
        assertEquals("菜鸟", f.companyForPackage("com.cainiao.wireless"))
        assertEquals("拼多多", f.companyForPackage("com.xunmeng.pinduoduo"))
        assertEquals("京东", f.companyForPackage("com.jingdong.app.mall"))
        assertEquals("顺丰", f.companyForPackage("com.sf.activity"))
        assertNull(f.companyForPackage("com.tencent.mm"))
        assertNull(f.companyForPackage("com.android.mms"))
        // 来源包名兜底：通知正文没写平台名时仍能标出平台
        val p = f.parse("您的包裹已到驿站，取件码 12-3456", "com.sf.activity", "顺丰通知")
        assertNotNull(p); assertEquals("顺丰", p!!.company)
    }

    @Test fun expressParseNoticeAggregatesTrackingAndStatus() {
        val parser = com.caityuantong.app.data.express.ExpressParser
        val transit = parser.parseNotice(
            "【物流助手】您的快递已发货，承运：中通快递，运单号：75312345678901，正在运输中。",
            "com.tencent.mm", "微信物流助手",
        )
        assertNotNull(transit); transit!!
        assertEquals("物流助手", transit.company)
        assertEquals("中通快递", transit.carrier)
        assertEquals("75312345678901", transit.trackingNo)
        assertEquals(com.caityuantong.app.data.express.ParcelStatus.IN_TRANSIT, transit.status)
        assertEquals("微信物流助手", transit.source)
        assertTrue(transit.pickupCode.isEmpty())

        val signed = parser.parseNotice("您的快递已签收，顺丰速运 SF1234567890123", "com.tencent.mm", "微信物流助手")
        assertNotNull(signed); signed!!
        assertEquals(com.caityuantong.app.data.express.ParcelStatus.SIGNED, signed.status)
        assertEquals("顺丰速运", signed.carrier)
        assertEquals("SF1234567890123", signed.trackingNo)

        val returned = parser.parseNotice("您的快递已退回，中通快递运单号 75312345678902", "com.tencent.mm", "微信物流助手")
        assertNotNull(returned)
        assertEquals(com.caityuantong.app.data.express.ParcelStatus.RETURNED, returned!!.status)
    }

    @Test fun expressParseNoticeKeepsPickupCodeAndTrackingNumberTogether() {
        val parser = com.caityuantong.app.data.express.ExpressParser
        val p = parser.parseNotice("【菜鸟驿站】您的包裹已到东苑菜鸟驿站，取件码 12-3-4567，运单号：SF1234567890123，请及时取件。")
        assertNotNull(p); p!!
        assertEquals("12-3-4567", p.pickupCode)
        assertEquals("SF1234567890123", p.trackingNo)
        assertEquals(com.caityuantong.app.data.express.ParcelStatus.PENDING_PICKUP, p.status)
        assertTrue(p.station.contains("东苑菜鸟驿站"))
        assertEquals("菜鸟", p.company)
        assertEquals("顺丰速运", p.carrier)
    }

    @Test fun expressParseNoticeRejectsTextWithoutIdentifierAndIgnoresPhone() {
        val parser = com.caityuantong.app.data.express.ExpressParser
        assertNull(parser.parseNotice("您的快递已发货，请耐心等待"))
        assertNull(parser.parseNotice("中通快递优惠券，点击领取"))
        assertNull(parser.parseNotice("取件码：暂无"))
        assertNull(parser.parseNotice(""))
        // 旧的 parse 只接受取件码；只有运单号的物流通知不能被当成取件通知
        assertNull(parser.parse("物流助手：中通快递 运单号：75312345678901"))
        val p = parser.parseNotice("您的快递已发出，联系电话 13800138000，运单号：75312345678901")
        assertNotNull(p); assertEquals("75312345678901", p!!.trackingNo)
    }

    @Test fun expressWeChatOnlyAllowsLogisticsAssistantText() {
        val parser = com.caityuantong.app.data.express.ExpressParser
        assertTrue(parser.isWeChatLogisticsAssistant("物流助手\n您的快递已发出"))
        assertFalse(parser.isWeChatLogisticsAssistant("张三：晚上吃什么"))
        assertFalse(parser.isWeChatLogisticsAssistant("交易通知：拼单成功，预计后天送达"))
    }

    @Test fun expressParseNoticeAcceptsBareYundaTrackingNumberOnManualPaste() {
        val parser = com.caityuantong.app.data.express.ExpressParser
        val bare = parser.parseNotice("465969874647994")
        assertNotNull(bare); bare!!
        assertEquals("465969874647994", bare.trackingNo)
        assertTrue(bare.pickupCode.isEmpty())
        assertEquals(com.caityuantong.app.data.express.ParcelStatus.IN_TRANSIT, bare.status)

        val withCarrier = parser.parseNotice("韵达快递 465969874647994")
        assertNotNull(withCarrier); withCarrier!!
        assertEquals("465969874647994", withCarrier.trackingNo)
        assertEquals("韵达速递", withCarrier.carrier)

        // 通知来源仍不接受无标签的纯数字，避免把订单号当成运单号
        assertNull(parser.parseNotice("465969874647994", "com.tencent.mm", "微信物流助手"))
        assertNull(parser.parseNotice("13800138000"))
    }

    // ---------------- 个性化：昵称、问候语与设置清洗（纯本地） ----------------
    @Test fun personalizerGreetingUsesNicknameAndStyle() {
        val s = com.caityuantong.app.data.personalization.PersonalizationSettings()
        val morning = java.util.Calendar.getInstance().apply { set(2026, 11, 16, 8, 0, 0) }.timeInMillis
        val late = java.util.Calendar.getInstance().apply { set(2026, 11, 16, 23, 0, 0) }.timeInMillis
        assertEquals("早上好，财院人", com.caityuantong.app.data.personalization.Personalizer.greetingTitle(s, morning))
        assertEquals("夜深了，财院人", com.caityuantong.app.data.personalization.Personalizer.greetingTitle(s, late))
        val custom = s.copy(
            nickname = "小明",
            greetingStyle = com.caityuantong.app.data.personalization.GreetingStyle.ENCOURAGING,
        )
        assertEquals("新的一天，小明 加油", com.caityuantong.app.data.personalization.Personalizer.greetingTitle(custom, morning))
        assertEquals("夜深了，小明 早点休息", com.caityuantong.app.data.personalization.Personalizer.greetingTitle(custom, late))
        assertEquals("小明", com.caityuantong.app.data.personalization.Personalizer.displayName(custom))
    }

    @Test fun personalizationSettingsSanitized() {
        val raw = com.caityuantong.app.data.personalization.PersonalizationSettings(
            nickname = "  这是一个超过十二个字的很长很长的昵称啊  ",
            avatar = "这不是一个合法长度的头像字符串",
        )
        val s = raw.sanitized()
        assertTrue(s.nickname.length <= 12); assertEquals(s.nickname.trim(), s.nickname)
        assertEquals("", s.avatar)
        // 默认值保持原有观感
        val d = com.caityuantong.app.data.personalization.PersonalizationSettings()
        assertEquals(com.caityuantong.app.data.personalization.ThemeMode.SYSTEM, d.themeMode)
        assertEquals(com.caityuantong.app.data.personalization.AppPalette.BLUE, d.palette)
        assertEquals(com.caityuantong.app.data.personalization.TimetableStyle.COLORFUL, d.timetableStyle)
        assertEquals(com.caityuantong.app.data.personalization.TimetableDensity.STANDARD, d.timetableDensity)
        assertTrue(d.showRoomOnBlock && d.showTeacherOnBlock && !d.reduceMotion)
        val sanitized = d.copy(
            avatar = "🎓",
            fontSize = com.caityuantong.app.data.personalization.FontSizeLevel.LARGE,
            courseColorOverrides = mapOf("数据结构" to 3, "颜色越界" to 99, "负数" to -1, "" to 1),
        ).sanitized()
        assertEquals("🎓", sanitized.avatar)
        assertEquals(com.caityuantong.app.data.personalization.FontSizeLevel.LARGE, sanitized.fontSize)
        assertEquals(mapOf("数据结构" to 3), sanitized.courseColorOverrides)
        assertEquals(com.caityuantong.app.data.personalization.FontSizeLevel.STANDARD, d.fontSize)
        assertTrue(d.courseColorOverrides.isEmpty())
        // 新增的外观个性化：默认值保持现状；色相越界时夹回 0..359；包含自定义主题枚举
        assertEquals(215, d.customHue)
        assertEquals(com.caityuantong.app.data.personalization.BackdropStyle.DEFAULT, d.backdrop)
        assertEquals(com.caityuantong.app.data.personalization.CourseBlockShape.STANDARD, d.courseBlockShape)
        assertEquals(com.caityuantong.app.data.personalization.CourseBlockBorder.NONE, d.courseBlockBorder)
        assertEquals(359, d.copy(customHue = 999).sanitized().customHue)
        assertEquals(0, d.copy(customHue = -5).sanitized().customHue)
        assertTrue(com.caityuantong.app.data.personalization.AppPalette.values().any { it.name == "CUSTOM" })
        assertEquals(12f, com.caityuantong.app.data.personalization.CourseBlockShape.ROUNDED.radiusDp, 0.001f)
        assertEquals(com.caityuantong.app.data.personalization.AppIconStyle.DEFAULT, d.appIcon)
        assertEquals(com.caityuantong.app.data.personalization.SplashStyle.NONE, d.splashStyle)
        assertFalse(d.showStudentId)
        assertTrue(d.copy(showStudentId = true).sanitized().showStudentId)
        assertEquals(4, com.caityuantong.app.data.personalization.AppIconStyle.values().size)
        assertEquals(3, com.caityuantong.app.data.personalization.SplashStyle.values().size)
        assertTrue(
            com.caityuantong.app.data.personalization.FontSizeLevel.STANDARD.scale <
                com.caityuantong.app.data.personalization.FontSizeLevel.LARGE.scale &&
                com.caityuantong.app.data.personalization.FontSizeLevel.LARGE.scale <
                com.caityuantong.app.data.personalization.FontSizeLevel.EXTRA_LARGE.scale
        )
    }

    @Test fun officialGpaParsedFromAcademicStatusPage() {
        val q = com.caityuantong.app.data.jwxt.JwxtQueries
        assertEquals(3.52, q.parseAcademicGpa("平均学分绩点（GPA）：3.52 计划总课程33门通过", emptyList())!!, 0.0001)
        assertEquals(4.01, q.parseAcademicGpa("  平均学分绩点GPA 4.01 ", emptyList())!!, 0.0001)
        assertEquals(3.76, q.parseAcademicGpa("页面顶部统计未按文字排版", listOf("1", "2", "3.76"))!!, 0.0001)
        assertNull(q.parseAcademicGpa("暂无统计数据", listOf("1")))
        assertNull(q.parseAcademicGpa("", emptyList()))
    }

    @Test fun detailedGradeShapeFallsBackToAliasesAndNumericTerm() {
        val g = com.caityuantong.app.data.jwxt.JwxtQueries.parseGrades(Fixtures.text("jwxt_grades_detail.json"))
        assertEquals(2, g.size)
        assertEquals("李老师", g[0].teacher)
        assertEquals("88", g[0].grade)
        assertEquals("3.7", g[0].gradePoint)
        assertEquals("必修", g[0].courseNature)
        assertEquals("2026-2027学年-第一学期", g[0].termLabel)
        // 明细入口真实结构：xnm=2025、xqm=3，同时 xqmmc 只是 "1"；必须优先用数字换算，不能只显示 "1"
        assertEquals("2025-2026学年-第一学期", g[1].termLabel)
    }

    @Test fun xuexitongPendingExcludesFinishedAndExpired() {
        val now = 1_000L
        fun item(dueAt: Long?, status: String) = com.caityuantong.app.data.xuexitong.XtItem(
            kind = "homework", courseName = "课", title = "题", dueText = "", dueAt = dueAt, status = status,
        )
        // 上方待完成：未完成且未过期（含没有截止时间的）
        assertFalse(item(null, "待做").isEnded(now))
        assertFalse(item(1_000L, "待做").isEnded(now))
        assertFalse(item(2_000L, "待做").isEnded(now))
        // 下方已完成/已结束：学校标记完成，或已过截止时间仍未完成
        assertTrue(item(2_000L, "已完成").isEnded(now))
        assertTrue(item(2_000L, "待批阅").isEnded(now))
        assertTrue(item(null, "已结束").isEnded(now))
        assertTrue(item(999L, "待做").isEnded(now))
        assertTrue(item(999L, "已过期").isEnded(now))
    }

    @Test fun termStartDatePickerSnapsToMonday() {
        // 周三、周日都归到所在周的周一（周日属于该周最后一天）；本身就是周一则不变
        assertEquals("2026-09-07", com.caityuantong.app.ui.snapToMondayIso("2026-09-09"))
        assertEquals("2026-09-07", com.caityuantong.app.ui.snapToMondayIso("2026-09-07"))
        assertEquals("2026-09-07", com.caityuantong.app.ui.snapToMondayIso("2026-09-13"))
        assertNull(com.caityuantong.app.ui.snapToMondayIso("not-a-date"))
        val millis = java.time.LocalDate.of(2026, 9, 7).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
        assertEquals("2026-09-07", com.caityuantong.app.ui.datePickerMillisToIso(millis))
    }

    @Test fun courseBlockNameKeepsLevelsButDropsLongDescriptions() {
        val f = com.caityuantong.app.ui.CourseNameFormatter
        assertEquals("数据科学导论", f.shortForBlock("数据科学导论（含统计学，基于R）"))
        assertEquals("大学英语B(Ⅲ)", f.shortForBlock("大学英语B(Ⅲ)"))
        assertEquals("Python项目开发实践", f.shortForBlock("Python项目开发实践"))
        assertEquals("高等数学A（上）", f.shortForBlock("高等数学A（上）"))
    }

    @Test fun periodGridTimeProgressMapsClassAndBreaks() {
        assertEquals(0f, com.caityuantong.app.ui.periodGridProgress(8 * 60)!!, 0.001f)
        assertEquals(5f, com.caityuantong.app.ui.periodGridProgress(13 * 60 + 30)!!, 0.001f)
        assertEquals(6f, com.caityuantong.app.ui.periodGridProgress(14 * 60 + 20)!!, 0.001f)
        assertEquals(4f, com.caityuantong.app.ui.periodGridProgress(11 * 60 + 40)!!, 0.001f)
        assertNull(com.caityuantong.app.ui.periodGridProgress(7 * 60))
        assertNull(com.caityuantong.app.ui.periodGridProgress(22 * 60))
        // 隐藏晚课时，晚于已显示节次就不画线
        assertNull(com.caityuantong.app.ui.periodGridProgress(19 * 60 + 10, maxPeriod = 10))
    }

    @Test fun weatherParsesMultiDayTrendAndPracticalTips() {
        val w = com.caityuantong.app.data.weather.WeatherParser.parse(Fixtures.text("weather_daily.json"))!!
        assertEquals(4, w.daily.size)
        assertEquals(61, w.daily[1].code)
        assertEquals(-6.0, w.daily[2].minC!!, 0.001)
        assertEquals(80, w.daily[2].rainProb)
        assertEquals("体感 5°C，偏冷，穿厚外套。", com.caityuantong.app.data.weather.WeatherTip.suggest(w))
        assertEquals("有雨且体感偏冷，带伞并穿厚外套。", com.caityuantong.app.data.weather.WeatherTip.suggest(w.copy(code = 61, rainProb = 80)))
        assertEquals("有雪，注意防滑并穿厚外套。", com.caityuantong.app.data.weather.WeatherTip.suggest(w.copy(code = 71)))
    }

    @Test fun campusCardParsesReadOnlySummaryAndTransactions() {
        fun q(obj: String) = obj.replace("\"", "\\\"")
        val card = """{"code":200,"data":{"card":[{"account":"62000012345678","db_balance":10000,"unsettle_amount":500,"elec_accamt":14126,"lostflag":0,"freezeflag":0}]}}"""
        val recent = """{"code":200,"data":{"records":[{"orderId":"o1","title":"一食堂消费","tranamt":1250,"typeFrom":"0","jndatetimeStr":"2026-12-17 12:01:00","effectdateStr":"2026-12-17 12:02:00","turnoverType":"食堂","ebagamt":14126},{"orderId":"o2","title":"微信充值","tranamt":10000,"typeFrom":"1","jndatetimeStr":"2026-12-16 08:00:00","turnoverType":"充值","ebagamt":15000}]}}"""
        val recharge = """{"code":200,"data":{"records":[{"orderId":"o2","title":"微信充值","tranamt":10000,"typeFrom":"1","jndatetimeStr":"2026-12-16 08:00:00","turnoverType":"充值","ebagamt":15000}]}}"""
        val frozen = """{"code":200,"data":{"freezeflag":0}}"""
        val bundle = """{"ok":true,"ecardType":"1","card":{"status":200,"text":"${q(card)}"},"recent":{"status":200,"text":"${q(recent)}"},"recharge":{"status":200,"text":"${q(recharge)}"},"frozen":{"status":200,"text":"${q(frozen)}"}}"""
        val r = com.caityuantong.app.data.campuscard.CampusCardParser.parse(bundle)
        val s = r.summary!!
        assertEquals(141.26, s.balance, 0.001)
        assertEquals("正常", s.status)
        assertEquals("5678", s.accountTail)
        assertEquals(1, r.consumption.size)
        assertEquals(12.5, r.consumption[0].amount, 0.001)
        assertFalse(r.consumption[0].income)
        assertEquals("2026-12-17 12:01:00", r.consumption[0].time)
        assertEquals(1, r.recharge.size)
        assertTrue(r.recharge[0].income)
        assertEquals(100.0, r.recharge[0].amount, 0.001)
        assertNull(r.warning)
    }

    @Test fun campusCardHandlesLoginExpiredAndAbnormalStatus() {
        val notLogin = com.caityuantong.app.data.campuscard.CampusCardParser.parse("""{"ok":false,"error":"not_logged_in"}""")
        assertTrue(notLogin.notLoggedIn); assertNull(notLogin.summary)
        fun q(obj: String) = obj.replace("\"", "\\\"")
        val card = """{"code":200,"data":{"card":[{"account":"62000012345678","db_balance":0,"unsettle_amount":0,"elec_accamt":5000,"lostflag":1,"freezeflag":0}]}}"""
        val recent = """{"code":200,"data":{"records":[]}}"""
        val frozen = """{"code":200,"data":{"freezeflag":2}}"""
        val bundle = """{"ok":true,"ecardType":"1","card":{"status":200,"text":"${q(card)}"},"recent":{"status":200,"text":"${q(recent)}"},"frozen":{"status":200,"text":"${q(frozen)}"}}"""
        val r = com.caityuantong.app.data.campuscard.CampusCardParser.parse(bundle)
        assertEquals(50.0, r.summary!!.balance, 0.001)
        assertEquals("欠费冻结", r.summary!!.status)
        assertNotNull(r.warning) // 充值查询未包含在这个样例里，仍保留余额与状态
    }

    @Test fun campusNoticesParseAnnouncementsAndAcademicLectures() {
        val p = com.caityuantong.app.data.notices.CampusNoticeParser
        val noticeHtml = Fixtures.text("campus_notices_announcements.html")
        val ns = p.parse(noticeHtml, p.URL_ANNOUNCEMENTS, com.caityuantong.app.data.notices.NoticeKind.ANNOUNCEMENT)
        assertEquals(2, ns.size)
        assertEquals("2026-12-09", ns[0].date)
        assertEquals("摄影师招募", ns[0].title)
        assertEquals("https://mp.weixin.qq.com/s/abc", ns[0].url)
        assertEquals("关于举办 & 论坛的公告", ns[1].title)
        assertEquals("https://www.huel.edu.cn/info/1401/10276.htm", ns[1].url)
        val lectureHtml = Fixtures.text("campus_academic_lectures.html")
        val ls = p.parse(lectureHtml, p.URL_ACADEMIC, com.caityuantong.app.data.notices.NoticeKind.ACADEMIC)
        assertEquals(1, ls.size)
        assertEquals("学术讲座标题", ls[0].title)
        assertEquals("2026-12-16", ls[0].date)
        assertEquals("https://www.huel.edu.cn/info/1019/10403.htm", ls[0].url)
        assertEquals("汪超 · 12月18日 9:00 · 博文楼723会议室", ls[0].meta)
        val pageHtml = """<div class="p_pages"><span class="p_no">1</span><span class="p_no"><a href="tzgg2/4.htm">2</a></span><span class="p_no"><a href="tzgg2/3.htm">3</a></span><span class="p_no"><a href="tzgg2/2.htm">4</a></span><span class="p_no"><a href="tzgg2/1.htm">5</a></span><a href="tzgg2/4.htm">下页</a></div></div>"""
        val pages = p.parsePageLinks(pageHtml, p.URL_ANNOUNCEMENTS)
        assertEquals(listOf("https://www.huel.edu.cn/index/tzgg2/4.htm", "https://www.huel.edu.cn/index/tzgg2/3.htm", "https://www.huel.edu.cn/index/tzgg2/2.htm", "https://www.huel.edu.cn/index/tzgg2/1.htm"), pages)
        val academicPages = p.parsePageLinks("""<div class="p_pages"><span>1</span><a href="xsxx/34.htm">2</a><a href="xsxx/33.htm">3</a><a href="xsxx/32.htm">4</a><a href="xsxx/31.htm">5</a><span>...</span><a href="xsxx/1.htm">35</a></div>""", "https://www.huel.edu.cn/xsdt/xsxx.htm")
        assertEquals(34, academicPages.size)
        assertEquals("https://www.huel.edu.cn/xsdt/xsxx/34.htm", academicPages.first())
        assertEquals("https://www.huel.edu.cn/xsdt/xsxx/1.htm", academicPages.last())
    }

    @Test fun officialAcademicProgressParsesCreditsAndCategories() {
        val alert = "某同学，您的课程修读情况（供参考）当前所有课程平均学分绩点（GPA）：3.51计划总课程59门通过20门，未通过0门；未修32门；在读7门！计划外：通过0门，未通过0门"
        fun c(name: String, req: Double, earned: Double, missed: Double) = com.caityuantong.app.data.jwxt.CreditCategory(name, req, earned, missed)
        val raw = listOf(
            c("主修", 168.0, 52.5, 115.5), c("主修", 168.0, 52.5, 115.5),
            c("通识教育必修", 46.0, 24.5, 21.5), c("普通班级", 46.0, 24.5, 21.5),
            c("专业基础课", 34.0, 24.0, 10.0), c("专业核心课", 31.0, 0.0, 31.0),
            c("通识教育选修", 8.0, 0.0, 8.0), c("生命、心理与哲学", 0.0, 0.0, 0.0),
        )
        val p = com.caityuantong.app.data.jwxt.JwxtQueries.parseAcademicProgress(alert, emptyList(), raw)
        assertEquals(3.51, p.gpa!!, 0.001)
        assertEquals(59, p.plannedTotal); assertEquals(20, p.plannedPassed); assertEquals(0, p.plannedFailed)
        assertEquals(32, p.plannedUnread); assertEquals(7, p.plannedInProgress)
        assertEquals(168.0, p.overall!!.required, 0.001); assertEquals(52.5, p.overall!!.earned, 0.001)
        assertEquals(listOf("通识教育必修", "专业基础课", "专业核心课", "通识教育选修"), p.categories.map { it.name })
    }

    @Test fun waterProtocolSignAndReadOnlyModels() {
        val p = com.caityuantong.app.data.water.WaterProtocol
        assertEquals("900150983cd24fb0d6963f7d28e17f72", p.md5Hex("abc"))
        assertEquals("c680c9431948f79c8a3253a100b03944", p.signLogin("13800138000", "123456"))
        assertEquals("138****8000", p.maskPhone("13800138000"))
        assertEquals("空闲", com.caityuantong.app.data.water.WaterDevice("1", "宿舍", 99).statusLabel)
        assertEquals("使用中", com.caityuantong.app.data.water.WaterDevice("1", "宿舍", 2).statusLabel)
        assertEquals("状态未读到", com.caityuantong.app.data.water.WaterDevice("1", "宿舍", null).statusLabel)
    }

    @Test fun laundryProtocolLabelsAndAmounts() {
        val p = com.caityuantong.app.data.laundry.LaundryProtocol
        assertEquals("待支付", p.orderStatusLabel(0)); assertEquals("已超时", p.orderStatusLabel(1))
        assertEquals("已支付", p.orderStatusLabel(2)); assertEquals("已完成", p.orderStatusLabel(3))
        assertEquals("已取消", p.orderStatusLabel(4)); assertEquals("退款中", p.orderStatusLabel(5)); assertEquals("已退款", p.orderStatusLabel(6))
        assertEquals("状态 9", p.orderStatusLabel(9)); assertEquals("状态未读到", p.orderStatusLabel(null))
        assertTrue(p.isAbnormalTerminalStatus(1)); assertTrue(p.isAbnormalTerminalStatus(4)); assertTrue(p.isAbnormalTerminalStatus(5)); assertTrue(p.isAbnormalTerminalStatus(6))
        assertFalse(p.isAbnormalTerminalStatus(2)); assertFalse(p.isAbnormalTerminalStatus(3)); assertFalse(p.isAbnormalTerminalStatus(0))
        assertFalse(p.isStoppedStatus(2)); assertTrue(p.isStoppedStatus(3)); assertTrue(p.isStoppedStatus(4)); assertTrue(p.isStoppedStatus(6))
        assertEquals("¥3.00", p.displayAmount("3.00")); assertEquals("未读到", p.displayAmount(null)); assertEquals("未读到", p.displayAmount(""))
        assertEquals("空闲", com.caityuantong.app.data.laundry.LaundryMachine("洗衣机1", 1).statusLabel)
        assertEquals("非空闲", com.caityuantong.app.data.laundry.LaundryMachine("洗衣机1", 2).statusLabel)
        assertEquals("状态未读到", com.caityuantong.app.data.laundry.LaundryMachine("洗衣机1", null).statusLabel)
        fun order(func: String, parent: String) = com.caityuantong.app.data.laundry.LaundryOrder(
            "1", "NO", 1, 3, "2026-12-12 16:58:45", "2.50", "2.50", "22", "shop", "雅二洗衣房", 30, func, parent,
        )
        assertFalse(order("饮水", "4eeb1b0a-d006-49cc-bf17-73c20599057e").isLaundryService())
        assertTrue(order("快洗", com.caityuantong.app.data.laundry.WASHER_MACHINE_TYPE_ID).isLaundryService())
        assertTrue(order("烘干", "another-type").isLaundryService())
        assertTrue(order("单脱水", "another-type").isLaundryService())
        fun shop(name: String, address: String = "金水东路180号") = com.caityuantong.app.data.laundry.LaundryShop("id", name, address, "河南财经政法大学", 4, 10, 2)
        assertEquals("雅苑", laundryAreaOf(shop("新雅六104")))
        assertEquals("雅苑", laundryAreaOf(shop("雅二洗衣房")))
        assertEquals("静苑", laundryAreaOf(shop("新静四101")))
        assertEquals("馨苑", laundryAreaOf(shop("馨二洗衣房")))
        assertEquals(1, laundryRoomOrder(shop("新雅一102")))
        assertEquals(6, laundryRoomOrder(shop("新雅六104")))
        val t = com.caityuantong.app.data.laundry.LaundryMachineType("type", "洗衣机", 16, 2, 2, "00:00-24:00")
        assertEquals(18, t.total)
    }

    @Test fun campusEncyclopediaHasOfflineEntriesAndSearch() {
        val c = com.caityuantong.app.data.encyclopedia.EncyclopediaContent
        val school = com.caityuantong.app.data.encyclopedia.EncyclopediaBook.SCHOOL
        val campus = com.caityuantong.app.data.encyclopedia.EncyclopediaBook.CAMPUS
        assertTrue(c.entriesFor(school).size >= 8)
        assertTrue(c.entriesFor(campus).size >= 7)
        assertEquals("school-motto", c.search(school, "博洽").first().id)
        assertTrue(c.search(school, "1948").any { it.id == "history-origin" })
        assertTrue(c.search(campus, "胖乖").any { it.id == "campus-laundry" })
        assertTrue(c.search(campus, "不存在的关键词xyz").isEmpty())
        val motto = c.entries.first { it.id == "school-motto" }
        assertTrue(motto.paragraphs.any { it.contains("博洽：学识广博") })
    }

    @Test fun campusMapPrototypeAssetIsOfflineDualCampusAndFeatureComplete() {
        val file = listOf(java.io.File("app/src/main/assets/campus_map.html"), java.io.File("src/main/assets/campus_map.html")).firstOrNull { it.exists() }
            ?: error("campus_map.html asset not found")
        val html = file.readText(Charsets.UTF_8)
        val dataMatch = Regex("""const DATA = (\{.*?\});\s*\nconst COLORS""", RegexOption.DOT_MATCHES_ALL).find(html) ?: error("DATA not found")
        val data = org.json.JSONObject(dataMatch.groupValues[1])
        val zd = data.getJSONObject("zd"); val wb = data.getJSONObject("wb")
        val zdItems = zd.getJSONArray("items"); val wbItems = wb.getJSONArray("items")
        assertEquals("郑东校区", zd.getString("name")); assertEquals("文北校区", wb.getString("name"))
        assertEquals(22, zdItems.length()); assertEquals(27, wbItems.length()); assertEquals(49, zdItems.length() + wbItems.length())
        val infoMatch = Regex("""const INFO = (\{.*?\});""", RegexOption.DOT_MATCHES_ALL).find(html) ?: error("INFO not found")
        val info = org.json.JSONObject(infoMatch.groupValues[1])
        for ((key, arr) in listOf("zd" to zdItems, "wb" to wbItems)) for (i in 0 until arr.length()) {
            val id = arr.getJSONObject(i).getString("id")
            assertTrue("缺少 $key:$id 的简介", info.has("$key:$id") && info.optString("$key:$id").isNotBlank())
        }
        // 百度原型功能必须保留：双校区、搜索定位、分类/收藏筛选、捏合/惯性、详情/定位/收藏/复制坐标、主题/全屏
        for (feature in listOf("switchTo", "flyTo", "zoomAt", "pointermove", "requestAnimationFrame", "renderList", "favOnly", "sLocate", "sFav", "sCopy", "setTheme", "btnFull", "btnExitFull", "AndroidCampusMap")) assertTrue("缺少功能 $feature", html.contains(feature))
        assertTrue(html.contains("window.AndroidCampusMap&&AndroidCampusMap.close()"))
        // 离线：只允许 SVG 命名空间 URL；不得有远程资源、原型/调试文案或占位简介
        val urls = Regex("""https?://[A-Za-z0-9_./?=&:%-]+""").findAll(html).map { it.value }.toSet()
        assertEquals(setOf("http://www.w3.org/2000/svg"), urls)
        for (bad in listOf("导览原型", "坐标可一键复制给开发", "此处可放楼宇介绍", "校园导览 v2")) assertTrue("残留原型文案：$bad", !html.contains(bad))
    }

    @Test fun laundryIdleReminderOnlyNotifiesOnTransitionToIdle() {
        val l = com.caityuantong.app.laundry.LaundryIdleLogic
        assertEquals(com.caityuantong.app.laundry.LaundryIdleTransition.BECAME_IDLE, l.transition(false, 3))
        assertEquals(com.caityuantong.app.laundry.LaundryIdleTransition.NO_CHANGE_IDLE, l.transition(true, 2))
        assertEquals(com.caityuantong.app.laundry.LaundryIdleTransition.BECAME_BUSY, l.transition(true, 0))
        assertEquals(com.caityuantong.app.laundry.LaundryIdleTransition.BECAME_BUSY, l.transition(false, 0))
    }

    @Test fun officialOfficeEntriesAreHttpsSchoolDomainsAndComplete() {
        val entries = com.caityuantong.app.data.office.OfficialServices.entries
        assertEquals(12, entries.size)
        assertEquals(12, entries.map { it.id }.toSet().size)
        assertTrue(entries.all { it.url.startsWith("https://") })
        assertTrue(entries.all { it.host == "huel.edu.cn" || it.host.endsWith(".huel.edu.cn") })
        assertTrue(entries.all { it.title.isNotBlank() && it.description.isNotBlank() })
        val grouped = com.caityuantong.app.data.office.OfficialServices.byCategory()
        assertEquals(listOf("办事服务", "学习教务", "校园账号"), grouped.map { it.first })
        assertEquals(12, grouped.sumOf { it.second.size })
        assertTrue(entries.any { it.title == "网上办事大厅" && it.host == "cas.huel.edu.cn" })
        assertTrue(entries.any { it.title == "教务管理系统" && it.host == "xk.huel.edu.cn" })
    }

    @Test fun campusCardFullTurnoverPageParsesPaginationAndIncomeExpense() {
        val body = Fixtures.text("campus_card_turnover.json")
        val page = com.caityuantong.app.data.campuscard.CampusCardParser.parseTurnoverPage(body) ?: error("page not parsed")
        assertEquals(68, page.total)
        assertEquals(2, page.pages)
        assertEquals(1, page.current)
        assertEquals(2, page.records.size)
        val spend = page.records[0]
        assertEquals("食堂消费", spend.title); assertEquals(12.5, spend.amount, 0.0001); assertTrue(!spend.income); assertEquals("消费", spend.category)
        val income = page.records[1]
        assertEquals("一卡通充值", income.title); assertEquals(100.0, income.amount, 0.0001); assertTrue(income.income); assertEquals("充值", income.category)
        // 非 200 / 缺 records 一律失败，不把错误响应当成空账单或已加载完成
        assertEquals(null, com.caityuantong.app.data.campuscard.CampusCardParser.parseTurnoverPage("""{"code":401,"msg":"expired"}"""))
        assertEquals(null, com.caityuantong.app.data.campuscard.CampusCardParser.parseTurnoverPage("""{"code":200,"data":{"total":"0"}}"""))
    }

    @Test fun dormElectricityParserReadsAirConditionerBalanceAndRoom() {
        val body = Fixtures.text("dorm_electricity.json")
        val r = com.caityuantong.app.data.campuscard.CampusCardParser.parseDormElectricity(body, 1700000000000L)
        val info = r.info ?: error("dorm electricity not parsed: ${r.error}")
        assertEquals("测试苑1-101空调", info.roomName)
        assertEquals(123.45, info.balance, 0.0001)
        assertEquals("度", info.unit)
        assertEquals(1700000000000L, info.updatedAt)

        val notBound = com.caityuantong.app.data.campuscard.CampusCardParser.parseDormElectricity("""{"code":200,"map":{"showData":{},"data":{}}}""")
        assertTrue(notBound.notBound); assertEquals(null, notBound.info)
        val expired = com.caityuantong.app.data.campuscard.CampusCardParser.parseDormElectricity("""{"code":401,"msg":"expired"}""")
        assertTrue(expired.notLoggedIn); assertEquals(null, expired.info)
        val bad = com.caityuantong.app.data.campuscard.CampusCardParser.parseDormElectricity("""{"code":200,"map":{"showData":{"信息":"暂无数据"},"data":{"roomName":"测试苑1-102空调"}}}""")
        assertEquals(null, bad.info); assertNotNull(bad.error)
    }

    @Test fun laundryQrExtractsOnlyDeviceParamFromOfficialMachineCodes() {
        val q = com.caityuantong.app.data.laundry.LaundryQr
        assertEquals("abc+123=", q.extractNqt("https://userapi.qiekj.com/goods/scan?NQT=abc%2B123%3D&from=qr"))
        assertEquals("xyz789", q.extractNqt("https://userapi.qiekj.com/scan#/pages/index?foo=1&nqt=xyz789"))
        assertEquals("rawToken", q.extractNqt("NQT=rawToken"))
        assertEquals(null, q.extractNqt("https://example.com/hello?foo=bar"))
        assertEquals(null, q.extractNqt("https://userapi.qiekj.com/scan?NQT="))
        assertEquals(null, q.extractNqt("not a url"))
        assertEquals(null, q.extractNqt(""))
    }

    @Test fun laundryPaymentSafetyLocksDuplicateOrdersAndOnlyAllowsRescanWhenSafe() {
        // 初始：可以选模式和扫码，没有订单锁定。
        assertFalse(LaundryPayUi().lockedToOrder); assertTrue(LaundryPayUi().canRescan)
        // 建单/取支付参数/支付宝收银台/核验中：必须锁住，不能重复发起交易。
        for (phase in listOf(LaundryPayPhase.CREATING, LaundryPayPhase.PREPAYING, LaundryPayPhase.READY_FOR_SDK, LaundryPayPhase.LAUNCHING, LaundryPayPhase.CONFIRMING)) {
            val p = LaundryPayUi(phase = phase, orderCreated = phase != LaundryPayPhase.CREATING)
            assertTrue("$phase 应锁定", p.lockedToOrder); assertFalse("$phase 不应允许重扫新交易", p.canRescan)
        }
        // 明确建单失败（未产生订单）：解锁可重新选模式，不会残留待支付锁定。
        val createFailed = LaundryPayUi(phase = LaundryPayPhase.FAILED, orderCreated = false, message = "创建订单失败（未扣款）")
        assertFalse(createFailed.lockedToOrder); assertTrue(createFailed.canRescan)
        // 已创建待支付订单后取消/失败：保持锁定，只允许继续支付同一订单，禁止重扫新交易。
        val canceled = LaundryPayUi(phase = LaundryPayPhase.FAILED, orderCreated = true, canRetry = true, resultStatus = 6001)
        assertTrue(canceled.lockedToOrder); assertFalse(canceled.canRescan)
        // 结果不明：绝不自动重试或重扫；需查官方订单/支付宝账单。
        val unknown = LaundryPayUi(phase = LaundryPayPhase.UNKNOWN, orderCreated = true, resultStatus = 8000)
        assertTrue(unknown.lockedToOrder); assertFalse(unknown.canRescan)
        // 只有官方订单确认成功后才解锁“重新扫码开始下一桶”，且不会自动再次下单。
        val success = LaundryPayUi(phase = LaundryPayPhase.SUCCESS, orderCreated = true, orderStatus = 2)
        assertTrue(success.lockedToOrder); assertTrue(success.canRescan)
        // 0元流程同样是真实订单：处理中/成功前均锁定；成功后可重新扫码，不会自动再确认其他订单。
        val freeConfirming = LaundryPayUi(phase = LaundryPayPhase.CONFIRMING, orderCreated = true, freeOrder = true)
        assertTrue(freeConfirming.lockedToOrder); assertFalse(freeConfirming.canRescan)
        val freeSuccess = LaundryPayUi(phase = LaundryPayPhase.SUCCESS, orderCreated = true, freeOrder = true)
        assertTrue(freeSuccess.lockedToOrder); assertTrue(freeSuccess.canRescan)
    }

    @Test fun laundryFinishWatchKeyIsStableHashedAndDoesNotStorePlainOrderId() {
        fun order(id: String) = com.caityuantong.app.data.laundry.LaundryOrder(
            id = id, orderNo = "ORDERSECRET123", orderType = 1, orderStatus = 2,
            createTime = "2026-12-18 17:00:00", markPrice = "2.50", payPrice = "2.50",
            machineName = "58", shopId = "s", shopName = "雅二洗衣房", markMinutes = 25,
            machineFunctionName = "快洗", parentTypeId = com.caityuantong.app.data.laundry.WASHER_MACHINE_TYPE_ID,
        )
        val k1 = com.caityuantong.app.laundry.LaundryFinishReminder.keyOf(order("ORDER-INTERNAL-ABC"))
        val k2 = com.caityuantong.app.laundry.LaundryFinishReminder.keyOf(order("ORDER-INTERNAL-ABC"))
        val k3 = com.caityuantong.app.laundry.LaundryFinishReminder.keyOf(order("ORDER-INTERNAL-XYZ"))
        assertEquals(24, k1.length); assertEquals(k1, k2); assertTrue(k1 != k3)
        assertTrue(k1.matches(Regex("[0-9a-f]{24}")))
        assertFalse(k1.contains("ORDER")); assertFalse(k1.contains("SECRET")); assertFalse(k1.contains("ABC"))
    }

    @Test fun laundryRemainingTimeFormatsFromAbsoluteOfficialDeadline() {
        val t = com.caityuantong.app.data.laundry.LaundryTime
        assertEquals("00:00", t.formatRemaining(0L))
        assertEquals("00:00", t.formatRemaining(-5_000L))
        assertEquals("00:01", t.formatRemaining(1L))
        assertEquals("00:01", t.formatRemaining(999L))
        assertEquals("00:01", t.formatRemaining(1_000L))
        assertEquals("01:01", t.formatRemaining(61_000L))
        assertEquals("59:59", t.formatRemaining(3_599_000L))
        assertEquals("1:00:00", t.formatRemaining(3_599_001L))
        assertEquals("1:01:01", t.formatRemaining(3_661_000L))
        // 官方格式解析；非法/空值不猜测，界面会退回“等待官方时间”。
        assertNotNull(t.parseLocalMillis("2026-12-18 17:25:30"))
        assertNotNull(t.parseLocalMillis("2026-12-18T17:25:30"))
        assertNull(t.parseLocalMillis(""))
        assertNull(t.parseLocalMillis("--:--"))
        assertNull(t.parseLocalMillis("2026-13-99 99:99:99"))
    }

    @Test fun manualCourseEditsSurviveOfficialResync() {
        val logic = com.caityuantong.app.data.CourseEditLogic
        fun c(name: String, teacher: String = "张老师", place: String = "教1-101", day: Int = 1, start: Int = 1, end: Int = 2, weeks: List<Int> = listOf(1, 2, 3)) =
            com.caityuantong.app.data.Course(name, teacher, place, day, start, end, weeks, "第1-3周", "班1")
        val a = c("高等数学"); val b = c("大学英语", day = 2); val fresh = c("程序设计", day = 3)
        val term = com.caityuantong.app.data.TermInfo(2026, 1, "2026-09-07")
        val base = com.caityuantong.app.data.Timetable(listOf(a.copy(localId = "id-a"), b.copy(localId = "id-b")), term, "张三", 100L)
        val edited = logic.update(base, a.copy(name = "高等数学（修正）", place = "教2-202", localId = "id-a"))
        val deleted = logic.delete(edited, "id-b")
        val manualDraft = c("自习", teacher = "", place = "图书馆", day = 7, start = 3, end = 4, weeks = listOf(1, 2, 3, 4))
        val withManual = logic.add(deleted, manualDraft)
        val merged = logic.mergeOnSync(listOf(a, b, fresh), withManual)
        assertEquals(3, merged.size)
        assertTrue(merged.any { it.name == "高等数学（修正）" && it.place == "教2-202" && it.edited && it.localId == "id-a" })
        assertTrue(merged.any { it.name == "自习" && it.manual && it.teacher.isBlank() })
        assertTrue(merged.any { it.name == "程序设计" && !it.manual && !it.edited && it.localId.isNotBlank() })
        assertFalse(merged.any { it.name == "大学英语" })
        assertTrue(withManual.deletedKeys.contains(logic.originKey(b)))
        val mergedAgain = logic.mergeOnSync(listOf(a, b, fresh), withManual.copy(courses = merged))
        assertTrue(mergedAgain.any { it.name == "高等数学（修正）" }); assertTrue(mergedAgain.any { it.name == "自习" }); assertFalse(mergedAgain.any { it.name == "大学英语" })
    }

    @Test fun manualCourseDeleteAndValidationBehaveSafely() {
        val logic = com.caityuantong.app.data.CourseEditLogic
        fun c(name: String = "线性代数", teacher: String = "李老师", place: String = "教1-101", day: Int = 1, start: Int = 1, end: Int = 2, weeks: List<Int> = listOf(1, 2)) =
            com.caityuantong.app.data.Course(name, teacher, place, day, start, end, weeks, "第1-2周", "")
        val base = com.caityuantong.app.data.Timetable(emptyList(), com.caityuantong.app.data.TermInfo(2026, 1, ""), "", 0L)
        val added = logic.add(base, c())
        assertEquals(1, added.courses.size); assertTrue(added.courses[0].manual); assertTrue(added.courses[0].localId.isNotBlank())
        val id = added.courses[0].localId
        val updatedManual = logic.update(added, added.courses[0].copy(name = "线性代数A"))
        assertTrue(updatedManual.courses[0].manual); assertTrue(updatedManual.courses[0].name == "线性代数A"); assertTrue(!updatedManual.courses[0].edited)
        val removedManual = logic.delete(updatedManual, id)
        assertTrue(removedManual.courses.isEmpty()); assertTrue(removedManual.deletedKeys.isEmpty())
        assertEquals(null, logic.validate(c()))
        assertTrue(logic.validate(c(name = " ")) != null)
        assertTrue(logic.validate(c(day = 0)) != null); assertTrue(logic.validate(c(day = 8)) != null)
        assertTrue(logic.validate(c(start = 4, end = 2)) != null); assertTrue(logic.validate(c(start = 0)) != null); assertTrue(logic.validate(c(end = 14)) != null)
        assertTrue(logic.validate(c(weeks = emptyList())) != null); assertTrue(logic.validate(c(weeks = listOf(0, 1))) != null); assertTrue(logic.validate(c(weeks = listOf(26))) != null)
    }

    @Test fun manualTimetableEditsCanRestoreOfficialDefaults() {
        val logic = com.caityuantong.app.data.CourseEditLogic
        fun c(name: String, place: String = "教1-101", day: Int = 1) =
            com.caityuantong.app.data.Course(name, "张老师", place, day, 1, 2, listOf(1, 2, 3), "第1-3周", "班1")
        val a = c("高等数学"); val b = c("大学英语", day = 2)
        val term = com.caityuantong.app.data.TermInfo(2026, 1, "2026-09-07")
        val synced = com.caityuantong.app.data.Timetable(listOf(a.copy(localId = "id-a"), b.copy(localId = "id-b")), term, "张三", 100L, officialCourses = listOf(a, b))
        val edited = logic.update(synced, a.copy(name = "高等数学（改）", place = "教9-999", localId = "id-a"))
        val deleted = logic.delete(edited, "id-b")
        val manual = logic.add(deleted, c("自习", place = "图书馆", day = 7))
        assertEquals(com.caityuantong.app.data.CourseEditLogic.EditSummary(manual = 1, edited = 1, hidden = 1), logic.summary(manual))
        // 单门恢复已隐藏的教务课程
        val restoredB = logic.restoreOfficialCourse(manual, logic.originKey(b))
        assertTrue(restoredB.courses.any { it.name == "大学英语" && it.localId.isNotBlank() && !it.edited && !it.manual })
        assertFalse(restoredB.deletedKeys.contains(logic.originKey(b)))
        assertTrue(restoredB.courses.any { it.name == "高等数学（改）" })
        // 单门恢复已修改的教务课程
        val restoredA = logic.restoreOfficialCourse(manual, logic.originKey(a))
        assertTrue(restoredA.courses.any { it.name == "高等数学" && it.place == "教1-101" && it.localId == "id-a" && !it.edited })
        // 全部恢复：清掉手动课程，恢复全部教务原始，清空隐藏标记
        val all = logic.restoreAllOfficial(manual)
        assertEquals(2, all.courses.size)
        assertTrue(all.courses.any { it.name == "高等数学" && it.place == "教1-101" && it.localId == "id-a" })
        assertTrue(all.courses.any { it.name == "大学英语" && it.localId.isNotBlank() && !it.manual && !it.edited })
        assertFalse(all.courses.any { it.manual || it.edited })
        assertTrue(all.deletedKeys.isEmpty())
        assertEquals(com.caityuantong.app.data.CourseEditLogic.EditSummary(0, 0, 0), logic.summary(all))
        // 没有原始快照的旧数据：不崩溃，也不伪称已恢复
        val noBaseline = synced.copy(officialCourses = emptyList())
        assertTrue(logic.restoreAllOfficial(noBaseline) == noBaseline)
        assertTrue(logic.restoreOfficialCourse(noBaseline, logic.originKey(a)) == noBaseline)
    }

    @Test fun courseOriginKeyIsStableAcrossWhitespaceAndWeekOrder() {
        val logic = com.caityuantong.app.data.CourseEditLogic
        fun c(name: String = "高等数学", teacher: String = "张三", place: String = "教1-101", weeks: List<Int> = listOf(1, 2, 3)) =
            com.caityuantong.app.data.Course(name, teacher, place, 1, 1, 2, weeks, "第1-3周", "班1")
        val base = logic.originKey(c())
        // 周次顺序与重复不影响指纹：教务返回的周次顺序并不稳定，不能让同一门课被当成新课程
        assertEquals(base, logic.originKey(c(weeks = listOf(3, 1, 2, 1))))
        // 首尾空白不影响指纹
        assertEquals(base, logic.originKey(c(name = " 高等数学 ", teacher = "张三 ", place = " 教1-101")))
        // 任何排课字段变化都会改变指纹，重新同步时不会被误判为同一门课
        assertTrue(base != logic.originKey(c(place = "教2-202")))
        assertTrue(base != logic.originKey(c(teacher = "李四")))
        assertTrue(base != logic.originKey(c(weeks = listOf(1, 2))))
    }

    @Test fun courseEditValidationBoundaries() {
        val logic = com.caityuantong.app.data.CourseEditLogic
        fun c(name: String = "课", teacher: String = "师", place: String = "地", day: Int = 1, start: Int = 1, end: Int = 2, weeks: List<Int> = listOf(1)) =
            com.caityuantong.app.data.Course(name, teacher, place, day, start, end, weeks, "第1周", "")
        assertNull(logic.validate(c(name = "名".repeat(80))))
        assertNotNull(logic.validate(c(name = "名".repeat(81))))
        assertNull(logic.validate(c(teacher = "师".repeat(80), place = "地".repeat(80))))
        assertNotNull(logic.validate(c(teacher = "师".repeat(81))))
        assertNotNull(logic.validate(c(place = "地".repeat(81))))
        assertNull(logic.validate(c(start = 13, end = 13)))
        assertNotNull(logic.validate(c(start = 14)))
        assertNotNull(logic.validate(c(end = 14)))
        assertNull(logic.validate(c(weeks = listOf(1, 25))))
        assertNotNull(logic.validate(c(weeks = listOf(26))))
    }

    @Test fun mergeOnSyncDedupesOfficialRowsAndKeepsEditedWhenOfficialMissing() {
        val logic = com.caityuantong.app.data.CourseEditLogic
        fun c(name: String, day: Int = 1) =
            com.caityuantong.app.data.Course(name, "张老师", "教1-101", day, 1, 2, listOf(1, 2), "第1-2周", "班1")
        val a = c("高等数学"); val b = c("大学英语", day = 2)
        val term = com.caityuantong.app.data.TermInfo(2026, 1, "2026-09-07")
        val base = com.caityuantong.app.data.Timetable(listOf(a.copy(localId = "id-a")), term, "张三", 1L)
        // 官方同一门课重复返回：只保留一条，并沿用原有 localId
        val merged = logic.mergeOnSync(listOf(a, a, b), base)
        assertEquals(2, merged.size)
        assertEquals("id-a", merged.first { it.name == "高等数学" }.localId)
        // 教务本次没返回、但用户改过的课：保留本机修改版本，不丢修正
        val edited = logic.update(base, a.copy(name = "高等数学（改）", localId = "id-a"))
        val merged2 = logic.mergeOnSync(listOf(b), edited)
        assertEquals(2, merged2.size)
        assertTrue(merged2.any { it.name == "高等数学（改）" && it.edited && it.localId == "id-a" })
        // 没有历史课表时，给每门课补上 localId
        val fresh = logic.mergeOnSync(listOf(a, b), null)
        assertEquals(2, fresh.size)
        assertTrue(fresh.all { it.localId.isNotBlank() })
    }

    @Test fun campusHttpProfilesKeepAgreedTimeouts() {
        val h = com.caityuantong.app.core.CampusHttp
        // 常规校园接口（一卡通 / 洗衣 / 直饮水）
        assertEquals(10_000, h.standard.connectTimeoutMillis)
        assertEquals(15_000, h.standard.readTimeoutMillis)
        assertEquals(22_000, h.standard.callTimeoutMillis)
        // 校园公告
        assertEquals(8_000, h.notices.connectTimeoutMillis)
        assertEquals(8_000, h.notices.readTimeoutMillis)
        assertEquals(14_000, h.notices.callTimeoutMillis)
        // 天气：不设整体超时
        assertEquals(8_000, h.weather.connectTimeoutMillis)
        assertEquals(8_000, h.weather.readTimeoutMillis)
        assertEquals(0, h.weather.callTimeoutMillis)
        // 学习通
        assertEquals(12_000, h.xuexitong.connectTimeoutMillis)
        assertEquals(15_000, h.xuexitong.readTimeoutMillis)
        assertEquals(12_000, h.xuexitong.writeTimeoutMillis)
        assertTrue(h.xuexitong.followRedirects)
        // 教务：不允许 HTTPS 被降级重定向到 HTTP
        assertEquals(15_000, h.jwxt.connectTimeoutMillis)
        assertEquals(20_000, h.jwxt.readTimeoutMillis)
        assertEquals(15_000, h.jwxt.writeTimeoutMillis)
        assertTrue(h.jwxt.followRedirects)
        assertFalse(h.jwxt.followSslRedirects)
    }

    @Test fun personalizationSettingsRoundTripThroughCodec() {
        val full = com.caityuantong.app.data.personalization.PersonalizationSettings(
            themeMode = com.caityuantong.app.data.personalization.ThemeMode.DARK,
            palette = com.caityuantong.app.data.personalization.AppPalette.TEAL,
            timetableStyle = com.caityuantong.app.data.personalization.TimetableStyle.PASTEL,
            timetableDensity = com.caityuantong.app.data.personalization.TimetableDensity.COMPACT,
            showRoomOnBlock = false,
            showTeacherOnBlock = false,
            nickname = "小财",
            avatar = "🐱",
            greetingStyle = com.caityuantong.app.data.personalization.GreetingStyle.ENCOURAGING,
            reduceMotion = true,
            fontSize = com.caityuantong.app.data.personalization.FontSizeLevel.LARGE,
            courseColorOverrides = mapOf("高等数学" to 3, "大学英语" to 7),
            customHue = 120,
            backdrop = com.caityuantong.app.data.personalization.BackdropStyle.MIST,
            courseBlockShape = com.caityuantong.app.data.personalization.CourseBlockShape.ROUNDED,
            courseBlockBorder = com.caityuantong.app.data.personalization.CourseBlockBorder.STRONG,
            appIcon = com.caityuantong.app.data.personalization.AppIconStyle.TEAL,
            splashStyle = com.caityuantong.app.data.personalization.SplashStyle.BRAND,
            showStudentId = true,
        )
        val strings = HashMap<String, String>()
        val bools = HashMap<String, Boolean>()
        val ints = HashMap<String, Int>()
        val codec = com.caityuantong.app.data.personalization.SettingsCodec
        codec.save(
            full,
            com.caityuantong.app.data.personalization.SettingsWriter(
                string = { k, v -> strings[k] = v },
                boolean = { k, v -> bools[k] = v },
                int = { k, v -> ints[k] = v },
            ),
        )
        val loaded = codec.load(
            com.caityuantong.app.data.personalization.SettingsReader(
                string = { k -> strings[k] },
                boolean = { k, d -> bools[k] ?: d },
                int = { k, d -> ints[k] ?: d },
            ),
        )
        // 每一项设置都必须能「存进去再读回来」：以后加字段忘了进 FIELDS，这条测试会失败
        assertEquals(full, loaded)
    }

    @Test fun personalizationStoreFallsBackOnUnknownOrCorruptValues() {
        val strings = hashMapOf(
            "themeMode" to "NOT_A_MODE",
            "palette" to "???",
            "fontSize" to "HUGE",
            "courseColorOverrides" to "{broken",
            "nickname" to "   ",
        )
        val ints = hashMapOf("customHue" to 999)
        val loaded = com.caityuantong.app.data.personalization.SettingsCodec.load(
            com.caityuantong.app.data.personalization.SettingsReader(
                string = { k -> strings[k] },
                boolean = { _, d -> d },
                int = { k, d -> ints[k] ?: d },
            ),
        )
        assertEquals(com.caityuantong.app.data.personalization.ThemeMode.SYSTEM, loaded.themeMode)
        assertEquals(com.caityuantong.app.data.personalization.AppPalette.BLUE, loaded.palette)
        assertEquals(com.caityuantong.app.data.personalization.FontSizeLevel.STANDARD, loaded.fontSize)
        assertTrue(loaded.courseColorOverrides.isEmpty())
        assertEquals("", loaded.nickname)
        assertEquals(359, loaded.customHue)
    }
}
