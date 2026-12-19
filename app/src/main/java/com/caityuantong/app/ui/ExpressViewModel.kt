package com.caityuantong.app.ui

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import com.caityuantong.app.data.express.ExpressParcel
import com.caityuantong.app.data.express.ExpressParser
import com.caityuantong.app.data.express.ExpressStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

data class ExpressUi(
    val parcels: List<ExpressParcel> = emptyList(),
    val message: String? = null,
    val messageIsError: Boolean = false,
)

/** 快递中心：本机记录 + 手动粘贴识别；自动通知由 ExpressNotificationListener 写入同一个仓库。 */
class ExpressViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx = app.applicationContext
    private val store = ExpressStore(ctx)
    private val _ui = MutableStateFlow(ExpressUi())
    val ui: StateFlow<ExpressUi> = _ui

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            _ui.update { it.copy(parcels = sorted(store.load())) }
        }
    }

    init {
        _ui.value = ExpressUi(parcels = sorted(store.load()))
        try {
            ContextCompat.registerReceiver(ctx, receiver, IntentFilter(ExpressStore.ACTION_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        } catch (_: Exception) { }
    }

    override fun onCleared() {
        try { ctx.unregisterReceiver(receiver) } catch (_: Exception) { }
        super.onCleared()
    }

    private fun sorted(list: List<ExpressParcel>): List<ExpressParcel> =
        list.sortedWith(compareBy<ExpressParcel> { it.picked }.thenByDescending { it.createdAt })

    fun refresh() {
        _ui.update { it.copy(parcels = sorted(store.load())) }
    }

    /** @return 是否识别成功（识别成功后的去重/更新/新增结果通过 message 提示）。 */
    fun addFromText(text: String): Boolean {
        val parsed = ExpressParser.parseNotice(text, sourcePackage = null, sourceLabel = "手动粘贴") ?: return false
        val res = store.addParsed(parsed)
        ExpressStore.notifyChanged(ctx)
        val summary = if (parsed.pickupCode.isNotBlank()) "取件码 ${parsed.pickupCode}" else "运单 ${parsed.trackingNo}"
        _ui.update {
            it.copy(
                parcels = sorted(store.load()), messageIsError = false,
                message = when {
                    res.added && parsed.pickupCode.isBlank() -> "已识别运单号 ${parsed.trackingNo}；通知里没有取件码，请到菜鸟驿站查询取件码"
                    res.added -> "已识别并添加：${parsed.company} · $summary"
                    res.updated && parsed.pickupCode.isBlank() -> "已更新物流状态；还没有取件码，可到菜鸟驿站查询"
                    res.updated -> "已更新已有的快递记录（补全了地点、取件提醒或物流状态）"
                    else -> "这条快递信息已经在列表里了，没有重复添加"
                },
            )
        }
        return true
    }

    fun togglePicked(id: String) {
        val current = store.load().firstOrNull { it.id == id } ?: return
        val nowPicked = !current.picked
        store.setPicked(id, nowPicked)
        ExpressStore.notifyChanged(ctx)
        _ui.update { it.copy(parcels = sorted(store.load()), message = if (nowPicked) "已标记为已取件" else "已恢复为待取件", messageIsError = false) }
    }

    fun remove(id: String) {
        store.remove(id)
        ExpressStore.notifyChanged(ctx)
        _ui.update { it.copy(parcels = sorted(store.load()), message = "已删除这条取件信息", messageIsError = false) }
    }

    fun consumeMessage() = _ui.update { it.copy(message = null) }
}
