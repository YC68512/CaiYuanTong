package com.caityuantong.app

import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.caityuantong.app.data.xuexitong.XuexitongAutoRefresh
import com.caityuantong.app.reminder.ClassReminderScheduler
import com.caityuantong.app.ui.CaiYuanApp

class MainActivity : ComponentActivity() {
    /** 通知点击传票：递增后由 Compose 切到生活页并定位洗衣房。 */
    private var openLaundryRequest by mutableStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // 系统导航栏保持透明，并关掉系统叠加的对比层：否则悬浮底栏下方会多出一层更亮的白色底板
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        consumeIntent(intent)
        // 若用户开启过上课提醒：每次打开 App 刷新一次未来 14 天的提醒（不弹通知、不打扰）
        ClassReminderScheduler.rescheduleIfEnabled(this)
        XuexitongAutoRefresh.ensureScheduled(this)
        setContent { CaiYuanApp(openLaundryRequest = openLaundryRequest) }
    }

    override fun onResume() {
        super.onResume()
        XuexitongAutoRefresh.onAppForeground(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeIntent(intent)
    }

    private fun consumeIntent(intent: Intent?) {
        val i = intent ?: return
        if (i.getBooleanExtra(EXTRA_OPEN_LAUNDRY, false)) {
            i.removeExtra(EXTRA_OPEN_LAUNDRY)
            openLaundryRequest += 1
        }
    }

    companion object {
        /** 通知点击附加此布尔值：打开生活页并定位到洗衣房。 */
        const val EXTRA_OPEN_LAUNDRY = "com.caityuantong.app.extra.OPEN_LAUNDRY"
    }
}
