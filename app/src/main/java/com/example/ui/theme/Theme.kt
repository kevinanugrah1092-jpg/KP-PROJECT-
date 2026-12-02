package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val DarkColorScheme = darkColorScheme(
    primary = NeonBluePrimary,
    onPrimary = CinemaBlackBackground,
    primaryContainer = NeonBlueDark,
    onPrimaryContainer = MetallicSilver,
    secondary = MetallicSilver,
    onSecondary = CinemaBlackBackground,
    tertiary = NeonBlueLight,
    background = CinemaBlackBackground,
    onBackground = MetallicSilver,
    surface = CinemaBlackSurface,
    onSurface = MetallicSilver,
    surfaceVariant = CinemaBlackCard,
    onSurfaceVariant = MetallicSilverMuted,
    outline = MetallicSilverBorder
)

@Composable
fun KPProjectMovieTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = DarkColorScheme
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                window.statusBarColor = CinemaBlackBackground.toArgb()
                window.navigationBarColor = CinemaBlackBackground.toArgb()
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = false
                WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = false
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
