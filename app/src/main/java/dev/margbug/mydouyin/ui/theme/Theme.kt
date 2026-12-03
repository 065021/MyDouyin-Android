package dev.margbug.mydouyin.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import dev.margbug.mydouyin.data.ThemeMode

enum class AppMode(val label: String, val accent: Color) {
    DOUYIN("抖音", Color(0xFFFE2C55)),
    HONGGUO("红果短剧", Color(0xFFFF5A36)),
    BILI("B站", Color(0xFFFB7299))
}

@Composable
fun MyDouyinTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    appMode: AppMode = AppMode.DOUYIN,
    content: @Composable () -> Unit
) {
    val dark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val accent = appMode.accent
    val scheme = if (dark) {
        darkColorScheme(
            primary = accent,
            onPrimary = Color.White,
            secondary = accent.copy(alpha = 0.85f),
            background = Color(0xFF0A0A0E),
            surface = Color(0xFF121218),
            surfaceVariant = Color(0xFF1C1C25),
            onBackground = Color(0xFFF5F5F7),
            onSurface = Color(0xFFF5F5F7),
            onSurfaceVariant = Color(0xFFA0A0B0),
            outline = Color(0xFF2B2B36)
        )
    } else {
        lightColorScheme(
            primary = accent,
            onPrimary = Color.White,
            secondary = accent.copy(alpha = 0.85f),
            background = Color(0xFFFAFAFC),
            surface = Color(0xFFFFFFFF),
            surfaceVariant = Color(0xFFF1F2F6),
            onBackground = Color(0xFF121216),
            onSurface = Color(0xFF121216),
            onSurfaceVariant = Color(0xFF636572),
            outline = Color(0xFFE3E4EC)
        )
    }
    MaterialTheme(
        colorScheme = scheme,
        content = content
    )
}
