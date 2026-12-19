package com.caityuantong.app.data.campuscard

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/** 一卡通官方 H5 的只读网页会话；令牌由原生端用 Keystore 加密保存，仅用于只读 GET。 */
data class CampusCardSession(val token: String, val agent: String = "h5", val accountTail: String = "")

/** 一卡通只读摘要（只在内存展示）。 */
data class CampusCardSummary(
    val balance: Double,
    val status: String,
    val accountTail: String,
    val holderName: String = "",
)

/** 一条消费或充值流水。amount 始终为正数，方向由 income 区分。 */
data class CampusCardRecord(
    val title: String,
    val amount: Double,
    val income: Boolean,
    val time: String,
    val category: String = "",
    val fee: Double? = null,
)

data class CampusCardQueryResult(
    val summary: CampusCardSummary? = null,
    val consumption: List<CampusCardRecord> = emptyList(),
    val recharge: List<CampusCardRecord> = emptyList(),
    val warning: String? = null,
    val error: String? = null,
    val notLoggedIn: Boolean = false,
)

/** 官方个人流水接口的一页记录（包含消费与收入/充值）。 */
data class CampusCardTurnoverPage(
    val records: List<CampusCardRecord>,
    val total: Int?,
    val pages: Int?,
    val current: Int,
)

/**
 * 郑东校区学生宿舍电费（空调或照明，以官方当前绑定的房间为准）的本机缓存（只读）。
 * 只保存最近一次从官方接口读到的房间名称、剩余电量和读取时间，不保存缴费人姓名、账号、缴费密码等信息。
 */
data class DormElectricity(
    val roomName: String,
    val balance: Double,
    val unit: String = "度",
    val updatedAt: Long = 0L,
)

data class DormElectricityQueryResult(
    val info: DormElectricity? = null,
    val error: String? = null,
    val notLoggedIn: Boolean = false,
    val notBound: Boolean = false,
)

/**
 * 解析官方「慧新e校」H5 只读接口返回。
 * 只提取余额、卡状态和流水展示字段；不保留 token、卡号全量、订单号等。
 */
object CampusCardParser {
    private class Resp(val status: Int, val obj: JSONObject)

    fun parse(bundleText: String): CampusCardQueryResult {
        val root = runCatching { JSONObject(bundleText) }.getOrNull()
            ?: return CampusCardQueryResult(error = "一卡通返回内容无法识别，请重新登录后再试。")
        if (!root.optBoolean("ok", true) || root.optString("error") == "not_logged_in") {
            return CampusCardQueryResult(notLoggedIn = true, error = "看起来还没登录成功，请先在上方官方网页里完成登录。")
        }
        val ecardType = root.optString("ecardType").trim()
        val cardResp = resp(root, "card")
            ?: return CampusCardQueryResult(error = "一卡通余额接口没有返回数据，可能是登录已失效或学校页面调整。")
        val cardCode = cardResp.obj.optInt("code", cardResp.status)
        if (cardResp.status == 401 || cardCode == 401) return CampusCardQueryResult(notLoggedIn = true, error = "登录已失效，请重新登录一卡通。")
        val cardData = cardResp.obj.optJSONObject("data")
        val cards = cardData?.optJSONArray("card")
        if (cardCode != 200 || cards == null) {
            val msg = cardResp.obj.optString("msg").ifBlank { cardResp.obj.optString("message") }
            return CampusCardQueryResult(error = if (msg.isNotBlank()) "一卡通读取失败：$msg" else "一卡通余额读取失败，请稍后重试。")
        }
        if (cards.length() == 0) return CampusCardQueryResult(error = "当前账号下没有查到校园卡，可能尚未绑定。")
        val card = cards.optJSONObject(0)
            ?: return CampusCardQueryResult(error = "校园卡信息为空，请稍后重试。")

        // 与官方 H5 同口径：根据学校电子卡配置类型汇总可显示余额（接口金额单位：分）
        val db = number(card, "db_balance") ?: 0.0
        val unsettled = number(card, "unsettle_amount") ?: 0.0
        val elec = number(card, "elec_accamt") ?: 0.0
        val cents = when (ecardType) {
            "1" -> elec
            "2" -> db + unsettled
            else -> db + unsettled + elec
        }
        val account = text(card, "account", "accnum", "cardNo", "card_no")
        val tail = if (account.length > 4) account.takeLast(4) else account

        val frozenResp = resp(root, "frozen")
        val frozenData = frozenResp?.obj?.optJSONObject("data")
        val freezeRemote = number(frozenData, "freezeflag")?.toInt()
        val lost = number(card, "lostflag")?.toInt() == 1
        val frozen = number(card, "freezeflag")?.toInt() == 1
        val status = when {
            freezeRemote == 2 -> "欠费冻结"
            lost -> "已挂失"
            frozen || freezeRemote == 1 -> "已冻结"
            else -> "正常"
        }
        val holder = text(card, "name", "username", "holdername", "custname")
        val summary = CampusCardSummary(
            balance = cents / 100.0,
            status = status,
            accountTail = tail,
            holderName = holder,
        )

        val recentAll = parseRecords(resp(root, "recent"))
            ?: return CampusCardQueryResult(
                summary = summary,
                warning = "余额与卡状态已读到，但消费流水本次没读到，可稍后重新读取。",
            )
        val consumption = recentAll.filter { !it.income }
        val rechargeResp = parseRecords(resp(root, "recharge"))
        val recharge = rechargeResp ?: recentAll.filter { it.income || it.title.contains("充值") || it.category.contains("充值") }
        val warning = when {
            rechargeResp == null -> "余额与消费流水已读到，充值记录本次没读到，可稍后重新读取。"
            else -> null
        }
        return CampusCardQueryResult(summary = summary, consumption = consumption, recharge = recharge, warning = warning)
    }

