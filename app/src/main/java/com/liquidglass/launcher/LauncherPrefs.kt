package com.liquidglass.launcher

import android.app.ActivityManager
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject

class LauncherPrefs(context: Context) {

    private val sp: SharedPreferences =
        context.getSharedPreferences("liquid_glass_prefs", Context.MODE_PRIVATE)

    private val listeners = mutableSetOf<() -> Unit>()

    init {
        // First-run smart device tuning (Pixel 10a 8GB -> Ultra, Realme C83 4-6GB -> Balanced)
        if (!sp.contains("perf_initialized")) {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val memInfo = ActivityManager.MemoryInfo()
            am?.getMemoryInfo(memInfo)
            val totalGb = memInfo.totalMem / (1024.0 * 1024.0 * 1024.0)
            val defaultQuality = if (totalGb >= 7.0) PERF_ULTRA else PERF_BALANCED
            sp.edit()
                .putInt("perf_quality", defaultQuality)
                .putBoolean("perf_initialized", true)
                .apply()
        }
    }

    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    fun notifyChanged() {
        listeners.toList().forEach { it() }
    }

    // --- Icon & Theme Customization ---
    var iconStyle: Int
        get() = sp.getInt("icon_style", ICON_STYLE_COLORFUL_GLASS)
        set(v) { sp.edit().putInt("icon_style", v).apply(); notifyChanged() }

    var iconShape: Int
        get() = sp.getInt("icon_shape", ICON_SHAPE_SQUIRCLE)
        set(v) { sp.edit().putInt("icon_shape", v).apply(); notifyChanged() }

    var iconSizeDp: Int
        get() = sp.getInt("icon_size_dp", 64)
        set(v) { sp.edit().putInt("icon_size_dp", v.coerceIn(44, 84)).apply(); notifyChanged() }

    var gridColumns: Int
        get() = sp.getInt("grid_columns", 4)
        set(v) { sp.edit().putInt("grid_columns", v.coerceIn(3, 6)).apply(); notifyChanged() }

    var gridRows: Int
        get() = sp.getInt("grid_rows", 5)
        set(v) { sp.edit().putInt("grid_rows", v.coerceIn(4, 7)).apply(); notifyChanged() }

    var showLabels: Boolean
        get() = sp.getBoolean("show_labels", true)
        set(v) { sp.edit().putBoolean("show_labels", v).apply(); notifyChanged() }

    var labelSizeSp: Int
        get() = sp.getInt("label_size_sp", 12)
        set(v) { sp.edit().putInt("label_size_sp", v.coerceIn(9, 16)).apply(); notifyChanged() }

    var iconDroplets: Boolean
        get() = sp.getBoolean("icon_droplets", true)
        set(v) { sp.edit().putBoolean("icon_droplets", v).apply(); notifyChanged() }

    var chromaticIntensity: Int
        get() = sp.getInt("chromatic_intensity", 85)
        set(v) { sp.edit().putInt("chromatic_intensity", v.coerceIn(0, 100)).apply(); notifyChanged() }

    var glassTransparency: Int
        get() = sp.getInt("glass_transparency", 72)
        set(v) { sp.edit().putInt("glass_transparency", v.coerceIn(20, 100)).apply(); notifyChanged() }

    var showDock: Boolean
        get() = sp.getBoolean("show_dock", true)
        set(v) { sp.edit().putBoolean("show_dock", v).apply(); notifyChanged() }

    var dockSize: Int
        get() = sp.getInt("dock_size", 4)
        set(v) { sp.edit().putInt("dock_size", v.coerceIn(3, 5)).apply(); notifyChanged() }

    var showSearchPill: Boolean
        get() = sp.getBoolean("show_search_pill", true)
        set(v) { sp.edit().putBoolean("show_search_pill", v).apply(); notifyChanged() }

    // --- Live Animations & Transitions ---
    var liveAnimations: Boolean
        get() = sp.getBoolean("live_animations", true)
        set(v) { sp.edit().putBoolean("live_animations", v).apply(); notifyChanged() }

