package com.akatsa.pureims.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val DarkColorScheme = darkColorScheme(
    primary = SignalTealDark,
    onPrimary = Color(0xFF003737),
    primaryContainer = SignalTealDarkContainer,
    onPrimaryContainer = Color(0xFF6FF6F9),
    secondary = Color(0xFFAEC8C9),
    onSecondary = Color(0xFF1C3435),
    secondaryContainer = Color(0xFF33494B),
    onSecondaryContainer = Color(0xFFCAE6E7),
    tertiary = Color(0xFFBBD8E8),
    background = SlateDarkBackground,
    onBackground = Color(0xFFDDE4E4),
    surface = SlateDarkSurface,
    onSurface = Color(0xFFDDE4E4),
    surfaceVariant = Color(0xFF2B3B3D),
    onSurfaceVariant = Color(0xFFBFC9CA),
    outline = Color(0xFF859495),
)

private val LightColorScheme = lightColorScheme(
    primary = SignalTealLight,
    onPrimary = Color.White,
    primaryContainer = SignalTealLightContainer,
    onPrimaryContainer = Color(0xFF002020),
    secondary = Color(0xFF4A6263),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCDE8E9),
    onSecondaryContainer = Color(0xFF051F20),
    tertiary = Color(0xFF436173),
    background = SlateLightBackground,
    onBackground = Color(0xFF141D1E),
    surface = SlateLightSurface,
    onSurface = Color(0xFF141D1E),
    surfaceVariant = Color(0xFFDCE4E4),
    onSurfaceVariant = Color(0xFF3F4C4D),
    outline = Color(0xFF70797A),
)

@Composable
fun PureIMSTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    // Dynamic color is available on Android 12+ and fits this utilitarian app;
    // the teal schemes above are the designed static fallback.
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content,
    )
}
