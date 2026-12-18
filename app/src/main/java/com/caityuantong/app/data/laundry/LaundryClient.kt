package com.caityuantong.app.data.laundry

import com.caityuantong.app.core.AppLog
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

private class LaundryApiException(val userMessage: String, val authExpired: Boolean = false, val fallbackable: Boolean = false) : Exception(userMessage)

/**
 * 胖乖生活（userapi.qiekj.com）适配：查询只读；真实下单/支付仅在用户在扫码页二次确认后发起。
 * 查询：短信、登录、余额、我的订单、洗衣机状态看板、机器识别、官方模式和价格。
 * 交易（仅支付宝、仅用户确认）：trade/create 创建待支付订单 → pay/unify/prePay 获取支付宝 SDK 参数 → order/detail 只读核验。
 * 正金额订单仅走支付宝渠道；仅当官方订单金额经只读核验确为 0.00 元时，才调用平台 0 元确认接口（不扣余额）。
 * 不调用正金额的余额扣款、微信支付、设备解锁/直接启动、预约、积分/优惠券、取消订单等。
 * 疑问或失败时绝不自动重试建单；不打印 token、手机号、支付参数、订单号或客户端签名常量。
 */
class LaundryClient {
    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(22, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private fun formBody(fields: Map<String, String>): okhttp3.RequestBody {
        val fb = FormBody.Builder()
        fields.forEach { (k, v) -> fb.add(k, v) }
        return fb.build()
    }

    /** 旧版 Android 客户端请求头（公开客户端 1.59.3）：表单字段带 token，同时 Header 带 token/Authorization。 */
    private fun legacyRequest(path: String, fields: Map<String, String>, token: String?): Request {
        val ts = System.currentTimeMillis().toString()
        val b = Request.Builder().url(LaundryProtocol.BASE_URL + path.trimStart('/'))
            .header("Version", LaundryProtocol.LEGACY_VERSION)
            .header("channel", LaundryProtocol.LOGIN_CHANNEL)
            .header("phoneBrand", LaundryProtocol.PHONE_BRAND)
            .header("User-Agent", LaundryProtocol.USER_AGENT)
            .header("Content-Type", "application/x-www-form-urlencoded;charset=UTF-8")
            .header("timestamp", ts)
            .header("Host", "userapi.qiekj.com")
            .header("Connection", "Keep-Alive")
            .header("Accept-Encoding", "gzip")
        if (!token.isNullOrBlank()) {
            b.header("token", token).header("Authorization", token)
        }
        return b.post(formBody(fields)).build()
    }

    /** 较新的签名请求头：sign = SHA256(appSecret&channel&timestamp&token&version&path)。 */
    private fun signedRequest(path: String, fields: Map<String, String>, token: String?): Request {
        val ts = System.currentTimeMillis().toString()
        val t = token.orEmpty()
        val p = "/" + path.trimStart('/')
        val sign = LaundryProtocol.signRequest(p, t, ts)
        return Request.Builder().url(LaundryProtocol.BASE_URL + path.trimStart('/'))
            .header("Authorization", t)
            .header("Version", LaundryProtocol.SIGNED_VERSION)
            .header("channel", LaundryProtocol.LOGIN_CHANNEL)
            .header("timestamp", ts)
            .header("sign", sign)
            .header("phoneBrand", LaundryProtocol.PHONE_BRAND)
            .header("User-Agent", LaundryProtocol.USER_AGENT)
            .post(formBody(fields)).build()
    }

    private fun executeRequest(req: Request, what: String): JSONObject {
        try {
            http.newCall(req).execute().use { r ->
                val text = r.body?.string().orEmpty()
                if (r.code == 429) throw LaundryApiException("操作太频繁，请稍后再试。")
                if (r.code == 401 || r.code == 403) throw LaundryApiException("胖乖登录已失效，请重新登录。", authExpired = true)
                if (!r.isSuccessful) throw LaundryApiException("胖乖洗衣服务暂时不可用（HTTP ${r.code}），请稍后再试。", fallbackable = r.code >= 500)
                val js = runCatching { JSONObject(text) }.getOrNull()
                    ?: throw LaundryApiException("胖乖洗衣服务返回内容无法识别，可能正在维护或协议已变化。")
                val code = js.optString("code").toIntOrNull() ?: js.optInt("code", Int.MIN_VALUE)
                if (code == Int.MIN_VALUE) throw LaundryApiException("胖乖响应缺少状态码，可能协议已改版。")
                if (code == 0 || code == 200) return js
                val msg = js.optString("msg").ifBlank { js.optString("message") }.trim()
                val low = msg.lowercase()
                val auth = code == 2 || low.contains("token") || msg.contains("登录已过期") || msg.contains("请先登录") || msg.contains("重新登录")
                val userMsg = when {
                    auth -> "胖乖登录已过期，请重新登录。"
                    msg.contains("频繁") || low.contains("too many") -> "操作太频繁，请稍后再试。"
                    msg.contains("验证码") || msg.contains("verify") || msg.contains("手机号") && msg.contains("错误") -> msg.ifBlank { "短信验证码不正确或已过期。" }
                    msg.contains("签名") || msg.contains("验签") || msg.contains("升级") || msg.contains("版本") || low.contains("sign") -> "胖乖平台未接受当前客户端请求版本，可能接口已升级。"
                    msg.isNotBlank() -> msg
                    else -> "胖乖返回错误（code=$code）。"
                }
                val fb = !(msg.contains("频繁") || msg.contains("验证码") || msg.contains("次数") || msg.contains("风险"))
                throw LaundryApiException(userMsg, authExpired = auth, fallbackable = fb)
            }
        } catch (e: LaundryApiException) {
            throw e
        } catch (e: Exception) {
            throw LaundryApiException("连不上胖乖洗衣服务，请检查网络后重试。", fallbackable = true)
        }
    }

    /** 旧方案优先；仅在像是版本/签名/网络异常时再试签名方案，避免对明确的验证码错误重复提交。 */
    private fun callJson(path: String, fields: Map<String, String>, token: String? = null, what: String = "请求"): JSONObject {
        val first = try {
            executeRequest(legacyRequest(path, fields, token), what)
        } catch (e: LaundryApiException) {
            if (!e.fallbackable || e.authExpired) throw e
            e
        }
        if (first is JSONObject) return first
        val err = first as LaundryApiException
        return try {
            executeRequest(signedRequest(path, fields, token), what)
        } catch (e2: LaundryApiException) {
            // 两种请求都失败时优先保留更像业务原因的那个；登录过期优先，其次不是“客户端版本”错误
            if (e2.authExpired) throw e2
            if (err.userMessage.contains("版本") || err.userMessage.contains("验签")) throw e2
            throw err
        }
    }

    @Throws(LaundryApiException::class)
    fun sendSms(phone: String) {
        callJson("common/sms/sendCode", mapOf("phone" to phone, "template" to "reg"), what = "发送短信")
    }

    @Throws(LaundryApiException::class)
    fun login(phone: String, code: String): LaundrySession {
        val js = callJson("user/reg", mapOf("phone" to phone, "verify" to code, "channel" to LaundryProtocol.LOGIN_CHANNEL), what = "登录")
        val token = js.optJSONObject("data")?.optString("token")?.trim().orEmpty()
        if (token.isBlank()) throw LaundryApiException("登录成功但没返回会话信息，请重新登录。")
        return LaundrySession(token, LaundryProtocol.maskPhone(phone))
    }

    /** 胖乖账户余额字符串；字段不存在返回 null，不当作 0。 */
    @Throws(LaundryApiException::class)
    fun fetchBalance(token: String): String? {
        val js = callJson("user/info", mapOf("token" to token), token, "查余额")
        val data = js.optJSONObject("data") ?: return null
        if (!data.has("balance") || data.isNull("balance")) return null
        return data.optString("balance").trim().ifBlank { null }
    }

    /**
     * 学校附近胖乖洗衣房门店列表（官方 H5 首页 shop/nearby/list，type=7 为洗衣类）。
     * 使用固定郑东校区坐标，不申请/读取手机定位；仅只读公开门店看板。
     */
    @Throws(LaundryApiException::class)
    fun fetchNearbyLaundryShops(token: String, longitude: String = "113.820047", latitude: String = "34.783244", pageSize: Int = 50): List<LaundryShop> {
        val fields = mapOf(
            "longitude" to longitude, "latitude" to latitude, "type" to "7",
            "page" to "1", "pageSize" to pageSize.toString(), "token" to token,
        )
        val js = callJson("shop/nearby/list", fields, token, "查附近洗衣房")
        val data = js.optJSONObject("data") ?: throw LaundryApiException("附近洗衣房没读出来，平台可能改版了。")
        val arr = data.optJSONArray("items") ?: return emptyList()
        val out = ArrayList<LaundryShop>()
        for (i in 0 until arr.length()) {
            val it = arr.optJSONObject(i) ?: continue
            val id = it.optString("id").trim()
            val name = it.optString("name").trim()
            if (id.isBlank() || name.isBlank()) continue
            fun int(k: String): Int? = if (it.has(k) && !it.isNull(k)) it.optString(k).toIntOrNull() else null
            out.add(LaundryShop(
                id = id, name = name,
                address = it.optString("address").replace("\\n", " ").replace('\n', ' ').trim(),
                area = it.optString("organization").trim(),
                freeMachine = int("freeMachine"), machineCount = int("machineCount"), status = int("status"),
            ))
        }
        return out
    }

    /** 官方 H5 机器看板：按机型返回空闲/使用中数量（只读）。 */
    @Throws(LaundryApiException::class)
    fun fetchMachineTypes(token: String, shopId: String, longitude: String = "113.820047", latitude: String = "34.783244"): List<LaundryMachineType> {
        val fields = mapOf("shopId" to shopId, "longitude" to longitude, "latitude" to latitude, "token" to token)
        val js = callJson("machineModel/nearByList", fields, token, "查洗衣房状态")
        val data = js.optJSONObject("data") ?: throw LaundryApiException("洗衣机状态没读出来，平台可能改版了。")
        val arr = data.optJSONArray("items") ?: return emptyList()
        val out = ArrayList<LaundryMachineType>()
        for (i in 0 until arr.length()) {
            val it = arr.optJSONObject(i) ?: continue
            val typeId = it.optString("machineTypeId").trim()
            val name = it.optString("machineTypeName").trim().ifBlank { "洗衣设备" }
            if (typeId.isBlank()) continue
            val idle = it.optString("idleCount").toIntOrNull() ?: continue
            val working = it.optString("workingCount").toIntOrNull() ?: 0
            out.add(LaundryMachineType(typeId, name, idle, working, it.optString("shopState").toIntOrNull(), it.optString("openTime").trim()))
        }
        return out
    }

    @Throws(LaundryApiException::class)
    fun fetchOrders(token: String, page: Int = 1, pageSize: Int = 20): List<LaundryOrder> {
        val js = callJson("order/list", mapOf("page" to page.toString(), "pageSize" to pageSize.toString(), "orderStatus" to "", "token" to token), token, "查订单")
        val data = js.optJSONObject("data") ?: throw LaundryApiException("洗衣订单没读出来，平台可能改版了。")
        val arr = data.optJSONArray("items") ?: return emptyList()
        val out = ArrayList<LaundryOrder>()
        for (i in 0 until arr.length()) {
            val it = arr.optJSONObject(i) ?: continue
            fun str(vararg keys: String): String {
                for (k in keys) {
                    if (it.has(k) && !it.isNull(k)) {
                        val s = it.optString(k).trim()
                        if (s.isNotBlank()) return s
                    }
                }
                return ""
            }
            fun nullableStr(k: String): String? = if (it.has(k) && !it.isNull(k)) it.optString(k).trim().takeIf { it.isNotBlank() } else null
            fun int(k: String): Int? = if (it.has(k) && !it.isNull(k)) it.optString(k).toIntOrNull() else null
            out.add(LaundryOrder(
                id = str("id"),
                orderNo = str("orderNo"),
                orderType = int("orderType"),
                orderStatus = int("orderStatus"),
                createTime = str("createTime"),
                markPrice = nullableStr("markPrice"),
                payPrice = nullableStr("payPrice"),
                machineName = str("machineName").ifBlank { "洗衣机" },
                shopId = str("shopId"),
                shopName = str("shopName"),
                markMinutes = int("markMinutes"),
                machineFunctionName = str("machineFunctionName"),
                parentTypeId = str("parentTypeId"),
                completeTime = nullableStr("completeTime"),
                finishTime = nullableStr("finishTime"),
            ))
        }
        return out
    }

    /**
     * 某机型的空闲机器编号列表（公开状态插件所描述的 machineModel/near/machines 只读接口）。
     * 该接口返回空闲设备，用于显示具体编号；房间空闲总数/使用中数由 fetchMachineTypes 提供。
     */
    @Throws(LaundryApiException::class)
    fun fetchFreeMachines(token: String, shopId: String, machineTypeId: String, pageSize: Int = 200): List<LaundryMachine> {
        val fields = mapOf(
            "shopId" to shopId, "machineTypeId" to machineTypeId,
            "pageSize" to pageSize.toString(), "page" to "1", "token" to token,
        )
        val req = Request.Builder().url("https://userapi.qiekj.com/machineModel/near/machines")
            .header("Host", "userapi.qiekj.com")
            .header("Connection", "keep-alive")
            .header("xweb_xhr", "1")
            .header("channel", "wechat")
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 15; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/107.0.0.0 Mobile Safari/537.36 MicroMessenger/7.0.20.1781(0x6700143B) MiniProgramEnv/android")
            .header("Content-Type", "application/x-www-form-urlencoded")
            .header("Accept", "*/*")
            .header("Accept-Language", "zh-CN,zh;q=0.9")
            .post(formBody(fields)).build()
        val js = executeRequest(req, "查洗衣机状态")
        val data = js.optJSONObject("data") ?: throw LaundryApiException("洗衣机状态没读出来，平台可能改版了。")
        val arr = data.optJSONArray("items") ?: return emptyList()
        val out = ArrayList<LaundryMachine>()
        for (i in 0 until arr.length()) {
            val it = arr.optJSONObject(i) ?: continue
            val name = it.optString("name").trim()
            if (name.isBlank()) continue
            val st = if (it.has("status") && !it.isNull("status")) it.optString("status").toIntOrNull() else null
            out.add(LaundryMachine(name, st))
        }
        return out
    }

    /** 扫码识别/模式接口优先使用较新签名协议（公开客户端对 goods 接口使用签名）；签名协议被拒时再回退旧版。 */
    private fun callSignedFirst(path: String, fields: Map<String, String>, token: String, what: String): JSONObject {
        return try {
            executeRequest(signedRequest(path, fields, token), what)
        } catch (e: LaundryApiException) {
            val msg = e.userMessage
            val canFallback = !e.authExpired && (msg.contains("版本") || msg.contains("验签") || msg.contains("签名"))
            if (!canFallback) throw e
            executeRequest(legacyRequest(path, fields, token), what)
        }
    }

    /**
     * 识别机器只读：解析洗衣机二维码中的 NQT，读取机器名称/门店、机构 ID 和可选模式、价格。
     * 此方法本身不下单、不扣款、不启动设备。真实下单仅由用户确认后的 createAlipayOrder 发起。
     */
    @Throws(LaundryApiException::class)
    fun scanGoods(token: String, nqt: String): LaundryGoods {
        val js = callSignedFirst("goods/scan/v2", mapOf("NQT" to nqt, "token" to token), token, "识别洗衣设备")
        val data = js.optJSONObject("data") ?: throw LaundryApiException("没有识别到有效的洗衣设备，请确认扫描的是机器上的胖乖二维码。")
        val id = data.optString("id").trim().ifBlank { data.optString("goodsId").trim() }
        if (id.isBlank()) throw LaundryApiException("没有识别到有效的洗衣设备，请确认扫描的是机器上的胖乖二维码。")
        val categoryName = data.optString("categoryName").trim()
        val details: JSONObject? = try {
            val dj = callSignedFirst("goods/normal/details", mapOf("goodsId" to id, "token" to token), token, "读取洗衣设备信息")
            dj.optJSONObject("data")
        } catch (e: LaundryApiException) {
            if (e.authExpired) throw e
            null
        }
        val payTypes = ArrayList<Int>()
        details?.optJSONArray("payTypes")?.let { arr -> for (i in 0 until arr.length()) arr.optInt(i, -1).takeIf { it >= 0 }?.let(payTypes::add) }
        // 只记录公开的支付方式代码列表和字段是否存在，不记录机器/机构/门店 ID。
        AppLog.i("胖乖扫码诊断：机器信息可用 orgId=${details?.optString("orgId")?.toIntOrNull() != null} payTypes=${payTypes.joinToString(",")}")
        return LaundryGoods(
            id = id,
            name = details?.optString("name")?.trim().orEmpty().ifBlank { categoryName.ifBlank { "洗衣设备" } },
            orgName = details?.optString("orgName")?.trim().orEmpty(),
            categoryName = categoryName,
            serviceTelephone = details?.optString("serviceTelephone")?.trim().orEmpty(),
            soldState = details?.optString("soldState")?.toIntOrNull(),
            stockState = details?.optString("stockState")?.toIntOrNull(),
            orgId = details?.optString("orgId")?.toIntOrNull(),
            payTypes = payTypes,
        )
    }

    /** 只读：官方返回的可选洗衣模式、说明、标价、单位等。 */
    @Throws(LaundryApiException::class)
    fun fetchGoodsSkus(token: String, goodsId: String): List<LaundrySku> {
        val js = callSignedFirst("goods/normal/skus", mapOf("goodsId" to goodsId, "token" to token), token, "读取洗衣模式")
        val arr: JSONArray = when (val data = js.opt("data")) {
            is JSONArray -> data
            is JSONObject -> listOf("items", "list", "records", "skus").firstNotNullOfOrNull { data.optJSONArray(it) }
                ?: throw LaundryApiException("洗衣模式没读出来，平台可能改版了。")
            else -> throw LaundryApiException("洗衣模式没读出来，平台可能改版了。")
        }
        val out = ArrayList<LaundrySku>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val skuId = o.optString("skuId").toIntOrNull() ?: continue
            val name = o.optString("name").trim().ifBlank { "洗衣模式" }
            out.add(LaundrySku(
                skuId = skuId,
                name = name,
                feature = o.optString("feature").trim(),
                price = o.optString("price").trim(),
                vipDiscountPrice = o.optString("vipDiscountPrice").trim(),
                discountPrice = o.optString("discountPrice").trim(),
                unit = o.optString("unit").trim(),
                stockState = o.optString("stockState").toIntOrNull(),
            ))
        }
        return out
    }

