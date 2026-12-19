package com.caityuantong.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.caityuantong.app.core.AppLog
import com.caityuantong.app.core.SecureSessionStore
import com.caityuantong.app.data.campuscard.CampusCardNativeClient
import com.caityuantong.app.data.campuscard.CampusCardParser
import com.caityuantong.app.data.campuscard.CampusCardQueryResult
import com.caityuantong.app.data.campuscard.CampusCardRecord
import com.caityuantong.app.data.campuscard.CampusCardSession
import com.caityuantong.app.data.campuscard.CampusCardSummary
import com.caityuantong.app.data.campuscard.DormElectricity
import com.caityuantong.app.data.campuscard.DormElectricityStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class CampusCardUi(
    val loading: Boolean = false,
    val summary: CampusCardSummary? = null,
    val consumption: List<CampusCardRecord> = emptyList(),
    val recharge: List<CampusCardRecord> = emptyList(),
    val updatedAt: Long = 0L,
    val warning: String? = null,
    val error: String? = null,
    val showWeb: Boolean = false,
    val webError: String? = null,
    /** 本机已有可用的一卡通加密会话，可打开官方付款码页。 */
    val paymentReady: Boolean = false,
    // 完整账单（个人流水接口分页）；只放内存，不落盘。
    val allRecords: List<CampusCardRecord> = emptyList(),
    val historyTotal: Int? = null,
    val historyPages: Int? = null,
    val historyLoadedPages: Int = 0,
    val historyHasMore: Boolean = false,
    val historyLoading: Boolean = false,
    val historyLoadingMore: Boolean = false,
    val historyError: String? = null,
    /** 郑东宿舍电费（空调或照明）：最近一次只读结果 / 本机缓存。 */
    val electricity: DormElectricity? = null,
    val electricityLoading: Boolean = false,
    val electricityError: String? = null,
)

/**
 * 校园一卡通只读：首次在官方 H5 里由用户自己登录；登录令牌用 Android Keystore 加密保存，
 * 后续冷启动由原生端只读刷新余额/卡状态/消费与充值流水。不保存密码，不调用充值、挂失、改密等写接口。
 */
class CampusCardViewModel(app: Application) : AndroidViewModel(app) {
    private val store = SecureSessionStore(app)
    private val electricityStore = DormElectricityStore(app)
    private val native = CampusCardNativeClient()
    private var session: CampusCardSession? = null
    private val _ui = MutableStateFlow(CampusCardUi())
    val ui: StateFlow<CampusCardUi> = _ui

    init {
        val saved = store.loadCampusCard()
        if (saved != null) {
            session = saved
            _ui.value = CampusCardUi(paymentReady = true, electricity = electricityStore.load())
            AppLog.i("一卡通：已恢复本机加密会话，开始原生只读刷新")
            refresh()
        }
    }

    /** 首次登录/登录失效时打开官方登录页。 */
    fun openWeb() = _ui.update { it.copy(showWeb = true, webError = null, error = null) }

    fun closeWeb() = _ui.update { it.copy(showWeb = false, loading = false) }

    /**
     * 用户在官方 WebView 内重新登录后，把官方页面 sessionStorage 里的新令牌同步到本机加密会话。
     * 只在内存比较，不记录令牌；这样一次登录后付款码和只读查询都复用同一会话。
     */
    fun adoptOfficialWebSession(token: String?, agent: String?) {
        val t = token?.trim().orEmpty()
        if (t.isBlank() || t.length > 8192) return
        val old = session
        if (old?.token == t) return
        val a = agent?.trim()?.takeIf { it.isNotBlank() && it.length <= 64 } ?: old?.agent?.takeIf { it.isNotBlank() } ?: "h5"
        val fresh = CampusCardSession(token = t, agent = a, accountTail = old?.accountTail.orEmpty())
        session = fresh
        store.saveCampusCard(fresh)
        _ui.update { it.copy(paymentReady = true) }
        AppLog.i("一卡通：已把官方网页重新登录的会话同步到本机加密存储")
        refresh()
    }
    fun buildFetchJs(): String = CampusCardFetchScript.build()

    /** 仅供官方付款码 WebView 在内存中带入登录态；调用方不得记录或持久化到明文存储。 */
    fun currentSession(): CampusCardSession? = session

    private suspend fun parseBundle(json: String): CampusCardQueryResult = withContext(Dispatchers.Default) {
        runCatching { CampusCardParser.parse(json) }.getOrElse { e -> CampusCardQueryResult(error = "一卡通数据解析失败：${e.javaClass.simpleName}") }
    }

