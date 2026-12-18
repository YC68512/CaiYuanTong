package com.caityuantong.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.caityuantong.app.core.AppLog
import com.caityuantong.app.core.SecureSessionStore
import com.caityuantong.app.data.laundry.LaundryClient
import com.caityuantong.app.data.laundry.LaundryCreatedTrade
import com.caityuantong.app.data.laundry.LaundryGoods
import com.caityuantong.app.data.laundry.LaundryMachine
import com.caityuantong.app.data.laundry.LaundryMachineType
import com.caityuantong.app.data.laundry.LaundryOrder
import com.caityuantong.app.data.laundry.LaundryPrepay
import com.caityuantong.app.data.laundry.LaundryProtocol
import com.caityuantong.app.data.laundry.LaundryQr
import com.caityuantong.app.data.laundry.LaundrySession
import com.caityuantong.app.data.laundry.LaundryShop
import com.caityuantong.app.data.laundry.LaundrySku
import com.caityuantong.app.data.laundry.LaundryTime
import com.caityuantong.app.data.laundry.WASHER_MACHINE_TYPE_ID
import com.caityuantong.app.data.laundry.isLaundryService
import com.caityuantong.app.data.laundry.laundryAreaOf
import com.caityuantong.app.data.laundry.laundryRoomOrder
import com.caityuantong.app.laundry.LaundryFinishReminder
import com.caityuantong.app.laundry.LaundryFinishWatch
import com.caityuantong.app.laundry.LaundryReminder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class LaundryPayPhase {
    IDLE, CREATING, PREPAYING, READY_FOR_SDK, LAUNCHING, CONFIRMING, SUCCESS, FAILED, UNKNOWN;

    /** 当前正在请求/拉起支付宝或核验，禁止再次发起交易或切换模式。 */
    val busy: Boolean get() = this == CREATING || this == PREPAYING || this == READY_FOR_SDK || this == LAUNCHING || this == CONFIRMING
}

/** 待支付/处理中订单锁定当前机器和模式，避免重复下单或重复扣款。 */
val LaundryPayUi.lockedToOrder: Boolean get() = orderCreated || phase.busy

/** 只有尚未建单、明确建单失败未扣款、或本次订单已成功确认时，才允许重新扫码开始新的交易。 */
val LaundryPayUi.canRescan: Boolean get() = when (phase) {
    LaundryPayPhase.IDLE -> true
    LaundryPayPhase.SUCCESS -> true
    LaundryPayPhase.FAILED -> !orderCreated
    else -> false
}

/**
 * App 内支付宝结算状态。仅保存阶段、提示和脱敏状态码；
 * 不保存 prepayParam、支付宝返回值原文、支付密码、订单号或任何支付凭据。
 */
data class LaundryPayUi(
    val phase: LaundryPayPhase = LaundryPayPhase.IDLE,
    val requestId: Long = 0L,
    val message: String? = null,
    val orderCreated: Boolean = false,
    val canRetry: Boolean = false,
    val resultStatus: Int? = null,
    val orderStatus: Int? = null,
    /** 本次为官方核验过的 0 元订单：无需支付宝，走平台 0 元确认。 */
    val freeOrder: Boolean = false,
)

/**
 * 扫码识机（只读预览）+ 用户确认后的真实支付状态。
 * 本状态不保存二维码原文、NQT、prepayParam、订单号或支付信息；NQT只在网络请求栈内短暂存在。
 */
data class LaundryScanUi(
    val scanning: Boolean = false,
    val goods: LaundryGoods? = null,
    val loadingModes: Boolean = false,
    val modes: List<LaundrySku>? = null,
    val error: String? = null,
    val pay: LaundryPayUi = LaundryPayUi(),
)

/**
 * 当前正在进行的洗衣（来自官方订单状态2 + 订单详情）。
 * endAtMillis 优先取官方 completeTime；只有缺失时才用官方 createTime + markMinutes 估算，并用 endIsOfficial 区分。
 */
data class LaundryActiveWash(
    /** 官方订单标识的截断哈希，仅用于关联本机完成提醒，不保存订单号明文。 */
    val orderKey: String = "",
    val machineName: String,
    val shopName: String,
    val modeName: String,
    val functionName: String,
    val orderStatus: Int = 2,
    val startAtMillis: Long? = null,
    val endAtMillis: Long? = null,
    val endIsOfficial: Boolean = false,
    val markMinutes: Int? = null,
    val observedAt: Long = 0L,
)

data class LaundryUi(
    val loggedIn: Boolean = false,
    val phoneMasked: String = "",
    val balance: String? = null,
    val balanceLoaded: Boolean = false,
    val orders: List<LaundryOrder>? = null,
    val rooms: List<LaundryShop> = emptyList(),
    val roomsLoaded: Boolean = false,
    val roomStatuses: Map<String, List<LaundryMachineType>> = emptyMap(),
    /** 自动识别的常用洗衣房：来自最近一笔真正的洗衣订单（饮水等其它设备订单不参与）。 */
    val favoriteShopId: String? = null,
    val selectedShopId: String? = null,
    val freeMachines: List<LaundryMachine>? = null,
    val freeNote: String? = null,
    /** 当前唯一的空闲提醒目标（非空表示已开启）；只保存门店 ID/公开名称，不保存其它账号内容。 */
    val reminderShopId: String? = null,
    val reminderShopName: String = "",
    val updatedAt: Long = 0L,
    val loading: Boolean = false,
    val error: String? = null,
    val sendingSms: Boolean = false,
    val smsSent: Boolean = false,
    val smsNotice: String? = null,
    val smsIsError: Boolean = false,
    val loggingIn: Boolean = false,
    val loginError: String? = null,
    val scan: LaundryScanUi = LaundryScanUi(),
    /** 当前正在使用的洗衣机列表（可同时有多台）；无进行中订单为空。只存展示字段，不存支付参数。 */
    val activeWashes: List<LaundryActiveWash> = emptyList(),
)

/** 胖乖生活洗衣房只读状态：余额、我的订单、按书院/洗衣房识别的空闲洗衣机；会话令牌用 Android Keystore 加密持久化。 */
class LaundryViewModel(app: Application) : AndroidViewModel(app) {
    private val client = LaundryClient()
    private val store = SecureSessionStore(app)
    private val prefs = app.getSharedPreferences("cy_laundry_prefs_v1", android.content.Context.MODE_PRIVATE)
    private var session: LaundrySession? = null
    // 真实支付只保存在内存：待支付订单标识、一次性支付宝 SDK 参数。绝不写日志/磁盘。
    private var payOrder: LaundryCreatedTrade? = null
    private var sdkParam: String? = null
    private var pendingFreeFlow = false
    private var payRequestSeq = 0L
    private val _ui = MutableStateFlow(
        LaundryUi(
            reminderShopId = LaundryReminder.activeShopId(app),
            reminderShopName = LaundryReminder.activeShopName(app),
        )
    )
    val ui: StateFlow<LaundryUi> = _ui

