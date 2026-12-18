package com.caityuantong.app.data.water

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

private class WaterApiException(val userMessage: String, val authExpired: Boolean = false) : Exception(userMessage)

/**
 * 慧生活798（i.ilife798.com）只读适配，依据公开协议说明自行实现。
 * 仅包含：图形验证码、发短信、设备路登录、余额、设备收藏列表与状态、消费账单。
 * 不包含：积分/任务/签到/兑换、接水启停、充值下单/支付宝支付等任何写操作。
 */
class WaterClient {
    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(22, TimeUnit.SECONDS)
        .build()

    private val jsonType = "application/json; charset=utf-8".toMediaType()

    private fun baseRequest(url: String, token: String? = null): Request.Builder {
        val b = Request.Builder().url(url)
            .header("User-Agent", WaterProtocol.USER_AGENT)
            .header("Accept", "application/json, text/plain, */*")
            .header("Accept-Language", "zh-Hans-CN;q=1")
            .header("Content-Type", "application/json")
            .header("ApplicationType", WaterProtocol.APPLICATION_TYPE_DEVICE)
            .header("VersionCode", WaterProtocol.VERSION_DEVICE)
        if (!token.isNullOrBlank()) b.header("Authorization", token)
        return b
    }

    private fun callJson(method: String, path: String, token: String? = null, body: JSONObject? = null): JSONObject {
        val url = if (path.startsWith("http")) path else WaterProtocol.GATEWAY + path
        val b = baseRequest(url, token)
        if (method == "POST") b.post((body?.toString() ?: "{}").toRequestBody(jsonType)) else b.get()
        try {
            http.newCall(b.build()).execute().use { r ->
                if (r.code == 202 || r.code == 429) throw WaterApiException("请求太频繁，请等几分钟再试。")
                if (!r.isSuccessful) throw WaterApiException("饮水服务暂时不可用（HTTP ${r.code}），请稍后再试。")
                val text = r.body?.string().orEmpty()
                val js = runCatching { JSONObject(text) }.getOrNull()
                    ?: throw WaterApiException("饮水服务返回内容无法识别，可能正在维护或协议已变化。")
                val code = js.optString("code").toIntOrNull() ?: js.optInt("code", Int.MIN_VALUE)
                if (code == Int.MIN_VALUE) throw WaterApiException("饮水服务响应缺少状态码，可能页面已改版。")
                if (code == -99) throw WaterApiException("慧生活登录已过期，请重新登录。", authExpired = true)
                if (code != 0) {
                    val msg = js.optString("msg").trim()
                    val low = msg.lowercase()
                    val textOut = when {
                        msg.contains("签名") || msg.contains("验签") -> "请求验签失败，请隔一分钟再试；若仍失败可能是慧生活升级了客户端协议。"
                        msg.contains("频繁") || low.contains("too many") -> "操作太频繁，请稍后再试。"
                        msg.contains("升级") -> "慧生活平台未接受当前客户端版本，可能协议已升级，请等 App 适配后再试。"
                        msg.isNotBlank() -> msg
                        else -> "饮水服务返回错误（code=$code）。"
                    }
                    throw WaterApiException(textOut)
                }
                return js
            }
        } catch (e: WaterApiException) {
            throw e
        } catch (e: Exception) {
            throw WaterApiException("连不上饮水服务，请检查网络后重试。")
        }
    }

    /** 获取图形验证码图片（人工读图，不自动识别）。 */
    @Throws(WaterApiException::class)
    fun fetchCaptcha(key: String): Bitmap {
        val url = "${WaterProtocol.GATEWAY}/captcha/?s=$key&r=${System.currentTimeMillis()}"
        try {
            http.newCall(baseRequest(url).get().build()).execute().use { r ->
                if (!r.isSuccessful) throw WaterApiException("图形验证码加载失败（HTTP ${r.code}），点换一张重试。")
                val bmp = r.body?.byteStream()?.use { BitmapFactory.decodeStream(it) }
                    ?: throw WaterApiException("图形验证码无法识别，点换一张重试。")
                return bmp
            }
        } catch (e: WaterApiException) {
            throw e
        } catch (e: Exception) {
            throw WaterApiException("图形验证码加载失败，请检查网络后重试。")
        }
    }

    @Throws(WaterApiException::class)
    fun sendSms(phone: String, graphKey: String, graphCode: String) {
        val body = JSONObject().apply {
            put("un", phone)
            put("authCode", graphCode)
            put("s", graphKey)
        }
        callJson("POST", "/acc/login/code", body = body)
    }

