package dev.margbug.mydouyin.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode(val label: String) {
    SYSTEM("跟随系统"),
    LIGHT("极净瓷白"),
    DARK("纯黑黑洞")
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val defaultSpeed: Float = 1.0f,
    val danmakuEnabled: Boolean = true,
    val danmakuOpacity: Float = 0.88f,
    val biliPreferredQn: Int = 80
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
            danmakuOpacity = prefs.getFloat("danmaku_opacity", 0.88f),
            biliPreferredQn = prefs.getInt("bili_qn", 80)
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
            .putInt("bili_qn", next.biliPreferredQn)
            .apply()
    }
}