    init {
        val saved = store.loadLaundry()
        if (saved != null) {
            session = saved
            _ui.value = LaundryUi(
                loggedIn = true, phoneMasked = saved.phoneMasked,
                reminderShopId = LaundryReminder.activeShopId(app),
                reminderShopName = LaundryReminder.activeShopName(app),
            )
            AppLog.i("胖乖洗衣：已恢复本机加密会话，刷新只读数据")
            viewModelScope.launch { loadReadOnly(saved) }
        }
    }

    fun beginLogin() {
        _ui.update { it.copy(smsSent = false, smsNotice = null, smsIsError = false, loginError = null) }
    }

    fun sendSms(phone: String) {
        val p = phone.trim()
        if (p.length != 11 || !p.startsWith("1")) {
            _ui.update { it.copy(smsNotice = "请输入 11 位手机号", smsIsError = true) }; return
        }
        if (_ui.value.sendingSms) return
        _ui.update { it.copy(sendingSms = true, smsNotice = null, smsIsError = false, loginError = null) }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { client.sendSms(p) } }
            _ui.update { cur ->
                res.fold(
                    {
                        AppLog.i("胖乖洗衣：短信验证码请求成功")
                        cur.copy(sendingSms = false, smsSent = true, smsNotice = "验证码已发送，请查看手机短信后输入", smsIsError = false)
                    },
                    { e ->
                        val msg = e.message ?: "短信验证码发送失败"
                        AppLog.w("胖乖洗衣：发送短信失败 ${msg.take(80)}")
                        cur.copy(sendingSms = false, smsNotice = msg, smsIsError = true, smsSent = false)
                    },
                )
            }
        }
    }

    fun login(phone: String, code: String) {
        val p = phone.trim(); val c = code.trim()
        if (p.length != 11) { _ui.update { it.copy(loginError = "请输入 11 位手机号") }; return }
        if (c.length < 4) { _ui.update { it.copy(loginError = "请输入短信验证码") }; return }
        if (_ui.value.loggingIn) return
        _ui.update { it.copy(loggingIn = true, loginError = null) }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { client.login(p, c) } }
            val s = res.getOrNull()
            if (s == null) {
                val msg = res.exceptionOrNull()?.message ?: "登录失败，请重试"
                AppLog.w("胖乖洗衣：登录失败 ${msg.take(80)}")
                _ui.update { it.copy(loggingIn = false, loginError = msg) }
                return@launch
            }
            session = s
            store.saveLaundry(s)
            AppLog.i("胖乖洗衣：登录成功，会话已加密保存，开始只读查询")
            _ui.update { it.copy(loggedIn = true, phoneMasked = s.phoneMasked, loggingIn = false, loginError = null, smsSent = false, smsNotice = null, error = null) }
            loadReadOnly(s)
        }
    }

    fun refresh() {
        val s = session
        if (s == null) {
            _ui.update { it.copy(error = "登录已失效，请重新登录胖乖生活。", loggedIn = false, activeWashes = emptyList()) }
            return
        }
        if (_ui.value.loading) return
        viewModelScope.launch { loadReadOnly(s) }
    }

    /** 为当前选中的洗衣房开启本机空闲提醒（通知权限由界面先请求并确认）。 */
    fun enableReminderForSelected() {
        val app = getApplication<Application>()
        val cur = _ui.value
        if (!cur.loggedIn) return
        val shop = cur.rooms.firstOrNull { it.id == cur.selectedShopId } ?: return
        val idle = cur.roomStatuses[shop.id]?.sumOf { it.idleCount } ?: 0
        LaundryReminder.enable(app, shop.id, shop.name, idle)
        _ui.update { it.copy(reminderShopId = shop.id, reminderShopName = shop.name) }
    }

    fun disableReminder() {
        LaundryReminder.disable(getApplication())
        _ui.update { it.copy(reminderShopId = null, reminderShopName = "") }
    }

    /** 用户主动点「测试通知」：仅在已开启提醒的房间当前确实有空闲时发一条，方便确认系统通知权限/渠道。 */
    fun sendReminderTest(): String {
        val app = getApplication<Application>()
        val cur = _ui.value
        val shop = cur.rooms.firstOrNull { it.id == cur.reminderShopId } ?: return "请先开启当前洗衣房的空闲提醒"
        val types = cur.roomStatuses[shop.id] ?: return "当前机器状态没读到，稍后再试"
        val idle = types.sumOf { it.idleCount }
        if (idle <= 0) return "当前没有空闲机器，暂不发送测试通知"
        val total = types.sumOf { it.total }
        val ok = LaundryReminder.notifyIdle(app, shop.name, idle, total)
        if (ok) LaundryReminder.markWasIdle(app, true)
        AppLog.i("洗衣房提醒：手动测试通知 已显示=$ok")
        return if (ok) "测试通知已发送，请查看通知栏" else "通知未发送成功，请检查系统通知权限"
    }

    /** 手动切换洗衣房：只更新选中项并只读刷新该房间空闲机器编号。 */
    fun selectShop(shopId: String) {
        val s = session ?: return
        if (_ui.value.rooms.none { it.id == shopId }) return
        if (_ui.value.selectedShopId == shopId && _ui.value.freeMachines != null) return
        // 记住用户手动选择的洗衣房（非敏感偏好，只存门店 ID；退出登录时清除，换账号不会继承）
        prefs.edit().putString("preferred_shop_id", shopId).apply()
        _ui.update { it.copy(selectedShopId = shopId, freeMachines = null, freeNote = null) }
        viewModelScope.launch { loadFreeForShop(s, shopId) }
    }

    private suspend fun loadFreeForShop(s: LaundrySession, shopId: String) {
        val typeId = _ui.value.roomStatuses[shopId]?.firstOrNull { it.machineTypeId == WASHER_MACHINE_TYPE_ID }?.machineTypeId
            ?: _ui.value.roomStatuses[shopId]?.firstOrNull()?.machineTypeId ?: WASHER_MACHINE_TYPE_ID
        val res = withContext(Dispatchers.IO) { runCatching { client.fetchFreeMachines(s.token, shopId, typeId) } }
        if (session !== s || !_ui.value.loggedIn) return
        if (res.exceptionOrNull().isLaundryAuth()) {
            session = null; store.clearLaundry()
            LaundryReminder.clearAccountState(getApplication())
            LaundryFinishReminder.clearAll(getApplication())
            _ui.update { it.copy(loggedIn = false, freeMachines = null, freeNote = null, error = "胖乖登录已过期，请重新登录。", reminderShopId = null, reminderShopName = "", activeWashes = emptyList()) }
            return
        }
        if (_ui.value.selectedShopId != shopId) return
        _ui.update {
            it.copy(
                freeMachines = res.getOrNull(),
                freeNote = if (res.isSuccess) null else (res.exceptionOrNull()?.message ?: "空闲机器编号没读到"),
            )
        }
    }

    private fun isHuelRoom(shop: LaundryShop): Boolean {
        val t = shop.name + " " + shop.address + " " + shop.area
        val huel = t.contains("河南财经政法大学") || t.contains("金水东路180号")
        // 「河南财经政法大学」本身是全校汇总看板，不是可选择的单间洗衣房
        return huel && shop.name != "河南财经政法大学"
    }

    private suspend fun loadReadOnly(s: LaundrySession) {
        _ui.update { it.copy(loading = true, error = null) }
        val prevSelected = _ui.value.selectedShopId ?: prefs.getString("preferred_shop_id", null)
        val r = withContext(Dispatchers.IO) {
            val bRes = runCatching { client.fetchBalance(s.token) }
            if (bRes.exceptionOrNull().isLaundryAuth()) return@withContext LoadResult(authExpired = true)

            // 胖乖同一订单表混有饮水机等设备；只保留洗衣/烘干/脱水/洗鞋类服务
            val oResRaw = runCatching {
                val all = ArrayList<LaundryOrder>()
                val seen = HashSet<String>()
                for (page in 1..5) {
                    val chunk = client.fetchOrders(s.token, page = page, pageSize = 50)
                    var added = 0
                    for (o in chunk) {
                        val k = o.id.ifBlank { o.orderNo.ifBlank { "${o.createTime}|${o.machineName}" } }
                        if (seen.add(k)) { all.add(o); added += 1 }
                    }
                    if (chunk.isEmpty() || added == 0) break
                }
                all
            }
            if (oResRaw.exceptionOrNull().isLaundryAuth()) return@withContext LoadResult(authExpired = true)
            val orders: Result<List<LaundryOrder>> = if (oResRaw.isSuccess) {
                Result.success(oResRaw.getOrNull().orEmpty().filter { it.isLaundryService() })
            } else Result.failure(oResRaw.exceptionOrNull()!!)

            // 当前正在使用的洗衣机：只读查看状态为已支付/进行中(2)的订单详情，取官方预计结束时间 completeTime。
            val activeList = ArrayList<LaundryActiveWash>()
            if (orders.isSuccess) {
                val candidates = orders.getOrNull().orEmpty().filter { it.orderStatus == 2 }
                    .sortedByDescending { LaundryTime.parseLocalMillis(it.createTime) ?: 0L }
                for (o in candidates.take(5)) {
                    val dRes = runCatching { client.fetchOrderStatus(s.token, o.orderNo, o.id) }
                    if (dRes.exceptionOrNull().isLaundryAuth()) return@withContext LoadResult(authExpired = true)
                    val d = dRes.getOrNull()
                    AppLog.i("胖乖当前洗衣候选：列表状态=${o.orderStatus} 详情状态=${d?.orderStatus ?: "未读到"} 详情结束时间存在=${!d?.completeTime.isNullOrBlank()} 详情机器=${d?.machineName?.take(20).orEmpty()} 列表创建时间=${o.createTime.take(19)}")
                    // 若详情已明确完成/超时，不显示为正在使用；订单列表可能是稍旧的缓存。
                    if (d?.orderStatus != null && d.orderStatus != 2) continue
                    val startRaw = d?.createTime?.takeIf { it.isNotBlank() } ?: o.createTime
                    val start = LaundryTime.parseLocalMillis(startRaw)
                    val officialEndRaw = d?.completeTime?.takeIf { it.isNotBlank() } ?: o.completeTime
                    val officialEnd = LaundryTime.parseLocalMillis(officialEndRaw)
                    val minutes = d?.markMinutes ?: o.markMinutes
                    val fallbackEnd = if (start != null && minutes != null && minutes > 0) start + minutes * 60_000L else null
                    val end = officialEnd ?: fallbackEnd
                    activeList.add(LaundryActiveWash(
                        orderKey = LaundryFinishReminder.keyOf(o),
                        machineName = d?.machineName.orEmpty().ifBlank { o.machineName },
                        shopName = d?.shopName.orEmpty().ifBlank { o.shopName },
                        modeName = d?.skuName.orEmpty(),
                        functionName = d?.machineFunctionName.orEmpty().ifBlank { o.machineFunctionName },
                        orderStatus = 2,
                        startAtMillis = start,
                        endAtMillis = end,
                        endIsOfficial = officialEnd != null,
                        markMinutes = minutes,
                        observedAt = System.currentTimeMillis(),
                    ))
                    val remaining = end?.let { (it - System.currentTimeMillis()) / 1000L }
                    AppLog.i("胖乖当前洗衣诊断：进行中候选=${candidates.size} 详情读到=${d != null} 官方截止时间=${officialEnd != null} 估算截止=${officialEnd == null && fallbackEnd != null} 剩余秒=$remaining")
                }
                if (candidates.isEmpty()) AppLog.i("胖乖当前洗衣诊断：没有状态2的进行中订单")
                AppLog.i("胖乖当前洗衣诊断：展示进行中机器数=${activeList.size}")
            }

            // 官方 H5 附近门店（固定郑东校区坐标，type=7 洗衣类），只保留财院自己的单间洗衣房并按书院排序
            val roomsRes = runCatching {
                client.fetchNearbyLaundryShops(s.token).filter { isHuelRoom(it) }
                    .sortedWith(compareBy<LaundryShop>({ areaOrder(laundryAreaOf(it)) }, { laundryRoomOrder(it) }, { it.name }))
            }
            if (roomsRes.exceptionOrNull().isLaundryAuth()) return@withContext LoadResult(authExpired = true)
            val rooms = roomsRes.getOrNull().orEmpty()
            val statusResults = LinkedHashMap<String, Result<List<LaundryMachineType>>>()
            if (roomsRes.isSuccess) {
                for (room in rooms) {
                    val tr = runCatching { client.fetchMachineTypes(s.token, room.id) }
                    if (tr.exceptionOrNull().isLaundryAuth()) return@withContext LoadResult(authExpired = true)
                    statusResults[room.id] = tr
                }
            } else statusResults.clear()

            // 自动识别常用洗衣房：最近一笔真正的洗衣订单所属门店，仅在财院官方洗衣房列表内匹配
            val favOrder = orders.getOrNull()?.firstOrNull()
            val favorite = favOrder?.let { o -> rooms.firstOrNull { it.id == o.shopId } ?: rooms.firstOrNull { it.name == o.shopName } }?.id
            val target = prevSelected?.takeIf { id -> rooms.any { it.id == id } } ?: favorite ?: rooms.firstOrNull()?.id
            var freeRes: Result<List<LaundryMachine>>? = null
            if (target != null && roomsRes.isSuccess) {
                val types = statusResults[target]?.getOrNull().orEmpty()
                val typeId = types.firstOrNull { it.machineTypeId == WASHER_MACHINE_TYPE_ID }?.machineTypeId ?: types.firstOrNull()?.machineTypeId ?: WASHER_MACHINE_TYPE_ID
                freeRes = runCatching { client.fetchFreeMachines(s.token, target, typeId) }
                if (freeRes.exceptionOrNull().isLaundryAuth()) return@withContext LoadResult(authExpired = true)
            }
            LoadResult(
                balanceResult = bRes, ordersResult = orders, roomsResult = roomsRes, rooms = rooms,
                statusResults = statusResults, favoriteShopId = favorite, targetShopId = target, freeResult = freeRes,
                activeWashes = activeList,
            )
        }
        if (session !== s || !_ui.value.loggedIn) return
        if (r.authExpired) {
            session = null
            clearPaymentMemory()
            store.clearLaundry()
            LaundryReminder.clearAccountState(getApplication())
            LaundryFinishReminder.clearAll(getApplication())
            _ui.update { it.copy(loading = false, loggedIn = false, error = "胖乖登录已过期，请重新登录。", reminderShopId = null, reminderShopName = "", activeWashes = emptyList()) }
            return
        }

        // 同步“洗完了”后台提醒：官方预计结束时间变化时更新，订单完成/离开进行中列表时撤销。
        if (r.ordersResult?.isSuccess == true) {
            val watches = r.activeWashes.map {
                LaundryFinishWatch(it.orderKey, it.machineName, it.shopName, it.modeName.ifBlank { it.functionName }, it.endAtMillis)
            }
            runCatching { LaundryFinishReminder.sync(getApplication(), watches) }
        }

        val errs = ArrayList<String>()
        if (r.balanceResult?.isFailure == true) errs.add("余额没读到（${r.balanceResult.exceptionOrNull()?.message.orEmpty().take(50)}）")
        else if (r.balanceResult?.getOrNull() == null) errs.add("账户余额本次未读到")
        if (r.ordersResult?.isFailure == true) errs.add("订单没读到（${r.ordersResult.exceptionOrNull()?.message.orEmpty().take(50)}）")
        if (r.roomsResult?.isFailure == true) errs.add("附近洗衣房没读到（${r.roomsResult.exceptionOrNull()?.message.orEmpty().take(50)}）")
        else {
            val bad = r.statusResults.count { it.value.isFailure }
            if (bad > 0) errs.add("有 $bad 间洗衣房状态没读到，下面保留已读到的结果")
        }
        val anyOk = r.balanceResult?.isSuccess == true || r.ordersResult?.isSuccess == true || r.roomsResult?.isSuccess == true

        if (r.roomsResult?.isSuccess == true) {
            val summary = r.rooms!!.joinToString(" | ") { room ->
                val ts = r.statusResults[room.id]?.getOrNull()
                "${room.name}(${laundryAreaOf(room)})=" + ts?.joinToString("+") { "${it.name}:闲${it.idleCount}/忙${it.workingCount}" }.orEmpty()
            }
            val favName = r.rooms!!.firstOrNull { it.id == r.favoriteShopId }?.name.orEmpty()
            val targetName = r.rooms!!.firstOrNull { it.id == r.targetShopId }?.name.orEmpty()
            AppLog.i("胖乖洗衣只读：余额=${if (r.balanceResult?.getOrNull() != null) "有" else "未读到"} 洗衣订单=${r.ordersResult?.getOrNull()?.size ?: -1} 常用=${favName.ifBlank { "未识别" }} 当前=${targetName.ifBlank { "无" }} 空闲编号=${r.freeResult?.getOrNull()?.size ?: -1}；房间=$summary")
        } else if (r.ordersResult?.isSuccess == true) {
            AppLog.i("胖乖洗衣只读：余额=${if (r.balanceResult?.getOrNull() != null) "有" else "未读到"} 洗衣订单=${r.ordersResult.getOrNull()?.size ?: -1}；附近洗衣房未读到")
        }

        _ui.update { cur ->
            val newStatuses = cur.roomStatuses.toMutableMap()
            if (r.roomsResult?.isSuccess == true) {
                for ((id, res) in r.statusResults) if (res.isSuccess) newStatuses[id] = res.getOrNull().orEmpty()
            }
            // 保留用户手动选中的房间；若第一次进入/已失效，则使用从最近洗衣订单识别到的常用房间
            val selected = cur.selectedShopId?.takeIf { id -> r.rooms?.any { it.id == id } == true }
                ?: r.targetShopId
            cur.copy(
                loading = false,
                balance = if (r.balanceResult?.isSuccess == true) r.balanceResult.getOrNull() else cur.balance,
                balanceLoaded = cur.balanceLoaded || r.balanceResult?.isSuccess == true,
                orders = if (r.ordersResult?.isSuccess == true) r.ordersResult.getOrNull() else cur.orders,
                activeWashes = if (r.ordersResult?.isSuccess == true) r.activeWashes else cur.activeWashes,
                rooms = if (r.roomsResult?.isSuccess == true) r.rooms.orEmpty() else cur.rooms,
                roomsLoaded = cur.roomsLoaded || r.roomsResult?.isSuccess == true,
                roomStatuses = newStatuses,
                favoriteShopId = r.favoriteShopId ?: cur.favoriteShopId,
                selectedShopId = selected,
                freeMachines = if (selected == r.targetShopId) r.freeResult?.getOrNull() else cur.freeMachines,
                freeNote = if (selected == r.targetShopId) r.freeResult?.exceptionOrNull()?.message else cur.freeNote,
                updatedAt = if (anyOk) System.currentTimeMillis() else cur.updatedAt,
                error = errs.joinToString("；").takeIf { it.isNotBlank() },
            )
        }
    }

    private fun areaOrder(area: String): Int = when (area) { "雅苑" -> 0; "静苑" -> 1; "馨苑" -> 2; "怡苑" -> 3; else -> 9 }

    /** 清空上一次扫码预览（不触碰已有只读看板/提醒）。支付进行中/待支付订单未确认时不会丢失状态。 */
    fun resetScan() {
        val p = _ui.value.scan.pay
        if (p.phase.busy) return
        if (p.orderCreated && p.phase != LaundryPayPhase.SUCCESS) return
        sdkParam = null
        payOrder = null
        pendingFreeFlow = false
        _ui.update { it.copy(scan = LaundryScanUi()) }
    }

    /** 离开扫码/支付页面：仅在非处理中时清掉内存里的订单标识与支付参数；官方待支付订单仍可在生活页恢复。 */
    fun closeScanScreen() {
        if (_ui.value.scan.pay.phase.busy) return
        clearPaymentMemory()
        _ui.update { it.copy(scan = LaundryScanUi()) }
    }

    private fun clearPaymentMemory() {
        sdkParam = null
        payOrder = null
        pendingFreeFlow = false
    }

    private fun isExactZeroMoney(raw: String?): Boolean {
        val s = raw?.trim()?.removePrefix("¥")?.removePrefix("￥")?.replace(",", "") ?: return false
        if (!Regex("""^\d+(\.\d+)?$""").matches(s)) return false
        return runCatching { java.math.BigDecimal(s).compareTo(java.math.BigDecimal.ZERO) == 0 }.getOrDefault(false)
    }

    private fun markLaundryExpiredForPay(s: LaundrySession, payMessage: String) {
        if (session !== s) return
        session = null
        clearPaymentMemory()
        store.clearLaundry()
        LaundryReminder.clearAccountState(getApplication())
        LaundryFinishReminder.clearAll(getApplication())
        _ui.update {
            it.copy(
                loggedIn = false, phoneMasked = "", freeMachines = null, freeNote = null,
                reminderShopId = null, reminderShopName = "", error = "胖乖登录已过期，请重新登录。", activeWashes = emptyList(),
                scan = it.scan.copy(scanning = false, loadingModes = false, pay = LaundryPayUi(phase = LaundryPayPhase.FAILED, message = payMessage)),
            )
        }
    }

    /**
     * 用户已在确认框核对机器、模式、价格并点击确认：创建真实订单并获取支付宝参数。
     * 仅在内存保存订单标识和一次性的支付参数；创建订单只尝试一次，不自动重试。
     */
    fun beginAlipayPayment(goods: LaundryGoods, sku: LaundrySku) {
        val s = session
        val cur = _ui.value
        if (s == null || !cur.loggedIn) {
            _ui.update { it.copy(scan = it.scan.copy(pay = LaundryPayUi(phase = LaundryPayPhase.FAILED, message = "请先登录胖乖生活再支付。"))) }
            return
        }
        if (cur.scan.pay.phase.busy) return
        if (payOrder != null && cur.scan.pay.orderCreated && cur.scan.pay.phase != LaundryPayPhase.SUCCESS) {
            _ui.update { it.copy(scan = it.scan.copy(pay = it.scan.pay.copy(message = "已经有一个待支付订单，请继续支付该订单或先到官方 App 查看，不要重复下单。"))) }
            return
        }
        val recognized = cur.scan.goods
        if (recognized == null || recognized.id != goods.id || cur.scan.modes?.none { it.skuId == sku.skuId } != false) {
            _ui.update { it.copy(scan = it.scan.copy(pay = LaundryPayUi(phase = LaundryPayPhase.FAILED, message = "当前选择的模式不属于已识别的机器，请重新扫码。"))) }
            return
        }
        clearPaymentMemory()
        sdkParam = null
        pendingFreeFlow = isExactZeroMoney(sku.price)
        val free = pendingFreeFlow
        _ui.update { it.copy(scan = it.scan.copy(pay = LaundryPayUi(phase = LaundryPayPhase.CREATING, freeOrder = free, message = if (free) "正在向胖乖创建 0 元订单（不会扣余额）…" else "正在向胖乖创建订单（尚未扣款）…"))) }
        viewModelScope.launch {
            val created = withContext(Dispatchers.IO) { runCatching { client.createAlipayOrder(s.token, goods, sku.skuId) } }
            if (session !== s) return@launch
            val order = created.getOrNull()
            if (order == null) {
                val e = created.exceptionOrNull()
                if (e.isLaundryAuth()) {
                    markLaundryExpiredForPay(s, "胖乖登录已过期，未继续支付。请重新登录后查看官方订单，避免重复下单。")
                    return@launch
                }
                val msg = e?.message ?: "创建订单失败"
                val hasUnpaid = listOf("未支付", "未付款", "未完成", "待支付", "待付款", "上一笔").any { msg.contains(it) }
                val ambiguous = msg.contains("连不上") || msg.contains("暂时不可用") || msg.contains("操作太频繁") || msg.contains("未知") || msg.contains("不完整")
                if (hasUnpaid) {
                    _ui.update { it.copy(scan = it.scan.copy(pay = LaundryPayUi(phase = LaundryPayPhase.FAILED, message = "你有一笔尚未支付的洗衣订单，平台暂不允许再创建新订单。返回洗衣房在「待支付订单」里继续支付同一笔，或到官方 App 处理；不要重复扫码下单。"))) }
                    viewModelScope.launch { loadReadOnly(s) }
                } else if (ambiguous) {
                    _ui.update { it.copy(scan = it.scan.copy(pay = LaundryPayUi(phase = LaundryPayPhase.UNKNOWN, orderCreated = true, message = "下单请求没有收到明确回复，订单可能已经创建但尚未扣款。请先到胖乖生活官方 App 的订单里确认，不要连续重复下单。"))) }
                } else {
                    _ui.update { it.copy(scan = it.scan.copy(pay = LaundryPayUi(phase = LaundryPayPhase.FAILED, message = "创建订单失败（未扣款）：$msg"))) }
                }
                return@launch
            }
            payOrder = order
            AppLog.i("胖乖支付：待支付订单已创建（尚未扣款）")
            _ui.update { it.copy(scan = it.scan.copy(pay = LaundryPayUi(phase = LaundryPayPhase.PREPAYING, freeOrder = pendingFreeFlow, message = if (pendingFreeFlow) "0 元订单已创建，正在只读核验官方应付金额（不会扣余额）…" else "订单已创建，正在获取支付宝收银台参数（尚未扣款）…", orderCreated = true))) }
            fetchPrepayForPending(s, order)
        }
    }

    private fun payChannelNames(codes: List<Int>): String = codes.joinToString("、") { c ->
        when (c) { 2 -> "余额($c)"; 13, 15 -> "支付宝($c)"; 31, 32 -> "微信($c)"; else -> "方式$c" }
    }

    /** 已核验官方应付金额为 0.00：调用平台 0 元确认（余额渠道对0元不扣余额），随后只读核验订单。 */
    private suspend fun confirmVerifiedZeroOrder(s: LaundrySession, order: LaundryCreatedTrade) {
        val res = withContext(Dispatchers.IO) { runCatching { client.confirmZeroAmountOrder(s.token, order, verifiedZero = true) } }
        if (session !== s) return
        res.fold(
            onSuccess = {
                AppLog.i("胖乖支付：0 元订单平台已接受确认，正在只读核验订单状态")
                _ui.update { it.copy(scan = it.scan.copy(pay = it.scan.pay.copy(phase = LaundryPayPhase.CONFIRMING, freeOrder = true, resultStatus = null, canRetry = false, message = "平台已接受 0 元订单确认，正在核验官方订单与启动状态…"))) }
                verifyPaidOrder(s, order)
            },
            onFailure = { e ->
                if (e.isLaundryAuth()) {
                    markLaundryExpiredForPay(s, "胖乖登录已过期，0 元订单尚未确认。请重新登录后查看官方订单。")
                } else {
                    val msg = e.message ?: "平台暂时未接受 0 元确认"
                    _ui.update { it.copy(scan = it.scan.copy(pay = it.scan.pay.copy(phase = LaundryPayPhase.FAILED, orderCreated = true, canRetry = true, freeOrder = true, message = "0 元订单确认未成功（正金额才会扣余额，本次未核验通过前不会调用）：$msg 可重试同一订单；如提示订单异常请到官方 App 查看。"))) }
                }
            },
        )
    }

    /**
     * 从官方订单列表恢复待支付(status=0)订单：不创建新订单，直接为同一订单重新获取支付宝参数或做0元确认。
     * 适用于用户取消支付、退出页面、进程被杀后回来，或平台提示有上一笔未支付订单。
     */
    fun resumePendingOrder(order: LaundryOrder) {
        val s = session
        if (s == null || !_ui.value.loggedIn) {
            _ui.update { it.copy(error = "登录已失效，请重新登录后再继续支付待支付订单。") }
            return
        }
        if (order.orderStatus != 0) return
        if (_ui.value.scan.pay.phase.busy) return
        val orderId = order.id.trim().ifBlank { order.orderNo.trim() }
        if (orderId.isBlank()) {
            _ui.update { it.copy(error = "这笔待支付订单缺少订单标识，请到胖乖生活官方 App 查看。") }
            return
        }
        clearPaymentMemory()
        sdkParam = null
        // 待支付订单的应付金额：payPrice 优先，缺失时用 markPrice；仅数值确为0才允许走0元确认。
        pendingFreeFlow = isExactZeroMoney(order.payPrice ?: order.markPrice)
        val resumed = LaundryCreatedTrade(orderId = orderId, tradeNo = order.orderNo, tradeType = order.orderType)
        payOrder = resumed
        AppLog.i("胖乖支付：从官方待支付订单恢复，不重新下单 free=$pendingFreeFlow")
        _ui.update { it.copy(scan = LaundryScanUi(pay = LaundryPayUi(
            phase = LaundryPayPhase.PREPAYING, orderCreated = true, freeOrder = pendingFreeFlow,
            message = if (pendingFreeFlow) "正在恢复同一笔0元订单并只读核验官方金额（不会扣余额）…" else "正在为官方待支付订单重新获取支付宝收银台参数（不会重复下单）…",
        ))) }
        viewModelScope.launch { fetchPrepayForPending(s, resumed) }
    }

    private suspend fun fetchPrepayForPending(s: LaundrySession, order: LaundryCreatedTrade) {
        if (pendingFreeFlow) {
            // 关键安全步骤：0元模式不直接调支付宝；先只读核验官方订单的应付金额确实为0，再走平台0元确认。
            val checked = withContext(Dispatchers.IO) { runCatching { client.fetchOrderStatus(s.token, order.orderId, order.tradeNo) } }
            if (session !== s) return
            val checkErr = checked.exceptionOrNull()
            if (checkErr.isLaundryAuth()) {
                markLaundryExpiredForPay(s, "胖乖登录已过期，0 元订单尚未确认。请重新登录后查看官方订单。")
                return
            }
            val official = checked.getOrNull()
            val zero = isExactZeroMoney(official?.payPrice)
            AppLog.i("胖乖支付诊断：0元订单核验 status=${official?.orderStatus ?: -1} payPricePresent=${!official?.payPrice.isNullOrBlank()} payPriceZero=$zero")
            if (official != null && zero) {
                if (official.orderStatus == 2 || official.orderStatus == 3) {
                    val label = LaundryProtocol.orderStatusLabel(official.orderStatus)
                    _ui.update { it.copy(scan = it.scan.copy(pay = it.scan.pay.copy(phase = LaundryPayPhase.SUCCESS, freeOrder = true, orderStatus = official.orderStatus, orderCreated = true, canRetry = false, message = "0 元订单官方状态：$label。机器是否已启动请以现场为准。"))) }
                    loadReadOnly(s)
                    return
                }
                confirmVerifiedZeroOrder(s, order)
                return
            }
            if (official != null && !official.payPrice.isNullOrBlank() && !zero) {
                // 官方订单应付不是0元：绝不走余额渠道；回退到正常支付宝预支付，让用户在支付宝确认实际金额。
                pendingFreeFlow = false
                AppLog.i("胖乖支付：官方订单金额非0元，改用支付宝，禁止余额扣款路径")
                _ui.update { it.copy(scan = it.scan.copy(pay = it.scan.pay.copy(freeOrder = false, message = "官方订单应付金额不是 0 元，正在获取支付宝收银台参数（不会从余额扣款）…"))) }
            } else {
                // 无法确认官方金额为0：不调用任何支付/余额接口，仅允许稍后重试只读核验同一订单。
                _ui.update { it.copy(scan = it.scan.copy(pay = it.scan.pay.copy(phase = LaundryPayPhase.FAILED, orderCreated = true, canRetry = true, freeOrder = true, message = "0 元订单已创建（尚未确认启动，未扣余额）。为防误扣余额，必须先从官方订单核验应付金额为 0.00。当前暂未读到金额，可点下方重试同一订单；也可到官方 App 处理。"))) }
                return
            }
        }
        val result = withContext(Dispatchers.IO) { runCatching { client.prePayAlipay(s.token, order) } }
        if (session !== s) return
        result.fold(
            onSuccess = { prepay ->
                if (prepay.orderParam.isBlank()) {
                    pendingFreeFlow = false
                    val names = payChannelNames(prepay.payTypeList).ifBlank { "平台未告知" }
                    val alipayUnavailable = prepay.payTypeList.isNotEmpty() && !prepay.payTypeList.contains(13) && !prepay.payTypeList.contains(15)
                    val msg = if (alipayUnavailable) {
                        "订单已创建但该订单当前没有支付宝参数，平台回报可用渠道：$names。财院通不会擅自改用余额扣款；请使用胖乖官方 App 选择可用方式完成，或到官方 App 查看/处理此订单。"
                    } else {
                        "订单已创建（尚未扣款），但平台本次没有返回支付宝支付参数，回报可用渠道：$names。请稍后重试同一订单或到官方 App 查看。"
                    }
                    _ui.update { it.copy(scan = it.scan.copy(pay = it.scan.pay.copy(phase = LaundryPayPhase.FAILED, freeOrder = false, orderCreated = true, canRetry = !alipayUnavailable, message = msg))) }
                    return@fold
                }
                sdkParam = prepay.orderParam
                payRequestSeq += 1L
                AppLog.i("胖乖支付：已取得支付宝收银台参数，等待用户本人确认（不记录参数）")
                _ui.update {
                    it.copy(scan = it.scan.copy(pay = it.scan.pay.copy(
                        phase = LaundryPayPhase.READY_FOR_SDK, requestId = payRequestSeq, freeOrder = false,
                        message = "正在打开支付宝收银台，请在支付宝内核对金额后由你本人确认…", canRetry = false,
                    )))
                }
            },
            onFailure = { e ->
                if (e.isLaundryAuth()) {
                    markLaundryExpiredForPay(s, "胖乖登录已过期，订单尚未支付。请重新登录后查看官方订单。")
                } else {
                    val msg = e.message ?: "暂时无法获取支付宝支付参数"
                    _ui.update {
                        it.copy(scan = it.scan.copy(pay = it.scan.pay.copy(
                            phase = LaundryPayPhase.FAILED, orderCreated = true, canRetry = true,
                            message = "订单已创建但未能打开支付宝（尚未扣款）：$msg 可点下方「继续支付此订单」重新获取支付参数，不会重复下单。",
                        )))
                    }
                }
            },
        )
    }

    /** 预支付参数已取出交给官方 SDK；一次性消费，防止重复拉起。 */
    fun consumePayRequest(requestId: Long): String? {
        val p = _ui.value.scan.pay
        if (p.phase != LaundryPayPhase.READY_FOR_SDK || p.requestId != requestId) return null
        val param = sdkParam ?: return null
        sdkParam = null
        _ui.update { it.copy(scan = it.scan.copy(pay = it.scan.pay.copy(phase = LaundryPayPhase.LAUNCHING, message = "正在调起支付宝收银台，请在支付宝内完成确认…"))) }
        return param
    }

    /** 仅对同一待支付订单重新获取支付宝参数，不再次调用下单接口。 */
    fun retryPendingPrepay() {
        val s = session ?: return
        val order = payOrder ?: return
        val p = _ui.value.scan.pay
        if (!p.canRetry || p.phase.busy || p.phase == LaundryPayPhase.SUCCESS) return
        sdkParam = null
        _ui.update { it.copy(scan = it.scan.copy(pay = p.copy(phase = LaundryPayPhase.PREPAYING, canRetry = false, freeOrder = pendingFreeFlow, message = if (pendingFreeFlow) "正在重新只读核验 0 元订单并确认启动（不会扣余额）…" else "正在为同一个待支付订单重新获取支付宝参数…"))) }
        viewModelScope.launch { fetchPrepayForPending(s, order) }
    }

    /** 支付宝 SDK 返回后只上报状态码；不保存/记录 SDK 返回的签名、订单原文或支付凭据。 */
    fun onAlipaySdkFinished(status: Int?, sdkError: Boolean = false) {
        val s = session
        val order = payOrder
        if (s == null || order == null) {
            sdkParam = null
            _ui.update { it.copy(scan = it.scan.copy(pay = it.scan.pay.copy(phase = LaundryPayPhase.UNKNOWN, canRetry = false, message = "支付宝调用已结束，但本地会话或待支付订单信息已失效，无法核验。请先到胖乖生活官方 App 和支付宝账单查看，切勿重复付款。"))) }
            return
        }
        if (sdkError || status == null) {
            AppLog.i("胖乖支付：支付宝 SDK 调用异常，结果未确认，不自动重试扣款")
            _ui.update { it.copy(scan = it.scan.copy(pay = it.scan.pay.copy(phase = LaundryPayPhase.CONFIRMING, resultStatus = null, canRetry = false, message = "调用支付宝时出现异常，无法确定是否已支付，请勿重复付款；正在核验官方订单…"))) }
            viewModelScope.launch { verifyPaidOrder(s, order) }
            return
        }
        when (status) {
            9000 -> {
                AppLog.i("胖乖支付：支付宝返回 9000，等待胖乖官方订单确认")
                _ui.update { it.copy(scan = it.scan.copy(pay = it.scan.pay.copy(phase = LaundryPayPhase.CONFIRMING, resultStatus = status, canRetry = false, message = "支付宝显示支付成功，正在向胖乖官方核验订单与启动状态…"))) }
                viewModelScope.launch { verifyPaidOrder(s, order) }
            }
            6001 -> {
                AppLog.i("胖乖支付：用户取消支付宝收银台")
                _ui.update { it.copy(scan = it.scan.copy(pay = it.scan.pay.copy(phase = LaundryPayPhase.FAILED, resultStatus = status, orderCreated = true, canRetry = true, message = "已取消支付宝付款，通常不会扣款；待支付订单仍在。可继续支付此订单，不必重新下单。"))) }
            }
            4000 -> {
                AppLog.i("胖乖支付：支付宝返回 4000（支付失败）")
                _ui.update { it.copy(scan = it.scan.copy(pay = it.scan.pay.copy(phase = LaundryPayPhase.FAILED, resultStatus = status, orderCreated = true, canRetry = true, message = "支付宝返回支付失败（4000），通常未扣款。可继续支付此订单或到官方 App 查看订单；如支付宝提示已扣款，请勿重复支付。"))) }
            }
            8000, 6004 -> {
                AppLog.i("胖乖支付：支付宝返回 $status（处理中/结果待确认），不自动重试")
                _ui.update { it.copy(scan = it.scan.copy(pay = it.scan.pay.copy(phase = LaundryPayPhase.CONFIRMING, resultStatus = status, canRetry = false, message = "支付宝表示支付处理中或结果待确认，请勿重复付款；正在核验胖乖官方订单…"))) }
                viewModelScope.launch { verifyPaidOrder(s, order) }
            }
            else -> {
                AppLog.i("胖乖支付：支付宝返回未确认状态 $status，不自动重试扣款")
                _ui.update { it.copy(scan = it.scan.copy(pay = it.scan.pay.copy(phase = LaundryPayPhase.CONFIRMING, resultStatus = status, canRetry = false, message = "支付宝返回未确认状态（$status），请勿重复付款；正在核验官方订单…"))) }
                viewModelScope.launch { verifyPaidOrder(s, order) }
            }
        }
    }

    /** 支付后只读核验官方订单状态；不对支付结果做猜测，也不自动重新发起支付。 */
    private suspend fun verifyPaidOrder(s: LaundrySession, order: LaundryCreatedTrade) {
        var last: com.caityuantong.app.data.laundry.LaundryOrderStatus? = null
        var queryError: String? = null
        for (attempt in 0 until 7) {
            if (session !== s) return
            val res = withContext(Dispatchers.IO) { runCatching { client.fetchOrderStatus(s.token, order.orderId, order.tradeNo) } }
            if (session !== s) return
            val e = res.exceptionOrNull()
            if (e.isLaundryAuth()) {
                markLaundryExpiredForPay(s, "胖乖登录已过期，无法核验支付后的订单。请到官方 App 查看订单，切勿重复付款。")
                return
            }
            if (e != null) queryError = e.message
            val status = res.getOrNull()
            if (status != null) { last = status; queryError = null }
            val code = last?.orderStatus
            if (code == 2 || code == 3) {
                val label = LaundryProtocol.orderStatusLabel(code)
                val machine = last?.machineName.orEmpty().take(30)
                val sku = last?.skuName.orEmpty().take(30)
                val detail = listOf(machine, sku).filter { it.isNotBlank() }.joinToString(" · ")
                val free = _ui.value.scan.pay.freeOrder
                val successHead = if (free) "0 元订单确认成功" else "支付成功"
                _ui.update { it.copy(scan = it.scan.copy(pay = it.scan.pay.copy(phase = LaundryPayPhase.SUCCESS, resultStatus = if (free) null else (it.scan.pay.resultStatus ?: 9000), orderStatus = code, canRetry = false, orderCreated = true, message = "$successHead，胖乖官方订单状态：$label${if (detail.isNotBlank()) "（$detail）" else ""}。机器是否已启动请以现场为准。"))) }
                AppLog.i("胖乖支付：官方订单已确认状态=$code free=$free")
                // 只读刷新余额/订单列表，让生活页同步最新订单；不改变本次支付结果。
                loadReadOnly(s)
                return
            }
            if (attempt < 6) delay(1500L)
        }
        if (session !== s) return
        val sdkStatus = _ui.value.scan.pay.resultStatus
        val freeFlow = _ui.value.scan.pay.freeOrder
        val official = last?.orderStatus?.let { LaundryProtocol.orderStatusLabel(it) } ?: (queryError?.let { "暂未读到：$it" } ?: "暂未读到")
        val msg = when {
            freeFlow -> "平台已接受 0 元订单确认，但官方订单暂未显示已支付/已完成（当前：$official）。请先不要重复操作；稍后点「只读核验官方订单状态」或到官方 App 查看，如持续未启动请联系平台客服。"
            sdkStatus == 9000 -> "支付宝显示支付成功，但胖乖官方订单尚未确认（当前：$official）。请勿重复付款；稍后重新核验订单或到官方 App 查看，如持续未启动请联系平台客服。"
            else -> "支付结果尚未确认（支付宝状态：${sdkStatus ?: "无"}，官方订单：$official）。请勿重复付款；稍后重新核验订单或到官方 App 查看。"
        }
        _ui.update { it.copy(scan = it.scan.copy(pay = it.scan.pay.copy(phase = LaundryPayPhase.UNKNOWN, orderStatus = last?.orderStatus, canRetry = false, orderCreated = true, message = msg))) }
        AppLog.i("胖乖支付：暂未确认 支付宝状态=${sdkStatus ?: -1} 订单状态=${last?.orderStatus ?: -1} free=$freeFlow")
    }

    /** 仅只读复查同一个订单，不重新支付。 */
    fun recheckPendingOrder() {
        val s = session ?: return
        val order = payOrder ?: return
        val p = _ui.value.scan.pay
        if (p.phase.busy || p.phase == LaundryPayPhase.SUCCESS) return
        if (p.phase != LaundryPayPhase.UNKNOWN && !p.orderCreated) return
        _ui.update { it.copy(scan = it.scan.copy(pay = p.copy(phase = LaundryPayPhase.CONFIRMING, message = "正在只读核验胖乖官方订单状态…", canRetry = false))) }
        viewModelScope.launch { verifyPaidOrder(s, order) }
    }

    /**
     * 处理用户主动扫描到的洗衣机二维码：只在内存解析 NQT 并做只读识别 + 读取模式价格。
     * 不记录二维码原文/NQT，不创建订单、不调预支付、不启动设备、不扣款。
     */
    fun onQrScanned(raw: String) {
        if (_ui.value.scan.pay.lockedToOrder) return
        val nqt = LaundryQr.extractNqt(raw)?.takeIf { it.length <= 4096 }
        if (nqt == null) {
            _ui.update { it.copy(scan = LaundryScanUi(error = "不是有效的胖乖洗衣机二维码（缺少设备参数）。请扫描洗衣机机身上的官方二维码。")) }
            return
        }
        val s = session
        if (s == null || !_ui.value.loggedIn) {
            _ui.update { it.copy(scan = LaundryScanUi(error = "请先登录胖乖生活，再扫码识别洗衣机。")) }
            return
        }
        if (_ui.value.scan.scanning) return
        _ui.update { it.copy(scan = LaundryScanUi(scanning = true)) }
        viewModelScope.launch {
            val goodsRes = withContext(Dispatchers.IO) { runCatching { client.scanGoods(s.token, nqt) } }
            if (session !== s) return@launch
            val goods = goodsRes.getOrNull()
            if (goods == null) {
                val e = goodsRes.exceptionOrNull()
                if (e.isLaundryAuth()) {
                    session = null; store.clearLaundry(); LaundryReminder.clearAccountState(getApplication()); LaundryFinishReminder.clearAll(getApplication())
                    _ui.update { it.copy(loggedIn = false, phoneMasked = "", freeMachines = null, freeNote = null, reminderShopId = null, reminderShopName = "", error = "胖乖登录已过期，请重新登录。", activeWashes = emptyList(), scan = LaundryScanUi(error = "胖乖登录已过期，请重新登录后再扫码识别。机器本身未做任何操作。")) }
                } else {
                    _ui.update { it.copy(scan = LaundryScanUi(error = e?.message ?: "这台机器暂时没识别出来，请确认二维码后重试。")) }
                }
                return@launch
            }
            AppLog.i("胖乖扫码：只读识别成功，正在读取官方模式/价格（不创建订单）")
            _ui.update { it.copy(scan = LaundryScanUi(goods = goods, loadingModes = true)) }
            val modesRes = withContext(Dispatchers.IO) { runCatching { client.fetchGoodsSkus(s.token, goods.id) } }
            if (session !== s) return@launch
            modesRes.fold(
                onSuccess = { modes ->
                    _ui.update { it.copy(scan = it.scan.copy(loadingModes = false, modes = modes, error = null)) }
                },
                onFailure = { e ->
                    if (e.isLaundryAuth()) {
                        session = null; store.clearLaundry(); LaundryReminder.clearAccountState(getApplication()); LaundryFinishReminder.clearAll(getApplication())
                        _ui.update { it.copy(loggedIn = false, phoneMasked = "", freeMachines = null, freeNote = null, reminderShopId = null, reminderShopName = "", error = "胖乖登录已过期，请重新登录。", activeWashes = emptyList(), scan = it.scan.copy(loadingModes = false, error = "胖乖登录已过期，请重新登录后再扫码识别。机器本身未做任何操作。")) }
                    } else {
                        _ui.update { it.copy(scan = it.scan.copy(loadingModes = false, error = e.message ?: "可选洗衣模式没读出来，请稍后重试。")) }
                    }
                },
            )
        }
    }

    /** 重试读取当前已识别机器的官方模式/价格；不会重新识别或启动机器。 */
    fun retryScanModes() {
        val s = session ?: return
        val goods = _ui.value.scan.goods ?: return
        if (_ui.value.scan.loadingModes) return
        _ui.update { it.copy(scan = it.scan.copy(loadingModes = true, error = null)) }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { client.fetchGoodsSkus(s.token, goods.id) } }
            if (session !== s) return@launch
            res.fold(
                onSuccess = { modes -> _ui.update { it.copy(scan = it.scan.copy(loadingModes = false, modes = modes, error = null)) } },
                onFailure = { e -> _ui.update { it.copy(scan = it.scan.copy(loadingModes = false, error = e.message ?: "可选洗衣模式没读出来，请稍后重试。")) } },
            )
        }
    }

    fun logout() {
        session = null
        clearPaymentMemory()
        store.clearLaundry()
        LaundryReminder.clearAccountState(getApplication())
        LaundryFinishReminder.clearAll(getApplication())
        _ui.value = LaundryUi()
        AppLog.i("胖乖洗衣：已退出，本机会话、门店偏好及空闲提醒已清除")
    }

    private data class LoadResult(
        val authExpired: Boolean = false,
        val balanceResult: Result<String?>? = null,
        val ordersResult: Result<List<LaundryOrder>>? = null,
        val roomsResult: Result<List<LaundryShop>>? = null,
        val rooms: List<LaundryShop>? = null,
        val statusResults: Map<String, Result<List<LaundryMachineType>>> = emptyMap(),
        val favoriteShopId: String? = null,
        val targetShopId: String? = null,
        val freeResult: Result<List<LaundryMachine>>? = null,
        val activeWashes: List<LaundryActiveWash> = emptyList(),
    )
}

private fun Throwable?.isLaundryAuth(): Boolean {
    val m = this?.message.orEmpty()
    return m.contains("登录已过期") || m.contains("登录已失效") || m.contains("重新登录")
}
