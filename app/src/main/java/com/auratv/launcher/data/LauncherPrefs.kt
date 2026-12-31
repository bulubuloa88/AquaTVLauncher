package com.auratv.launcher.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

class LauncherPrefs(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("aura_tv_launcher_prefs", Context.MODE_PRIVATE)

    companion object {
        const val CAT_FAVORITES = "favorites"
        const val CAT_TV_APPS = "tv_apps"
        const val CAT_GAMES = "games"
        const val CAT_MOBILE_APPS = "mobile_apps"

        const val CARD_SIZE_SMALL = 0
        const val CARD_SIZE_MEDIUM = 1
        const val CARD_SIZE_LARGE = 2

        // [v1.0.5] Mở rộng 4 kiểu hiệu ứng viền quanh thẻ ứng dụng & thẻ kênh TV:
        // 0 = Tắt khung, 1 = Viền tĩnh mỏng, 2 = Viền phát sáng động (Pulse Glow), 3 = Viền cầu vồng xoay (RGB Aurora)
        const val FOCUS_STYLE_NONE = 0
        const val FOCUS_STYLE_SUBTLE = 1
        const val FOCUS_STYLE_PULSE = 2
        const val FOCUS_STYLE_AURORA = 3

        val ACCENT_COLORS = listOf(
            "Trắng tinh khiết" to 0xFFFFFFFF.toInt(),
            "Xanh băng (Ice Blue)" to 0xFF38BDF8.toInt(),
            "Vàng hổ phách (Amber)" to 0xFFF59E0B.toInt(),
            "Xanh ngọc (Emerald)" to 0xFF10B981.toInt(),
            "Tím cực quang (Violet)" to 0xFFA855F7.toInt(),
            "Đỏ san hô (Rose)" to 0xFFF43F5E.toInt()
        )
    }

    // --- Favorites ---
    fun getFavorites(): MutableList<String> = getStringList("favorites")
    fun setFavorites(list: List<String>) = saveStringList("favorites", list)

    fun isFavorite(packageName: String): Boolean = getFavorites().contains(packageName)

    fun toggleFavorite(packageName: String): Boolean {
        val list = getFavorites()
        val added = if (list.contains(packageName)) {
            list.remove(packageName)
            false
        } else {
            list.add(packageName)
            true
        }
        setFavorites(list)
        return added
    }

    // --- Hidden Apps ---
    fun getHiddenApps(): MutableSet<String> = getStringList("hidden_apps").toMutableSet()
    fun setHiddenApps(set: Set<String>) = saveStringList("hidden_apps", set.toList())

    fun hideApp(packageName: String) {
        val set = getHiddenApps()
        set.add(packageName)
        setHiddenApps(set)
    }

    fun unhideApp(packageName: String) {
        val set = getHiddenApps()
        set.remove(packageName)
        setHiddenApps(set)
    }

    // --- Category Order & Custom Ordering per Row ---
    fun getRowOrder(categoryId: String): MutableList<String> = getStringList("order_$categoryId")
    fun setRowOrder(categoryId: String, packages: List<String>) = saveStringList("order_$categoryId", packages)

    // --- Category Visibility ---
    fun isCategoryVisible(categoryId: String): Boolean =
        prefs.getBoolean("cat_vis_$categoryId", true)

    fun setCategoryVisible(categoryId: String, visible: Boolean) {
        prefs.edit().putBoolean("cat_vis_$categoryId", visible).apply()
    }

    // --- Custom Categories ---
    fun getCustomCategories(): MutableList<Pair<String, String>> {
        val raw = prefs.getString("custom_categories", "[]") ?: "[]"
        val result = mutableListOf<Pair<String, String>>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                result.add(obj.getString("id") to obj.getString("title"))
            }
        } catch (_: Exception) {
        }
        return result
    }

    fun addCustomCategory(title: String): String {
        val id = "custom_${System.currentTimeMillis()}"
        val list = getCustomCategories()
        list.add(id to title)
        saveCustomCategories(list)
        return id
    }

    fun removeCustomCategory(id: String) {
        val list = getCustomCategories().filterNot { it.first == id }
        saveCustomCategories(list)
        prefs.edit().remove("custom_apps_$id").remove("order_$id").apply()
    }

    private fun saveCustomCategories(list: List<Pair<String, String>>) {
        val arr = JSONArray()
        for ((id, title) in list) {
            arr.put(JSONObject().put("id", id).put("title", title))
        }
        prefs.edit().putString("custom_categories", arr.toString()).apply()
    }

    fun getCustomCategoryApps(categoryId: String): MutableList<String> =
        getStringList("custom_apps_$categoryId")

    fun addAppToCustomCategory(categoryId: String, packageName: String) {
        val list = getCustomCategoryApps(categoryId)
        if (!list.contains(packageName)) {
            list.add(packageName)
            saveStringList("custom_apps_$categoryId", list)
        }
    }

    fun removeAppFromCustomCategory(categoryId: String, packageName: String) {
        val list = getCustomCategoryApps(categoryId)
        list.remove(packageName)
        saveStringList("custom_apps_$categoryId", list)
    }

    // --- Appearance Settings ---
    var cardSize: Int
        get() = prefs.getInt("card_size", CARD_SIZE_MEDIUM)
        set(value) = prefs.edit().putInt("card_size", value).apply()

    var showAppLabels: Boolean
        get() = prefs.getBoolean("show_app_labels", true)
        set(value) = prefs.edit().putBoolean("show_app_labels", value).apply()

    var showCategoryTitles: Boolean
        get() = prefs.getBoolean("show_category_titles", true)
        set(value) = prefs.edit().putBoolean("show_category_titles", value).apply()

    // --- Parental Control / App Lock (D-Pad arrows or Number keys) ---
    var appLockCode: String
        get() = prefs.getString("app_lock_code", "") ?: ""
        set(value) = prefs.edit().putString("app_lock_code", value).apply()

    fun getLockedApps(): MutableSet<String> = getStringList("locked_apps").toMutableSet()
    fun setLockedApps(set: Set<String>) = saveStringList("locked_apps", set.toList())

    fun isAppLocked(packageName: String): Boolean =
        appLockCode.isNotEmpty() && getLockedApps().contains(packageName)

    fun lockApp(packageName: String) {
        val set = getLockedApps()
        set.add(packageName)
        setLockedApps(set)
    }

    fun unlockApp(packageName: String) {
        val set = getLockedApps()
        set.remove(packageName)
        setLockedApps(set)
    }

    fun clearAppLock() {
        appLockCode = ""
        setLockedApps(emptySet())
    }

    var use24HourClock: Boolean
        get() = prefs.getBoolean("use_24h_clock", true)
        set(value) = prefs.edit().putBoolean("use_24h_clock", value).apply()

    var showSeconds: Boolean
        get() = prefs.getBoolean("show_seconds", false)
        set(value) = prefs.edit().putBoolean("show_seconds", value).apply()

    var accentColorIndex: Int
        get() = prefs.getInt("accent_color_idx", 1)
        set(value) = prefs.edit().putInt("accent_color_idx", value).apply()

    fun getAccentColor(): Int =
        ACCENT_COLORS.getOrElse(accentColorIndex) { ACCENT_COLORS[1] }.second

    var cardCornerRadiusDp: Int
        get() = prefs.getInt("card_corner_radius", 14)
        set(value) = prefs.edit().putInt("card_corner_radius", value).apply()

    var topMarginDp: Int
        get() = prefs.getInt("top_margin_dp", 8)
        set(value) = prefs.edit().putInt("top_margin_dp", value.coerceIn(0, 320)).apply()

    var showTvChannels: Boolean
        get() = prefs.getBoolean("show_tv_channels", true)
        set(value) = prefs.edit().putBoolean("show_tv_channels", value).apply()

    var waveEffectEnabled: Boolean
        get() = prefs.getBoolean("wave_effect_enabled", true)
        set(value) = prefs.edit().putBoolean("wave_effect_enabled", value).apply()

    // [v1.0.5] Lưu thứ tự sắp xếp các hàng Android TV Home Screen Channels
    fun getTvChannelOrder(): MutableList<String> = getStringList("tv_channel_order")
    fun setTvChannelOrder(keys: List<String>) = saveStringList("tv_channel_order", keys)

    // [v1.0.5] Tùy chọn ghi đè Launcher gốc thông qua Hỗ trợ tiếp cận (Accessibility)
    var overrideDefaultLauncher: Boolean
        get() = prefs.getBoolean("override_default_launcher", true)
        set(value) = prefs.edit().putBoolean("override_default_launcher", value).apply()

    // [v1.0.5] Lưu kiểu hiệu ứng viền quanh thẻ (mặc định = Viền phát sáng động Pulse Glow)
    var focusBorderStyle: Int
        get() = prefs.getInt("focus_border_style", FOCUS_STYLE_PULSE)
        set(value) = prefs.edit().putInt("focus_border_style", value.coerceIn(0, 3)).apply()

    fun isTvChannelVisible(channelKey: String): Boolean =
        prefs.getBoolean("tv_ch_vis_$channelKey", true)

    fun setTvChannelVisible(channelKey: String, visible: Boolean) {
        prefs.edit().putBoolean("tv_ch_vis_$channelKey", visible).apply()
    }

    // --- Wallpaper Settings ---
    var wallpaperThemeId: String
        get() = prefs.getString("wallpaper_theme_id", "midnight_aurora") ?: "midnight_aurora"
        set(value) = prefs.edit().putString("wallpaper_theme_id", value).apply()

    var wallpaperDimPercent: Int
        get() = prefs.getInt("wallpaper_dim", 35)
        set(value) = prefs.edit().putInt("wallpaper_dim", value.coerceIn(0, 85)).apply()

    var bingWallpaperIndex: Int
        get() = prefs.getInt("bing_wp_index", 0)
        set(value) = prefs.edit().putInt("bing_wp_index", value).apply()

    // --- Weather Settings ---
    var weatherEnabled: Boolean
        get() = prefs.getBoolean("weather_enabled", true)
        set(value) = prefs.edit().putBoolean("weather_enabled", value).apply()

    var weatherUseCelsius: Boolean
        get() = prefs.getBoolean("weather_celsius", true)
        set(value) = prefs.edit().putBoolean("weather_celsius", value).apply()

    var weatherAutoDetect: Boolean
        get() = prefs.getBoolean("weather_auto_detect", true)
        set(value) = prefs.edit().putBoolean("weather_auto_detect", value).apply()

    var weatherCityName: String
        get() = prefs.getString("weather_city_name", "Hà Nội") ?: "Hà Nội"
        set(value) = prefs.edit().putString("weather_city_name", value).apply()

    var weatherLat: Double
        get() = java.lang.Double.longBitsToDouble(
            prefs.getLong("weather_lat", java.lang.Double.doubleToRawLongBits(21.0285))
        )
        set(value) = prefs.edit().putLong("weather_lat", java.lang.Double.doubleToRawLongBits(value)).apply()

    var weatherLon: Double
        get() = java.lang.Double.longBitsToDouble(
            prefs.getLong("weather_lon", java.lang.Double.doubleToRawLongBits(105.8542))
        )
        set(value) = prefs.edit().putLong("weather_lon", java.lang.Double.doubleToRawLongBits(value)).apply()

    var cachedWeatherJson: String?
        get() = prefs.getString("cached_weather_json", null)
        set(value) = prefs.edit().putString("cached_weather_json", value).apply()

    // --- Auto-start App on Boot ---
    var autoStartPackage: String
        get() = prefs.getString("auto_start_pkg", "") ?: ""
        set(value) = prefs.edit().putString("auto_start_pkg", value).apply()

    // --- Reset ---
    fun resetAll() {
        prefs.edit().clear().apply()
    }

    private fun getStringList(key: String): MutableList<String> {
        val raw = prefs.getString(key, null) ?: return mutableListOf()
        val result = mutableListOf<String>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                result.add(arr.getString(i))
            }
        } catch (_: Exception) {
        }
        return result
    }

    private fun saveStringList(key: String, list: List<String>) {
        val arr = JSONArray()
        list.forEach { arr.put(it) }
        prefs.edit().putString(key, arr.toString()).apply()
    }
}
