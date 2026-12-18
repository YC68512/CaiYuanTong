package com.caityuantong.app.data.laundry

import android.app.Activity
import com.alipay.sdk.app.PayTask
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 支付宝官方 Android SDK 的最小封装。
 * - 只把服务端返回的支付参数交给 PayTask.payV2，由支付宝 SDK 自己展示收银台并验证签名；
 * - App 不接触银行卡、支付密码或支付宝账号凭据，不记录订单参数、签名或 SDK 原始返回内容；
 * - payV2 必须在线程中调用，这里固定放到 IO 线程，返回值只提取 resultStatus。
 */
object LaundryAlipay {
    suspend fun pay(activity: Activity, orderParam: String): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val map: Map<String, String> = PayTask(activity).payV2(orderParam, true)
            map["resultStatus"]?.toIntOrNull() ?: -1
        }
    }
}
