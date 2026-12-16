package com.sanatanai.android.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.sanatanai.android.data.ThemeMode

private val LightColors = lightColorScheme(
    primary = Color(0xFFB85C00),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDDB8),
    onPrimaryContainer = Color(0xFF2B1700),
    secondary = Color(0xFF8A3B24),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFDBD0),
    onSecondaryContainer = Color(0xFF390C00),
    tertiary = Color(0xFF6B5E00),
    background = Color(0xFFFFFBF5),
    onBackground = Color(0xFF211A12),
    surface = Color(0xFFFFFBF5),
    onSurface = Color(0xFF211A12),
    surfaceVariant = Color(0xFFF4ECE0),
    onSurfaceVariant = Color(0xFF51443A),
    outline = Color(0xFF84746A),
    outlineVariant = Color(0xFFE6DACB),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFBF5EB),
    surfaceContainer = Color(0xFFF7F0E4),
    surfaceContainerHigh = Color(0xFFF2EADC),
    surfaceContainerHighest = Color(0xFFECE2D2),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFFB86B),
    onPrimary = Color(0xFF4A2800),
    primaryContainer = Color(0xFF6B3A00),
    onPrimaryContainer = Color(0xFFFFDDB8),
    secondary = Color(0xFFFFB5A0),
    onSecondary = Color(0xFF561F0D),
    secondaryContainer = Color(0xFF703523),
    onSecondaryContainer = Color(0xFFFFDBD0),
    tertiary = Color(0xFFDBC66E),
    background = Color(0xFF0F0B08),
    onBackground = Color(0xFFEDE0D4),
    surface = Color(0xFF0F0B08),
    onSurface = Color(0xFFEDE0D4),
    surfaceVariant = Color(0xFF241C15),
    onSurfaceVariant = Color(0xFFD7C3B5),
    outline = Color(0xFF9F8D80),
    outlineVariant = Color(0xFF382E26),
    surfaceContainerLowest = Color(0xFF0A0705),
    surfaceContainerLow = Color(0xFF16100C),
    surfaceContainer = Color(0xFF1C1510),
    surfaceContainerHigh = Color(0xFF251D16),
    surfaceContainerHighest = Color(0xFF30261D),
)

private val SanatanShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun SanatanTheme(mode: ThemeMode, language: String, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }

    // The status and navigation bar icons must follow the in-app theme, not only the phone's.
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !dark
            controller.isAppearanceLightNavigationBars = !dark
        }
    }

    MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, typography = remember(language) { sanatanTypography(hindi = language == "hi") }, shapes = SanatanShapes, content = content)
}

/** True when the current colours are the dark ones. */
@Composable
fun isDarkColors(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

/** The fill for raised content such as the composer, code blocks and cards: white on light, a step up on dark. */
@Composable
fun cardColor(): Color =
    if (isDarkColors()) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surfaceContainerLowest

/** Colours for success and warning states, which Material 3 has no role for. */
@Composable
fun successColor(): Color = if (isDarkColors()) Color(0xFF81C784) else Color(0xFF2E7D32)

@Composable
fun warningColor(): Color = if (isDarkColors()) Color(0xFFFFCC80) else Color(0xFFB26A00)

fun Context.findActivity(): Activity? {
    var context = this
    while (context is ContextWrapper) {
        if (context is Activity) return context
        context = context.baseContext
    }
    return null
}