    /** 卡片上的「重新读取」：有加密会话时原生只读刷新；没有时打开官方 H5 登录。 */
    fun refresh() {
        val s = session
        if (s == null) { openWeb(); return }
        if (_ui.value.loading) return
        _ui.update { it.copy(loading = true, error = null, webError = null) }
        refreshElectricity()
        viewModelScope.launch {
            val bundle = withContext(Dispatchers.IO) { runCatching { native.fetchBundle(s) }.getOrElse { "" } }
            val parsed = parseBundle(bundle)
            AppLog.i("一卡通原生只读：余额=${if (parsed.summary != null) "已读到" else "未读到"} 状态=${parsed.summary?.status.orEmpty()} 消费=${parsed.consumption.size} 充值=${parsed.recharge.size} 需登录=${parsed.notLoggedIn}")
            if (parsed.summary != null) {
                applySuccess(parsed)
            } else if (parsed.notLoggedIn) {
                session = null
                store.clearCampusCard()
                _ui.update { it.copy(loading = false, summary = null, consumption = emptyList(), recharge = emptyList(), error = "一卡通登录已过期，请重新在官方网页登录。", showWeb = false, paymentReady = false, allRecords = emptyList(), historyTotal = null, historyPages = null, historyLoadedPages = 0, historyHasMore = false, historyLoading = false, historyLoadingMore = false, historyError = null, electricity = null, electricityLoading = false, electricityError = null) }
                electricityStore.clear()
            } else {
                val msg = parsed.error ?: "一卡通这次没读到，请检查网络后重试。"
                _ui.update { cur ->
                    if (cur.summary != null) cur.copy(loading = false, error = "这次更新没成功，下面仍是上次结果：$msg")
                    else cur.copy(loading = false, error = msg, showWeb = false)
                }
            }
        }
    }

    /**
     * 郑东校区学生宿舍电费只读刷新（feeitemid=410）。官方会返回当前绑定的空调或照明房间。
     * 仅调用官方 GET 查询余额，不调用缴费、金额、下单、绑定或解绑接口；成功后只保存房间名、剩余电量和时间。
     */
    fun refreshElectricity() {
        val s = session ?: return
        if (_ui.value.electricityLoading) return
        _ui.update { it.copy(electricityLoading = true, electricityError = null) }
        viewModelScope.launch {
            val raw = withContext(Dispatchers.IO) {
                runCatching { native.fetchDormElectricity(s) }.getOrElse { 0 to "" }
            }
            if (session !== s) return@launch
            val parsed = if (raw.first == 401) {
                com.caityuantong.app.data.campuscard.DormElectricityQueryResult(notLoggedIn = true, error = "登录已失效")
            } else {
                withContext(Dispatchers.Default) { CampusCardParser.parseDormElectricity(raw.second) }
            }
            if (parsed.info != null) {
                electricityStore.save(parsed.info)
                _ui.update { it.copy(electricity = parsed.info, electricityLoading = false, electricityError = null) }
                AppLog.i("宿舍电费：已更新")
            } else {
                if (parsed.notLoggedIn || parsed.notBound) electricityStore.clear()
                _ui.update {
                    it.copy(
                        electricityLoading = false,
                        electricity = if (parsed.notBound || parsed.notLoggedIn) null else it.electricity,
                        electricityError = parsed.error,
                    )
                }
                AppLog.i("宿舍电费：未更新 ${parsed.error.orEmpty()}")
            }
        }
    }

    /** 官方 H5 页面脚本完成只读查询后回传。令牌只用于保存加密会话，绝不写日志。 */
    fun onRawJson(json: String) {
        _ui.update { it.copy(loading = true, error = null, webError = null) }
        viewModelScope.launch {
            val parsed = parseBundle(json)
            AppLog.i("一卡通查询：余额=${if (parsed.summary != null) "已读到" else "未读到"} 状态=${parsed.summary?.status.orEmpty()} 消费=${parsed.consumption.size} 充值=${parsed.recharge.size} 需登录=${parsed.notLoggedIn}")
            if (parsed.summary == null) {
                _ui.update { cur ->
                    if (parsed.notLoggedIn || cur.summary == null) {
                        cur.copy(loading = false, showWeb = true, webError = parsed.error ?: "一卡通数据没读到，请重新登录后再试。")
                    } else {
                        cur.copy(loading = false, showWeb = false, error = parsed.error ?: "这次更新没成功，下面仍是上次结果。")
                    }
                }
                return@launch
            }
            // 仅在已经读到有效余额后保存令牌，避免保存无效/过期会话；加密失败时不影响本次展示
            runCatching {
                val root = JSONObject(json)
                val token = root.optString("token").trim()
                if (root.optBoolean("ok", true) && token.isNotBlank()) {
                    val s = CampusCardSession(token = token, agent = root.optString("agent").trim().ifBlank { "h5" }, accountTail = parsed.summary.accountTail)
                    session = s
                    store.saveCampusCard(s)
                    AppLog.i("一卡通：官方网页会话已加密保存")
                }
            }
            applySuccess(parsed)
            if (session != null) refreshElectricity()
        }
    }

