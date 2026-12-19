package com.caityuantong.app.data.express

import android.content.Context
import android.content.Intent
import com.caityuantong.app.core.AppLog
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** 本机保存的一条快递记录。不保存通知原文、手机号、姓名，也不保存完整物流轨迹。 */
data class ExpressParcel(
    val id: String,
    val company: String,
    val station: String,
    val pickupCode: String,
    val deadline: String,
    val source: String,
    val createdAt: Long,
    val picked: Boolean,
    val trackingNo: String = "",
    val carrier: String = "",
    val status: ParcelStatus = if (picked) ParcelStatus.SIGNED else ParcelStatus.PENDING_PICKUP,
    val statusNote: String = "",
    val updatedAt: Long = createdAt,
)

/** 本机快递取件/通知仓库：应用私有目录 express-parcels.json。只增删改本机记录，不联网。 */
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
                val tracking = o.optString("trackingNo").trim()
                if (code.isEmpty() && tracking.isEmpty()) continue
                val picked = o.optBoolean("picked", false)
                val status = runCatching { ParcelStatus.valueOf(o.optString("status", "")) }.getOrNull()
                    ?: if (picked) ParcelStatus.SIGNED else ParcelStatus.PENDING_PICKUP
                val created = o.optLong("createdAt", 0L)
                out.add(
                    ExpressParcel(
                        id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                        company = o.optString("company").ifBlank { "快递" },
                        station = o.optString("station"),
                        pickupCode = code,
                        deadline = o.optString("deadline"),
                        source = o.optString("source").ifBlank { "手动粘贴" },
                        createdAt = created,
                        picked = picked || status == ParcelStatus.SIGNED,
                        trackingNo = tracking,
                        carrier = o.optString("carrier"),
                        status = status,
                        statusNote = o.optString("statusNote").ifBlank { status.note },
                        updatedAt = o.optLong("updatedAt", created),
                    )
                )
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
            for (p in list) arr.put(
                JSONObject().apply {
                    put("id", p.id); put("company", p.company); put("station", p.station); put("pickupCode", p.pickupCode)
                    put("deadline", p.deadline); put("source", p.source); put("createdAt", p.createdAt); put("picked", p.picked)
                    put("trackingNo", p.trackingNo); put("carrier", p.carrier); put("status", p.status.name)
                    put("statusNote", p.statusNote); put("updatedAt", p.updatedAt)
                }
            )
            val root = JSONObject().put("parcels", arr)
            val tmp = File(appCtx.filesDir, "express-parcels.json.tmp")
            tmp.writeText(root.toString())
            tmp.renameTo(file)
        } catch (e: Exception) {
            AppLog.w("快递取件记录写入失败：${e.javaClass.simpleName}: ${e.message}")
        }
    }

    /**
     * 加入一条解析结果。
     *  - 有运单号时优先按运单号合并（不同平台通知也能归到同一件）；
     *  - 没有运单号时沿用旧规则：同公司 + 同取件码 + 同驿站（或任一方缺驿站）视为同一件；
     *  - 新通知补全运单号、地点、截止提示；状态只在通知时间不早于现有记录时更新，避免旧通知把已签收改回运输中。
     * 不保存通知原文。
     */
    @Synchronized
    fun addParsed(parsed: ParsedParcel, now: Long = System.currentTimeMillis()): AddResult {
        val list = load().toMutableList()
        val incomingTracking = parsed.trackingNo.trim()
        val incomingCode = parsed.pickupCode.trim()
        var existingIndex = -1
        if (incomingTracking.isNotEmpty()) {
            existingIndex = list.indexOfFirst { it.trackingNo.equals(incomingTracking, ignoreCase = true) }
        }
        if (existingIndex < 0 && incomingCode.isNotEmpty()) {
            existingIndex = list.indexOfFirst { p ->
                p.pickupCode.equals(incomingCode, ignoreCase = true) && p.company == parsed.company &&
                    (p.station == parsed.station || p.station.isBlank() || parsed.station.isBlank())
            }
        }
        if (existingIndex >= 0) {
            val existing = list[existingIndex]
            val acceptStatus = now >= existing.updatedAt && parsed.status != ParcelStatus.UNKNOWN
            val mergedStatus = if (acceptStatus) parsed.status else existing.status
            val merged = existing.copy(
                station = existing.station.ifBlank { parsed.station },
                deadline = existing.deadline.ifBlank { parsed.deadline },
                pickupCode = existing.pickupCode.ifBlank { incomingCode },
                trackingNo = existing.trackingNo.ifBlank { incomingTracking },
                carrier = existing.carrier.ifBlank { parsed.carrier },
                status = mergedStatus,
                statusNote = if (acceptStatus) parsed.statusNote.ifBlank { mergedStatus.note } else existing.statusNote,
                picked = existing.picked || mergedStatus == ParcelStatus.SIGNED,
                updatedAt = maxOf(existing.updatedAt, now),
            )
            if (merged != existing) {
                list[existingIndex] = merged; save(list)
                return AddResult(merged, added = false, updated = true)
            }
            return AddResult(existing, added = false, updated = false)
        }
        val initialStatus = when {
            parsed.status != ParcelStatus.UNKNOWN -> parsed.status
            incomingCode.isNotEmpty() -> ParcelStatus.PENDING_PICKUP
            else -> ParcelStatus.IN_TRANSIT
        }
        val p = ExpressParcel(
            id = UUID.randomUUID().toString(), company = parsed.company, station = parsed.station,
            pickupCode = incomingCode, deadline = parsed.deadline, source = parsed.source,
            createdAt = now, picked = initialStatus == ParcelStatus.SIGNED,
            trackingNo = incomingTracking, carrier = parsed.carrier,
            status = initialStatus, statusNote = parsed.statusNote.ifBlank { initialStatus.note }, updatedAt = now,
        )
        list.add(p); save(list)
        return AddResult(p, added = true, updated = false)
    }

    @Synchronized
    fun setPicked(id: String, picked: Boolean, now: Long = System.currentTimeMillis()): List<ExpressParcel> {
        val list = load().map {
            if (it.id == id) {
                val status = if (picked) ParcelStatus.SIGNED else ParcelStatus.PENDING_PICKUP
                it.copy(
                    picked = picked, status = status,
                    statusNote = if (picked) "已取件" else status.note, updatedAt = now,
                )
            } else it
        }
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
