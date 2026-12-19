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
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.caityuantong.app.MainActivity
import com.caityuantong.app.R
import com.caityuantong.app.core.AppLog
import com.caityuantong.app.core.SecureSessionStore
import com.caityuantong.app.data.laundry.LaundryClient
import com.caityuantong.app.data.laundry.LaundryOrder
import com.caityuantong.app.data.laundry.LaundryOrderStatus
import com.caityuantong.app.data.laundry.LaundryProtocol
import com.caityuantong.app.data.laundry.LaundryTime
import java.util.UUID
import java.util.concurrent.TimeUnit

/** 一台正在进行的洗衣，用于安排完成提醒；只含展示字段和哈希键，不含订单号明文。 */
data class LaundryFinishWatch(
    val key: String,
    val machineName: String,
    val shopName: String,
    val modeName: String,
    val endAtMillis: Long?,
)

/**
 * 洗衣完成后台提醒（本地、只读核验）：
 * - ViewModel 每次刷新官方进行中订单时同步一次：安排/更新时间，订单不再进行中则撤销；
 * - WorkManager 在官方预计结束时间后联网只读核验；若官方状态仍为进行中，按退避再查；
 * - 只有官方订单详情确认已完成(status=3)才发「洗完了」通知；不根据本地倒计时归零猜测完成；
 * - 订单标识以 SHA-256 截断哈希保存，不落盘订单号；令牌仍由 SecureSessionStore 密文提供；
 * - 退出胖乖账号、令牌失效、回到前台发现已结束会清理安排；系统省电可能延后实际通知时间。
 */
object LaundryFinishReminder {
    private const val PREFS = "cy_laundry_finish_v1"
    private const val KEY_TRACKED = "tracked_keys"
    private const val PREFIX = "w_"
    private const val CHANNEL = "laundry_wash_complete"
    private const val MAX_RETRIES = 8

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun workName(key: String) = "laundry_finish_${key.take(24)}"
    private fun notifyId(key: String): Int = 53200 + (key.hashCode() and 0x3FF)

    fun keyOf(order: LaundryOrder): String = LaundryProtocol.sha256Hex(order.id.ifBlank { order.orderNo.ifBlank { "${order.createTime}|${order.machineName}" } }).take(24)

