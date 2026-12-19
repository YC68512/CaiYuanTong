package com.caityuantong.app.data.campuscard

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * 官方「慧新e校」H5 只读接口的原生访问：使用 Keystore 加密保存的网页登录令牌。
 * 仅 GET 读取电子卡配置、卡余额、流水与冻结标记；不登录、不保存密码、不调用任何写接口。
 * frontInfo 中可能含有平台公开配置的其他字段，这里只取 ecardType，其余不保留、不记录。
 */
class CampusCardNativeClient {
    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(22, TimeUnit.SECONDS)
        .build()

    private data class Raw(val status: Int, val text: String, val error: String = "") {
        fun toJson(): JSONObject = JSONObject().apply {
            put("status", status)
            put("text", text)
            if (error.isNotBlank()) put("error", error)
        }
    }

    private fun get(path: String, session: CampusCardSession): Raw {
        val agent = session.agent.ifBlank { "h5" }
        val req = Request.Builder().url("https://yktwx2.huel.edu.cn$path")
            .header("synjones-auth", "bearer ${session.token}")
            .header("synjones-agent", agent)
            .header("Accept", "application/json")
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 15; Mobile) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36")
            .get().build()
        return try {
            http.newCall(req).execute().use { r ->
                val text = r.body?.string().orEmpty()
                if (r.code == 401) Raw(401, text) else Raw(r.code, text)
            }
        } catch (e: Exception) {
            Raw(0, "", e.javaClass.simpleName)
        }
    }

    /** 与官方 H5 内的读取脚本返回同一套结构，交给现有 CampusCardParser 解析。 */
    fun fetchBundle(session: CampusCardSession): String {
        val agent = session.agent.ifBlank { "h5" }
        val out = JSONObject().put("ok", true)
        val info = get("/berserker-app/frontInfo?synAccessSource=" + URLEncoder.encode(agent, "UTF-8"), session)
        if (info.status == 200) {
            runCatching {
                val ir = JSONObject(info.text)
                val cfg = JSONObject(ir.optJSONObject("data")?.optString("getEcardConfig").orEmpty().ifBlank { "{}" })
                out.put("ecardType", cfg.optString("type"))
            }
        }
        val card = get("/berserker-app/ykt/tsm/queryCard", session)
        out.put("card", card.toJson())
        out.put("recent", get("/berserker-search/search/personal/turnover?size=30&current=1", session).toJson())
        out.put("recharge", get("/berserker-search/search/personal/turnover?size=20&current=1&typeId=2", session).toJson())
        val account = runCatching {
            JSONObject(card.text).optJSONObject("data")?.optJSONArray("card")?.optJSONObject(0)?.optString("account").orEmpty()
        }.getOrDefault("")
        if (account.isNotBlank()) {
            out.put("frozen", get("/berserker-app/account/getCardFrozenFlag?account=" + URLEncoder.encode(account, "UTF-8"), session).toJson())
        }
        return out.toString()
    }

    /**
     * 郑东校区学生宿舍电费（feeitemid=410）只读查询。
     * 只调用官方 GET 余额接口，不调用任何缴费、金额、订单或绑定/解绑接口。
     * 返回 HTTP 状态和原始 JSON 文本，解析在 CampusCardParser 中完成。
     */
    fun fetchDormElectricity(session: CampusCardSession): Pair<Int, String> {
        val raw = get("/charge/feeitem/getThirdDataByFeeItemId?feeitemid=410", session)
        return raw.status to raw.text
    }

    /** 分页读取官方个人流水（全部类型），只做 GET 查询；返回 HTTP 状态和原始 JSON 文本。 */
    fun fetchTurnoverPage(session: CampusCardSession, current: Int, size: Int = 50): Pair<Int, String> {
        val raw = get("/berserker-search/search/personal/turnover?size=$size&current=$current", session)
        return raw.status to raw.text
    }
}
