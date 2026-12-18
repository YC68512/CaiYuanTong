package com.caityuantong.app.reminder

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.caityuantong.app.MainActivity
import com.caityuantong.app.R
import com.caityuantong.app.core.AppLog
import com.caityuantong.app.data.TermPrefs
import com.caityuantong.app.data.Timetable
import com.caityuantong.app.data.TimetableStore
import com.caityuantong.app.data.adjust.AdjustmentStore
import com.caityuantong.app.data.reminder.ReminderPlanner
import com.caityuantong.app.ui.WeekLogic
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 最近一次排期摘要，用于「我的」页面显示状态。 */
data class ReminderSummary(
    val count: Int,
    val nextTriggerAt: Long?,
    val nextCourse: String?,
    val exact: Boolean,
)

/**
 * 上课提醒调度器：按本机课表 + 本机调整，把未来 14 天内的上课提醒交给系统 AlarmManager。
 * - 同一时刻开始的课合并成一条通知；
 * - 系统允许精确闹钟时用 setExactAndAllowWhileIdle，否则退化为 setAndAllowWhileIdle（可能延迟）；
 * - 每次触发后会重新排期未来 14 天（滚动窗口）；重启、改时间、改课表/调整/设置也会重排。
 */
object ClassReminderScheduler {
    const val ACTION_CLASS_REMINDER = "com.caityuantong.app.action.CLASS_REMINDER"
    const val EXTRA_LINES = "lines"
    const val EXTRA_START_AT = "startAt"
    private const val REQ_BASE = 52000
    private const val MAX_ALARMS = 120
    const val HORIZON_DAYS = 14

    fun rescheduleIfEnabled(ctx: Context) {
        if (ReminderPrefs.isEnabled(ctx)) schedule(ctx) else cancel(ctx)
    }

    /** 只读取数据和排期计算，不真正写入闹钟；给界面显示下一次提醒。 */
    fun preview(ctx: Context): ReminderSummary? {
        if (!ReminderPrefs.isEnabled(ctx)) return null
        val data = loadData(ctx) ?: return ReminderSummary(0, null, null, canExact(ctx))
        val reminders = ReminderPlanner.upcoming(
            data.first.courses, data.second, data.third, System.currentTimeMillis(), ReminderPrefs.leadMinutes(ctx), HORIZON_DAYS,
        )
        val first = reminders.firstOrNull()
        return ReminderSummary(
            count = reminders.map { it.startAt }.distinct().size,
            nextTriggerAt = first?.triggerAt, nextCourse = first?.courseName, exact = canExact(ctx),
        )
    }

    private fun canExact(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val am = ctx.getSystemService(AlarmManager::class.java)
        return am.canScheduleExactAlarms()
    }

    /** 取消本 App 之前安排的全部上课提醒（只动本功能自己的 PendingIntent）。 */
    fun cancel(ctx: Context) {
        try {
            val am = ctx.getSystemService(AlarmManager::class.java)
            val prefs = ReminderPrefs.alarmPrefs(ctx)
            val codes = prefs.getStringSet(ReminderPrefs.KEY_SCHEDULED_CODES, emptySet()) ?: emptySet()
            for (s in codes) {
                val code = s.toIntOrNull() ?: continue
                val intent = Intent(ctx, ClassReminderReceiver::class.java).setAction(ACTION_CLASS_REMINDER)
                val pi = PendingIntent.getBroadcast(ctx, code, intent, PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
                if (pi != null) { am.cancel(pi); pi.cancel() }
            }
            prefs.edit().remove(ReminderPrefs.KEY_SCHEDULED_CODES).apply()
        } catch (e: Exception) {
            AppLog.w("上课提醒：取消旧提醒失败 ${e.javaClass.simpleName}: ${e.message}")
        }
    }

    /** 重排未来 14 天的提醒；未开启时只取消不安排。返回排期摘要。 */
    fun schedule(ctx: Context): ReminderSummary {
        cancel(ctx)
        val lead = ReminderPrefs.leadMinutes(ctx)
        val exact = canExact(ctx)
        if (!ReminderPrefs.isEnabled(ctx)) return ReminderSummary(0, null, null, exact)
        return try {
            val data = loadData(ctx) ?: return ReminderSummary(0, null, null, exact)
            val now = System.currentTimeMillis()
            val reminders = ReminderPlanner.upcoming(data.first.courses, data.second, data.third, now, lead, HORIZON_DAYS)
            val am = ctx.getSystemService(AlarmManager::class.java)
            val prefs = ReminderPrefs.alarmPrefs(ctx)
            val codes = HashSet<String>()
            var count = 0
            // 同一开始时刻的多门课合并成一个闹钟、一条通知
            val groups = reminders.take(MAX_ALARMS).groupBy { it.startAt }.values.toList()
            for ((idx, group) in groups.withIndex()) {
                val first = group.first()
                val lines = group.map { r ->
                    r.courseName + "（" + listOfNotNull(r.periods, r.place.takeIf { it.isNotBlank() }).joinToString(" · ") + "）" + " · ${r.startHm} 开始"
                }.distinct()
                val code = REQ_BASE + idx
                val intent = Intent(ctx, ClassReminderReceiver::class.java).setAction(ACTION_CLASS_REMINDER)
                    .putStringArrayListExtra(EXTRA_LINES, ArrayList(lines))
                    .putExtra(EXTRA_START_AT, first.startAt)
                val pi = PendingIntent.getBroadcast(ctx, code, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, first.triggerAt, pi)
                else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, first.triggerAt, pi)
                codes.add(code.toString())
                count += 1
            }
            prefs.edit().putStringSet(ReminderPrefs.KEY_SCHEDULED_CODES, codes).putBoolean(ReminderPrefs.KEY_EXACT, exact).apply()
            val first = reminders.firstOrNull()
            val fmt = SimpleDateFormat("MM-dd HH:mm", Locale.US)
            AppLog.i("上课提醒：已安排 $count 个提醒（提前 $lead 分钟，精确=$exact），下一次 ${first?.let { fmt.format(Date(it.triggerAt)) + " " + it.courseName } ?: "未来 $HORIZON_DAYS 天没有课"}")
            ReminderSummary(count, first?.triggerAt, first?.courseName, exact)
        } catch (e: Exception) {
            AppLog.w("上课提醒：排期失败 ${e.javaClass.simpleName}: ${e.message}")
            ReminderSummary(0, null, null, exact)
        }
    }

