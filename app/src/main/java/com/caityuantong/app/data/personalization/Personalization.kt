package com.caityuantong.app.data.personalization

import android.content.Context
import org.json.JSONObject
import java.util.Calendar

/** 显示模式。 */
enum class ThemeMode(val label: String) { SYSTEM("跟随系统"), LIGHT("浅色"), DARK("深色") }

/** 主题色（只是配色，不影响功能）。 */
enum class AppPalette(val label: String) {
    BLUE("财院蓝"), TEAL("青竹"), ORANGE("暖阳"), PURPLE("暮云"), MONO("墨白"), CUSTOM("自定义")
}

/** 页面装饰背景（不含图片素材，全部由代码绘制，浅色/深色自动适配）。 */
enum class BackdropStyle(val label: String) { DEFAULT("纯色"), MIST("晨雾"), PAPER("暖纸"), STARS("星点") }

/** 课程块圆角风格。 */
enum class CourseBlockShape(val label: String, val radiusDp: Float) {
    ROUNDED("圆润", 12f), STANDARD("适中", 9f), SQUARE("方正", 4f),
}

/** 课程块边框风格（本机调整的琥珀色边框始终保留，不受此项影响）。 */
enum class CourseBlockBorder(val label: String, val widthDp: Float, val alpha: Float) {
    NONE("无边框", 0f, 0f), SOFT("柔和描边", 1f, 0.30f), STRONG("清晰描边", 1.6f, 0.62f),
}

/** 课表课程块配色。 */
enum class TimetableStyle(val label: String) { COLORFUL("多色区分"), PASTEL("柔和"), HIGH_CONTRAST("高对比") }

/** 课表行高密度。 */
enum class TimetableDensity(val label: String) { STANDARD("标准"), COMPACT("紧凑") }

/** 桌面图标样式（对应 Android launcher activity-alias）。 */
enum class AppIconStyle(val label: String) { DEFAULT("默认"), TEAL("青竹"), SUNSET("暖阳"), NIGHT("墨夜") }

/** 冷启动时的启动页样式（下次启动 App 生效）。 */
enum class SplashStyle(val label: String) { NONE("直接进入"), BRAND("品牌启动页"), GREETING("问候启动页") }

/** 首页问候方式。 */
enum class GreetingStyle(val label: String) { TIME("时间问候"), ENCOURAGING("学习鼓励") }

/** 字体大小：按比例缩放全部 sp 文字（dp 布局保持不变）。 */
enum class FontSizeLevel(val label: String, val scale: Float) {
    STANDARD("标准", 1.0f), LARGE("较大", 1.10f), EXTRA_LARGE("特大", 1.22f),
}

/** 相册头像在设置里保存的标记值；实际图片缩放后保存在应用私有目录 avatar_custom.png。 */
const val CUSTOM_AVATAR = "custom"

/** 个性化设置（全部保存在本机，不含任何账号或行为追踪信息）。 */
data class PersonalizationSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val palette: AppPalette = AppPalette.BLUE,
    val timetableStyle: TimetableStyle = TimetableStyle.COLORFUL,
    val timetableDensity: TimetableDensity = TimetableDensity.STANDARD,
    val showRoomOnBlock: Boolean = true,
    val showTeacherOnBlock: Boolean = true,
    /** 空字符串 = 默认「财院人」。 */
    val nickname: String = "",
    /** 空字符串 = 不显示头像；emoji 或 [CUSTOM_AVATAR] 表示相册图片。 */
    val avatar: String = "",
    val greetingStyle: GreetingStyle = GreetingStyle.TIME,
    /** 关闭底部导航的弹簧回弹/缩放，减少动效。 */
    val reduceMotion: Boolean = false,
    val fontSize: FontSizeLevel = FontSizeLevel.STANDARD,
    /** 单门课程指定的颜色槽位（0..7），未指定的课程按原名自动分配；槽位会跟随课表配色风格变化。 */
    val courseColorOverrides: Map<String, Int> = emptyMap(),
    /** 当主题色选「自定义」时使用的色相（0..359）。 */
    val customHue: Int = 215,
    val backdrop: BackdropStyle = BackdropStyle.DEFAULT,
    val courseBlockShape: CourseBlockShape = CourseBlockShape.STANDARD,
    val courseBlockBorder: CourseBlockBorder = CourseBlockBorder.NONE,
    val appIcon: AppIconStyle = AppIconStyle.DEFAULT,
    val splashStyle: SplashStyle = SplashStyle.NONE,
    /** 是否在「我的」页显示完整教务账号；默认隐藏，点「显示」才明文展示。 */
    val showStudentId: Boolean = false,
) {
    fun sanitized(): PersonalizationSettings = copy(
        nickname = nickname.trim().take(12),
        avatar = if (avatar.length <= 8) avatar else "",
        courseColorOverrides = courseColorOverrides.entries
            .filter { it.key.isNotBlank() && it.key.length <= 80 && it.value in 0 until COLOR_SLOTS }
            .take(120).associate { it.key to it.value },
        customHue = customHue.coerceIn(0, 359),
    )

    companion object {
        const val COLOR_SLOTS = 8
    }
}

