package com.caityuantong.app.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.caityuantong.app.core.AppLog
import com.caityuantong.app.core.SecureSessionStore
import com.caityuantong.app.data.water.WaterBill
import com.caityuantong.app.data.water.WaterClient
import com.caityuantong.app.data.water.WaterDevice
import com.caityuantong.app.data.water.WaterSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.security.SecureRandom

data class WaterUi(
    val loggedIn: Boolean = false,
    val phoneMasked: String = "",
    val balance: Double? = null,
    val balanceLoaded: Boolean = false,
    val devices: List<WaterDevice>? = null,
    val bills: List<WaterBill>? = null,
    val updatedAt: Long = 0L,
    val loading: Boolean = false,
    val error: String? = null,
    // 登录弹窗状态（短信/图形验证码都由用户自己输入，不自动识别）
    val captchaKey: String = "",
    val captcha: Bitmap? = null,
    val captchaLoading: Boolean = false,
    val sendingSms: Boolean = false,
    val smsSent: Boolean = false,
    val smsNotice: String? = null,
    val smsIsError: Boolean = false,
    val loggingIn: Boolean = false,
    val loginError: String? = null,
)

private class WaterUiException(message: String, val authExpired: Boolean = false) : Exception(message)

/**
 * 慧生活798 直饮水只读状态：手机号 + 图形验证码 + 短信验证码由用户在界面自己填。
 * 会话令牌用 Android Keystore 加密后仅存本机，支持冷启动恢复；只查余额、设备列表/状态、最近账单，不调任何积分/接水/充值接口。
 */
class WaterViewModel(app: Application) : AndroidViewModel(app) {
    private val client = WaterClient()
    private val store = SecureSessionStore(app)
    private val rng = SecureRandom()
    private var session: WaterSession? = null
    private val _ui = MutableStateFlow(WaterUi())
    val ui: StateFlow<WaterUi> = _ui

    init {
        // 冷启动自动解密恢复本机会话并只读刷新；令牌失效会清除密文并要求重新登录
        val saved = store.loadWater()
        if (saved != null) {
            session = saved
            _ui.value = WaterUi(loggedIn = true, phoneMasked = saved.phoneMasked)
            AppLog.i("慧生活798：已恢复本机加密会话，刷新只读数据")
            viewModelScope.launch { loadReadOnly(saved) }
        }
    }

    private fun newKey(): String {
        val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
        return (1..10).map { chars[rng.nextInt(chars.length)] }.joinToString("")
    }

    fun beginLogin() {
        _ui.update { it.copy(smsSent = false, smsNotice = null, smsIsError = false, loginError = null) }
        refreshCaptcha()
    }

