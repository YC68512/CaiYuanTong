package com.caityuantong.app.data.express

import java.util.Locale

/** 包裹在本机的聚合状态：只反映最近一次通知，不保存完整物流轨迹。 */
enum class ParcelStatus(val label: String, val note: String) {
    PENDING_PICKUP("待取件", "已到驿站，请及时取件"),
    IN_TRANSIT("运输中", "包裹运输途中"),
    SIGNED("已签收", "包裹已签收"),
    RETURNED("已退回", "包裹已退回"),
    UNKNOWN("物流通知", "收到物流更新"),
}

/**
 * 从一条取件或物流通知里解析出来的信息（不保存通知原文，只保存这些展示字段）。
 * 取件通知必须识别到取件码；物流通知必须识别到运单号，避免把营销通知或普通聊天存进来。
 */
data class ParsedParcel(
    val company: String,
    val station: String,
    val pickupCode: String,
    val deadline: String = "",
    val source: String = "手动粘贴",
    val trackingNo: String = "",
    val carrier: String = "",
    val status: ParcelStatus = ParcelStatus.PENDING_PICKUP,
    val statusNote: String = "",
)

/**
 * 快递通知文字解析（纯函数，可离线单测）。
 * 支持手动粘贴的取件短信，以及菜鸟 / 拼多多 / 京东 / 顺丰通知的可选自动收集；
 * 微信仅处理标题或正文明确包含「物流助手」的快递服务通知，不读取普通聊天。
 * 核心原则：取件通知必须有取件码，物流通知必须有运单号；解析失败不保存原文；
 * 不保存手机号、姓名等无关信息，也不保存完整物流轨迹。
 */
object ExpressParser {
    const val WECHAT_PACKAGE = "com.tencent.mm"

    // 带明确标签的取件码：取件码：12-3-4567 / 取件码 A1-02-3456 / 取货码为 123456
    private val LABELED_CODE = Regex("""(?:取件码|取货码|提货码|领件码|取件凭码|取货凭证|取件号)\s*(?:为|是)?\s*[:：#]?\s*([A-Za-z0-9][A-Za-z0-9\-]{2,23})""")
    // 带方括号写法：【取件码】12-3-4567
    private val BRACKETED_CODE = Regex("""[【\[]\s*(?:取件码|取货码|取件号)\s*[】\]]\s*[:：]?\s*([A-Za-z0-9][A-Za-z0-9\-]{2,23})""")
    // 凭 12-3-4567 到/前往/领取
    private val PING_CODE = Regex("""(?:凭|用)\s*([A-Za-z0-9]{1,5}(?:-[A-Za-z0-9]{1,8}){1,4})\s*(?:到|前往|去|取|领取)""")
    // 取件 12-3-4567 / 取货码 12-3456
    private val BARE_CODE = Regex("""(?:取件|取货|取货码)[^A-Za-z0-9\n]{0,8}([A-Za-z0-9]{1,5}(?:-[A-Za-z0-9]{1,8}){1,4})""")

    // 带明确标签的运单号：快递单号：SF1234567890123 / 运单号为 7730...
    private val TRACKING_LABELED = Regex(
        """(?:运单号|快递单号|物流单号|包裹单号|快件单号|邮件编号|邮件号)\s*(?:为|是)?\s*[:：#]?\s*([A-Za-z]{0,5}\d[A-Za-z0-9]{6,24})""",
        RegexOption.IGNORE_CASE,
    )
    // 快递公司常见前缀：SF / JD / YT / ZTO / STO / YD / JT / EMS 等
    private val TRACKING_PREFIX = Regex(
        """(?<![A-Za-z0-9])((?:SF|JD|YT|ZTO|STO|YD|JT|EMS|EY|DPK|HTKY|UC|LHT|BT|PJ|BEST)[A-Za-z0-9]{8,22})(?![A-Za-z0-9])""",
        RegexOption.IGNORE_CASE,
    )
    private val PHONE_LIKE = Regex("""^1[3-9]\d{9}$""")
    private val DATE_LIKE = Regex("""^\d{4}-?\d{1,2}-?\d{1,2}$""")

