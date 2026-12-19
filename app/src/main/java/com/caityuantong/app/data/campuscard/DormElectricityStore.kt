package com.caityuantong.app.data.campuscard

import android.content.Context

/** 本机保存最近一次读取到的郑东宿舍电费（空调或照明），用于离线时显示上次结果。 */
class DormElectricityStore(ctx: Context) {
    private val prefs = ctx.applicationContext.getSharedPreferences("cy_dorm_electricity_v1", Context.MODE_PRIVATE)

    fun load(): DormElectricity? {
        val room = prefs.getString(KEY_ROOM, "").orEmpty().trim()
        if (room.isBlank() || !prefs.contains(KEY_BALANCE)) return null
        val balance = prefs.getString(KEY_BALANCE, null)?.toDoubleOrNull() ?: return null
        return DormElectricity(
            roomName = room,
            balance = balance,
            unit = prefs.getString(KEY_UNIT, "度").orEmpty().ifBlank { "度" },
            updatedAt = prefs.getLong(KEY_UPDATED, 0L),
        )
    }

    fun save(info: DormElectricity) {
        prefs.edit()
            .putString(KEY_ROOM, info.roomName)
            .putString(KEY_BALANCE, info.balance.toString())
            .putString(KEY_UNIT, info.unit)
            .putLong(KEY_UPDATED, info.updatedAt)
            .apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    private companion object {
        const val KEY_ROOM = "room_name"
        const val KEY_BALANCE = "balance"
        const val KEY_UNIT = "unit"
        const val KEY_UPDATED = "updated_at"
    }
}
