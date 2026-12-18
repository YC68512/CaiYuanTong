package com.caityuantong.app.data.express

/** 从一条取件通知里解析出来的信息（不保存通知原文，只保存这些展示字段）。 */
data class ParsedParcel(
    val company: String,
    val station: String,
    val pickupCode: String,
    val deadline: String = "",
    val source: String = "手动粘贴",
)

/**
 * 取件通知文字解析（纯函数，可离线单测）。
 * 支持手动粘贴的取件短信，以及菜鸟 / 拼多多 / 京东 / 顺丰通知的可选自动收集。
 * 核心原则：必须识别到「取件码」才算成功；解析失败不保存原文；不保存手机号、姓名等无关信息。
 * 各平台通知措辞会变化，这里用常见写法做启发式解析，拿不准的字段留空并在界面显示为未注明。
 */
object ExpressParser {
    // 带明确标签的取件码：取件码：12-3-4567 / 取件码 A1-02-3456 / 取货码为 123456
    private val LABELED_CODE = Regex("""(?:取件码|取货码|提货码|领件码|取件凭码|取货凭证|取件号)\s*(?:为|是)?\s*[:：#]?\s*([A-Za-z0-9][A-Za-z0-9\-]{2,23})""")
    // 带方括号写法：【取件码】12-3-4567
    private val BRACKETED_CODE = Regex("""[【\[]\s*(?:取件码|取货码|取件号)\s*[】\]]\s*[:：]?\s*([A-Za-z0-9][A-Za-z0-9\-]{2,23})""")
    // 凭 12-3-4567 到/前往/领取
    private val PING_CODE = Regex("""(?:凭|用)\s*([A-Za-z0-9]{1,5}(?:-[A-Za-z0-9]{1,8}){1,4})\s*(?:到|前往|去|取|领取)""")
    // 取件 12-3-4567 / 取货码 12-3456
    private val BARE_CODE = Regex("""(?:取件|取货|取货码)[^A-Za-z0-9\n]{0,8}([A-Za-z0-9]{1,5}(?:-[A-Za-z0-9]{1,8}){1,4})""")

    private val STATION_PATTERNS = listOf(
        Regex("""(?:请到|请前往|请至|前往|到)\s*([^，。；,;！!\n\r]{2,34}?(?:驿站|快递柜|快递超市|快递服务站|服务站|服务点|代收点|自提点|营业部|网点|门店|丰巢|蜜罐|近邻宝))"""),
        Regex("""(?:取件地点|取件地址|领取地点|取件驿站|驿站名称|地点|地址)\s*[:：]?\s*([^，。；,;！!\n\r]{2,40})"""),
        Regex("""[【\[]([^】\]\n\r]{2,24}?(?:驿站|快递超市|服务站|服务点|快递柜|丰巢|营业部|网点))[】\]]"""),
    )
    private val STATION_BRAND_FALLBACK = Regex("""菜鸟驿站|兔喜生活|兔喜快递超市|妈妈驿站|丰巢快递柜|丰巢|近邻宝|蜜罐快递柜|快宝驿站""")

    private val DEADLINE_HINT = Regex("""[^。！!，,；;\n\r]{0,20}(?:前取件|前领取|前取走|前到店|免费保管|保管费|超时收费|尽快取件|当日取件)[^。！!\n\r]{0,30}""")

    private val COMPANY_RULES = listOf(
        "顺丰" to Regex("""顺丰|顺丰速运|顺丰快递|SF\s*Express|SF\d{9,}""", RegexOption.IGNORE_CASE),
        "京东" to Regex("""京东|京喜|JDL|京东物流|京东快递""", RegexOption.IGNORE_CASE),
        "拼多多" to Regex("""拼多多|多多买菜|多多驿站|Pinduoduo""", RegexOption.IGNORE_CASE),
        "菜鸟" to Regex("""菜鸟|裹裹|溪鸟|丹鸟|CAINIAO""", RegexOption.IGNORE_CASE),
    )

    /** 通知来源 App 包名 → 平台名；只认这四家，其他 App 的通知一律不读取。 */
    fun companyForPackage(pkg: String): String? = when (pkg) {
        "com.cainiao.wireless", "com.cainiao.wireless.partner" -> "菜鸟"
        "com.xunmeng.pinduoduo", "com.xunmeng.pinduoduo.express" -> "拼多多"
        "com.jingdong.app.mall", "com.jdl.express" -> "京东"
        "com.sf.activity", "com.sf.express", "com.sf.activity.sfex" -> "顺丰"
        else -> null
    }

    /**
     * @param text 通知标题+正文，或用户粘贴的取件文字
     * @param sourcePackage 通知来源包名（手动粘贴传 null）
     * @param sourceLabel 来源展示名，如「手动粘贴」「菜鸟通知」
     * @return 没识别到取件码返回 null（调用方不保存任何原文）
     */
    fun parse(text: String, sourcePackage: String? = null, sourceLabel: String = "手动粘贴"): ParsedParcel? {
        val raw = text.replace('\u00A0', ' ').replace('\u3000', ' ').trim()
        if (raw.length < 4) return null
        val code = extractCode(raw) ?: return null
        val fromPackage = sourcePackage?.let { companyForPackage(it) }
        val company = detectCompany(raw) ?: fromPackage ?: "快递"
        val station = extractStation(raw).ifBlank { STATION_BRAND_FALLBACK.find(raw)?.value.orEmpty() }
        val deadline = DEADLINE_HINT.find(raw)?.value?.trim()?.trimStart(' ', '，', ',', '；', ';', ':', '：')?.take(70).orEmpty()
        return ParsedParcel(company = company, station = station, pickupCode = code, deadline = deadline, source = sourceLabel)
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

    private fun detectCompany(text: String): String? {
        for ((name, regex) in COMPANY_RULES) if (regex.containsMatchIn(text)) return name
        return null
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
