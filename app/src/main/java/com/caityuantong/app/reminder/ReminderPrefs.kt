package com.caityuantong.app.reminder

import android.content.Context

/** 上课提醒的本机设置：开关、提前分钟数。默认关闭，由用户主动开启。 */
object ReminderPrefs {
    private const val PREF = "cy_class_reminder_v1"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_LEAD = "leadMinutes"
    private fun sp(ctx: Context) = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun isEnabled(ctx: Context): Boolean = sp(ctx).getBoolean(KEY_ENABLED, false)
    fun setEnabled(ctx: Context, v: Boolean) { sp(ctx).edit().putBoolean(KEY_ENABLED, v).apply() }

    /** 提前分钟数：5 / 10 / 15 / 30，默认 15。 */
    fun leadMinutes(ctx: Context): Int = sp(ctx).getInt(KEY_LEAD, 15).let { if (it in listOf(5, 10, 15, 30)) it else 15 }
    fun setLeadMinutes(ctx: Context, v: Int) { sp(ctx).edit().putInt(KEY_LEAD, if (v in listOf(5, 10, 15, 30)) v else 15).apply() }

    const val KEY_SCHEDULED_CODES = "scheduledCodes"
    const val KEY_EXACT = "exact"
    const val ALARM_PREF = "cy_class_reminder_alarms_v1"
    fun alarmPrefs(ctx: Context) = ctx.getSharedPreferences(ALARM_PREF, Context.MODE_PRIVATE)
}
