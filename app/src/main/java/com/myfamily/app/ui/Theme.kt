package com.myfamily.app.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val Violet = Color(0xFF6C4DFF)
val VioletDark = Color(0xFF4B32D6)
val Pink = Color(0xFFFF5C93)
val Orange = Color(0xFFFF9F43)
val Teal = Color(0xFF1DD3B0)
val Sky = Color(0xFF3DB8FF)
val Sun = Color(0xFFFFD43B)
val Green = Color(0xFF2ED573)
val Red = Color(0xFFFF4757)
val Bg = Color(0xFFF7F5FF)
val Ink = Color(0xFF241B4B)
val Soft = Color(0xFF8A84A8)
val Lilac = Color(0xFFEFEBFF)

val MemberColors: List<Long> = listOf(
    0xFF6C4DFF, 0xFFFF5C93, 0xFFFF9F43, 0xFF1DD3B0,
    0xFF3DB8FF, 0xFFFFB300, 0xFF2ED573, 0xFFB86BFF,
)

val HeaderBrush = Brush.linearGradient(listOf(Violet, Pink))
val TealBrush = Brush.linearGradient(listOf(Teal, Sky))
val SosBrush = Brush.linearGradient(listOf(Color(0xFFFF4757), Color(0xFFFF6B81)))
val OrangeBrush = Brush.linearGradient(listOf(Orange, Pink))

@Composable
fun MyFamilyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Violet,
            onPrimary = Color.White,
            primaryContainer = Color(0xFFE6E0FF),
            onPrimaryContainer = VioletDark,
            secondary = Pink,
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
            small = RoundedCornerShape(14.dp),
            medium = RoundedCornerShape(20.dp),
            large = RoundedCornerShape(28.dp),
        ),
        content = content,
    )
}
