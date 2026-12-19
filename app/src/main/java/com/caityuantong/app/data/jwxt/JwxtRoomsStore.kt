package com.caityuantong.app.data.jwxt

import android.content.Context
import org.json.JSONObject

/** 最近一次空闲教室查询结果与条件（仅教室列表，不含任何账号/凭据）。 */
data class SavedRooms(
    val query: RoomQuery,
    val termXnm: Int,
    val termCode: Int,
    val itemsJson: String,
    val total: Int?,
    val queriedAt: Long,
)

class JwxtRoomsStore(ctx: Context) {
    private val prefs = ctx.applicationContext.getSharedPreferences("cy_jwxt_rooms_v1", Context.MODE_PRIVATE)

    fun save(s: SavedRooms) {
        val q = JSONObject()
            .put("week", s.query.week).put("day", s.query.day)
            .put("startPeriod", s.query.startPeriod).put("endPeriod", s.query.endPeriod)
        prefs.edit()
            .putString(KEY_QUERY, q.toString())
            .putInt(KEY_XNM, s.termXnm).putInt(KEY_TERM, s.termCode)
            .putString(KEY_ITEMS, s.itemsJson)
            .putInt(KEY_TOTAL, s.total ?: -1)
            .putLong(KEY_AT, s.queriedAt)
            .apply()
    }

    fun load(): SavedRooms? {
        val qRaw = prefs.getString(KEY_QUERY, null) ?: return null
        val items = prefs.getString(KEY_ITEMS, null) ?: return null
        val q = runCatching { JSONObject(qRaw) }.getOrNull() ?: return null
        val query = RoomQuery(
            week = q.optInt("week", 1), day = q.optInt("day", 1),
            startPeriod = q.optInt("startPeriod", 1), endPeriod = q.optInt("endPeriod", 4),
        )
        val total = prefs.getInt(KEY_TOTAL, -1).takeIf { it >= 0 }
        return SavedRooms(query, prefs.getInt(KEY_XNM, 0), prefs.getInt(KEY_TERM, 0), items, total, prefs.getLong(KEY_AT, 0L))
    }

    fun clear() = prefs.edit().clear().apply()

    private companion object {
        const val KEY_QUERY = "query"
        const val KEY_XNM = "xnm"
        const val KEY_TERM = "term"
        const val KEY_ITEMS = "items"
        const val KEY_TOTAL = "total"
        const val KEY_AT = "queried_at"
    }
}
