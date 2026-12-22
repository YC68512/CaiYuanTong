package com.caityuantong.app.data.personalization

import android.content.Context
import org.json.JSONObject

private inline fun <reified T : Enum<T>> parseEnum(raw: String?, default: T): T =
    runCatching { enumValueOf<T>(raw ?: default.name) }.getOrDefault(default)

/** 读取设置的最小接口：生产由 SharedPreferences 提供，单测用内存 Map。 */
internal class SettingsReader(
    val string: (String) -> String?,
    val boolean: (String, Boolean) -> Boolean,
    val int: (String, Int) -> Int,
)

/** 写入设置的最小接口：生产由 SharedPreferences.Editor 提供，单测用内存 Map。 */
internal class SettingsWriter(
    val string: (String, String) -> Unit,
    val boolean: (String, Boolean) -> Unit,
    val int: (String, Int) -> Unit,
)

/**
 * 个性化设置与存储之间的映射。
 *
 * 新增一项设置时：在 [PersonalizationSettings] 里加字段，再在 [FIELDS] 里加一行；
 * load/save 都由这张表派生，不会出现「加了字段忘了写 load 或 save」。
 * 需要校验/裁剪的字段放在 [PersonalizationSettings.sanitized] 里。
 */
internal object SettingsCodec {
    private class Field(
        val load: (SettingsReader, PersonalizationSettings) -> PersonalizationSettings,
        val save: (SettingsWriter, PersonalizationSettings) -> Unit,
    )

    private fun boolField(
        key: String, default: Boolean,
        get: (PersonalizationSettings) -> Boolean,
        set: (PersonalizationSettings, Boolean) -> PersonalizationSettings,
    ) = Field(
        load = { r, s -> set(s, r.boolean(key, default)) },
        save = { w, s -> w.boolean(key, get(s)) },
    )

    private fun stringField(
        key: String, default: String,
        get: (PersonalizationSettings) -> String,
        set: (PersonalizationSettings, String) -> PersonalizationSettings,
    ) = Field(
        load = { r, s -> set(s, r.string(key) ?: default) },
        save = { w, s -> w.string(key, get(s)) },
    )

    private fun intField(
        key: String, default: Int,
        get: (PersonalizationSettings) -> Int,
        set: (PersonalizationSettings, Int) -> PersonalizationSettings,
    ) = Field(
        load = { r, s -> set(s, r.int(key, default)) },
        save = { w, s -> w.int(key, get(s)) },
    )

    private inline fun <reified T : Enum<T>> enumField(
        key: String, default: T,
        crossinline get: (PersonalizationSettings) -> T,
        crossinline set: (PersonalizationSettings, T) -> PersonalizationSettings,
    ): Field = Field(
        load = { r, s -> set(s, parseEnum(r.string(key), default)) },
        save = { w, s -> w.string(key, get(s).name) },
    )

    private val FIELDS: List<Field> = listOf(
        enumField("themeMode", ThemeMode.SYSTEM, { it.themeMode }) { s, v -> s.copy(themeMode = v) },
        enumField("palette", AppPalette.BLUE, { it.palette }) { s, v -> s.copy(palette = v) },
        enumField("timetableStyle", TimetableStyle.COLORFUL, { it.timetableStyle }) { s, v -> s.copy(timetableStyle = v) },
        enumField("timetableDensity", TimetableDensity.STANDARD, { it.timetableDensity }) { s, v -> s.copy(timetableDensity = v) },
        boolField("showRoomOnBlock", true, { it.showRoomOnBlock }) { s, v -> s.copy(showRoomOnBlock = v) },
        boolField("showTeacherOnBlock", true, { it.showTeacherOnBlock }) { s, v -> s.copy(showTeacherOnBlock = v) },
        stringField("nickname", "", { it.nickname }) { s, v -> s.copy(nickname = v) },
        stringField("avatar", "", { it.avatar }) { s, v -> s.copy(avatar = v) },
        enumField("greetingStyle", GreetingStyle.TIME, { it.greetingStyle }) { s, v -> s.copy(greetingStyle = v) },
        boolField("reduceMotion", false, { it.reduceMotion }) { s, v -> s.copy(reduceMotion = v) },
        enumField("fontSize", FontSizeLevel.STANDARD, { it.fontSize }) { s, v -> s.copy(fontSize = v) },
        Field(
            load = { r, s -> s.copy(courseColorOverrides = parseCourseColors(r.string("courseColorOverrides"))) },
            save = { w, s ->
                w.string(
                    "courseColorOverrides",
                    JSONObject().apply { for ((k, v) in s.courseColorOverrides) put(k, v) }.toString(),
                )
            },
        ),
        intField("customHue", 215, { it.customHue }) { s, v -> s.copy(customHue = v) },
        enumField("backdrop", BackdropStyle.DEFAULT, { it.backdrop }) { s, v -> s.copy(backdrop = v) },
        enumField("courseBlockShape", CourseBlockShape.STANDARD, { it.courseBlockShape }) { s, v -> s.copy(courseBlockShape = v) },
        enumField("courseBlockBorder", CourseBlockBorder.NONE, { it.courseBlockBorder }) { s, v -> s.copy(courseBlockBorder = v) },
        enumField("appIcon", AppIconStyle.DEFAULT, { it.appIcon }) { s, v -> s.copy(appIcon = v) },
        enumField("splashStyle", SplashStyle.NONE, { it.splashStyle }) { s, v -> s.copy(splashStyle = v) },
        boolField("showStudentId", false, { it.showStudentId }) { s, v -> s.copy(showStudentId = v) },
    )

    /** 读取全部设置；未知枚举值、损坏的 JSON 都回退到默认值，最后统一做 [PersonalizationSettings.sanitized]。 */
    fun load(r: SettingsReader): PersonalizationSettings =
        FIELDS.fold(PersonalizationSettings()) { s, f -> f.load(r, s) }.sanitized()

    /** 写出全部设置。 */
    fun save(s: PersonalizationSettings, w: SettingsWriter) {
        for (f in FIELDS) f.save(w, s)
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
}

/** 个性化设置的本地仓库（SharedPreferences，应用私有）。 */
class PersonalizationStore(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("cy_personalization_v1", Context.MODE_PRIVATE)

    fun load(): PersonalizationSettings = SettingsCodec.load(
        SettingsReader(
            string = { key -> sp.getString(key, null) },
            boolean = { key, default -> sp.getBoolean(key, default) },
            int = { key, default -> sp.getInt(key, default) },
        ),
    )

    fun save(s: PersonalizationSettings) {
        val editor = sp.edit()
        SettingsCodec.save(
            s,
            SettingsWriter(
                string = { key, value -> editor.putString(key, value) },
                boolean = { key, value -> editor.putBoolean(key, value) },
                int = { key, value -> editor.putInt(key, value) },
            ),
        )
        editor.apply()
    }
}
