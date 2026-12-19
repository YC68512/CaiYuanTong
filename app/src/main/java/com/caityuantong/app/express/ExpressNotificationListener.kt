package com.caityuantong.app.express

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import com.caityuantong.app.core.AppLog
import com.caityuantong.app.data.express.ExpressParser
import com.caityuantong.app.data.express.ExpressStore

/** 判断「通知使用权」是否已授予本 App，并提供去系统设置的入口。 */
object ExpressNotificationAccess {
    fun isEnabled(ctx: Context): Boolean = try {
        NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)
    } catch (e: Exception) {
        false
    }

    fun openSettings(ctx: Context) {
        ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun componentName(ctx: Context) = ComponentName(ctx.packageName, ExpressNotificationListener::class.java.name)
}

/**
 * 可选功能：自动读取快递相关通知，做本机聚合。
 * 只有在用户在系统设置里主动授予「通知使用权」后才会收到回调。
 *  - 菜鸟 / 拼多多 / 京东 / 顺丰：只处理这四个包名的通知；
 *  - 微信：只处理标题或正文明确包含「物流助手」的快递服务通知，普通聊天和其他公众号一律忽略；
 *  - 只保存解析出的公司、驿站、取件码、截止提示、运单号、状态和来源，不保存通知原文；
 *  - 不保存完整物流轨迹，不联网，不上传；日志也不打印取件码、运单号或通知内容。
 */
class ExpressNotificationListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        try {
            val notification = sbn ?: return
            val pkg = notification.packageName ?: return
            val fromApp = ExpressParser.companyForPackage(pkg)
            val isWeChat = pkg == ExpressParser.WECHAT_PACKAGE
            if (fromApp == null && !isWeChat) return
            val n = notification.notification ?: return
            val extras = n.extras ?: return
            val parts = LinkedHashSet<String>()
            fun add(v: CharSequence?) {
                val s = v?.toString()?.trim().orEmpty()
                if (s.isNotEmpty()) parts.add(s)
            }
            add(extras.getCharSequence(Notification.EXTRA_TITLE))
            add(extras.getCharSequence(Notification.EXTRA_TEXT))
            add(extras.getCharSequence(Notification.EXTRA_BIG_TEXT))
            add(extras.getCharSequence(Notification.EXTRA_SUB_TEXT))
            extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.forEach { add(it) }
            if (parts.isEmpty()) return
            val joined = parts.joinToString("\n")
            if (isWeChat && !ExpressParser.isWeChatLogisticsAssistant(joined)) return
            val label = fromApp ?: "物流助手"
            val parsed = ExpressParser.parseNotice(
                joined,
                sourcePackage = pkg,
                sourceLabel = if (isWeChat) "微信物流助手" else "${label}通知",
            ) ?: return
            val now = notification.postTime.takeIf { it > 0L } ?: System.currentTimeMillis()
            val result = ExpressStore(this).addParsed(parsed, now = now)
            if (result.added || result.updated) {
                AppLog.i("快递通知：已从「$label」通知本机聚合快递信息（不记原文/取件码/运单号）")
                ExpressStore.notifyChanged(this)
            }
        } catch (e: Exception) {
            AppLog.w("快递通知：处理失败 ${e.javaClass.simpleName}: ${e.message}")
        }
    }
}
