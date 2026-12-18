package com.caityuantong.app.data.laundry

/** 胖乖生活只读会话（仅内存）。 */
data class LaundrySession(val token: String, val phoneMasked: String)

/** 胖乖生活洗衣机/订单只读模型。字段来自公开客户端观察到的返回结构；缺失一律保留 null，不猜。 */
data class LaundryOrder(
    val id: String,
    val orderNo: String,
    val orderType: Int?,
    val orderStatus: Int?,
    val createTime: String,
    val markPrice: String?,
    val payPrice: String?,
    val machineName: String,
    val shopId: String,
    val shopName: String,
    val markMinutes: Int?,
    val machineFunctionName: String,
    val parentTypeId: String,
    val completeTime: String? = null,
    val finishTime: String? = null,
) {
    val statusLabel: String get() = LaundryProtocol.orderStatusLabel(orderStatus)
}

/** 公开状态插件与真实订单里洗衣机共用的机型标识（用于从混合订单中识别洗衣类服务）。 */
const val WASHER_MACHINE_TYPE_ID = "c9892cb4-bd78-40f6-83c2-ba73383b090a"

fun LaundryOrder.isLaundryService(): Boolean {
    val func = machineFunctionName
    return parentTypeId == WASHER_MACHINE_TYPE_ID ||
        func.contains("洗") || func.contains("烘") || func.contains("脱水") || func.contains("干衣") || func.contains("鞋")
}

/** 胖乖附近洗衣房门店（只含公开看板需要的字段）。 */
data class LaundryShop(
    val id: String,
    val name: String,
    val address: String,
    val area: String,
    val freeMachine: Int?,
    val machineCount: Int?,
    val status: Int?,
)

/** 官方 H5 机器列表按机型汇总：idleCount 空闲、workingCount 使用中，总数两者相加。 */
data class LaundryMachineType(
    val machineTypeId: String,
    val name: String,
    val idleCount: Int,
    val workingCount: Int,
    val shopState: Int?,
    val openTime: String,
) {
    val total: Int get() = idleCount + workingCount
}

/** 根据胖乖门店名称/地址归到学校宿舍片区；无法识别时放「其他」。 */
fun laundryAreaOf(shop: LaundryShop): String {
    val s = shop.name + " " + shop.address
    return when {
        s.contains("雅") -> "雅苑"
        s.contains("静") -> "静苑"
        s.contains("馨") -> "馨苑"
        s.contains("怡") -> "怡苑"
        else -> "其他"
    }
}

fun laundryRoomOrder(shop: LaundryShop): Int {
    val s = shop.name + " " + shop.address
    val map = listOf("一" to 1, "二" to 2, "三" to 3, "四" to 4, "五" to 5, "六" to 6, "七" to 7, "八" to 8)
    for ((cn, n) in map) if (s.contains("雅$cn") || s.contains("雅$n") || s.contains("静$cn") || s.contains("静$n") || s.contains("馨$cn") || s.contains("馨$n") || s.contains("怡$cn") || s.contains("怡$n")) return n
    return 99
}

data class LaundryMachine(val name: String, val status: Int?) {
    val statusLabel: String get() = when (status) {
        1 -> "空闲"
        null -> "状态未读到"
        else -> "非空闲"
    }
    val idle: Boolean get() = status == 1
}

/** 扫码识别到的胖乖洗衣设备（只读展示用，不包含二维码原文）。 */
data class LaundryGoods(
    val id: String,
    val name: String,
    val orgName: String,
    val categoryName: String,
    val serviceTelephone: String = "",
    val soldState: Int? = null,
    val stockState: Int? = null,
    val orgId: Int? = null,
    val payTypes: List<Int> = emptyList(),
)

/** 创建真实订单后官方返回的订单号；只保存在内存，不写日志。 */
data class LaundryCreatedTrade(val orderId: String, val tradeNo: String, val tradeType: Int? = null)

/** 官方预支付结果（支付参数可能很长且属于交易凭据，只能在内存交给支付宝 SDK，不记录、不持久化）。 */
data class LaundryPrepay(val gateway: String, val orderParam: String, val payTypeList: List<Int> = emptyList())

/** 用于支付后核验的官方订单状态摘要（不包含支付凭据）。 */
data class LaundryOrderStatus(
    val orderStatus: Int?,
    val machineName: String = "",
    val machineFunctionName: String = "",
    val skuName: String = "",
    val payPrice: String = "",
    val shopName: String = "",
    val createTime: String = "",
    /** 官方预计完成时间；剩余倒计时以它为绝对基准，不用本地估算冒充官方值。 */
    val completeTime: String = "",
    val finishTime: String = "",
    val markMinutes: Int? = null,
)

/** 洗衣时间工具：解析胖乖返回的本地时间，以及把毫秒差格式化为倒计时；纯函数便于单测。 */
object LaundryTime {
    private val patterns = listOf("yyyy-MM-dd HH:mm:ss", "yyyy/MM/dd HH:mm:ss", "yyyy-MM-dd HH:mm")