    private val STATION_PATTERNS = listOf(
        Regex("""(?:请到|请前往|请至|前往|到)\s*([^，。；,;！!\n\r]{2,34}?(?:驿站|快递柜|快递超市|快递服务站|服务站|服务点|代收点|自提点|营业部|网点|门店|丰巢|蜜罐|近邻宝))"""),
        Regex("""(?:取件地点|取件地址|领取地点|取件驿站|驿站名称|地点|地址)\s*[:：]?\s*([^，。；,;！!\n\r]{2,40})"""),
        Regex("""[【\[]([^】\]\n\r]{2,24}?(?:驿站|快递超市|服务站|服务点|快递柜|丰巢|营业部|网点))[】\]]"""),
    )
    private val STATION_BRAND_FALLBACK = Regex("""菜鸟驿站|兔喜生活|兔喜快递超市|妈妈驿站|丰巢快递柜|丰巢|近邻宝|蜜罐快递柜|快宝驿站""")

    private val DEADLINE_HINT = Regex("""[^。！!，,；;\n\r]{0,20}(?:前取件|前领取|前取走|前到店|免费保管|保管费|超时收费|尽快取件|当日取件)[^。！!\n\r]{0,30}""")

    private val COMPANY_RULES = listOf(
        "顺丰" to Regex("""顺丰|顺丰速运|顺丰快递|SF\s*Express""", RegexOption.IGNORE_CASE),
        "京东" to Regex("""京东|京喜|JDL|京东物流|京东快递""", RegexOption.IGNORE_CASE),
        "拼多多" to Regex("""拼多多|多多买菜|多多驿站|Pinduoduo""", RegexOption.IGNORE_CASE),
        "菜鸟" to Regex("""菜鸟|裹裹|溪鸟|丹鸟|CAINIAO""", RegexOption.IGNORE_CASE),
    )

    /** 展示用的承运公司名称（与平台来源 company 分开，例如微信物流助手里可能是邮政）。 */
    private val CARRIER_RULES = listOf(
        "顺丰速运" to Regex("""顺丰|顺丰速运|顺丰快递|SF\s*Express|\bSF\d""", RegexOption.IGNORE_CASE),
        "京东物流" to Regex("""京东物流|京东快递|JDL|\bJD[A-Z0-9]{8,}""", RegexOption.IGNORE_CASE),
        "中国邮政" to Regex("""中国邮政|邮政快递|邮政速递|邮政包裹|邮政小包|\bEMS\d?""", RegexOption.IGNORE_CASE),
        "中通快递" to Regex("""中通快递|中通|ZTO""", RegexOption.IGNORE_CASE),
        "圆通速递" to Regex("""圆通速递|圆通|YTO""", RegexOption.IGNORE_CASE),
        "申通快递" to Regex("""申通快递|申通|STO""", RegexOption.IGNORE_CASE),
        "韵达速递" to Regex("""韵达速递|韵达|YUNDA""", RegexOption.IGNORE_CASE),
        "极兔速递" to Regex("""极兔速递|极兔|J&T""", RegexOption.IGNORE_CASE),
        "德邦快递" to Regex("""德邦快递|德邦|DEPPON""", RegexOption.IGNORE_CASE),
        "菜鸟速递" to Regex("""菜鸟速递|丹鸟|溪鸟""", RegexOption.IGNORE_CASE),
    )

