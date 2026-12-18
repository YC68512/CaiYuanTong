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
 * 可选功能：自动读取四家快递 App 的取件通知。
 * 只有在用户在系统设置里主动授予「通知使用权」后才会收到回调。
 * 只处理菜鸟 / 拼多多 / 京东 / 顺丰这四个包名的通知；其他 App 的通知直接忽略，不记录、不上传。
 * 只保存解析出的公司、驿站、取件码、截止提示，不保存通知原文；日志也不打印取件码或通知内容。
 */
class ExpressNotificationListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        try {
            val pkg = sbn?.packageName ?: return
            val label = ExpressParser.companyForPackage(pkg) ?: return
            val n = sbn.notification ?: return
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
            val parsed = ExpressParser.parse(parts.joinToString("\n"), sourcePackage = pkg, sourceLabel = "${label}通知") ?: return
            val result = ExpressStore(this).addParsed(parsed)
            if (result.added || result.updated) {
                AppLog.i("快递通知：已从「$label」通知本机记录取件信息（不记原文/取件码）")
                ExpressStore.notifyChanged(this)
            }
        } catch (e: Exception) {
            AppLog.w("快递通知：处理失败 ${e.javaClass.simpleName}: ${e.message}")
        }
    }
}
