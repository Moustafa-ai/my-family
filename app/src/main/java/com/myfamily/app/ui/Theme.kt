package com.myfamily.app.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

data class Palette(
    val name: String,
    val primary: Color, val dark: Color, val accent: Color,
    val bg: Color, val soft: Color, val bubble: Color,
)

val Palettes = listOf(
    Palette("بنفسجي", Color(0xFF6C4DFF), Color(0xFF4B32D6), Color(0xFF9B6BFF), Color(0xFFF6F5FC), Color(0xFFEEEBFF), Color(0xFFE4DEFF)),
    Palette("أزرق", Color(0xFF1A73E8), Color(0xFF0B4FB3), Color(0xFF29B6F6), Color(0xFFF3F7FD), Color(0xFFE3EEFD), Color(0xFFD6E8FF)),
    Palette("أخضر", Color(0xFF008069), Color(0xFF005C4B), Color(0xFF25B08A), Color(0xFFF2F7F5), Color(0xFFDFF2EC), Color(0xFFD5F5DF)),
    Palette("وردي", Color(0xFFD63A7A), Color(0xFFA8235A), Color(0xFFFF7AA8), Color(0xFFFDF4F8), Color(0xFFFCE4EE), Color(0xFFFFDCE9)),
    Palette("برتقالي", Color(0xFFD9620F), Color(0xFFA84805), Color(0xFFFF9F43), Color(0xFFFDF7F1), Color(0xFFFCEBDD), Color(0xFFFFE3CB)),
    Palette("كحلي", Color(0xFF2F3A6B), Color(0xFF1D2547), Color(0xFF52639F), Color(0xFFF4F5F9), Color(0xFFE5E8F3), Color(0xFFDCE1F5)),
)

/** الثيم المختار. أي شاشة بتقرا الألوان بتتحدث لوحدها لما يتغير. */
var themeIndex by mutableIntStateOf(0)

val palette: Palette get() = Palettes[themeIndex.coerceIn(0, Palettes.lastIndex)]

val Violet: Color get() = palette.primary      // اللون الأساسي
val VioletDark: Color get() = palette.dark
val Lilac: Color get() = palette.soft
val Bg: Color get() = palette.bg
val BubbleMine: Color get() = palette.bubble

val Pink = Color(0xFFE8508A)
val Orange = Color(0xFFF08C2E)
val Teal = Color(0xFF12A58C)
val Sky = Color(0xFF2196D9)
val Sun = Color(0xFFFFD43B)
val Green = Color(0xFF22B573)
val Red = Color(0xFFE5394B)
val Ink = Color(0xFF1C1B2E)
val Soft = Color(0xFF737089)

val MemberColors: List<Long> = listOf(
    0xFF6C4DFF, 0xFFFF5C93, 0xFFFF9F43, 0xFF1DD3B0,
    0xFF3DB8FF, 0xFFFFB300, 0xFF2ED573, 0xFFB86BFF,
)

val HeaderBrush: Brush get() = Brush.linearGradient(listOf(palette.dark, palette.primary))
val TealBrush: Brush get() = Brush.linearGradient(listOf(palette.primary, palette.accent))
val SosBrush = Brush.linearGradient(listOf(Color(0xFFD62839), Color(0xFFF0525F)))
val OrangeBrush = Brush.linearGradient(listOf(Color(0xFFE07412), Color(0xFFF59A3C)))

@Composable
fun MyFamilyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Violet,
            onPrimary = Color.White,
            primaryContainer = Lilac,
            onPrimaryContainer = VioletDark,
            secondary = palette.accent,
            secondaryContainer = Lilac,
            onSecondaryContainer = VioletDark,
            tertiary = Teal,
            background = Bg,
            onBackground = Ink,
            surface = Color.White,
            onSurface = Ink,
            surfaceVariant = Lilac,
            onSurfaceVariant = Soft,
            error = Red,
        ),
        shapes = Shapes(
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(16.dp),
            large = RoundedCornerShape(22.dp),
        ),
        content = content,
    )
}
