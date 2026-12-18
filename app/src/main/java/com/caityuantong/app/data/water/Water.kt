package com.caityuantong.app.data.water

import java.security.MessageDigest
import java.util.Locale

/** 慧生活798 的一次设备路登录会话（只保存在内存，不写磁盘）。 */
data class WaterSession(val token: String, val uid: String = "", val phoneMasked: String = "")

data class WaterDevice(val id: String, val name: String, val status: Int? = null) {
    /** 参考协议口径：99 空闲，其余数字正在出水；null 表示本次状态没读到，不猜成空闲。 */
    val statusLabel: String get() = when (status) { null -> "状态未读到"; 99 -> "空闲"; else -> "使用中" }
    val idle: Boolean get() = status == 99
}

data class WaterBill(
    val id: String,
    val at: Long,
    val money: Double?,
    val deviceId: String,
    val kind: Int?,
    val message: String,
)

/**
 * 慧生活798协议常量与纯函数（只读查询用；不含积分任务/签到/启动/充值）。
 * 协议流程参考 MIT 项目 hangyuantong 的 water.py：https://cnb.cool/Hobson2233/hangyuantong
 */
object WaterProtocol {
    const val GATEWAY = "https://i.ilife798.com/api/v1"
    const val OFFICIAL_VERSION = "3.1.9"
    const val USER_AGENT = "Android_ilife798_$OFFICIAL_VERSION"
    const val APPLICATION_TYPE_DEVICE = "1,1"
    const val VERSION_DEVICE = OFFICIAL_VERSION
    const val SALT_APP = "AbCdEfGhIjKlMnOpQrStUvWxYz12345"

    fun md5Hex(raw: String): String {
        val d = MessageDigest.getInstance("MD5").digest(raw.toByteArray(Charsets.UTF_8))
        return d.joinToString("") { String.format(Locale.US, "%02x", it) }
    }

    /** 设备路登录签名：md5("authCode=" + 短信验证码 + "&un=" + 手机号 + 盐)。与参考实现一致。 */
    fun signLogin(phone: String, smsCode: String): String = md5Hex("authCode=$smsCode&un=$phone$SALT_APP")

    fun maskPhone(phone: String): String {
        val p = phone.trim()
        return if (p.length >= 7) p.take(3) + "****" + p.takeLast(4) else if (p.isBlank()) "" else "****"
    }

    fun numberText(v: Double?): String = v?.let { String.format(Locale.US, "%.2f", it) } ?: "未读到"
}

sealed class WaterResult<out T> {
    data class Ok<T>(val value: T) : WaterResult<T>()
    data class Err(val message: String, val authExpired: Boolean = false) : WaterResult<Nothing>()
}