    fun parseLocalMillis(raw: String?): Long? {
        val s = raw?.trim().orEmpty().replace('T', ' ').take(19)
        if (s.isBlank()) return null
        for (p in patterns) {
            val r = runCatching {
                java.text.SimpleDateFormat(p, java.util.Locale.US).apply { isLenient = false }.parse(s)?.time
            }.getOrNull()
            if (r != null) return r
        }
        return null
    }

    /** 向上取整到秒：还剩 0.2 秒时显示 00:01，不提前显示 00:00；到点后保持 00:00。 */
    fun formatRemaining(diffMillis: Long): String {
        if (diffMillis <= 0L) return "00:00"
        val total = ((diffMillis + 999L) / 1000L).coerceAtLeast(0L)
        val h = total / 3600L
        val m = (total % 3600L) / 60L
        val s = total % 60L
        return if (h > 0L) String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, s) else String.format(java.util.Locale.US, "%02d:%02d", m, s)
    }
}

/** 官方返回的可选洗衣模式/价格；只展示，不在本 App 内下单。 */
data class LaundrySku(
    val skuId: Int,
    val name: String,
    val feature: String,
    val price: String,
    val vipDiscountPrice: String = "",
    val discountPrice: String = "",
    val unit: String = "",
    val stockState: Int? = null,
)

/** 从胖乖机器二维码 URL 中解析 NQT 设备参数；纯函数，方便单测。 */
object LaundryQr {
    fun extractNqt(raw: String): String? {
        val s = raw.trim()
        if (s.isEmpty()) return null
        fun fromQuery(q: String?): String? {
            if (q.isNullOrBlank()) return null
            for (part in q.split('&')) {
                val idx = part.indexOf('=')
                if (idx <= 0) continue
                if (part.substring(0, idx).equals("NQT", ignoreCase = true)) {
                    val value = part.substring(idx + 1)
                    if (value.isBlank()) return null
                    return runCatching { java.net.URLDecoder.decode(value, "UTF-8") }.getOrNull()?.takeIf { it.isNotBlank() }
                }
            }
            return null
        }
        val uri = runCatching { java.net.URI(s) }.getOrNull()
        val fromUri = fromQuery(uri?.rawQuery) ?: fromQuery(uri?.rawFragment?.substringAfter('?', ""))
        if (fromUri != null) return fromUri
        if (s.startsWith("NQT=", ignoreCase = true)) return fromQuery(s)
        return null
    }
}

object LaundryProtocol {
    const val BASE_URL = "https://userapi.qiekj.com/"
    const val LEGACY_VERSION = "1.59.3"
    const val SIGNED_VERSION = "1.60.3"
    const val LOGIN_CHANNEL = "android_app"
    const val USER_AGENT = "okhttp/3.14.9"
    const val PHONE_BRAND = "Redmi"

    /** 公开客户端协议中的客户端常量（不是用户凭据）；不写日志、不返回给界面。 */
    private const val CLIENT_SIGN_SALT = "nFU9pbG8YQoAe1kFh+E7eyrdlSLglwEJeA0wwHB1j5o="

    fun maskPhone(phone: String): String {
        val p = phone.trim()
        return if (p.length >= 7) p.take(3) + "****" + p.takeLast(4) else if (p.isBlank()) "" else "****"
    }

    fun sha256Hex(raw: String): String {
        val d = java.security.MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return d.joinToString("") { String.format(java.util.Locale.US, "%02x", it) }
    }

    /** 新协议请求签名，路径以 "/" 开头。 */
    fun signRequest(path: String, token: String, timestamp: String, channel: String = LOGIN_CHANNEL, version: String = SIGNED_VERSION): String {
        val raw = "appSecret=$CLIENT_SIGN_SALT&channel=$channel&timestamp=$timestamp&token=$token&version=$version&$path"
        return sha256Hex(raw).lowercase()
    }

    /** 公开胖乖客户端使用的订单状态码含义；未知数字不猜，显示原始状态码。 */
    fun orderStatusLabel(code: Int?): String = when (code) {
        0 -> "待支付"
        1 -> "已超时"
        2 -> "已支付"
        3 -> "已完成"
        4 -> "已取消"
        5 -> "退款中"
        6 -> "已退款"
        null -> "状态未读到"
        else -> "状态 $code"
    }

    /** 非进行中的终止状态：不再作为当前洗衣展示；其中只有3表示官方确认正常完成。 */
    fun isStoppedStatus(code: Int?): Boolean = code != null && code != 2

    /** 未正常完成但已终止（超时、取消、退款中、已退款）。 */
    fun isAbnormalTerminalStatus(code: Int?): Boolean = code == 1 || code == 4 || code == 5 || code == 6

    fun displayAmount(v: String?): String {
        val s = v?.trim().orEmpty()
        if (s.isBlank()) return "未读到"
        return if (Regex("""^\d+(\.\d+)?$""").matches(s)) "¥$s" else s
    }
}
