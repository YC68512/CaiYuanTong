package com.caityuantong.app.laundry

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.caityuantong.app.MainActivity
import com.caityuantong.app.R
import com.caityuantong.app.core.AppLog
import com.caityuantong.app.core.SecureSessionStore
import com.caityuantong.app.data.laundry.LaundryClient
import java.util.concurrent.TimeUnit

enum class LaundryIdleTransition { NO_CHANGE_IDLE, BECAME_IDLE, BECAME_BUSY }

/** 纯状态机：只在“上一轮无空闲/未知 → 本轮空闲>0”时提醒一次；空闲持续不重复，满员后重置。 */
object LaundryIdleLogic {
    fun transition(wasIdle: Boolean, idleNow: Int): LaundryIdleTransition = when {
        idleNow <= 0 -> LaundryIdleTransition.BECAME_BUSY
        !wasIdle -> LaundryIdleTransition.BECAME_IDLE
        else -> LaundryIdleTransition.NO_CHANGE_IDLE
    }
}

/**
 * 胖乖洗衣房空闲提醒（本机、可选、单房间）。
 * - 只在用户选中某间洗衣房并手动打开提醒后启用；关闭/退出胖乖登录时立即取消。
 * - WorkManager 约每 15 分钟在联网条件下运行一次；系统省电策略可能合并或延后。
 * - 后台仅读取 fetchMachineTypes（只读），不启动/预约/付款，不保存额外账号信息。
 * - 令牌由现有 SecureSessionStore 的 Keystore 密文提供；不写日志、不发通知正文到网络。
 */
object LaundryReminder {
    const val PREFS = "cy_laundry_prefs_v1"
    const val KEY_PREFERRED_SHOP = "preferred_shop_id"
    private const val KEY_ENABLED = "idle_alert_enabled"
    private const val KEY_SHOP_ID = "idle_alert_shop_id"
    private const val KEY_SHOP_NAME = "idle_alert_shop_name"
    private const val KEY_WAS_IDLE = "idle_alert_was_idle"
    private const val WORK_PERIODIC = "laundry_idle_check_periodic_v1"
    private const val WORK_ONESHOT = "laundry_idle_check_now_v1"
    private const val CHANNEL = "laundry_idle_reminders"
    private const val NOTIFY_ID = 53101
    private const val NOTIFY_PAUSED_ID = 53102

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isEnabled(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_ENABLED, false)
    fun activeShopId(ctx: Context): String? = if (isEnabled(ctx)) prefs(ctx).getString(KEY_SHOP_ID, null)?.takeIf { it.isNotBlank() } else null
    fun activeShopName(ctx: Context): String = if (isEnabled(ctx)) prefs(ctx).getString(KEY_SHOP_NAME, "").orEmpty() else ""
    private fun wasIdle(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_WAS_IDLE, false)
    fun markWasIdle(ctx: Context, v: Boolean) { prefs(ctx).edit().putBoolean(KEY_WAS_IDLE, v).apply() }

    fun hasNotificationPermission(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /**
     * 为指定洗衣房开启提醒。若开启时已经有空闲机器，把本轮视为已“提醒过”（wasIdle=true），
     * 避免后台首次执行又发一条重复通知；等它先满员、之后再次出现空闲才提醒。
     */
    fun enable(ctx: Context, shopId: String, shopName: String, currentIdle: Int) {
        val app = ctx.applicationContext
        prefs(app).edit()
            .putBoolean(KEY_ENABLED, true)
            .putString(KEY_SHOP_ID, shopId)
            .putString(KEY_SHOP_NAME, shopName)
            .putBoolean(KEY_WAS_IDLE, currentIdle > 0)
            .apply()
        schedulePeriodic(app)
        scheduleImmediate(app)
        AppLog.i("洗衣房提醒：已开启（当前空闲=$currentIdle），后台周期检查已安排")
    }

    fun disable(ctx: Context) {
        val app = ctx.applicationContext
        prefs(app).edit().remove(KEY_ENABLED).remove(KEY_SHOP_ID).remove(KEY_SHOP_NAME).remove(KEY_WAS_IDLE).apply()
        try {
            WorkManager.getInstance(app).cancelUniqueWork(WORK_PERIODIC)
            WorkManager.getInstance(app).cancelUniqueWork(WORK_ONESHOT)
        } catch (_: Exception) { }
        runCatching { (app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NOTIFY_ID) }
        AppLog.i("洗衣房提醒：已关闭")
    }

    /** 退出胖乖账号时：退出该账号的提醒与手动房间偏好，不影响其他服务。 */
    fun clearAccountState(ctx: Context) {
        disable(ctx)
        prefs(ctx).edit().remove(KEY_PREFERRED_SHOP).apply()
    }

    private fun schedulePeriodic(ctx: Context) {
        val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        val request = PeriodicWorkRequestBuilder<LaundryIdleCheckWorker>(15, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .setInitialDelay(15, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(WORK_PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    private fun scheduleImmediate(ctx: Context) {
        val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        val request = OneTimeWorkRequestBuilder<LaundryIdleCheckWorker>().setConstraints(constraints).build()
        WorkManager.getInstance(ctx).enqueueUniqueWork(WORK_ONESHOT, ExistingWorkPolicy.REPLACE, request)
    }

    private fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL) != null) return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "洗衣房空闲提醒", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "你开启提醒的洗衣房出现空闲洗衣机时通知"
        })
    }

