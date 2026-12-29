package com.devira.predictor

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.sp

private val Vazir = FontFamily(Font(R.font.vazir_regular), Font(R.font.vazir_bold, FontWeight.Bold))

/** Soft, low-glare palette and one type scale for the whole app. */
@Composable
fun AppTheme(dark: Boolean, content: @Composable () -> Unit) {
    val bg = if (dark) Color(0xFF12161D) else Color(0xFFEDF0F5)
    val card = if (dark) Color(0xFF1B212B) else Color(0xFFFAFBFD)
    val soft = if (dark) Color(0xFF283242) else Color(0xFFE0E8F4)
    val text = if (dark) Color(0xFFDDE3EC) else Color(0xFF222A36)
    val muted = if (dark) Color(0xFF94A0B2) else Color(0xFF5E6878)
    val colors = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = if (dark) Color(0xFF8FB4E8) else Color(0xFF356AAE),
        onPrimary = if (dark) Color(0xFF10233D) else Color.White,
        secondaryContainer = soft, onSecondaryContainer = text, surfaceVariant = soft,
        background = bg, surface = card, onBackground = text, onSurface = text,
        onSurfaceVariant = muted, outline = muted.copy(alpha = 0.45f),
        surfaceContainerLow = card, surfaceContainer = card, surfaceContainerHigh = card)
    fun style(size: Int, bold: Boolean = false) = TextStyle(fontFamily = Vazir, fontSize = size.sp,
        lineHeight = (size * 1.6f).sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
    MaterialTheme(colors, typography = Typography(
        titleLarge = style(20, true), titleMedium = style(16, true), bodyLarge = style(15),
        bodyMedium = style(14), bodySmall = style(12), labelLarge = style(13, true),
        labelMedium = style(12), labelSmall = style(11)), content = content)
}
