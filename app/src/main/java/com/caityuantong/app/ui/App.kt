package com.caityuantong.app.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toIntSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.caityuantong.app.data.personalization.SplashStyle
import com.caityuantong.app.data.personalization.ThemeMode
import com.caityuantong.app.ui.theme.AppBackdrop
import com.caityuantong.app.ui.theme.Bar
import com.caityuantong.app.ui.theme.CaiYuanTheme
import kotlinx.coroutines.delay

data class TabItem(val key: String, val label: String, val icon: ImageVector)

private val TABS = listOf(
    TabItem("course", "课程", Icons.Filled.DateRange),
    TabItem("study", "学习", Icons.Filled.Star),
    TabItem("life", "生活", Icons.Filled.Home),
    TabItem("me", "我的", Icons.Filled.Person),
)

@Composable
fun CaiYuanApp(openLaundryRequest: Int = 0) {
    val personalVm: PersonalizationViewModel = viewModel()
    val personal by personalVm.settings.collectAsStateWithLifecycle()
    val systemDark = isSystemInDarkTheme()
    val darkTheme = when (personal.themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    var appPage by rememberPageState<AppPage>()
    // 冷启动时按设置显示约 1 秒启动页；进程存活期间切回 App 不会重复显示
    var showSplash by remember { mutableStateOf(personal.splashStyle != SplashStyle.NONE) }
    LaunchedEffect(showSplash) {
        if (showSplash) { delay(1000); showSplash = false }
    }

    CaiYuanTheme(darkTheme = darkTheme, palette = personal.palette, fontSizeLevel = personal.fontSize, customHue = personal.customHue) {
        val ttVm: TimetableViewModel = viewModel()
        val studyVm: StudyViewModel = viewModel()
        val xtVm: XuexitongViewModel = viewModel()
        val weatherVm: WeatherViewModel = viewModel()
        val expressVm: ExpressViewModel = viewModel()
        var tab by rememberSaveable { mutableStateOf("course") }
        var pendingDeepLink by remember { mutableStateOf<DeepLink?>(null) }
        val snackbar = remember { SnackbarHostState() }
        val ttUi by ttVm.ui.collectAsStateWithLifecycle()

        if (showSplash && personal.splashStyle != SplashStyle.NONE) {
            LaunchSplashScreen(personal)
            return@CaiYuanTheme
        }

        // 关于财院通是独立详情页，从「我的 → 关于财院通」点击进入
        if (appPage == AppPage.ABOUT) {
            AboutScreen(appIcon = personal.appIcon, onBack = { appPage = null })
            return@CaiYuanTheme
        }

        // 个性化设置是独立全屏页（不套底部导航），改动立即生效
        if (appPage == AppPage.PERSONALIZATION) {
            PersonalizationScreen(settings = personal, onUpdate = { transform -> personalVm.update(transform) }, onBack = { appPage = null })
            return@CaiYuanTheme
        }

        // 课表登录网页全屏显示（不套底部导航）；WebLoginScreen 内部已处理状态栏/导航栏留白
        if (ttUi.showWebLogin) {
            WebLoginScreen(ttVm, onExit = { ttVm.closeWebLogin() })
            return@CaiYuanTheme
        }

        LaunchedEffect(ttUi.infoMessage) {
            ttUi.infoMessage?.let { snackbar.showSnackbar(it); ttVm.consumeInfo() }
        }
        // 洗衣通知点击：记为跳转意图并切到生活页，由生活页滚动到洗衣房后清空
        LaunchedEffect(openLaundryRequest) {
            if (openLaundryRequest > 0) {
                pendingDeepLink = DeepLink.LAUNDRY
                tab = "life"
            }
        }
        val studyUi by studyVm.ui.collectAsStateWithLifecycle()
        LaunchedEffect(studyUi.info) {
            studyUi.info?.let { snackbar.showSnackbar(it); studyVm.consumeInfo() }
        }

        // 悬浮底栏占位：底栏 + 离手势条 + 导航条安全区 + 呼吸（尺寸统一在 Tokens 的 Bar 里）
        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val barInset = Bar.height + Bar.bottomGap + navBottom + Bar.breathe
        // 只有 Android 12+ 的底栏才会用到模糊层；更低版本不录制全屏离屏图层，省掉每帧一次无用 pass
        val blurEnabled = Build.VERSION.SDK_INT >= 31
        val sceneLayer = rememberGraphicsLayer()
        CompositionLocalProvider(LocalBottomBarInset provides barInset) {
            AppBackdrop(personal.backdrop, Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize()) {
                    // 底栏之下的内容先录进一个图层：悬浮底栏把它模糊后画在胶囊里；只录内容不录底栏，避免自引用
                    Box(
                        Modifier.fillMaxSize().drawWithContent {
                            if (blurEnabled) {
                                sceneLayer.record(
                                    density = this,
                                    layoutDirection = layoutDirection,
                                    size = size.toIntSize(),
                                ) { this@drawWithContent.drawContent() }
                            }
                            drawContent()
                        },
                    ) {
                        Scaffold(
                            containerColor = Color.Transparent,
                            // 顶部与左右由 Scaffold 处理；底部导航条留白交给悬浮底栏的间距，
                            // 内容才能从悬浮胶囊下方与两侧穿过去。
                            contentWindowInsets = WindowInsets.systemBars.only(
                                WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                            ),
                        ) { inner ->
                            Box(Modifier.fillMaxSize().padding(inner)) {
                                when (tab) {
                                    "course" -> CourseScreen(ttVm, ttUi, personal, onPersonalUpdate = { transform -> personalVm.update(transform) })
                                    "study" -> StudyScreen(vm = studyVm, xtVm = xtVm, ttVm = ttVm)
                                    "life" -> LifeScreen(
                                        weatherVm, expressVm,
                                        deepLink = pendingDeepLink,
                                        onDeepLinkHandled = { pendingDeepLink = null },
                                    )
                                    else -> MeScreen(
                                        ttVm, ttUi, personal = personal,
                                        onUpdatePersonal = { transform -> personalVm.update(transform) },
                                        onOpenPersonalization = { appPage = AppPage.PERSONALIZATION },
                                        onOpenAbout = { appPage = AppPage.ABOUT },
                                    )
                                }
                            }
                        }
                    }
                    CapsuleBottomBar(
                        tabs = TABS, selectedKey = tab, onSelect = { tab = it },
                        modifier = Modifier.align(Alignment.BottomCenter),
                        reduceMotion = personal.reduceMotion,
                        backdrop = if (blurEnabled) sceneLayer else null,
                    )
                    // Snackbar 抬到悬浮底栏之上
                    SnackbarHost(
                        snackbar,
                        Modifier.align(Alignment.BottomCenter)
                            .padding(bottom = barInset)
                            .padding(horizontal = 16.dp),
                    )
                }
            }
        }
    }
}
