package com.caityuantong.app.core

import android.util.Log
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 应用内日志。只写本机 logcat 与内存环形缓冲，供“我的 → 导出诊断”复制。
 * 绝不写入密码、Cookie、完整学号（学号打码为 前2位***后2位）。
 */
object AppLog {
    private const val TAG = "CaiYuanTong"
    private val ring = ArrayDeque<String>()
    private val fmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    @Synchronized
    fun i(event: String) = add("I", event)
    @Synchronized
    fun w(event: String) = add("W", event)
    @Synchronized
    fun e(event: String, err: Throwable? = null) = add("E", event + (err?.let { " (${it.javaClass.simpleName}: ${it.message})" } ?: ""))

    private fun add(level: String, event: String) {
        val line = "${fmt.format(Date())} $level $event"
        while (ring.size >= 400) ring.removeFirst()
        ring.addLast(line)
        when (level) { "E" -> Log.e(TAG, event); "W" -> Log.w(TAG, event); else -> Log.i(TAG, event) }
    }

    @Synchronized
    fun dump(): String = ring.joinToString("\n")

    /** 学号脱敏：保留前2位和后2位，中间用 *** 代替；长度不足4时全部打码。 */
    fun maskId(id: String): String {
        val s = id.trim()
        if (s.isEmpty()) return "(空)"
        return if (s.length <= 4) "****" else s.take(2) + "***" + s.takeLast(2)
    }
}