    private val RETURNED_WORDS = Regex("""已退回|退回中|已拒收|拒收|退回寄件人|已退件|退件成功""")
    private val SIGNED_WORDS = Regex("""已签收|已代收|已领取|已取件|已取出|本人签收|已完成签收|已收货|签收成功""")
    private val PENDING_WORDS = Regex("""待取件|待领取|已到驿站|已到达驿站|已到站|已入库|已上架|请取件|请及时取件|请尽快取件|等待取件|已到快递柜|已到达快递柜|已存放至|请前往领取|凭取件码|取货码|取件码|待自提|可领取|已到店""")
    private val TRANSIT_WORDS = Regex("""运输中|运输途中|已发出|已发货|已揽收|已收寄|已打包|已出库|派送中|派件中|正在派送|即将送达|预计送达|预计.*送达|已到达|已离开|已装车|正在运输|已发出|已到达.*分拨|派送""")

    /** 通知来源 App 包名 → 平台名；只认这四家，其他 App 的通知一律不读取。 */
    fun companyForPackage(pkg: String): String? = when (pkg) {
        "com.cainiao.wireless", "com.cainiao.wireless.partner" -> "菜鸟"
        "com.xunmeng.pinduoduo", "com.xunmeng.pinduoduo.express" -> "拼多多"
        "com.jingdong.app.mall", "com.jdl.express" -> "京东"
        "com.sf.activity", "com.sf.express", "com.sf.activity.sfex" -> "顺丰"
        else -> null
    }

    /** 微信只允许「物流助手」相关通知进入解析，普通聊天和其他公众号通知一律忽略。 */
    fun isWeChatLogisticsAssistant(text: String): Boolean = text.contains("物流助手")

    /**
     * 解析一条取件或物流通知。
     * 没有取件码也没有运单号时返回 null（不保存任何内容）。
     *
     * @param text 通知标题+正文，或用户粘贴的取件/物流文字
     * @param sourcePackage 通知来源包名（手动粘贴传 null）
     * @param sourceLabel 来源展示名，如「手动粘贴」「菜鸟通知」
     */
    fun parseNotice(
        text: String,
        sourcePackage: String? = null,
        sourceLabel: String = "手动粘贴",
    ): ParsedParcel? {
        val raw = text.replace('\u00A0', ' ').replace('\u3000', ' ').trim()
        if (raw.length < 4) return null
        val code = extractCode(raw)
        // 手动粘贴允许纯数字/带承运公司名的运单号（如韵达 15 位单号）；通知仍要求明确标签或常见前缀，避免误抓订单号。
        val tracking = extractTrackingNo(raw, allowBareNumeric = sourcePackage == null)
        if (code == null && tracking == null) return null
        val fromPackage = sourcePackage?.let { companyForPackage(it) }
        val company = when {
            sourcePackage == WECHAT_PACKAGE -> "物流助手"
            fromPackage != null -> fromPackage
            else -> detectCompany(raw) ?: if (raw.contains("物流助手")) "物流助手" else "快递"
        }
        val station = extractStation(raw).ifBlank { STATION_BRAND_FALLBACK.find(raw)?.value.orEmpty() }
        val deadline = if (code != null) {
            DEADLINE_HINT.find(raw)?.value?.trim()?.trimStart(' ', '，', ',', '；', ';', ':', '：')?.take(70).orEmpty()
        } else ""
        var status = detectStatus(raw, hasPickupCode = code != null)
        if (status == ParcelStatus.UNKNOWN && tracking != null) status = ParcelStatus.IN_TRANSIT
        val note = when {
            status == ParcelStatus.PENDING_PICKUP && code != null -> ParcelStatus.PENDING_PICKUP.note
            else -> status.note
        }
        return ParsedParcel(
            company = company,
            station = station,
            pickupCode = code.orEmpty(),
            deadline = deadline,
            source = sourceLabel,
            trackingNo = tracking.orEmpty(),
            carrier = detectCarrier(raw),
            status = status,
            statusNote = note,
        )
    }

