package com.caityuantong.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.caityuantong.app.core.AppLog
import com.caityuantong.app.data.weather.WeatherClient
import com.caityuantong.app.data.weather.WeatherNow
import com.caityuantong.app.data.weather.WeatherParser
import com.caityuantong.app.data.weather.WeatherStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class WeatherUi(
    val loading: Boolean = false,
    val weather: WeatherNow? = null,
    val updatedAt: Long = 0L,
    /** 当前显示的是上次保存的缓存（本次还没刷新成功时）。 */
    val fromCache: Boolean = false,
    val error: String? = null,
)

/**
 * 郑州天气：启动时如果缓存超过 30 分钟就自动刷新一次；也可在生活页手动刷新。
 * 请求失败不清掉旧数据，界面明确显示「上次更新」并给出失败提示，不编造天气。
 */
class WeatherViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx = app.applicationContext
    private val store = WeatherStore(ctx)
    private val client = WeatherClient()
    private val _ui = MutableStateFlow(WeatherUi())
    val ui: StateFlow<WeatherUi> = _ui

    init {
        val cached = store.load()
        if (cached != null) {
            _ui.value = WeatherUi(weather = cached.first, updatedAt = cached.second, fromCache = true)
            AppLog.i("天气：已加载上次缓存，更新于 ${java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.US).format(java.util.Date(cached.second))}")
        }
        val fresh = cached != null && System.currentTimeMillis() - cached.second in 0 until 30L * 60 * 1000
        if (!fresh) refresh()
    }

    fun refresh() {
        if (_ui.value.loading) return
        _ui.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { client.fetch() } }
            result.onSuccess { w ->
                val now = System.currentTimeMillis()
                store.save(w, now)
                AppLog.i("天气：已更新 ${WeatherNowDesc(w)}")
                _ui.value = WeatherUi(loading = false, weather = w, updatedAt = now, fromCache = false, error = null)
            }.onFailure { e ->
                AppLog.w("天气：获取失败 ${e.javaClass.simpleName}: ${e.message}")
                _ui.update { cur ->
                    cur.copy(
                        loading = false, fromCache = cur.weather != null,
                        error = if (cur.weather != null) "这次刷新没成功（网络不通或天气服务暂时不可用），下面仍是上次的结果。" else "天气暂时获取不到：网络不通或天气服务暂时不可用，稍后再试。",
                    )
                }
            }
        }
    }

    private fun WeatherNowDesc(w: WeatherNow): String = "${w.desc} ${WeatherParser.tempText(w.tempC)}"
}