    // ==================== 用户明确确认后的真实交易接口（仅在内存处理） ====================

    /**
     * 创建真实洗衣订单（会产生待支付订单，尚未扣款）。
     * 仅在用户二次确认后调用；此方法只提交一次，不自动重试：网络中断时订单可能已创建，
     * 调用方必须提示用户先查官方订单，避免重复下单。
     * 请求结构与公开第三方客户端 1.60.3 一致；平台改版时可能返回业务错误。
     */
    @Throws(LaundryApiException::class)
    fun createAlipayOrder(token: String, goods: LaundryGoods, skuId: Int): LaundryCreatedTrade {
        val orgId = goods.orgId ?: throw LaundryApiException("官方机器信息缺少机构参数，暂时不能创建订单。请重新扫码或改用官方 App。")
        val goodsId = goods.id.toIntOrNull() ?: throw LaundryApiException("官方机器编号格式无法识别，请改用官方 App。")
        val promotions = JSONArray().put(JSONObject()
            .put("assetId", "0").put("oldPromotionId", "3482").put("orgId", orgId.toString())
            .put("promotionId", "0").put("promotionType", "4"))
        val items = JSONArray().put(JSONObject()
            .put("amount", "1").put("goodsId", goodsId.toString()).put("num", "1")
            .put("skuId", skuId.toString()).put("soldType", "1"))
        val fields = mapOf("promotions" to promotions.toString(), "items" to items.toString(), "token" to token)
        // 金融写操作只发一次签名请求，不自动回退重发，避免响应丢失导致重复订单。
        val js = executeRequest(signedRequest("trade/create", fields, token), "创建洗衣订单")
        val createData = js.optJSONObject("data")
        AppLog.i("胖乖支付诊断：创建订单 code=${js.optString("code").take(8)} msg=${js.optString("msg").take(60)} dataKeys=${createData?.keys()?.asSequence()?.toList()?.sorted()?.joinToString(",").orEmpty()} tradeNoLen=${createData?.optString("tradeNo").orEmpty().length} orderIdLen=${createData?.optString("orderId").orEmpty().length} tradeType=${createData?.optString("tradeType").orEmpty().take(8)}")
        val data = createData ?: throw LaundryApiException("平台没有返回订单信息，订单是否创建未知，请先不要重复下单。")
        val orderId = data.optString("orderId").trim()
        val tradeNo = data.optString("tradeNo").trim()
        if (orderId.isBlank()) throw LaundryApiException("平台返回订单信息不完整，订单是否创建未知，请先到官方 App 查看订单。")
        return LaundryCreatedTrade(orderId, tradeNo, data.optString("tradeType").toIntOrNull())
    }