    var iconFloatIntensity: Int
        get() = sp.getInt("icon_float_intensity", 55)
        set(v) { sp.edit().putInt("icon_float_intensity", v.coerceIn(0, 100)).apply(); notifyChanged() }

    var iconShineSweep: Boolean
        get() = sp.getBoolean("icon_shine_sweep", true)
        set(v) { sp.edit().putBoolean("icon_shine_sweep", v).apply(); notifyChanged() }

    var tiltParallax: Boolean
        get() = sp.getBoolean("tilt_parallax", true)
        set(v) { sp.edit().putBoolean("tilt_parallax", v).apply(); notifyChanged() }

    var tiltSensitivity: Int
        get() = sp.getInt("tilt_sensitivity", 68)
        set(v) { sp.edit().putInt("tilt_sensitivity", v.coerceIn(0, 100)).apply(); notifyChanged() }

    var transitionStyle: Int
        get() = sp.getInt("transition_style", TRANSITION_LIQUID_DEPTH)
        set(v) { sp.edit().putInt("transition_style", v).apply(); notifyChanged() }

    var transitionSpeed: Int
        get() = sp.getInt("transition_speed", 75)
        set(v) { sp.edit().putInt("transition_speed", v.coerceIn(30, 100)).apply(); notifyChanged() }

    var liveClockIcon: Boolean
        get() = sp.getBoolean("live_clock_icon", true)
        set(v) { sp.edit().putBoolean("live_clock_icon", v).apply(); notifyChanged() }

    // --- Water Drop Touch Effects ---
    var waterDropEnabled: Boolean
        get() = sp.getBoolean("water_drop_enabled", true)
        set(v) { sp.edit().putBoolean("water_drop_enabled", v).apply(); notifyChanged() }

    var waterDropStyle: Int
        get() = sp.getInt("water_drop_style", WATER_STYLE_REAL_DROP)
        set(v) { sp.edit().putInt("water_drop_style", v).apply(); notifyChanged() }

    var waterDropIntensity: Int
        get() = sp.getInt("water_drop_intensity", 82)
        set(v) { sp.edit().putInt("water_drop_intensity", v.coerceIn(15, 100)).apply(); notifyChanged() }

    var waterDropTrail: Boolean
        get() = sp.getBoolean("water_drop_trail", true)
        set(v) { sp.edit().putBoolean("water_drop_trail", v).apply(); notifyChanged() }

    var waterDropHaptics: Boolean
        get() = sp.getBoolean("water_drop_haptics", true)
        set(v) { sp.edit().putBoolean("water_drop_haptics", v).apply(); notifyChanged() }

    var waterDropCount: Int
        get() = sp.getInt("water_drop_count", 10)
        set(v) { sp.edit().putInt("water_drop_count", v.coerceIn(0, 20)).apply(); notifyChanged() }

    var agslShaderEnabled: Boolean
        get() = sp.getBoolean("agsl_shader_enabled", Build.VERSION.SDK_INT >= 33)
        set(v) { sp.edit().putBoolean("agsl_shader_enabled", v).apply(); notifyChanged() }

    // --- Depth Clock Customization ---
    var clockStyle: Int
        get() = sp.getInt("clock_style", CLOCK_PRISMATIC_GLASS)
        set(v) { sp.edit().putInt("clock_style", v).apply(); notifyChanged() }

    var clockSizePercent: Int
        get() = sp.getInt("clock_size_percent", 100)
        set(v) { sp.edit().putInt("clock_size_percent", v.coerceIn(60, 130)).apply(); notifyChanged() }

    var clockTopOffsetPercent: Int
        get() = sp.getInt("clock_top_offset_percent", 14)
        set(v) { sp.edit().putInt("clock_top_offset_percent", v.coerceIn(4, 48)).apply(); notifyChanged() }

    var clock24Hour: Boolean
        get() = sp.getBoolean("clock_24_hour", false)
        set(v) { sp.edit().putBoolean("clock_24_hour", v).apply(); notifyChanged() }

