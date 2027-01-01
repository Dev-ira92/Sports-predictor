package com.devira.predictor

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.asFrameworkPaint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Montserrat SemiBold is mapped to every weight, so text never gets a fake (synthetic) bold. */
private val Montserrat = FontFamily(
    Font(R.font.montserrat_semibold, FontWeight.Normal),
    Font(R.font.montserrat_semibold, FontWeight.Medium),
    Font(R.font.montserrat_semibold, FontWeight.SemiBold),
    Font(R.font.montserrat_semibold, FontWeight.Bold)
)
val AppFont: FontFamily = Montserrat

object Ui {
    val Bg = Color(0xFF262A31)
    val Panel = Color(0xFF2B2F37)
    val PanelHi = Color(0xFF313640)
    val Inset = Color(0xFF21242A)
    val ShadowDark = Color(0xFF1A1D22)
    val ShadowLight = Color(0xFF343944)
    val Text = Color(0xFFFFFFFF)
    val TextDim = Color(0xFF9AA1AF)
    val Pink = Color(0xFFD65BFF)
    val Violet = Color(0xFF8A5CF6)
    val Blue = Color(0xFF2F6BFF)
    val Green = Color(0xFF4CD964)
    val Red = Color(0xFFFF5C7A)
    val accent: Brush = Brush.verticalGradient(listOf(Pink, Violet, Blue))
    val accentH: Brush = Brush.horizontalGradient(listOf(Pink, Blue))
    val hairline: Brush = Brush.verticalGradient(listOf(Color(0x26FFFFFF), Color(0x08FFFFFF)))
    val insetEdge: Brush = Brush.verticalGradient(listOf(ShadowDark, ShadowLight))
}

/** Soft dark-mode neumorphic raised surface (light + dark shadow). Use on a few large elements only. */
fun Modifier.neu(radius: Dp = 20.dp, depth: Dp = 6.dp, fill: Color = Ui.Panel): Modifier = drawWithCache {
    val r = radius.toPx()
    val d = depth.toPx()
    val paint = Paint().also { it.color = fill; it.isAntiAlias = true }
    val fp = paint.asFrameworkPaint()
    onDrawBehind {
        drawIntoCanvas { canvas ->
            fp.setShadowLayer(d * 1.8f, d, d, Ui.ShadowDark.toArgb())
            canvas.drawRoundRect(0f, 0f, size.width, size.height, r, r, paint)
            fp.setShadowLayer(d * 1.8f, -d, -d, Ui.ShadowLight.toArgb())
            canvas.drawRoundRect(0f, 0f, size.width, size.height, r, r, paint)
        }
    }
}

/** Paints the content (icons) with the purple-blue gradient. */
fun Modifier.gradientOverlay(brush: Brush = Ui.accent): Modifier =
    graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
        .drawWithContent {
            drawContent()
            drawRect(brush, blendMode = BlendMode.SrcIn)
        }

private fun Typography.withFont(f: FontFamily) = copy(
    headlineMedium = headlineMedium.copy(fontFamily = f),
    headlineSmall = headlineSmall.copy(fontFamily = f),
    titleLarge = titleLarge.copy(fontFamily = f),
    titleMedium = titleMedium.copy(fontFamily = f),
    titleSmall = titleSmall.copy(fontFamily = f),
    bodyLarge = bodyLarge.copy(fontFamily = f),
    bodyMedium = bodyMedium.copy(fontFamily = f),
    bodySmall = bodySmall.copy(fontFamily = f),
    labelLarge = labelLarge.copy(fontFamily = f),
    labelMedium = labelMedium.copy(fontFamily = f),
    labelSmall = labelSmall.copy(fontFamily = f)
)

private val scheme = darkColorScheme(
    primary = Ui.Violet, onPrimary = Color.White,
    background = Ui.Bg, onBackground = Ui.Text,
    surface = Ui.Bg, onSurface = Ui.Text,
    surfaceVariant = Ui.Panel, onSurfaceVariant = Ui.TextDim,
    surfaceContainer = Ui.Panel, surfaceContainerHigh = Ui.PanelHi, surfaceContainerHighest = Ui.PanelHi,
    secondaryContainer = Ui.PanelHi, onSecondaryContainer = Ui.Text,
    outline = Ui.ShadowLight
)

@Composable
fun PredictorTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = Typography().withFont(AppFont), content = content)
}