    /**
     * 为已创建的待支付订单获取支付宝 SDK 唤起参数（payType=13 对应支付宝）。
     * 不直接扣款；真正扣款必须由用户在支付宝收银台确认。返回的支付参数只在内存使用，不记录。
     */
    @Throws(LaundryApiException::class)
    fun prePayAlipay(token: String, order: LaundryCreatedTrade): LaundryPrepay {
        val js = callSignedFirst("pay/unify/prePay", mapOf("orderNo" to order.orderId, "payType" to "13", "token" to token), token, "获取支付宝支付参数")
        // 诊断只记录响应元数据/长度，绝不记录 prepayParam、messageId、token、订单号或签名原文。
        val data = js.optJSONObject("data")
        val paramRaw = data?.optString("prepayParam").orEmpty()
        val gw = data?.optString("gateway").orEmpty().filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(24)
        val msgIdLen = data?.optString("messageId").orEmpty().length
        val payNoLen = data?.optString("payNo").orEmpty().length
        val payTypeList = data?.opt("payTypeList")?.toString().orEmpty().filter { it.isDigit() || it == ',' || it == '[' || it == ']' || it == '"' || it == ':' || it == ' ' }.take(100)
        AppLog.i("胖乖支付诊断：预支付 code=${js.optString("code").take(8)} msg=${js.optString("msg").take(60)} dataKeys=${data?.keys()?.asSequence()?.toList()?.sorted()?.joinToString(",").orEmpty()} exist=${data?.opt("exist")?.toString()?.take(8)} gateway=$gw messageIdLen=$msgIdLen payNoLen=$payNoLen payTypeList=$payTypeList prepayLen=${paramRaw.length}")
        if (data == null) throw LaundryApiException("平台没有返回支付参数，订单尚未支付。请稍后重试或到官方 App 查看。")
        val param = paramRaw
        val list = ArrayList<Int>()
        data.optJSONArray("payTypeList")?.let { arr ->
            for (i in 0 until arr.length()) {
                val n = arr.optString(i).toIntOrNull() ?: arr.optInt(i, -1)
                if (n > 0) list.add(n)
            }
        }
        // 支付宝渠道未开通/金额为0时平台仍可能 code=0，但 prepayParam 为空并在 payTypeList 给出实际可用渠道。
        // 这里返回结构化结果，由 ViewModel 决定：明确 0 元且已核验才走平台 0 元确认；绝不擅自改用余额扣款。
        return LaundryPrepay(data.optString("gateway").trim(), param, list.distinct())
    }

