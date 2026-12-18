package com.caityuantong.app.data.weather

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit

/** 每日预报（用于未来 3 天趋势）。 */
data class DailyForecast(
    val date: String,
    val code: Int,
    val maxC: Double?,
    val minC: Double?,
    val rainProb: Int?,
)

/** 一次天气查询的结果（只保存展示需要的字段，不含任何个人信息）。 */
data class WeatherNow(
    val tempC: Double,
    val feelsLikeC: Double?,
    val humidity: Int?,
    val windKmh: Double?,
    val code: Int,
    val isDay: Boolean,
    val todayMaxC: Double?,
    val todayMinC: Double?,
    val rainProb: Int?,
    /** 含今天在内的逐日预报（最多 4 天）；旧缓存或旧接口没有这个字段时为空列表。 */
    val daily: List<DailyForecast> = emptyList(),
) {
    val desc: String get() = WeatherCode.describe(code)
    val emoji: String get() = WeatherCode.emoji(code, isDay)
}

/** WMO 天气现象代码（Open-Meteo 使用）→ 中文说明和图标。 */
object WeatherCode {
    fun describe(code: Int): String = when (code) {
        0 -> "晴"
        1 -> "晴间少云"
        2 -> "多云"
        3 -> "阴"
        45, 48 -> "雾"
        51, 53, 55 -> "毛毛雨"
        56, 57 -> "冻毛毛雨"
        61 -> "小雨"
        63 -> "中雨"
        65 -> "大雨"
        66, 67 -> "冻雨"
        71 -> "小雪"
        73 -> "中雪"
        75 -> "大雪"
        77 -> "雪粒"
        80 -> "小阵雨"
        81 -> "阵雨"
        82 -> "强阵雨"
        85, 86 -> "阵雪"
        95 -> "雷阵雨"
        96, 99 -> "雷阵雨伴冰雹"
        else -> "天气现象未知"
    }

    fun emoji(code: Int, isDay: Boolean): String = when (code) {
        0 -> if (isDay) "☀️" else "🌙"
        1, 2 -> if (isDay) "⛅" else "☁️"
        3 -> "☁️"
        45, 48 -> "🌫️"
        in 51..57, in 61..67 -> "🌧️"
        in 71..77, 85, 86 -> "❄️"
        in 80..82 -> "🌦️"
        in 95..99 -> "⛈️"
        else -> "🌡️"
    }
}

/** 解析 Open-Meteo /v1/forecast 返回（纯函数，可离线单测；取不到必要字段返回 null，不抛异常）。 */
object WeatherParser {
    fun parse(json: String): WeatherNow? {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
        val cur = root.optJSONObject("current") ?: return null
        if (!cur.has("temperature_2m")) return null
        val temp = cur.optDouble("temperature_2m", Double.NaN)
        if (temp.isNaN()) return null
        fun optDouble(o: JSONObject, key: String): Double? {
            if (!o.has(key) || o.isNull(key)) return null
            val d = o.optDouble(key, Double.NaN)
            return if (d.isNaN()) null else d
        }
        fun optInt(o: JSONObject, key: String): Int? {
            if (!o.has(key) || o.isNull(key)) return null
            val d = o.optDouble(key, Double.NaN)
            return if (d.isNaN()) null else Math.round(d).toInt()
        }
        val daily = root.optJSONObject("daily")
        fun dailyDouble(key: String): Double? {
            val a = daily?.optJSONArray(key) ?: return null
            if (a.length() == 0 || a.isNull(0)) return null
            val d = a.optDouble(0, Double.NaN)
            return if (d.isNaN()) null else d
        }
        fun dailyInt(key: String): Int? {
            val a = daily?.optJSONArray(key) ?: return null
            if (a.length() == 0 || a.isNull(0)) return null
            val d = a.optDouble(0, Double.NaN)
            return if (d.isNaN()) null else Math.round(d).toInt()
        }
        val dailyList = ArrayList<DailyForecast>()
        val times = daily?.optJSONArray("time")
        val codes = daily?.optJSONArray("weather_code")
        val maxs = daily?.optJSONArray("temperature_2m_max")
        val mins = daily?.optJSONArray("temperature_2m_min")
        val rains = daily?.optJSONArray("precipitation_probability_max")
        fun arrDouble(a: JSONArray?, i: Int): Double? {
            if (a == null || i >= a.length() || a.isNull(i)) return null
            val d = a.optDouble(i, Double.NaN)
            return if (d.isNaN()) null else d
        }
        if (times != null) {
            for (i in 0 until minOf(times.length(), 4)) {
                val date = times.optString(i).trim()
                if (date.isEmpty()) continue
                dailyList.add(DailyForecast(
                    date = date,
                    code = codes?.optInt(i, 0) ?: 0,
                    maxC = arrDouble(maxs, i),
                    minC = arrDouble(mins, i),
                    rainProb = rainProbAt(rains, i),
                ))
            }
        }
        return WeatherNow(
            tempC = temp,
            feelsLikeC = optDouble(cur, "apparent_temperature"),
            humidity = optInt(cur, "relative_humidity_2m"),
            windKmh = optDouble(cur, "wind_speed_10m"),
            code = optInt(cur, "weather_code") ?: 0,
            isDay = (optInt(cur, "is_day") ?: 1) != 0,
            todayMaxC = dailyDouble("temperature_2m_max"),
            todayMinC = dailyDouble("temperature_2m_min"),
            rainProb = dailyInt("precipitation_probability_max"),
            daily = dailyList,
        )
    }

    private fun rainProbAt(a: JSONArray?, i: Int): Int? {
        if (a == null || i >= a.length() || a.isNull(i)) return null
        val d = a.optDouble(i, Double.NaN)
        return if (d.isNaN()) null else Math.round(d).toInt()
    }