    fun hasNotificationPermission(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /**
     * 与官方进行中列表同步。只对能拿到预计结束时间的订单安排任务；时间变化超过10秒才重新安排。
     * 已不在列表里的订单撤销任务与未读通知。
     */
    fun sync(ctx: Context, watches: List<LaundryFinishWatch>) {
        val app = ctx.applicationContext
        val p = prefs(app)
        val oldKeys = (p.getStringSet(KEY_TRACKED, emptySet()) ?: emptySet()).toMutableSet()
        val valid = watches.filter { it.key.isNotBlank() && it.endAtMillis != null && it.endAtMillis > 0L }.distinctBy { it.key }
        val newKeys = valid.map { it.key }.toSet()
        for (gone in oldKeys - newKeys) clearWatch(app, gone)
        val tracked = (oldKeys intersect newKeys).toMutableSet()
        for (w in valid) {
            val key = w.key
            val end = w.endAtMillis ?: continue
            val prevEnd = p.getLong("${PREFIX}${key}_end", 0L)
            val metaChanged = p.getString("${PREFIX}${key}_machine", null) != w.machineName ||
                p.getString("${PREFIX}${key}_shop", null) != w.shopName || p.getString("${PREFIX}${key}_mode", null) != w.modeName
            if (metaChanged) {
                p.edit().putString("${PREFIX}${key}_machine", w.machineName).putString("${PREFIX}${key}_shop", w.shopName)
                    .putString("${PREFIX}${key}_mode", w.modeName).apply()
            }
            // 同一截止时间不重复入队；首次/官方延长或提前超过10秒则替换任务并清零重试计数。
            if (prevEnd == 0L || kotlin.math.abs(prevEnd - end) > 10_000L) schedule(app, key, end, resetAttempts = prevEnd == 0L)
            tracked.add(key)
        }
        p.edit().putStringSet(KEY_TRACKED, tracked).apply()
    }

    private fun schedule(app: Context, key: String, endAtMillis: Long, resetAttempts: Boolean) {
        val p = prefs(app)
        val editor = p.edit().putLong("${PREFIX}${key}_end", endAtMillis)
        if (resetAttempts) editor.remove("${PREFIX}${key}_attempts")
        editor.apply()
        val delay = (endAtMillis - System.currentTimeMillis()).coerceAtLeast(500L)
        val data = Data.Builder().putString("key", key).build()
        val request = OneTimeWorkRequestBuilder<LaundryFinishCheckWorker>()
            .setInputData(data)
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .addTag("laundry_finish")
            .build()
        runCatching { WorkManager.getInstance(app).enqueueUniqueWork(workName(key), ExistingWorkPolicy.REPLACE, request) }
        AppLog.i("洗衣完成提醒：已安排后台核验，距官方预计结束约${(delay / 1000L).coerceAtLeast(1L)}秒")
    }

    private fun clearWatch(app: Context, key: String) {
        runCatching { WorkManager.getInstance(app).cancelUniqueWork(workName(key)) }
        val p = prefs(app)
        val ed = p.edit()
        for (suffix in listOf("_machine", "_shop", "_mode", "_end", "_attempts")) ed.remove("${PREFIX}${key}$suffix")
        val set = (p.getStringSet(KEY_TRACKED, emptySet()) ?: emptySet()).toMutableSet()
        set.remove(key)
        ed.putStringSet(KEY_TRACKED, set).apply()
        runCatching { (app.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)?.cancel(notifyId(key)) }
    }

    /** 退出胖乖/logout 或明确退出时清理全部安排；不触碰空闲提醒的偏好/任务。 */
    fun clearAll(ctx: Context) {
        val app = ctx.applicationContext
        val p = prefs(app)
        val keys = (p.getStringSet(KEY_TRACKED, emptySet()) ?: emptySet()).toMutableSet()
        for (k in keys) {
            runCatching { WorkManager.getInstance(app).cancelUniqueWork(workName(k)) }
            runCatching { (app.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)?.cancel(notifyId(k)) }
        }
        p.edit().clear().apply()
        AppLog.i("洗衣完成提醒：已清理全部后台安排")
    }

    private fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL) != null) return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "洗衣完成提醒", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "你正在使用的洗衣机完成洗衣后通知"
        })
    }

    private fun label(raw: String?): String = raw.orEmpty().trim().takeUnless { it.equals("null", ignoreCase = true) }.orEmpty()

    @SuppressLint("MissingPermission")
    private fun notifyComplete(ctx: Context, key: String): Boolean {
        if (!hasNotificationPermission(ctx)) return false
        val p = prefs(ctx)
        val machine = label(p.getString("${PREFIX}${key}_machine", "")).ifBlank { "洗衣机" }
        val machineLabel = if (machine.all { it.isDigit() }) "${machine}号洗衣机" else machine
        val shop = label(p.getString("${PREFIX}${key}_shop", ""))
        val mode = label(p.getString("${PREFIX}${key}_mode", "")).ifBlank { "洗衣" }
        return try {
            ensureChannel(ctx)
            val title = "$machineLabel 洗完了"
            val body = listOf(shop, mode).filter { it.isNotBlank() }.joinToString(" · ") + " 已完成，记得及时取衣。"
            val content = Intent(ctx, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_OPEN_LAUNDRY, true)
            }
            val pi = PendingIntent.getActivity(ctx, notifyId(key), content, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val n = NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()
            NotificationManagerCompat.from(ctx).notify(notifyId(key), n)
            true
        } catch (e: Exception) {
            AppLog.w("洗衣完成提醒：通知发送失败 ${e.javaClass.simpleName}")
            false
        }
    }

    internal fun checkOnce(ctx: Context, key: String): Outcome {
        val app = ctx.applicationContext
        val p = prefs(app)
        if (!(p.getStringSet(KEY_TRACKED, emptySet()) ?: emptySet()).contains(key)) return Outcome.NoLongerTracked
        if (!hasNotificationPermission(app)) { clearWatch(app, key); return Outcome.NoPermission }
        val session = SecureSessionStore(app).loadLaundry()
        if (session == null) { clearWatch(app, key); return Outcome.SessionMissing }
        val client = LaundryClient()
        val orders = try {
            val all = ArrayList<LaundryOrder>()
            for (page in 1..5) {
                val chunk = client.fetchOrders(session.token, page, 50)
                all.addAll(chunk)
                if (chunk.isEmpty() || all.any { keyOf(it) == key }) break
            }
            all
        } catch (e: Exception) {
            val msg = e.message.orEmpty()
            if (msg.contains("登录已过期") || msg.contains("登录已失效") || msg.contains("重新登录")) {
                SecureSessionStore(app).clearLaundry()
                clearWatch(app, key)
                return Outcome.SessionMissing
            }
            return retryLater(app, key, "订单列表读取失败")
        }
        val order = orders.firstOrNull { keyOf(it) == key }
        if (order == null) {
            // 订单列表未找到：可能是分页/平台调整，也可能是订单已从列表移除；不猜测完成，有限重试后放弃。
            return retryLater(app, key, "订单列表中暂未找到")
        }
        val detail: LaundryOrderStatus? = try {
            client.fetchOrderStatus(session.token, order.orderNo, order.id)
        } catch (e: Exception) {
            val msg = e.message.orEmpty()
            if (msg.contains("登录已过期") || msg.contains("登录已失效") || msg.contains("重新登录")) {
                SecureSessionStore(app).clearLaundry(); clearWatch(app, key); return Outcome.SessionMissing
            }
            null
        }
        val status = detail?.orderStatus ?: order.orderStatus
        if (status == 3) {
            val shown = notifyComplete(app, key)
            if (shown) AppLog.i("洗衣完成提醒：官方订单已完成，通知已显示")
            clearWatch(app, key)
            return if (shown) Outcome.Notified else Outcome.NoPermission
        }
        if (status != 2) {
            // 已不再是进行中（待支付/超时/取消等），不伪造完成提醒。
            clearWatch(app, key)
            return Outcome.EndedWithoutCompletion
        }
        // 官方仍为进行中：若预计结束时间被延长，根据最新时间重新安排；否则退避后继续只读核验。
        val latestEnd = LaundryTime.parseLocalMillis(detail?.completeTime)
        val storedEnd = p.getLong("${PREFIX}${key}_end", 0L)
        if (latestEnd != null && latestEnd > System.currentTimeMillis() + 10_000L && kotlin.math.abs(latestEnd - storedEnd) > 10_000L) {
            schedule(app, key, latestEnd, resetAttempts = true)
            return Outcome.Rescheduled
        }
        return retryLater(app, key, "官方订单仍为进行中")
    }

    private fun retryLater(app: Context, key: String, reason: String): Outcome {
        val p = prefs(app)
        val n = p.getInt("${PREFIX}${key}_attempts", 0) + 1
        if (n > MAX_RETRIES) {
            AppLog.w("洗衣完成提醒：$reason，重试已达上限，停止自动核验（可在 App 内查看）")
            clearWatch(app, key)
            return Outcome.GaveUp
        }
        p.edit().putInt("${PREFIX}${key}_attempts", n).apply()
        AppLog.i("洗衣完成提醒：$reason，稍后第 $n 次只读核验")
        return Outcome.Retry
    }

    enum class Outcome { Notified, NoLongerTracked, NoPermission, SessionMissing, EndedWithoutCompletion, Rescheduled, Retry, GaveUp }
}

/** 后台到点核验 Worker：只读订单列表/详情，确认 status=3 才通知。 */
class LaundryFinishCheckWorker(appContext: Context, params: WorkerParameters) : Worker(appContext, params) {
    override fun doWork(): Result {
        val key = inputData.getString("key") ?: return Result.success()
        return try {
            when (LaundryFinishReminder.checkOnce(applicationContext, key)) {
                LaundryFinishReminder.Outcome.Retry -> Result.retry()
                else -> Result.success()
            }
        } catch (e: Exception) {
            AppLog.w("洗衣完成提醒：后台核验异常 ${e.javaClass.simpleName}")
            Result.retry()
        }
    }
}
