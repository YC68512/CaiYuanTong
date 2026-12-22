package com.caityuantong.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable

/**
 * 轻量页面导航（不引入 navigation 库）。
 *
 * 结构：四个 Tab 常驻；每个 Tab 至多打开一个二级页（[LifePage] / [StudyPage] / [MePage]），
 * 全屏页（[AppPage]）盖在四个 Tab 之上；返回即回到上一层。
 * 目前没有「二级页里再进三级页」的情况，所以用「当前页面」一个可保存状态就够了，不需要页面栈；
 * 等真出现嵌套，再在 [rememberPageState] 之上加栈也不迟。
 *
 * 新增二级页：在对应枚举里加一项，再在页面的 `when` 分支里加一段；入口处写 `page = XxxPage.YYY`。
 * 不再为每个页面单独加一个布尔值，也就不会出现「两个页面同时为 true」的状态。
 *
 * 注意：教务 / 学习通 / 一卡通的 WebView 页面由各自 ViewModel 的 `showXxxWeb` 状态驱动
 * （登录、读取完成后的自动关闭都要跟着 ViewModel 走），不在这套 UI 导航里。
 */

/** 全屏页面（盖住四个 Tab 与底栏）。 */
enum class AppPage { ABOUT, PERSONALIZATION }

/** 生活页的二级页。 */
enum class LifePage {
    PAY_CODE, LAUNDRY_SCAN, ELECTRICITY_WEB, EXPRESS, CARD_HISTORY, OFFICE_ENTRIES, ENCYCLOPEDIA, CAMPUS_MAP,
}

/** 学习页的二级页。 */
enum class StudyPage { NOTICES }

/** 我的页的二级页。 */
enum class MePage { DIAGNOSTICS }

/** 外部入口（通知点击等）带来的跳转意图：由 App 落到对应 Tab，再由目标页面消费后清空。 */
enum class DeepLink { LAUNDRY }

/** 记住当前二级页（null = 显示 Tab 主页面）；进程被杀后能恢复。 */
@Composable
fun <T : Enum<T>> rememberPageState(): MutableState<T?> = rememberSaveable { mutableStateOf<T?>(null) }