    /**
     * 只解析包含取件码的取件通知（兼容旧调用与旧测试）。
     * @return 没识别到取件码返回 null（调用方不保存任何原文）
     */
    fun parse(text: String, sourcePackage: String? = null, sourceLabel: String = "手动粘贴"): ParsedParcel? {
        val notice = parseNotice(text, sourcePackage, sourceLabel) ?: return null
        return notice.takeIf { it.pickupCode.isNotBlank() }
    }

    private fun extractCode(text: String): String? {
        for (regex in listOf(LABELED_CODE, BRACKETED_CODE, PING_CODE, BARE_CODE)) {
            for (m in regex.findAll(text)) {
                val c = m.groupValues.getOrNull(1)?.trim()?.trim('-', '.', '，', ',') ?: continue
                if (c.length < 3) continue
                // 纯字母或纯符号的误识别过滤掉：取件码至少包含数字
                if (!c.any { it.isDigit() }) continue
                // 像日期/时间/手机号/金额的带标签误抓（例如“取件码有效期至”不会匹配到数字，数字后跟中文会截断）
                if (Regex("""^\d{4}-\d{1,2}-\d{1,2}$""").matches(c)) continue
                return c
            }
        }
        return null
    }

    private fun extractTrackingNo(text: String, allowBareNumeric: Boolean = false): String? {
        for (regex in listOf(TRACKING_LABELED, TRACKING_PREFIX)) {
            for (m in regex.findAll(text)) {
                val c = m.groupValues.getOrNull(1)?.trim()?.uppercase(Locale.ROOT) ?: continue
                if (isValidTracking(c)) return c
            }
        }
        if (allowBareNumeric) {
            val trimmed = text.trim()
            if (Regex("""^\d{12,20}$""").matches(trimmed) && isValidTracking(trimmed)) return trimmed
            val carrierWord = Regex("""韵达|圆通|中通|申通|顺丰|京东|极兔|邮政|EMS|德邦|菜鸟""", RegexOption.IGNORE_CASE)
            if (carrierWord.containsMatchIn(trimmed)) {
                val numbers = Regex("""(?<!\d)\d{12,20}(?!\d)""").findAll(trimmed).map { it.value }.toList()
                if (numbers.size == 1 && isValidTracking(numbers[0])) return numbers[0]
            }
        }
        return null
    }

    private fun isValidTracking(c: String): Boolean {
        if (c.length !in 8..28) return false
        if (!c.any { it.isDigit() }) return false
        if (c.contains('-')) return false
        if (PHONE_LIKE.matches(c)) return false
        if (DATE_LIKE.matches(c)) return false
        return true
    }

    private fun detectCompany(text: String): String? {
        for ((name, regex) in COMPANY_RULES) if (regex.containsMatchIn(text)) return name
        return null
    }

    private fun detectCarrier(text: String): String {
        for ((name, regex) in CARRIER_RULES) if (regex.containsMatchIn(text)) return name
        return ""
    }

    private fun detectStatus(text: String, hasPickupCode: Boolean): ParcelStatus {
        if (RETURNED_WORDS.containsMatchIn(text)) return ParcelStatus.RETURNED
        if (SIGNED_WORDS.containsMatchIn(text)) return ParcelStatus.SIGNED
        if (hasPickupCode || PENDING_WORDS.containsMatchIn(text)) return ParcelStatus.PENDING_PICKUP
        if (TRANSIT_WORDS.containsMatchIn(text)) return ParcelStatus.IN_TRANSIT
        return ParcelStatus.UNKNOWN
    }

    private fun extractStation(text: String): String {
        for (regex in STATION_PATTERNS) {
            val v = regex.find(text)?.groupValues?.getOrNull(1)?.trim()?.trim('【', '】', '[', ']', ':', '：', '，', ',', '。') ?: continue
            if (v.length >= 2) {
                // 「地址」类字段可能后面跟着“取件码…”等内容：截断到关键词之前
                return v.substringBefore("取件码").substringBefore("取货码").trim().take(48)
            }
        }
        return ""
    }
}