    private fun resp(root: JSONObject, key: String): Resp? {
        val o = root.optJSONObject(key) ?: return null
        val body = o.optString("text")
        if (body.isBlank()) return null
        val obj = runCatching { JSONObject(body) }.getOrNull() ?: return null
        return Resp(o.optInt("status", 0), obj)
    }

    private fun parseRecords(resp: Resp?): List<CampusCardRecord>? {
        if (resp == null) return null
        if (resp.status == 401 || resp.obj.optInt("code", resp.status) != 200) return null
        val data = resp.obj.optJSONObject("data") ?: return emptyList()
        val arr: JSONArray = data.optJSONArray("records") ?: return emptyList()
        return parseRecordArray(arr)
    }

    /** 解析分页个人流水接口返回；code 非 200 或结构不符返回 null。 */
    fun parseTurnoverPage(jsonText: String): CampusCardTurnoverPage? {
        val obj = runCatching { JSONObject(jsonText) }.getOrNull() ?: return null
        if (obj.optInt("code", 0) != 200) return null
        val data = obj.optJSONObject("data") ?: return null
        val arr = data.optJSONArray("records") ?: return null
        return CampusCardTurnoverPage(
            records = parseRecordArray(arr),
            total = data.optString("total").toIntOrNull(),
            pages = data.optString("pages").toIntOrNull(),
            current = data.optString("current").toIntOrNull() ?: 1,
        )
    }

    private fun parseRecordArray(arr: JSONArray): List<CampusCardRecord> {
        val out = ArrayList<CampusCardRecord>()
        val seen = HashSet<String>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val title = text(o, "title", "merchantName", "merchant", "resume", "summary").ifBlank { "一卡通交易" }
            val cents = abs(number(o, "tranamt", "amount", "totalAmount", "tradeAmount", "fee") ?: 0.0)
            val income = (number(o, "typeFrom")?.toInt() == 1) || text(o, "typeFrom") == "1"
            val time = text(o, "jndatetimeStr", "effectdateStr", "tradeTime", "createTime", "time")
            val category = text(o, "turnoverType", "consumeTypeName", "typeName", "remark")
            val fee = number(o, "feeAmt")?.let { it / 100.0 }
            val key = text(o, "orderId", "orderNo", "id").ifBlank { "$title|$time|$cents|$income" }
            if (!seen.add(key)) continue
            // 注意：官方流水的 ebagamt 在本校固定为 0，不是可靠的交易后余额，因此不保存也不展示
            out.add(CampusCardRecord(title = title, amount = cents / 100.0, income = income, time = time, category = category, fee = fee))
        }
        return out
    }

    /**
     * 解析郑东校区学生宿舍电费（feeitemid=410）只读接口。
     * 只取 showData.信息 里的剩余电量数字和 data.roomName（当前绑定的空调房间）。
     */
    fun parseDormElectricity(jsonText: String, now: Long = System.currentTimeMillis()): DormElectricityQueryResult {
        val root = runCatching { JSONObject(jsonText) }.getOrNull()
            ?: return DormElectricityQueryResult(error = "电费返回内容无法识别")
        val code = root.optInt("code", 0)
        if (code == 401) return DormElectricityQueryResult(notLoggedIn = true, error = "登录已失效")
        if (code != 200) {
            val msg = root.optString("msg").trim()
            if (msg.contains("未绑定") || msg.contains("绑定")) {
                return DormElectricityQueryResult(notBound = true, error = "还没有绑定电费房间")
            }
            return DormElectricityQueryResult(error = "电费读取失败" + if (msg.isNotBlank()) "：$msg" else "")
        }
        val map = root.optJSONObject("map")
            ?: return DormElectricityQueryResult(error = "电费返回内容为空")
        val infoText = map.optJSONObject("showData")?.optString("信息").orEmpty()
        val data = map.optJSONObject("data")
        val roomName = data?.optString("roomName").orEmpty().trim()
        if (infoText.isBlank() && roomName.isBlank()) {
            return DormElectricityQueryResult(notBound = true, error = "还没有绑定电费房间")
        }
        val balance = Regex("""剩余电量\s*(?:为|是)?\s*[:：]?\s*([-+]?\d+(?:\.\d+)?)""")
            .find(infoText)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
            ?: return DormElectricityQueryResult(error = "没有识别到剩余电量")
        if (roomName.isBlank()) return DormElectricityQueryResult(error = "没有识别到房间名称")
        return DormElectricityQueryResult(
            info = DormElectricity(roomName = roomName, balance = balance, unit = "度", updatedAt = now),
        )
    }

    private fun number(o: JSONObject?, vararg keys: String): Double? {
        if (o == null) return null
        for (k in keys) {
            if (!o.has(k) || o.isNull(k)) continue
            val d = o.optDouble(k, Double.NaN)
            if (!d.isNaN()) return d
            val s = o.optString(k).trim().toDoubleOrNull()
            if (s != null) return s
        }
        return null
    }

    private fun text(o: JSONObject, vararg keys: String): String {
        for (k in keys) {
            if (!o.has(k) || o.isNull(k)) continue
            val v = o.optString(k).trim()
            if (v.isNotEmpty() && v != "null") return v
        }
        return ""
    }
}
