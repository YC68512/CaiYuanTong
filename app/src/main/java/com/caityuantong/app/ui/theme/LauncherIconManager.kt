package com.caityuantong.app.ui.theme

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.caityuantong.app.R
import com.caityuantong.app.core.AppLog
import com.caityuantong.app.data.personalization.AppIconStyle

/** 管理桌面图标：四个 launcher activity-alias 同一时刻只启用一个。 */
object LauncherIconManager {
    private fun aliasSuffix(style: AppIconStyle): String = when (style) {
        AppIconStyle.DEFAULT -> ".LauncherDefault"
        AppIconStyle.TEAL -> ".LauncherTeal"
        AppIconStyle.SUNSET -> ".LauncherSunset"
        AppIconStyle.NIGHT -> ".LauncherNight"
    }

    fun iconRes(style: AppIconStyle): Int = when (style) {
        AppIconStyle.DEFAULT -> R.drawable.ic_launcher
        AppIconStyle.TEAL -> R.drawable.ic_launcher_teal
        AppIconStyle.SUNSET -> R.drawable.ic_launcher_sunset
        AppIconStyle.NIGHT -> R.drawable.ic_launcher_night
    }

    private fun component(ctx: Context, style: AppIconStyle) = ComponentName(ctx.packageName, ctx.packageName + aliasSuffix(style))

    private fun currentEnabled(pm: PackageManager, cn: ComponentName, style: AppIconStyle): Boolean =
        when (pm.getComponentEnabledSetting(cn)) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED -> false
            // 没有手动改过时采用 AndroidManifest 里的默认值：只有默认图标别名默认启用
            else -> style == AppIconStyle.DEFAULT
        }

    /**
     * 应用指定图标：先启用新 alias，再禁用其余 alias；不主动杀进程。
     * 部分桌面（尤其 MIUI）可能过几秒到十几秒才刷新图标，属系统行为。
     */
    fun apply(ctx: Context, style: AppIconStyle) {
        val app = ctx.applicationContext
        val pm = app.packageManager
        try {
            val target = component(app, style)
            if (!currentEnabled(pm, target, style)) {
                pm.setComponentEnabledSetting(target, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
            }
            for (other in AppIconStyle.values()) {
                if (other == style) continue
                val cn = component(app, other)
                if (currentEnabled(pm, cn, other)) {
                    pm.setComponentEnabledSetting(cn, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
                }
            }
            AppLog.i("桌面图标：已切换为「${style.label}」")
        } catch (e: Exception) {
            AppLog.w("桌面图标：切换失败 ${e.javaClass.simpleName}: ${e.message}")
        }
    }
}