    var clockShowSeconds: Boolean
        get() = sp.getBoolean("clock_show_seconds", false)
        set(v) { sp.edit().putBoolean("clock_show_seconds", v).apply(); notifyChanged() }

    var clockShowDate: Boolean
        get() = sp.getBoolean("clock_show_date", true)
        set(v) { sp.edit().putBoolean("clock_show_date", v).apply(); notifyChanged() }

    var clockPrismIntensity: Int
        get() = sp.getInt("clock_prism_intensity", 90)
        set(v) { sp.edit().putInt("clock_prism_intensity", v.coerceIn(0, 100)).apply(); notifyChanged() }

    var clockDepthShadow: Int
        get() = sp.getInt("clock_depth_shadow", 65)
        set(v) { sp.edit().putInt("clock_depth_shadow", v.coerceIn(0, 100)).apply(); notifyChanged() }

    var clockAnimatedShimmer: Boolean
        get() = sp.getBoolean("clock_animated_shimmer", true)
        set(v) { sp.edit().putBoolean("clock_animated_shimmer", v).apply(); notifyChanged() }

    // --- Wallpaper & Ambient Effects ---
    var wallpaperSource: String
        get() = sp.getString("wallpaper_source", "builtin:blossom_garden.webp") ?: "builtin:blossom_garden.webp"
        set(v) { sp.edit().putString("wallpaper_source", v).apply(); notifyChanged() }

    var hasForegroundCutout: Boolean
        get() = sp.getBoolean("has_foreground_cutout", false)
        set(v) { sp.edit().putBoolean("has_foreground_cutout", v).apply(); notifyChanged() }

    var foregroundDepthScale: Int
        get() = sp.getInt("foreground_depth_scale", 100)
        set(v) { sp.edit().putInt("foreground_depth_scale", v.coerceIn(85, 118)).apply(); notifyChanged() }

    var ambientEffect: Int
        get() = sp.getInt("ambient_effect", AMBIENT_SAKURA_AND_BUBBLES)
        set(v) { sp.edit().putInt("ambient_effect", v).apply(); notifyChanged() }

    var wallpaperBlur: Int
        get() = sp.getInt("wallpaper_blur", 0)
        set(v) { sp.edit().putInt("wallpaper_blur", v.coerceIn(0, 100)).apply(); notifyChanged() }

    var widgetsBlur: Int
        get() = sp.getInt("widgets_blur", 68)
        set(v) { sp.edit().putInt("widgets_blur", v.coerceIn(10, 100)).apply(); notifyChanged() }

    var wallpaperDim: Int
        get() = sp.getInt("wallpaper_dim", 6)
        set(v) { sp.edit().putInt("wallpaper_dim", v.coerceIn(0, 65)).apply(); notifyChanged() }

    var wallpaperParallax: Int
        get() = sp.getInt("wallpaper_parallax", 65)
        set(v) { sp.edit().putInt("wallpaper_parallax", v.coerceIn(0, 100)).apply(); notifyChanged() }

    // --- Widgets Page ---
    var showWidgetsPage: Boolean
        get() = sp.getBoolean("show_widgets_page", true)
        set(v) { sp.edit().putBoolean("show_widgets_page", v).apply(); notifyChanged() }

    var enabledWidgets: List<String>
        get() {
            val raw = sp.getString("enabled_widgets", null)
                ?: return listOf("music", "analog_clock", "calendar", "device_controls")
            return try {
                val arr = JSONArray(raw)
                (0 until arr.length()).map { arr.getString(it) }
            } catch (_: Exception) {
                listOf("music", "analog_clock", "calendar", "device_controls")
            }
        }
        set(list) {
            val arr = JSONArray()
            list.forEach { arr.put(it) }
            sp.edit().putString("enabled_widgets", arr.toString()).apply()
            notifyChanged()
        }