    fun refreshCaptcha() {
        val key = newKey()
        _ui.update { it.copy(captchaKey = key, captcha = null, captchaLoading = true, loginError = null) }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { client.fetchCaptcha(key) } }
            _ui.update { cur ->
                if (cur.captchaKey != key) cur // 用户已经换了更新的一张
                else res.fold(
                    { bmp -> cur.copy(captchaLoading = false, captcha = bmp) },
                    { e -> cur.copy(captchaLoading = false, loginError = e.message ?: "图形验证码加载失败") },
                )
            }
        }
    }

    fun sendSms(phone: String, graphCode: String) {
        val p = phone.trim(); val g = graphCode.trim()
        if (p.length != 11 || !p.startsWith("1")) {
            _ui.update { it.copy(smsNotice = "请输入 11 位手机号", smsIsError = true) }; return
        }
        if (g.isBlank()) {
            _ui.update { it.copy(smsNotice = "请先输入图形验证码", smsIsError = true) }; return
        }
        val key = _ui.value.captchaKey
        if (key.isBlank()) {
            _ui.update { it.copy(smsNotice = "图形验证码还没准备好，请点换一张", smsIsError = true) }; return
        }
        if (_ui.value.sendingSms) return
        _ui.update { it.copy(sendingSms = true, smsNotice = null, smsIsError = false, loginError = null) }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { client.sendSms(p, key, g) } }
            _ui.update { cur ->
                res.fold(
                    {
                        AppLog.i("慧生活798：短信验证码请求成功")
                        cur.copy(sendingSms = false, smsSent = true, smsNotice = "验证码已发送，请查看手机短信后输入", smsIsError = false)
                    },
                    { e ->
                        AppLog.w("慧生活798：发送短信失败 ${e.message.orEmpty().take(60)}")
                        cur.copy(sendingSms = false, smsNotice = e.message ?: "短信验证码发送失败", smsIsError = true, smsSent = false)
                    },
                )
            }
        }
    }

    fun login(phone: String, smsCode: String) {
        val p = phone.trim(); val c = smsCode.trim()
        if (p.length != 11) {
            _ui.update { it.copy(loginError = "请输入 11 位手机号") }; return
        }
        if (c.length < 4) {
            _ui.update { it.copy(loginError = "请输入短信验证码") }; return
        }
        if (_ui.value.loggingIn) return
        _ui.update { it.copy(loggingIn = true, loginError = null) }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { client.login(p, c) } }
            val s = res.getOrNull()
            if (s == null) {
                val msg = res.exceptionOrNull()?.message ?: "登录失败，请重试"
                AppLog.w("慧生活798：登录失败 ${msg.take(60)}")
                _ui.update { it.copy(loggingIn = false, loginError = msg) }
                return@launch
            }
            session = s
            store.saveWater(s)
            AppLog.i("慧生活798：登录成功，会话已加密保存，开始只读查询")
            _ui.update {
                it.copy(
                    loggedIn = true, phoneMasked = s.phoneMasked, loggingIn = false, loginError = null,
                    smsSent = false, smsNotice = null, error = null,
                )
            }
            loadReadOnly(s)
        }
    }

    fun refresh() {
        val s = session
        if (s == null) {
            _ui.update { it.copy(error = "登录已失效，请重新登录慧生活798。", loggedIn = false) }
            return
        }
        if (_ui.value.loading) return
        viewModelScope.launch { loadReadOnly(s) }
    }

    private suspend fun loadReadOnly(s: WaterSession) {
        _ui.update { it.copy(loading = true, error = null) }
        val result = withContext(Dispatchers.IO) {
            val bRes = runCatching { client.fetchBalance(s.token) }
            if (bRes.exceptionOrNull().isAuth()) return@withContext LoadResult(authExpired = true)
            val dRes = runCatching { client.fetchDevices(s.token) }
            if (dRes.exceptionOrNull().isAuth()) return@withContext LoadResult(authExpired = true)
            val devices = dRes.getOrNull()?.map { d ->
                val st = runCatching { client.fetchDeviceStatus(s.token, d.id) }.getOrNull()
                d.copy(status = st)
            }
            val billRes = runCatching { client.fetchBills(s.token) }
            if (billRes.exceptionOrNull().isAuth()) return@withContext LoadResult(authExpired = true)
            LoadResult(balanceResult = bRes, devicesResult = dRes, devices = devices, billsResult = billRes)
        }
        if (session !== s || !_ui.value.loggedIn) return
        if (result.authExpired) {
            session = null
            store.clearWater()
            _ui.update { it.copy(loading = false, loggedIn = false, error = "慧生活登录已过期，请重新登录。") }
            return
        }
        val errs = ArrayList<String>()
        if (result.balanceResult?.isFailure == true) errs.add("余额没读到（${result.balanceResult.exceptionOrNull()?.message.orEmpty().take(40)}）")
        else if (result.balanceResult?.getOrNull() == null) errs.add("余额字段本次未识别")
        if (result.devicesResult?.isFailure == true) errs.add("设备列表没读到（${result.devicesResult.exceptionOrNull()?.message.orEmpty().take(40)}）")
        if (result.billsResult?.isFailure == true) errs.add("消费记录没读到（${result.billsResult.exceptionOrNull()?.message.orEmpty().take(40)}）")
        val anyOk = result.balanceResult?.isSuccess == true || result.devicesResult?.isSuccess == true || result.billsResult?.isSuccess == true
        AppLog.i("慧生活798只读：余额=${if (result.balanceResult?.getOrNull() != null) "有" else "未读到"} 设备=${result.devices?.size ?: -1} 账单=${result.billsResult?.getOrNull()?.size ?: -1}")
        _ui.update { cur ->
            cur.copy(
                loading = false,
                balance = if (result.balanceResult?.isSuccess == true) result.balanceResult.getOrNull() else cur.balance,
                balanceLoaded = cur.balanceLoaded || result.balanceResult?.isSuccess == true,
                devices = if (result.devicesResult?.isSuccess == true) result.devices else cur.devices,
                bills = if (result.billsResult?.isSuccess == true) result.billsResult.getOrNull() else cur.bills,
                updatedAt = if (anyOk) System.currentTimeMillis() else cur.updatedAt,
                error = errs.joinToString("；").takeIf { it.isNotBlank() },
            )
        }
    }

    fun logout() {
        session = null
        store.clearWater()
        _ui.value = WaterUi()
        AppLog.i("慧生活798：已退出，本机会话已清除")
    }

    private data class LoadResult(
        val authExpired: Boolean = false,
        val balanceResult: Result<Double?>? = null,
        val devicesResult: Result<List<WaterDevice>>? = null,
        val devices: List<WaterDevice>? = null,
        val billsResult: Result<List<WaterBill>>? = null,
    )
}

private fun Throwable?.isAuth(): Boolean = this?.message?.contains("登录已过期") == true
