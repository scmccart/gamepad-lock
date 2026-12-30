package com.gamepadlock.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object GamepadColors {
    val Background = Color(0xFF000000)
    val Surface = Color(0xFF11161F)
    val SurfaceVariant = Color(0xFF1A2230)
    val Border = Color(0xFF263245)
    val Primary = Color(0xFF38BDF8)
    val OnPrimary = Color(0xFF06131E)
    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF94A3B8)
    val Success = Color(0xFF22C55E)
    val Warning = Color(0xFFF59E0B)
    val Error = Color(0xFFEF4444)
}

private val GamepadDarkColorScheme = darkColorScheme(
    primary = GamepadColors.Primary,
    onPrimary = GamepadColors.OnPrimary,
    background = GamepadColors.Background,
    onBackground = GamepadColors.TextPrimary,
    surface = GamepadColors.Surface,
    onSurface = GamepadColors.TextPrimary,
    surfaceVariant = GamepadColors.SurfaceVariant,
    onSurfaceVariant = GamepadColors.TextSecondary,
    outline = GamepadColors.Border,
    error = GamepadColors.Error,
    onError = Color.White,
)

@Composable
fun GamepadLockTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = GamepadDarkColorScheme,
        content = content,
    )
}
