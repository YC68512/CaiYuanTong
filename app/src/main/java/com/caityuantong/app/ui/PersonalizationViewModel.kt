package com.caityuantong.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.caityuantong.app.data.personalization.PersonalizationSettings
import com.caityuantong.app.data.personalization.PersonalizationStore
import com.caityuantong.app.ui.theme.LauncherIconManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** 个性化设置状态：改动立即生效并写入本机。 */
class PersonalizationViewModel(app: Application) : AndroidViewModel(app) {
    private val store = PersonalizationStore(app)
    private val _settings = MutableStateFlow(store.load())
    val settings: StateFlow<PersonalizationSettings> = _settings

    init {
        // 启动时对齐一次桌面图标别名（若已是目标状态则不做任何改动）
        LauncherIconManager.apply(app.applicationContext, _settings.value.appIcon)
    }

    fun update(transform: (PersonalizationSettings) -> PersonalizationSettings) {
        val old = _settings.value
        val next = transform(old).sanitized()
        _settings.value = next
        store.save(next)
        if (next.appIcon != old.appIcon) LauncherIconManager.apply(getApplication(), next.appIcon)
    }
}