    private fun pendingIntent(ctx: Context, reqCode: Int): PendingIntent {
        val content = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_LAUNDRY, true)
        }
        return PendingIntent.getActivity(ctx, reqCode, content, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    /** @return true 已交给通知栏；false 表示无通知权限或被系统拒绝。 */
    @SuppressLint("MissingPermission")
    fun notifyIdle(ctx: Context, shopName: String, idle: Int, total: Int): Boolean {
        if (!hasNotificationPermission(ctx)) return false
        return try {
            ensureChannel(ctx)
            val title = "$shopName 有空闲洗衣机了"
            val body = "当前空闲 $idle 台，共 $total 台。点开财院通查看详情。"
            val n = NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent(ctx, NOTIFY_ID))
                .build()
            NotificationManagerCompat.from(ctx).notify(NOTIFY_ID, n)
            true
        } catch (e: Exception) {
            AppLog.w("洗衣房提醒：通知发送失败 ${e.javaClass.simpleName}")
            false
        }
    }

    @SuppressLint("MissingPermission")
    private fun notifyPaused(ctx: Context) {
        if (!hasNotificationPermission(ctx)) return
        runCatching {
            ensureChannel(ctx)
            val text = "胖乖登录状态失效，洗衣房空闲提醒已暂停。请打开财院通重新登录胖乖生活后再开启。"
            val n = NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("洗衣房提醒已暂停")
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent(ctx, NOTIFY_PAUSED_ID))
                .build()
            NotificationManagerCompat.from(ctx).notify(NOTIFY_PAUSED_ID, n)
        }
    }

    internal fun checkOnce(ctx: Context, fromBackground: Boolean): Outcome {
        val app = ctx.applicationContext
        if (!isEnabled(app)) return Outcome.NoLongerEnabled
        val shopId = activeShopId(app) ?: return Outcome.NoLongerEnabled
        val shopName = activeShopName(app).ifBlank { "常用洗衣房" }
        val session = SecureSessionStore(app).loadLaundry()
        if (session == null) {
            // 没有可用会话：暂停提醒并告知一次；用户重新登录后可自行再开启。
            notifyPaused(app)
            disable(app)
            return Outcome.SessionMissing
        }
        val types = try {
            LaundryClient().fetchMachineTypes(session.token, shopId)
        } catch (e: Exception) {
            val msg = e.message.orEmpty()
            if (msg.contains("登录已过期") || msg.contains("登录已失效") || msg.contains("重新登录")) {
                notifyPaused(app)
                disable(app)
                return Outcome.SessionMissing
            }
            AppLog.w("洗衣房提醒：本轮检查失败，稍后重试（${msg.take(40)}）")
            return Outcome.Error
        }
        val idle = types.sumOf { it.idleCount }
        val total = types.sumOf { it.total }
        val was = wasIdle(app)
        return when (LaundryIdleLogic.transition(was, idle)) {
            LaundryIdleTransition.BECAME_BUSY -> { markWasIdle(app, false); Outcome.Busy }
            LaundryIdleTransition.NO_CHANGE_IDLE -> Outcome.StillIdle
            LaundryIdleTransition.BECAME_IDLE -> {
                val shown = notifyIdle(app, shopName, idle, total)
                if (shown) markWasIdle(app, true)
                AppLog.i("洗衣房提醒：检测到空闲 $idle/$total，通知已显示=$shown")
                Outcome.Notified
            }
        }
    }

    enum class Outcome { NoLongerEnabled, SessionMissing, Error, Busy, StillIdle, Notified }
}

/**
 * 后台周期检查 Worker：只读该房间机型汇总。网络/服务临时失败交给 WorkManager 重试；
 * 没开启提醒或已经退出账号则不再请求网络。
 */
class LaundryIdleCheckWorker(appContext: Context, params: WorkerParameters) : Worker(appContext, params) {
    override fun doWork(): Result {
        if (!LaundryReminder.isEnabled(applicationContext)) return Result.success()
        return try {
            when (LaundryReminder.checkOnce(applicationContext, true)) {
                LaundryReminder.Outcome.Error -> Result.retry()
                else -> Result.success()
            }
        } catch (e: Exception) {
            AppLog.w("洗衣房提醒：后台检查异常 ${e.javaClass.simpleName}")
            Result.retry()
        }
    }
}
