package com.devira.predictor

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Styles from Uiverse.io: card and buttons by Smit-Prajapati, tabs by Pradeepsaranbishnoi.
val LocalDark = staticCompositionLocalOf { false }
private val Blue = Color(0xFF1089D3)
private val Cyan = Color(0xFF12B1D1)
private val Glow = Color(0xFF85BDD7)
val Gradient = Brush.linearGradient(listOf(Blue, Cyan))

@Composable
fun AppTheme(dark: Boolean, content: @Composable () -> Unit) {
    val page = if (dark) Color(0xFF0F1724) else Color(0xFFF4F7FB)
    val panel = if (dark) Color(0xFF1A2435) else Color.White
    val text = if (dark) Color(0xFFE6ECF5) else Color(0xFF111111)
    val colors = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = if (dark) Cyan else Blue, onPrimary = Color.White,
        background = page, surface = panel, onBackground = text, onSurface = text,
        onSurfaceVariant = Color(0xFF8A8F99),
        surfaceContainerLow = panel, surfaceContainer = panel,
        surfaceContainerHigh = panel, surfaceContainerHighest = panel)
    CompositionLocalProvider(LocalDark provides dark) {
        MaterialTheme(colorScheme = colors,
            shapes = Shapes(extraSmall = RoundedCornerShape(20.dp), extraLarge = RoundedCornerShape(40.dp)),
            content = content)
    }
}

@Composable
fun Modifier.pageBackground() = background(Brush.verticalGradient(
    if (LocalDark.current) listOf(Color(0xFF0F1724), Color(0xFF131D2E))
    else listOf(Color(0xFFF4F7FB), Color.White)))

/** White panel, thick light border, soft blue shadow. */
@Composable
fun Modifier.panel(radius: Int = 30, border: Int = 4): Modifier {
    val shape = RoundedCornerShape(radius.dp)
    return shadow(10.dp, shape, ambientColor = Glow, spotColor = Glow)
        .clip(shape).background(MaterialTheme.colorScheme.surface)
        .border(border.dp, if (LocalDark.current) Color(0xFF26344B) else Color.White, shape)
}

@Composable
fun GradientButton(label: String, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val size by animateFloatAsState(if (pressed) 0.95f else 1f, tween(200), label = "press")
    val shape = RoundedCornerShape(20.dp)
    Box(Modifier.scale(size).shadow(8.dp, shape, spotColor = Glow).clip(shape).background(Gradient)
        .clickable(source, null, onClick = onClick).padding(horizontal = 22.dp, vertical = 11.dp)) {
        Text(label, color = Color.White, fontWeight = FontWeight.Bold)
    }
}

/** Pill tab bar with a sliding highlight. */
@Composable
fun GliderTabs(labels: List<String>, selected: Int, modifier: Modifier = Modifier,
               badgeTab: Int = -1, badge: Int = 0, onSelect: (Int) -> Unit) {
    val dark = LocalDark.current
    val soft = if (dark) Color(0xFF26344B) else Color(0xFFE6EEF9)
    val active = if (dark) Color(0xFF7DB2FF) else Color(0xFF185EE0)
    BoxWithConstraints(modifier.fillMaxWidth().panel(99, 0).padding(8.dp)) {
        val width = maxWidth / labels.size
        val x by animateDpAsState(width * selected, tween(250), label = "glider")
        Box(Modifier.offset(x = x).width(width).height(40.dp).background(soft, CircleShape))
        Row {
            labels.forEachIndexed { i, label ->
                val color = if (i == selected) active else MaterialTheme.colorScheme.onSurface
                Row(Modifier.width(width).height(40.dp).clip(CircleShape).clickable { onSelect(i) },
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Text(label, color = color, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                    if (i == badgeTab && badge > 0) Box(Modifier.padding(start = 5.dp)
                        .background(if (i == selected) active else soft, CircleShape)
                        .padding(horizontal = 6.dp)) {
                        Text("$badge", fontSize = 10.sp,
                            color = if (i == selected) Color.White else color)
                    }
                }
            }
        }
    }
}
