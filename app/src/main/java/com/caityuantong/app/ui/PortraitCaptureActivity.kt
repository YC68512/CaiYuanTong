package com.caityuantong.app.ui

import android.content.pm.ActivityInfo
import android.os.Bundle
import com.journeyapps.barcodescanner.CaptureActivity

/**
 * 扫码页固定竖屏。
 *
 * zxing-android-embedded 自带的 CaptureActivity 在库 manifest 里是 sensorLandscape，
 * 直接使用会把扫码界面转成横屏。这里用自定义子类 + manifest portrait + 锁定方向覆盖它；
 * 仅影响扫码取景 Activity，不改变 App 其他页面方向。
 */
class PortraitCaptureActivity : CaptureActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        super.onCreate(savedInstanceState)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }

    override fun onResume() {
        super.onResume()
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }
}
