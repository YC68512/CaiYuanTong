package com.caityuantong.app.data.xuexitong

import android.content.Context
import android.content.Intent
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.caityuantong.app.core.AppLog
import com.caityuantong.app.core.SecureSessionStore
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** 同一进程内防止手动读取与后台刷新同时请求学习通。 */
object RefreshGate {
    val xtRunning = AtomicBoolean(false)
}

/**
 * 学习通自动刷新：
 *  - 后台周期约 2 小时（WorkManager 不保证精确整点，小米省电策略可能延后）；
 *  - App 打开时如果距上次成功超过 90 分钟，补读一次；
 *  - 手动读取刚成功过则定时任务跳过，不重复请求；
 *  - 触发 9010 风控/安全验证后暂停后台刷新 6 小时，等冷却结束再试；
 *  - 只使用加密保存的 WebView Cookie，只读，不保存新结果之外的通知原文；
 *  - 所有网络类型（Wi-Fi/移动网络）均可触发，不要求充电。
 */
object XuexitongAutoRefresh {
    const val INTERVAL_MS = 2L * 60 * 60 * 1000
    const val STALE_MS = 90L * 60 * 1000
    const val ACTION_XT_UPDATED = "com.caityuantong.app.action.XT_UPDATED"
    private const val PAUSE_MS = 6L * 60 * 60 * 1000
    private const val PREFS = "cy_xt_auto_refresh_v1"
    private const val KEY_PAUSE_UNTIL = "pause_until"
    private const val KEY_LAST_ATTEMPT = "last_attempt"
    private const val ATTEMPT_GUARD_MS = 15L * 60 * 1000
    private const val WORK_PERIODIC = "cyt_xt_auto_refresh_periodic"
    private const val WORK_ONESHOT = "cyt_xt_auto_refresh_oneshot"

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isPaused(ctx: Context, now: Long = System.currentTimeMillis()): Boolean = prefs(ctx).getLong(KEY_PAUSE_UNTIL, 0L) > now

    fun markRateLimited(ctx: Context, now: Long = System.currentTimeMillis()) {
        prefs(ctx).edit().putLong(KEY_PAUSE_UNTIL, now + PAUSE_MS).apply()
        AppLog.i("学习通自动刷新：触发频率/安全验证，后台刷新暂停 6 小时")
    }

    fun clearPause(ctx: Context) {
        prefs(ctx).edit().remove(KEY_PAUSE_UNTIL).apply()
    }

    fun ensureScheduled(ctx: Context) {
        try {
            val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            val request = PeriodicWorkRequestBuilder<XuexitongRefreshWorker>(2, TimeUnit.HOURS)
                .setConstraints(constraints)
                .setInitialDelay(2, TimeUnit.HOURS)
                .build()
            WorkManager.getInstance(ctx.applicationContext).enqueueUniquePeriodicWork(WORK_PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
        } catch (e: Exception) {
            AppLog.w("学习通自动刷新：安排周期任务失败 ${e.javaClass.simpleName}")
        }
    }

    /** App 打开/回到前台时调用：只有超过 90 分钟未成功才真正请求。 */
    fun onAppForeground(ctx: Context) {
        try {
            val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            val request = OneTimeWorkRequestBuilder<XuexitongRefreshWorker>().setConstraints(constraints).build()
            WorkManager.getInstance(ctx.applicationContext).enqueueUniqueWork(WORK_ONESHOT, ExistingWorkPolicy.KEEP, request)
        } catch (e: Exception) {
            AppLog.w("学习通自动刷新：安排前台补读失败 ${e.javaClass.simpleName}")
        }
    }

    /** 供 Worker 调用；返回是否真的发起了一次同步。 */
    fun runIfDue(ctx: Context): Boolean {
        val app = ctx.applicationContext
        val now = System.currentTimeMillis()
        val cache = XtCacheStore(app).load()
        if (now - (cache?.lastSync ?: 0L) < STALE_MS) return false
        if (isPaused(app, now)) return false
        if (now - prefs(app).getLong(KEY_LAST_ATTEMPT, 0L) < ATTEMPT_GUARD_MS) return false
        val cookie = SecureSessionStore(app).loadXuexitongCookie() ?: return false
        if (!RefreshGate.xtRunning.compareAndSet(false, true)) return false
        return try {
            prefs(app).edit().putLong(KEY_LAST_ATTEMPT, now).apply()
            AppLog.i("学习通自动刷新：开始读取（距上次成功 ${((now - (cache?.lastSync ?: 0L)) / 60000L)} 分钟）")
            when (val result = XuexitongSyncEngine(app).sync(cookie, scanAll = false)) {
                is XtSyncResult.Ok -> {
                    val successAt = System.currentTimeMillis()
                    val notices = if (result.noticesFailed) cache?.notices.orEmpty() else result.notices
                    XtCacheStore(app).save(
                        XtCacheStore.Cache(
                            items = result.items, notices = notices, lastSync = successAt,
                            succeeded = result.succeeded, total = result.total, failedCourses = result.failed,
                            noticesFailed = result.noticesFailed, scopeLabel = result.scopeLabel,
                        )
                    )
                    if (result.rateLimited) markRateLimited(app, successAt) else clearPause(app)
                    app.sendBroadcast(Intent(ACTION_XT_UPDATED).setPackage(app.packageName))
                    AppLog.i("学习通自动刷新：完成，成功 ${result.succeeded}/${result.total} 门，通知失败=${result.noticesFailed}")
                    true
                }
                is XtSyncResult.Err -> {
                    if (result.rateLimited || result.verifyRequired) markRateLimited(app)
                    AppLog.i("学习通自动刷新：未更新 ${result.message.take(120)}")
                    false
                }
            }
        } catch (e: Exception) {
            AppLog.w("学习通自动刷新：异常 ${e.javaClass.simpleName}")
            false
        } finally {
            RefreshGate.xtRunning.set(false)
        }
    }
}

class XuexitongRefreshWorker(appContext: Context, params: WorkerParameters) : Worker(appContext, params) {
    override fun doWork(): Result {
        return try {
            XuexitongAutoRefresh.runIfDue(applicationContext)
            Result.success()
        } catch (e: Exception) {
            AppLog.w("学习通自动刷新：Worker 异常 ${e.javaClass.simpleName}")
            Result.success()
        }
    }
}
