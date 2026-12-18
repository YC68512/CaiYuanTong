package com.caityuantong.app.data.reminder

import com.caityuantong.app.data.Course
import com.caityuantong.app.data.adjust.ScheduleAdjustment
import com.caityuantong.app.data.adjust.ScheduleComposer
import com.caityuantong.app.ui.PERIOD_TIMES
import com.caityuantong.app.ui.WeekLogic
import java.util.Calendar

/** 一条待触发的上课提醒（已换算成本机时间戳）。 */
data class ClassReminder(
    /** 提醒触发时刻 = 上课时刻 - 提前分钟数。 */
    val triggerAt: Long,
    /** 上课开始时刻。 */
    val startAt: Long,
    val courseName: String,
    val place: String,
    val periods: String,     // 如「第6-7节」
    val startHm: String,     // 如「13:30」
    val endHm: String,       // 如「15:10」
)

/**
 * 上课提醒排期（纯函数，可离线单测）。只根据本机课表 + 已生效的本机调整计算，不联网。
 * 规则：
 *  - 按今天起未来 [horizonDays] 天逐日计算；已开学且处于课程周次内才提醒；
 *  - 触发时刻 = 上课开始 - [leadMinutes] 分钟；已经错过触发时刻的（含正在上的课）不再补提醒；
 *  - 同一时刻有多门课由调用方合并成一条通知；停课/调走的课不提醒，补课/调来的课会提醒。
 */
object ReminderPlanner {
    fun upcoming(
        courses: List<Course>,
        termStartText: String,
        adjustments: List<ScheduleAdjustment>,
        now: Long,
        leadMinutes: Int,
        horizonDays: Int = 14,
    ): List<ClassReminder> {
        val termStart = WeekLogic.parseDate(termStartText) ?: return emptyList()
        if (courses.isEmpty() || horizonDays <= 0) return emptyList()
        val lead = leadMinutes.coerceIn(0, 180) * 60_000L
        val composed = ScheduleComposer.compose(courses, adjustments).map { it.course }
        val out = ArrayList<ClassReminder>()
        val day = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        for (offset in 0 until horizonDays) {
            val dayStart = day.timeInMillis
            val week = WeekLogic.weekNumber(termStart, dayStart)
            if (week >= 1) {
                val weekday = WeekLogic.weekdayIndex(dayStart)
                for (c in composed) {
                    if (c.dayOfWeek != weekday || week !in c.weeks) continue
                    val times = PERIOD_TIMES[c.startPeriod] ?: continue
                    val parts = times.first.split(":")
                    if (parts.size != 2) continue
                    val h = parts[0].toIntOrNull() ?: continue
                    val m = parts[1].toIntOrNull() ?: continue
                    val startAt = Calendar.getInstance().apply {
                        timeInMillis = dayStart
                        set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                    }.timeInMillis
                    val triggerAt = startAt - lead
                    if (startAt <= now || triggerAt <= now) continue
                    val endHm = PERIOD_TIMES[c.endPeriod]?.second ?: ""
                    val periods = if (c.endPeriod > c.startPeriod) "第${c.startPeriod}-${c.endPeriod}节" else "第${c.startPeriod}节"
                    out.add(ClassReminder(triggerAt, startAt, c.name, c.place, periods, times.first, endHm))
                }
            }
            day.add(Calendar.DAY_OF_YEAR, 1)
        }
        return out.sortedWith(compareBy({ it.startAt }, { it.courseName }, { it.periods }))
    }
}