    /**
     * 仅用于官方订单金额经只读核验确为 0.00 元的场景：调用平台的余额渠道完成 0 元确认。
     * 余额渠道对正金额会真实扣余额，因此 verifiedZero 必须由调用方在核验官方订单金额后传入；
     * 仅发一次，不自动重试。平台返回成功后仍需只读核验订单状态。
     */
    @Throws(LaundryApiException::class)
    fun confirmZeroAmountOrder(token: String, order: LaundryCreatedTrade, verifiedZero: Boolean) {
        if (!verifiedZero) throw LaundryApiException("订单金额尚未核验为 0 元，已阻止调用余额渠道。")
        val js = executeRequest(signedRequest("/pay/unify/pay", mapOf("orderNo" to order.orderId, "payType" to "2", "token" to token), token), "确认 0 元订单")
        val data = js.opt("data")
        AppLog.i("胖乖支付诊断：0元确认 code=${js.optString("code").take(8)} msg=${js.optString("msg").take(60)} dataType=${when (data) { null -> "null"; is JSONObject -> "object:${data.keys().asSequence().toList().sorted().joinToString(",").take(80)}"; is JSONArray -> "array"; else -> data.javaClass.simpleName }}")
    }

    /**
     * 只读核验真实订单状态；orderStatus：0 待支付、2 已支付、3 已完成（含义来自公开客户端订单列表）。
     * 只用官方订单详情核对，不根据客户端返回值伪造“已启动”。
     */
    @Throws(LaundryApiException::class)
    fun fetchOrderStatus(token: String, orderId: String, tradeNo: String): LaundryOrderStatus? {
        for (id in listOf(orderId, tradeNo).filter { it.isNotBlank() }.distinct()) {
            val js = try {
                callSignedFirst("order/detail", mapOf("orderId" to id, "token" to token), token, "核验订单状态")
            } catch (e: LaundryApiException) {
                if (e.authExpired) throw e
                continue
            }
            val data = js.optJSONObject("data") ?: continue
            val line = data.optJSONArray("lineItems")?.optJSONObject(0)
            // org.json 对 JSON null 调用 optString 可能得到字面量 "null"；这里统一当空值，不展示也不当成金额/模式。
            fun txt(o: JSONObject?, k: String): String {
                if (o == null || !o.has(k) || o.isNull(k)) return ""
                val v = o.optString(k).trim()
                return if (v.equals("null", ignoreCase = true) || v.equals("undefined", ignoreCase = true)) "" else v
            }
            return LaundryOrderStatus(
                orderStatus = txt(data, "orderStatus").toIntOrNull(),
                machineName = txt(data, "machineName"),
                machineFunctionName = txt(data, "machineFunctionName"),
                skuName = txt(line, "skuName"),
                payPrice = txt(data, "payPrice"),
                shopName = txt(data, "shopName"),
                createTime = txt(data, "createTime"),
                completeTime = txt(data, "completeTime"),
                finishTime = txt(data, "finishTime"),
                markMinutes = txt(data, "markMinutes").toIntOrNull(),
            )
        }
        return null
    }
}