    @Throws(WaterApiException::class)
    fun login(phone: String, smsCode: String): WaterSession {
        val sign = WaterProtocol.signLogin(phone, smsCode)
        val js = callJson("POST", "/acc/login?sign=$sign", body = JSONObject().apply {
            put("authCode", smsCode)
            put("un", phone)
        })
        val data = js.optJSONObject("data")
        val al = data?.optJSONObject("al") ?: data
            ?: throw WaterApiException("登录成功但没拿到会话信息，请重新登录。")
        val token = al.optString("token").trim()
        if (token.isBlank()) throw WaterApiException("登录成功但没拿到会话信息，请重新登录。")
        val uid = al.optString("uid").trim().ifBlank { al.optString("id").trim() }
        return WaterSession(token = token, uid = uid, phoneMasked = WaterProtocol.maskPhone(phone))
    }

    private fun num(v: Any?): Double? = when (v) {
        null, JSONObject.NULL -> null
        is Number -> v.toDouble()
        else -> v.toString().trim().toDoubleOrNull()
    }

    /** 账户余额：只取展示余额字段 total → olCash → balance；全取不到返回 null，不冒充 0。 */
    @Throws(WaterApiException::class)
    fun fetchBalance(token: String): Double? {
        val js = callJson("GET", "/acc/wallet/owner", token = token)
        val data = js.optJSONObject("data") ?: return null
        val cands = ArrayList<JSONObject>()
        data.optJSONObject("aw")?.let { cands.add(it) }
        data.optJSONArray("eps")?.let { arr ->
            for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { cands.add(it) }
        }
        for (w in cands) {
            for (k in listOf("total", "olCash", "balance")) {
                val n = num(w.opt(k))
                if (n != null) return n
            }
        }
        return null
    }

    /** 收藏/常用设备列表；favos 字段不存在视为协议变动错误，存在但为空才是真没有设备。 */
    @Throws(WaterApiException::class)
    fun fetchDevices(token: String): List<WaterDevice> {
        val js = callJson("GET", "/ui/app/master", token = token)
        val data = js.optJSONObject("data") ?: throw WaterApiException("设备列表没读出来，平台可能改版了。")
        if (!data.has("favos")) throw WaterApiException("设备列表没读出来，平台可能改版了。")
        val arr = data.optJSONArray("favos") ?: return emptyList()
        val out = ArrayList<WaterDevice>()
        for (i in 0 until arr.length()) {
            val it = arr.optJSONObject(i) ?: continue
            val id = it.optString("id").trim()
            if (id.isBlank()) continue
            val name = it.optString("name").trim().ifBlank { "饮水设备" }
            out.add(WaterDevice(id, name))
        }
        return out
    }

    /** 单台设备运行状态（只读）；读不到返回 null，不猜成空闲。 */
    @Throws(WaterApiException::class)
    fun fetchDeviceStatus(token: String, deviceId: String): Int? {
        val q = URLEncoder.encode(deviceId, "UTF-8")
        val js = callJson("GET", "/ui/app/dev/status?did=$q&more=false&promo=false", token = token)
        val gene = js.optJSONObject("data")?.optJSONObject("device")?.optJSONObject("gene") ?: return null
        if (!gene.has("status")) return null
        return gene.optString("status").toIntOrNull()
    }

    /** 最近消费账单（只读一页，最多 size 条）。 */
    @Throws(WaterApiException::class)
    fun fetchBills(token: String, page: Int = 0, size: Int = 20): List<WaterBill> {
        val js = callJson("GET", "/bill/lst-owner?page=$page&size=$size", token = token)
        val data = js.opt("data")
        val arr: JSONArray = when (data) {
            is JSONArray -> data
            is JSONObject -> listOf("records", "items", "list", "content").firstNotNullOfOrNull { data.optJSONArray(it) }
                ?: throw WaterApiException("消费记录没读出来，平台可能改版了。")
            else -> throw WaterApiException("消费记录没读出来，平台可能改版了。")
        }
        fun longTime(v: Any?): Long {
            val n = num(v)?.toLong() ?: return 0L
            if (n <= 0L) return 0L
            return if (n < 10_000_000_000L) n * 1000 else n
        }
        val out = ArrayList<WaterBill>()
        for (i in 0 until arr.length()) {
            val it = arr.optJSONObject(i) ?: continue
            val d = it.optJSONObject("data") ?: JSONObject()
            val dev = it.optJSONObject("dev") ?: JSONObject()
            val did = dev.optString("id").ifBlank { it.optString("did") }.ifBlank { d.optString("did") }.ifBlank { d.optString("deviceId") }
            val at = longTime(if (it.has("utime") && !it.isNull("utime")) it.opt("utime") else it.opt("ctime"))
            val kind = it.optString("type").toIntOrNull()
            out.add(WaterBill(
                id = it.optString("id").trim(),
                at = at,
                money = num(it.opt("payment")),
                deviceId = did.trim(),
                kind = kind,
                message = it.optString("msg").trim(),
            ))
        }
        return out
    }
}