/** 昵称、问候语的纯函数，方便单测。 */
object Personalizer {
    const val DEFAULT_NAME = "财院人"
    val AVATARS = listOf("🎓", "📚", "🌟", "🐱", "🐼", "🌙", "🍀", "🎧", "⚽", "🎨")

    fun displayName(s: PersonalizationSettings): String = s.nickname.ifBlank { DEFAULT_NAME }

    /** 首页问候标题：根据设置选择时间问候或学习鼓励短句，并带上昵称。 */
    fun greetingTitle(s: PersonalizationSettings, now: Long = System.currentTimeMillis()): String {
        val name = displayName(s)
        val h = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
        if (s.greetingStyle == GreetingStyle.TIME) {
            val g = when (h) {
                in 5..10 -> "早上好"; in 11..13 -> "中午好"; in 14..17 -> "下午好"; in 18..22 -> "晚上好"; else -> "夜深了"
            }
            return "$g，$name"
        }
        return when (h) {
            in 5..10 -> "新的一天，$name 加油"
            in 11..13 -> "中午好，$name 记得休息"
            in 14..17 -> "下午好，$name 继续前行"
            in 18..22 -> "晚上好，$name 今天辛苦了"
            else -> "夜深了，$name 早点休息"
        }
    }
}

private inline fun <reified T : Enum<T>> parseEnum(raw: String?, default: T): T =
    runCatching { enumValueOf<T>(raw ?: default.name) }.getOrDefault(default)

/** 个性化设置的本地仓库（SharedPreferences，应用私有）。 */
class PersonalizationStore(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("cy_personalization_v1", Context.MODE_PRIVATE)

    fun load(): PersonalizationSettings {
        return PersonalizationSettings(
            themeMode = parseEnum(sp.getString("themeMode", null), ThemeMode.SYSTEM),
            palette = parseEnum(sp.getString("palette", null), AppPalette.BLUE),
            timetableStyle = parseEnum(sp.getString("timetableStyle", null), TimetableStyle.COLORFUL),
            timetableDensity = parseEnum(sp.getString("timetableDensity", null), TimetableDensity.STANDARD),
            showRoomOnBlock = sp.getBoolean("showRoomOnBlock", true),
            showTeacherOnBlock = sp.getBoolean("showTeacherOnBlock", true),
            nickname = sp.getString("nickname", "").orEmpty(),
            avatar = sp.getString("avatar", "").orEmpty(),
            greetingStyle = parseEnum(sp.getString("greetingStyle", null), GreetingStyle.TIME),
            reduceMotion = sp.getBoolean("reduceMotion", false),
            fontSize = parseEnum(sp.getString("fontSize", null), FontSizeLevel.STANDARD),
            courseColorOverrides = parseCourseColors(sp.getString("courseColorOverrides", "{}")),
            customHue = sp.getInt("customHue", 215),
            backdrop = parseEnum(sp.getString("backdrop", null), BackdropStyle.DEFAULT),
            courseBlockShape = parseEnum(sp.getString("courseBlockShape", null), CourseBlockShape.STANDARD),
            courseBlockBorder = parseEnum(sp.getString("courseBlockBorder", null), CourseBlockBorder.NONE),
            appIcon = parseEnum(sp.getString("appIcon", null), AppIconStyle.DEFAULT),
            splashStyle = parseEnum(sp.getString("splashStyle", null), SplashStyle.NONE),
            showStudentId = sp.getBoolean("showStudentId", false),
        ).sanitized()
    }

    private fun parseCourseColors(raw: String?): Map<String, Int> {
        if (raw.isNullOrBlank()) return emptyMap()
        return try {
            val o = JSONObject(raw)
            val out = LinkedHashMap<String, Int>()
            val keys = o.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = o.optInt(k, -1)
                if (k.isNotBlank() && v in 0 until PersonalizationSettings.COLOR_SLOTS) out[k] = v
            }
            out
        } catch (_: Exception) { emptyMap() }
    }

    fun save(s: PersonalizationSettings) {
        sp.edit()
            .putString("themeMode", s.themeMode.name).putString("palette", s.palette.name)
            .putString("timetableStyle", s.timetableStyle.name).putString("timetableDensity", s.timetableDensity.name)
            .putBoolean("showRoomOnBlock", s.showRoomOnBlock).putBoolean("showTeacherOnBlock", s.showTeacherOnBlock)
            .putString("nickname", s.nickname).putString("avatar", s.avatar)
            .putString("greetingStyle", s.greetingStyle.name).putBoolean("reduceMotion", s.reduceMotion)
            .putString("fontSize", s.fontSize.name)
            .putString("courseColorOverrides", JSONObject().apply { for ((k, v) in s.courseColorOverrides) put(k, v) }.toString())
            .putInt("customHue", s.customHue)
            .putString("backdrop", s.backdrop.name)
            .putString("courseBlockShape", s.courseBlockShape.name)
            .putString("courseBlockBorder", s.courseBlockBorder.name)
            .putString("appIcon", s.appIcon.name)
            .putString("splashStyle", s.splashStyle.name)
            .putBoolean("showStudentId", s.showStudentId)
            .apply()
    }
}