    fun tempText(v: Double): String {
        val rounded = Math.round(v * 10.0) / 10.0
        return if (rounded == Math.floor(rounded)) "${rounded.toInt()}°C" else String.format(Locale.US, "%.1f°C", rounded)
    }
}

/** 根据当前/体感温度、降水、风和天气现象给一句简短的穿衣/出行建议（纯规则，不联网）。 */
object WeatherTip {
    fun suggest(w: WeatherNow): String {
        val t = w.feelsLikeC ?: w.tempC
        val code = w.code
        val rainy = code in 51..67 || code in 80..82 || code >= 95
        val snowy = code in 71..77 || code == 85 || code == 86
        return when {
            snowy -> "有雪，注意防滑并穿厚外套。"
            rainy && t < 10 -> "有雨且体感偏冷，带伞并穿厚外套。"
            rainy -> "可能有雨，出门带伞。"
            code == 45 || code == 48 -> "有雾，出行注意安全。"
            t <= 0 -> "体感低于 0°C，穿羽绒服，围巾手套备好。"
            t < 10 -> "体感 ${Math.round(t)}°C，偏冷，穿厚外套。"
            t < 18 -> "早晚偏凉，带件外套。"
            t >= 30 -> "天气偏热，注意防晒补水。"
            (w.windKmh ?: 0.0) >= 24 -> "风有点大，骑车注意保暖。"
            else -> "体感舒适，适合出门走走。"
        }
    }
}

/** 本机天气缓存：失败时继续显示上次结果，并标注上次更新时间。只存天气数字，不含位置轨迹或凭据。 */
class WeatherStore(ctx: android.content.Context) {
    private val file = File(ctx.filesDir, "weather-cache.json")

    fun save(w: WeatherNow, updatedAt: Long) {
        try {
            val o = JSONObject().apply {
                put("tempC", w.tempC); put("feelsLikeC", w.feelsLikeC ?: JSONObject.NULL)
                put("humidity", w.humidity ?: JSONObject.NULL); put("windKmh", w.windKmh ?: JSONObject.NULL)
                put("code", w.code); put("isDay", w.isDay)
                put("todayMaxC", w.todayMaxC ?: JSONObject.NULL); put("todayMinC", w.todayMinC ?: JSONObject.NULL)
                put("rainProb", w.rainProb ?: JSONObject.NULL); put("updatedAt", updatedAt)
                put("daily", JSONArray().apply {
                    for (d in w.daily) put(JSONObject().apply {
                        put("date", d.date); put("code", d.code)
                        put("maxC", d.maxC ?: JSONObject.NULL); put("minC", d.minC ?: JSONObject.NULL)
                        put("rainProb", d.rainProb ?: JSONObject.NULL)
                    })
                })
            }
            val tmp = File(file.parentFile, "weather-cache.json.tmp")
            tmp.writeText(o.toString())
            tmp.renameTo(file)
        } catch (e: Exception) {
            com.caityuantong.app.core.AppLog.w("天气缓存写入失败：${e.message}")
        }
    }

    fun load(): Pair<WeatherNow, Long>? {
        if (!file.exists()) return null
        return try {
            val o = JSONObject(file.readText())
            fun d(key: String): Double? = if (!o.has(key) || o.isNull(key)) null else o.optDouble(key, Double.NaN).takeIf { !it.isNaN() }
            fun i(key: String): Int? = d(key)?.let { Math.round(it).toInt() }
            val temp = d("tempC") ?: return null
            val daily = ArrayList<DailyForecast>()
            val da = o.optJSONArray("daily")
            if (da != null) for (i in 0 until da.length()) {
                val item = da.optJSONObject(i) ?: continue
                fun dd(key: String): Double? = if (!item.has(key) || item.isNull(key)) null else item.optDouble(key, Double.NaN).takeIf { !it.isNaN() }
                daily.add(DailyForecast(
                    date = item.optString("date"),
                    code = item.optInt("code", 0),
                    maxC = dd("maxC"), minC = dd("minC"),
                    rainProb = dd("rainProb")?.let { Math.round(it).toInt() },
                ))
            }
            val w = WeatherNow(
                tempC = temp, feelsLikeC = d("feelsLikeC"), humidity = i("humidity"), windKmh = d("windKmh"),
                code = i("code") ?: 0, isDay = o.optBoolean("isDay", true),
                todayMaxC = d("todayMaxC"), todayMinC = d("todayMinC"), rainProb = i("rainProb"),
                daily = daily,
            )
            w to o.optLong("updatedAt", 0L)
        } catch (e: Exception) {
            com.caityuantong.app.core.AppLog.w("天气缓存读取失败：${e.message}")
            null
        }
    }
}

/** Open-Meteo 免费天气接口（无需 API Key）。固定查郑州市区坐标，不获取手机定位。 */
class WeatherClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS).readTimeout(8, TimeUnit.SECONDS).build()

    fun fetch(): WeatherNow {
        val url = "https://api.open-meteo.com/v1/forecast" +
            "?latitude=34.7466&longitude=113.6254" +
            "&current=temperature_2m,relative_humidity_2m,apparent_temperature,is_day,weather_code,wind_speed_10m" +
            "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max,weather_code" +
            "&timezone=Asia%2FShanghai&forecast_days=4"
        val req = Request.Builder().url(url).header("User-Agent", "CaiYuanTong/Android").get().build()
        client.newCall(req).execute().use { r ->
            val body = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw java.io.IOException("天气服务返回 HTTP ${r.code}")
            return WeatherParser.parse(body) ?: throw java.io.IOException("天气数据格式无法识别")
        }
    }
}
