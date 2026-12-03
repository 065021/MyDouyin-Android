package dev.margbug.mydouyin.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode(val label: String) {
    SYSTEM("跟随系统"),
    LIGHT("浅色"),
    DARK("深色")
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val defaultSpeed: Float = 1.0f,
    val danmakuEnabled: Boolean = true,
    val danmakuOpacity: Float = 0.90f,
    val danmakuSpeed: Float = 1.0f,
    val danmakuFontScale: Float = 1.0f,
    val danmakuAreaRatio: Float = 0.65f,
    val biliPreferredQn: Int = 80,
    val backgroundPlayEnabled: Boolean = true,
    val liquidGlassEnabled: Boolean = true
)

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("mydouyin_settings", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun load(): AppSettings {
        val themeOrd = prefs.getInt("theme_mode", ThemeMode.DARK.ordinal)
        val theme = ThemeMode.entries.getOrElse(themeOrd) { ThemeMode.DARK }
        return AppSettings(
            themeMode = theme,
            defaultSpeed = prefs.getFloat("default_speed", 1.0f),
            danmakuEnabled = prefs.getBoolean("danmaku_enabled", true),
            danmakuOpacity = prefs.getFloat("danmaku_opacity", 0.90f),
            danmakuSpeed = prefs.getFloat("danmaku_speed", 1.0f),
            danmakuFontScale = prefs.getFloat("danmaku_font_scale", 1.0f),
            danmakuAreaRatio = prefs.getFloat("danmaku_area_ratio", 0.65f),
            biliPreferredQn = prefs.getInt("bili_qn", 80),
            backgroundPlayEnabled = prefs.getBoolean("background_play_enabled", true),
            liquidGlassEnabled = prefs.getBoolean("liquid_glass_enabled", true)
        )
    }

    fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        prefs.edit()
            .putInt("theme_mode", next.themeMode.ordinal)
            .putFloat("default_speed", next.defaultSpeed)
            .putBoolean("danmaku_enabled", next.danmakuEnabled)
            .putFloat("danmaku_opacity", next.danmakuOpacity)
            .putFloat("danmaku_speed", next.danmakuSpeed)
            .putFloat("danmaku_font_scale", next.danmakuFontScale)
            .putFloat("danmaku_area_ratio", next.danmakuAreaRatio)
            .putInt("bili_qn", next.biliPreferredQn)
            .putBoolean("background_play_enabled", next.backgroundPlayEnabled)
            .putBoolean("liquid_glass_enabled", next.liquidGlassEnabled)
            .apply()
    }
}
