package com.caityuantong.app.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * 悬浮底栏的占位高度（底栏高度 + 离手势条间距 + 导航条 + 呼吸，数值统一在 theme/Tokens.kt 的 Bar 里）。
 *
 * 底栏悬浮在内容之上，内容会从胶囊下方与两侧穿过；四个 Tab 的滚动容器末尾补这份留白，
 * 保证滚到最底时最后一张卡片能完整露在底栏上方。
 */
val LocalBottomBarInset = compositionLocalOf { 0.dp }

@Composable
fun BottomBarSpacer(modifier: Modifier = Modifier) {
    Spacer(modifier.height(LocalBottomBarInset.current))
}

/**
 * 嵌在主界面 Scaffold 内的二级页（从四个 Tab 内部切换显示、底栏仍悬浮在它们之上的页面）。
 *
 * 这些页面已经被外层内容区的 padding 避开了状态栏和左右系统栏，不能再调用 systemBarsPadding()，
 * 否则状态栏留白会叠加两次。外层为了玻璃底栏透视故意不处理底部，所以这里只需补上：
 * 悬浮底栏 + 离手势条 + 系统导航条 + 呼吸（见 theme/Tokens.kt 的 Bar）。
 */
@Composable
fun Modifier.embeddedSecondaryPageInset(): Modifier = padding(bottom = LocalBottomBarInset.current)
