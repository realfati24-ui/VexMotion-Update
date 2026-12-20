package com.vexmotion.uicomponents

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object VexColors {
    val Background = Color(0xFF0B0B0C)
    val Surface = Color(0xFF151517)
    val Surface2 = Color(0xFF1E1E21)
    val Surface3 = Color(0xFF26262A)
    val OutlineSoft = Color(0xFF2C2C30)
    val Outline = Color(0xFF55555E)
    val Text = Color(0xFFF2F2F3)
    val Muted = Color(0xFF9A9AA2)
    val Red = Color(0xFFE5322D)
}

private val VexScheme = darkColorScheme(
    primary = VexColors.Red,
    onPrimary = Color.White,
    background = VexColors.Background,
    onBackground = VexColors.Text,
    surface = VexColors.Surface,
    onSurface = VexColors.Text,
    surfaceVariant = VexColors.Surface2,
    onSurfaceVariant = VexColors.Muted,
    surfaceContainerLowest = VexColors.Background,
    surfaceContainerLow = VexColors.Surface,
    surfaceContainer = VexColors.Surface2,
    surfaceContainerHigh = VexColors.Surface2,   // dialog, menu
    surfaceContainerHighest = VexColors.Surface3,
    inverseSurface = VexColors.Surface3,         // snackbar
    inverseOnSurface = VexColors.Text,
    inversePrimary = VexColors.Red,
    outline = VexColors.Outline,
    outlineVariant = VexColors.OutlineSoft,
)

@Composable
fun VexTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = VexScheme, content = content)
}