    private fun applySuccess(parsed: CampusCardQueryResult) {
        _ui.update { cur ->
            cur.copy(
                loading = false, showWeb = false, webError = null,
                summary = parsed.summary,
                consumption = parsed.consumption,
                recharge = parsed.recharge,
                updatedAt = System.currentTimeMillis(),
                warning = parsed.warning,
                error = null,
                paymentReady = session != null,
            )
        }
    }

    /** 加载/刷新完整账单：reset=true 从第 1 页重新取；否则追加下一页。只读 GET，结果只在内存。 */
    fun loadHistory(reset: Boolean) {
        val s = session
        if (s == null) {
            _ui.update { it.copy(historyError = "还没有可用的一卡通会话，请先登录并读取一卡通。", historyLoading = false, historyLoadingMore = false) }
            return
        }
        val cur = _ui.value
        if (reset && (cur.historyLoading || cur.historyLoadingMore)) return
        if (!reset && (cur.historyLoading || cur.historyLoadingMore || !cur.historyHasMore)) return
        val pageNo = if (reset) 1 else cur.historyLoadedPages + 1
        _ui.update { it.copy(historyLoading = reset, historyLoadingMore = !reset, historyError = null) }
        viewModelScope.launch {
            val raw = withContext(Dispatchers.IO) {
                runCatching { native.fetchTurnoverPage(s, pageNo, 50) }.getOrElse { 0 to "" }
            }
            if (session !== s) return@launch // 退出登录或会话已切换：丢弃过期响应，避免回填到新状态
            val page = if (raw.first == 200) runCatching { CampusCardParser.parseTurnoverPage(raw.second) }.getOrNull() else null
            if (page == null) {
                val code = runCatching { JSONObject(raw.second).optInt("code", 0) }.getOrDefault(0)
                val expired = raw.first == 401 || code == 401
                if (expired) {
                    session = null
                    store.clearCampusCard()
                    _ui.update {
                        it.copy(
                            historyLoading = false, historyLoadingMore = false, historyError = "一卡通登录已过期，请重新进入官方页面登录。",
                            summary = null, consumption = emptyList(), recharge = emptyList(), paymentReady = false,
                            allRecords = emptyList(), historyTotal = null, historyPages = null, historyLoadedPages = 0, historyHasMore = false,
                        )
                    }
                } else {
                    val msg = when {
                        raw.first == 0 -> "账单没读到，请检查网络后重试。"
                        raw.first != 200 -> "账单服务暂时不可用（HTTP ${raw.first}），请稍后再试。"
                        code == 401 -> "一卡通登录已过期，请重新登录。"
                        else -> "账单数据无法识别，可能是学校页面调整，请稍后再试。"
                    }
                    _ui.update { it.copy(historyLoading = false, historyLoadingMore = false, historyError = msg) }
                }
                return@launch
            }
            _ui.update { state ->
                val merged = (if (reset) emptyList() else state.allRecords) + page.records
                val dedup = merged.distinctBy { "${it.time}|${it.title}|${it.amount}|${it.income}|${it.category}|${it.fee}" }
                val loadedPages = if (reset) 1 else state.historyLoadedPages + 1
                val totalPages = page.pages ?: state.historyPages
                val hasMore = page.records.isNotEmpty() && when {
                    totalPages != null -> loadedPages < totalPages
                    page.total != null -> dedup.size < page.total
                    else -> page.records.size >= 50
                }
                AppLog.i("一卡通账单：第${pageNo}页 记录=${page.records.size} 已加载=${dedup.size} 总页数=${totalPages ?: -1}")
                state.copy(
                    allRecords = dedup,
                    historyTotal = page.total ?: state.historyTotal,
                    historyPages = totalPages,
                    historyLoadedPages = loadedPages,
                    historyHasMore = hasMore,
                    historyLoading = false,
                    historyLoadingMore = false,
                    historyError = null,
                )
            }
        }
    }

    fun logout() {
        session = null
        store.clearCampusCard()
        electricityStore.clear()
        _ui.value = CampusCardUi()
        AppLog.i("一卡通：已退出，加密网页会话已清除")
    }
}

private fun <T> MutableStateFlow<T>.update(fn: (T) -> T) { value = fn(value) }
