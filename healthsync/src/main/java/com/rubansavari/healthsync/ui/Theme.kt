package com.rubansavari.healthsync.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Coral = Color(0xFFFF5A36)
val Pink = Color(0xFFFF2D55)
val Good = Color(0xFF17A673)
val Warn = Color(0xFFE8A317)
val Blue = Color(0xFF3A7BFD)
val Purple = Color(0xFF7B3DFF)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val colors = if (isSystemInDarkTheme()) {
        darkColorScheme(
            primary = Coral,
            secondary = Pink,
            background = Color(0xFF0E1015),
            surface = Color(0xFF0E1015),
            surfaceContainer = Color(0xFF171A22),
            surfaceContainerHigh = Color(0xFF1E222C),
            onSurfaceVariant = Color(0xFF9AA1B2),
        )
    } else {
        lightColorScheme(
            primary = Coral,
            secondary = Pink,
            background = Color(0xFFF4F5F8),
            surface = Color(0xFFF4F5F8),
            surfaceContainer = Color.White,
            surfaceContainerHigh = Color(0xFFEEF0F5),
            onSurfaceVariant = Color(0xFF5D6372),
        )
    }
    MaterialTheme(colorScheme = colors, content = content)
}