    // --- Performance ---
    var perfQuality: Int
        get() = sp.getInt("perf_quality", PERF_BALANCED)
        set(v) { sp.edit().putInt("perf_quality", v).apply(); notifyChanged() }

    // --- Custom Layout Storage (NO APP DRAWER) ---
    var layoutJson: String?
        get() = sp.getString("layout_json", null)
        set(v) { sp.edit().putString("layout_json", v).apply() }

    var customLabelsJson: String?
        get() = sp.getString("custom_labels_json", null)
        set(v) { sp.edit().putString("custom_labels_json", v).apply() }

    var appIconOverridesJson: String?
        get() = sp.getString("app_icon_overrides_json", null)
        set(v) { sp.edit().putString("app_icon_overrides_json", v).apply() }

    fun getCustomLabels(): MutableMap<String, String> {
        val raw = customLabelsJson ?: return mutableMapOf()
        val map = mutableMapOf<String, String>()
        return try {
            val obj = JSONObject(raw)
            obj.keys().forEach { k -> map[k] = obj.getString(k) }
            map
        } catch (_: Exception) { map }
    }

    fun setCustomLabel(key: String, label: String?) {
        val map = getCustomLabels()
        if (label.isNullOrBlank()) map.remove(key) else map[key] = label.trim()
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k, v) }
        customLabelsJson = obj.toString()
    }

    fun resetLayout() {
        sp.edit().remove("layout_json").apply()
        notifyChanged()
    }

    fun resetAllDefaults() {
        sp.edit().clear().apply()
        notifyChanged()
    }

    fun exportJson(): String {
        val obj = JSONObject()
        sp.all.forEach { (k, v) -> obj.put(k, v) }
        return obj.toString(2)
    }

    fun importJson(json: String): Boolean {
        return try {
            val obj = JSONObject(json)
            val ed = sp.edit()
            obj.keys().forEach { k ->
                when (val v = obj.get(k)) {
                    is Boolean -> ed.putBoolean(k, v)
                    is Int -> ed.putInt(k, v)
                    is Long -> ed.putLong(k, v)
                    is Double -> ed.putFloat(k, v.toFloat())
                    is String -> ed.putString(k, v)
                }
            }
            ed.apply()
            notifyChanged()
            true
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        const val ICON_STYLE_COLORFUL_GLASS = 0
        const val ICON_STYLE_CRYSTAL_FROSTED = 1
        const val ICON_STYLE_BUBBLE_LENS = 2

        const val ICON_SHAPE_SQUIRCLE = 0
        const val ICON_SHAPE_CIRCLE = 1
        const val ICON_SHAPE_ROUNDED = 2

        const val TRANSITION_LIQUID_DEPTH = 0
        const val TRANSITION_CUBE_3D = 1
        const val TRANSITION_CRYSTAL_STACK = 2
        const val TRANSITION_CAROUSEL = 3
        const val TRANSITION_ACCORDION = 4
        const val TRANSITION_SMOOTH_SLIDE = 5

        const val WATER_STYLE_REAL_DROP = 0
        const val WATER_STYLE_CRYSTAL_SPLASH = 1
        const val WATER_STYLE_PRISM_RING = 2
        const val WATER_STYLE_SOFT_MIST = 3

        const val CLOCK_PRISMATIC_GLASS = 0
        const val CLOCK_LIQUID_BUBBLE = 1
        const val CLOCK_CRYSTAL_NEON = 2
        const val CLOCK_MINIMAL_FROSTED = 3
        const val CLOCK_BOLD_DEPTH_STACK = 4
        const val CLOCK_ANALOG_HERO = 5

        const val AMBIENT_NONE = 0
        const val AMBIENT_WATER_BUBBLES = 1
        const val AMBIENT_SAKURA_PETALS = 2
        const val AMBIENT_PRISM_DUST = 3
        const val AMBIENT_FIREFLIES = 4
        const val AMBIENT_SAKURA_AND_BUBBLES = 5

        const val PERF_ULTRA = 0
        const val PERF_BALANCED = 1
        const val PERF_BATTERY = 2
    }
}
