package com.caityuantong.app.data.express

import android.content.Context
import android.content.Intent
import com.caityuantong.app.core.AppLog
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** 本机保存的一条取件信息。不保存通知原文、手机号、姓名。 */
data class ExpressParcel(
    val id: String,
    val company: String,
    val station: String,
    val pickupCode: String,
    val deadline: String,
    val source: String,
    val createdAt: Long,
    val picked: Boolean,
)

/** 本机快递取件仓库：应用私有目录 express-parcels.json。只增删改本机记录，不联网。 */
class ExpressStore(ctx: Context) {
    private val appCtx = ctx.applicationContext
    private val file = File(appCtx.filesDir, "express-parcels.json")

    data class AddResult(val parcel: ExpressParcel, val added: Boolean, val updated: Boolean)

    @Synchronized
    fun load(): List<ExpressParcel> {
        if (!file.exists()) return emptyList()
        return try {
            val root = JSONObject(file.readText())
            val arr = root.optJSONArray("parcels") ?: return emptyList()
            val out = ArrayList<ExpressParcel>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val code = o.optString("pickupCode").trim()
                if (code.isEmpty()) continue
                out.add(ExpressParcel(
                    id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                    company = o.optString("company").ifBlank { "快递" },
                    station = o.optString("station"),
                    pickupCode = code,
                    deadline = o.optString("deadline"),
                    source = o.optString("source").ifBlank { "手动粘贴" },
                    createdAt = o.optLong("createdAt", 0L),
                    picked = o.optBoolean("picked", false),
                ))
            }
            out
        } catch (e: Exception) {
            AppLog.w("快递取件记录读取失败：${e.javaClass.simpleName}: ${e.message}")
            emptyList()
        }
    }

    @Synchronized
    private fun save(list: List<ExpressParcel>) {
        try {
            val arr = JSONArray()
            for (p in list) arr.put(JSONObject().apply {
                put("id", p.id); put("company", p.company); put("station", p.station); put("pickupCode", p.pickupCode)
                put("deadline", p.deadline); put("source", p.source); put("createdAt", p.createdAt); put("picked", p.picked)
            })
            val root = JSONObject().put("parcels", arr)
            val tmp = File(appCtx.filesDir, "express-parcels.json.tmp")
            tmp.writeText(root.toString())
            tmp.renameTo(file)
        } catch (e: Exception) {
            AppLog.w("快递取件记录写入失败：${e.javaClass.simpleName}: ${e.message}")
        }
    }

    /**
     * 加入一条解析结果。同一公司 + 同一取件码 + 同驿站（或任一方缺驿站）视为同一件：
     * 不重复添加；如果旧记录缺地点/截止提示而新通知补全了，则更新旧记录（保留已取状态）。
     */
    @Synchronized
    fun addParsed(parsed: ParsedParcel, now: Long = System.currentTimeMillis()): AddResult {
        val list = load().toMutableList()
        val existing = list.firstOrNull { p ->
            p.pickupCode.equals(parsed.pickupCode, ignoreCase = true) && p.company == parsed.company &&
                (p.station == parsed.station || p.station.isBlank() || parsed.station.isBlank())
        }
        if (existing != null) {
            val idx = list.indexOf(existing)
            val merged = existing.copy(
                station = existing.station.ifBlank { parsed.station },
                deadline = existing.deadline.ifBlank { parsed.deadline },
                source = if (existing.source.isBlank()) parsed.source else existing.source,
            )
            if (merged != existing) {
                list[idx] = merged; save(list)
                return AddResult(merged, added = false, updated = true)
            }
            return AddResult(existing, added = false, updated = false)
        }
        val p = ExpressParcel(
            id = UUID.randomUUID().toString(), company = parsed.company, station = parsed.station,
            pickupCode = parsed.pickupCode, deadline = parsed.deadline, source = parsed.source,
            createdAt = now, picked = false,
        )
        list.add(p); save(list)
        return AddResult(p, added = true, updated = false)
    }

    @Synchronized
    fun setPicked(id: String, picked: Boolean): List<ExpressParcel> {
        val list = load().map { if (it.id == id) it.copy(picked = picked) else it }
        save(list); return list
    }

    @Synchronized
    fun remove(id: String): List<ExpressParcel> {
        val list = load().filter { it.id != id }
        save(list); return list
    }

    companion object {
        const val ACTION_CHANGED = "com.caityuantong.app.action.EXPRESS_CHANGED"

        /** 仅通知本 App 自己的监听（用 package 限定，不对外广播取件信息）。 */
        fun notifyChanged(ctx: Context) {
            try {
                ctx.sendBroadcast(Intent(ACTION_CHANGED).setPackage(ctx.packageName))
            } catch (e: Exception) {
                AppLog.w("快递记录变更广播失败：${e.message}")
            }
        }
    }
}