    /**
     * 取当前应提醒的学期课表（按今天日期处于 1–30 周的学期优先，避免用户翻看往年学期影响提醒）、
     * 开学日期（课表里没有就用内置校历/用户设置补上）和该学期的本机调整。
     */
    private fun loadData(ctx: Context): Triple<Timetable, String, List<com.caityuantong.app.data.adjust.ScheduleAdjustment>>? {
        val store = TimetableStore(ctx)
        val adjStore = AdjustmentStore(ctx)
        val now = System.currentTimeMillis()
        val all = store.terms().mapNotNull { (xnm, term) -> store.load(xnm, term) }
        fun resolve(t: Timetable): String = t.term.termStart.trim().ifBlank { TermPrefs.knownTermStart(t.term.xnm, t.term.term) }.ifBlank { TermPrefs.getStart(ctx).trim() }
        val active = all.firstOrNull { t ->
            val ts = WeekLogic.parseDate(resolve(t))
            ts != null && WeekLogic.weekNumber(ts, now) in 1..30
        }
        val chosen = active ?: store.currentTerm()?.let { (xnm, term) -> store.load(xnm, term) } ?: all.firstOrNull() ?: return null
        val start = resolve(chosen)
        val adjustments = adjStore.load(chosen.term.xnm, chosen.term.term)
        return Triple(chosen, start, adjustments)
    }
}

/** 负责真正发出通知（系统通知权限被禁用时返回 false，不假装成功）。 */
object ClassReminderNotifier {
    const val CHANNEL_ID = "class_reminders"

    fun hasPermission(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED

    private fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(CHANNEL_ID, "上课提醒", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "按设定时间在课前提醒；可在系统设置里关闭"
        }
        nm.createNotificationChannel(channel)
    }

    /** @return true 已交给系统通知栏；false 表示没有通知权限或系统拒绝。 */
    fun show(ctx: Context, lines: List<String>, startAt: Long, leadMinutes: Int, test: Boolean = false): Boolean {
        if (lines.isEmpty() || !hasPermission(ctx)) return false
        return try {
            ensureChannel(ctx)
            val title = when {
                test -> "上课提醒测试"
                lines.size > 1 -> "还有 $leadMinutes 分钟上课 · ${lines.size} 门课"
                else -> "还有 $leadMinutes 分钟上课"
            }
            val content = Intent(ctx, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pi = PendingIntent.getActivity(ctx, 52001, content, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val n = NotificationCompat.Builder(ctx, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(lines.first())
                .setStyle(NotificationCompat.BigTextStyle().bigText(lines.joinToString("\n")))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val id = if (test) 52999 else (startAt / 60_000L).toInt()
            nm.notify(id, n)
            true
        } catch (e: Exception) {
            AppLog.w("上课提醒：通知发送失败 ${e.javaClass.simpleName}: ${e.message}")
            false
        }
    }
}

/** AlarmManager 到时触发：发通知，然后滚动重排未来 14 天。 */
class ClassReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        try {
            if (intent.action != ClassReminderScheduler.ACTION_CLASS_REMINDER) return
            if (!ReminderPrefs.isEnabled(ctx)) return
            val lines = intent.getStringArrayListExtra(ClassReminderScheduler.EXTRA_LINES).orEmpty()
            if (lines.isEmpty()) return
            val ok = ClassReminderNotifier.show(ctx, lines, intent.getLongExtra(ClassReminderScheduler.EXTRA_START_AT, 0L), ReminderPrefs.leadMinutes(ctx))
            AppLog.i("上课提醒：触发（${lines.size} 门课），通知已显示=$ok")
            ClassReminderScheduler.schedule(ctx)
        } catch (e: Exception) {
            AppLog.w("上课提醒：处理触发失败 ${e.javaClass.simpleName}: ${e.message}")
        }
    }
}

/** 重启、系统改时间/时区、App 更新后重新安排提醒。 */
class ClassReminderSystemReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action in setOf(
                Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
                Intent.ACTION_MY_PACKAGE_REPLACED,
            )) {
            AppLog.i("上课提醒：系统事件 $action，重新检查提醒")
            ClassReminderScheduler.rescheduleIfEnabled(ctx)
        }
    }
}
