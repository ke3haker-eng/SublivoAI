package com.sublivo.ai.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.sublivo.ai.data.model.AppThemeMode

val SublivoTeal = Color(0xFF00D4AA)
val SublivoCyan = Color(0xFF38BDF8)
val SublivoBgDark = Color(0xFF0B0F19)
val SublivoSurfaceDark = Color(0xFF131A2B)
val SublivoCardDark = Color(0xFF192238)
val SublivoError = Color(0xFFFF6B6B)
val SublivoWarning = Color(0xFFFBBF24)

private val DarkColors = darkColorScheme(
    primary = SublivoTeal,
    onPrimary = Color(0xFF041F1A),
    secondary = SublivoCyan,
    onSecondary = Color(0xFF041D29),
    background = SublivoBgDark,
    onBackground = Color(0xFFF1F5F9),
    surface = SublivoSurfaceDark,
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = SublivoCardDark,
    onSurfaceVariant = Color(0xFF94A3B8),
    error = SublivoError
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF008F72),
    onPrimary = Color.White,
    secondary = Color(0xFF0284C7),
    background = Color(0xFFF8FAFC),
    onBackground = Color(0xFF0F172A),
    surface = Color.White,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE2E8F0),
    onSurfaceVariant = Color(0xFF475569),
    error = Color(0xFFDC2626)
)

@Composable
fun SublivoTheme(
    themeMode: AppThemeMode = AppThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    MaterialTheme(
        colorScheme = if (useDark) DarkColors else LightColors,
        typography = Typography(),
        content = content
    )
}
