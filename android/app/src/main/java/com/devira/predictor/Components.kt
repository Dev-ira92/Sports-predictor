package com.devira.predictor

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LongState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One shared clock (epoch ms, ticks every second). Only the leaf that reads .longValue recomposes. */
val LocalNow = staticCompositionLocalOf<LongState> { error("LocalNow not provided") }

private val tnum = TextStyle(fontFamily = AppFont, fontFeatureSettings = "tnum")

@Composable
fun GradientText(text: String, size: Int, modifier: Modifier = Modifier, weight: FontWeight = FontWeight.Bold,
                 brush: Brush = Ui.accentH, maxLines: Int = 1, align: TextAlign? = null) {
    BasicText(text, modifier, style = tnum.copy(brush = brush, fontSize = size.sp, fontWeight = weight, textAlign = align ?: TextAlign.Unspecified),
        maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

@Composable
fun Dim(text: String, modifier: Modifier = Modifier, size: Int = 12, maxLines: Int = 1) {
    Text(tr(text), modifier, color = Ui.TextDim, fontSize = size.sp, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

@Composable
fun ScreenTitle(text: String, modifier: Modifier = Modifier) {
    Text(tr(text), modifier.padding(horizontal = 20.dp, vertical = 14.dp), fontSize = 26.sp, fontWeight = FontWeight.Bold)
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(tr(text).uppercase(), modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 8.dp),
        color = Ui.TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
}

/** Raised neumorphic panel. */
@Composable
fun Panel(modifier: Modifier = Modifier, radius: Dp = 24.dp, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(radius)
    Box(modifier.neu(radius, 6.dp).clip(shape).background(Brush.verticalGradient(listOf(Ui.PanelHi, Ui.Panel)))) {
        content()
    }
}

@Composable
fun NeuIconButton(icon: ImageVector, desc: String, onClick: () -> Unit, modifier: Modifier = Modifier,
                  size: Dp = 44.dp, gradient: Boolean = false) {
    Box(modifier.size(size).neu(size / 2, 5.dp).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center) {
        Icon(icon, desc, Modifier.size(size * 0.48f).then(if (gradient) Modifier.gradientOverlay() else Modifier),
            tint = if (gradient) Color.White else Ui.Text)
    }
}

@Composable
fun NeuChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(50)
    Text(tr(text),
        modifier.clip(shape)
            .then(if (selected) Modifier.background(Ui.accentH, shape)
                  else Modifier.background(Ui.Panel, shape).border(1.dp, Color(0x1FFFFFFF), shape))
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
        color = if (selected) Color.White else Ui.TextDim, fontSize = 13.sp,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1)
}

@Composable
fun ChipRow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Row(modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { content() }
}

@Composable
fun GradientButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(50)
    Box(modifier.clip(shape).background(Ui.accentH, shape).clickable(onClick = onClick).padding(horizontal = 22.dp, vertical = 13.dp),
        contentAlignment = Alignment.Center) {
        Text(text, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
    }
}

@Composable
fun NeuSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val x by animateDpAsState(if (checked) 24.dp else 0.dp, label = "switch")
    Box(Modifier.width(56.dp).height(32.dp).clip(shape).background(Ui.Inset).border(1.dp, Ui.insetEdge, shape)
        .toggleable(value = checked, role = Role.Switch, onValueChange = onChange).padding(4.dp)) {
        Box(Modifier.offset(x = x).size(24.dp).clip(CircleShape)
            .background(if (checked) Ui.accent else SolidColor(Color(0xFFBDBDBD))))
    }
}

@Composable
fun SearchField(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier, autoFocus: Boolean = false) {
    val shape = RoundedCornerShape(18.dp)
    val focus = remember { FocusRequester() }
    Row(modifier.fillMaxWidth().clip(shape).background(Ui.Inset).border(1.dp, Ui.insetEdge, shape)
        .padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(value, onChange, Modifier.weight(1f).focusRequester(focus), singleLine = true,
            textStyle = TextStyle(color = Ui.Text, fontSize = 16.sp, fontFamily = AppFont),
            cursorBrush = SolidColor(Ui.Pink),
            decorationBox = { inner ->
                Box { if (value.isEmpty()) Text(hint, color = Ui.TextDim, fontSize = 16.sp); inner() }
            })
        if (value.isNotEmpty())
            Icon(Icons.Default.Close, "Clear", Modifier.size(20.dp).clickable { onChange("") }, tint = Ui.TextDim)
        else Icon(Icons.Default.Search, null, Modifier.size(22.dp).gradientOverlay(), tint = Color.White)
    }
    if (autoFocus) LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
}

@Composable
fun GradientBar(fraction: Float, brush: Brush, modifier: Modifier = Modifier, height: Dp = 8.dp) {
    Box(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(50)).background(Ui.Inset)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(50)).background(brush))
    }
}

/** Round gradient badge with a letter or an emoji (like the A/B/C avatars in the theme). */
@Composable
fun Badge(text: String, size: Dp = 40.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(Ui.accent), contentAlignment = Alignment.Center) {
        Text(text, color = Color.White, fontSize = (size.value * 0.42f).sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun EmptyState(text: String) {
    Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
        Text(tr(text), color = Ui.TextDim, textAlign = TextAlign.Center)
    }
}

// ---------------------------------------------------------------- navigation bar

private val navItems = listOf<Pair<String, ImageVector>>(
    "Home" to Icons.Default.Home, "Search" to Icons.Default.Search,
    "Teams" to Icons.Default.Person, "Settings" to Icons.Default.Settings)

@Composable
fun BottomBar(route: Int, onRoute: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp)
        .neu(30.dp, 6.dp).padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        navItems.forEachIndexed { n, (label, icon) ->
            val i = if (n == 0) 0 else n + 1
            val on = route == i
            Column(Modifier.clip(RoundedCornerShape(16.dp)).clickable { onRoute(i) }.padding(horizontal = 6.dp, vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(42.dp).clip(CircleShape).then(if (on) Modifier.background(Ui.accent) else Modifier),
                    contentAlignment = Alignment.Center) {
                    Icon(icon, label, Modifier.size(22.dp), tint = if (on) Color.White else Ui.TextDim)
                }
                Text(tr(label), fontSize = 10.sp, color = if (on) Ui.Text else Ui.TextDim,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
            }
        }
    }
}

// ---------------------------------------------------------------- Iran clock + countdown

@Composable
fun IranClock(s: AppSettings, modifier: Modifier = Modifier) {
    val now = LocalNow.current.longValue
    Panel(modifier.fillMaxWidth(), 26.dp) {
        Row(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                GradientText(Fmt.time(now, s.clock24, s.clockSeconds), 30)
                Dim(Fmt.zoneName(), size = 11)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(Fmt.fullDate(now, s.jalali), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, textAlign = TextAlign.End)
                Dim(if (s.jalali) L("Jalali calendar", "تقویم شمسی") else L("Gregorian calendar", "تقویم میلادی"), size = 11)
            }
        }
    }
}

@Composable
fun CountdownPill(startMs: Long, modifier: Modifier = Modifier) {
    val now = LocalNow.current.longValue
    val shape = RoundedCornerShape(50)
    val started = startMs <= now
    Row(modifier.clip(shape).background(Ui.Inset, shape).border(1.dp, if (started) SolidColor(Ui.Green) else Ui.accentH, shape)
        .padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("⏳ ", fontSize = 12.sp)
        if (started) Text(tr("Started"), color = Ui.Green, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        else GradientText(countdown(startMs, now), 13)
    }
}

// ---------------------------------------------------------------- match card

@Composable
fun MatchCard(m: Match, s: AppSettings, showOdds: Boolean, onTeam: (Match, String) -> Unit) {
    val likely = m.pick.isNotEmpty() && m.best >= s.minimum
    val shape = RoundedCornerShape(22.dp)
    val whenText = remember(m, s.jalali, s.clock24, s.betZone, Lang.fa) { matchTime(m, s.jalali, s.clock24) }
    val upcoming = m.result.isEmpty() && m.start != null
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
        .background(Brush.verticalGradient(listOf(Ui.PanelHi, Ui.Panel)), shape)
        .border(1.dp, Ui.hairline, shape).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Badge(categoryEmoji(m.category), 36.dp)
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(placeLabel(m.place), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Dim("${tr(m.sportLabel)} · ${Fmt.zoneName()} $whenText")
            }
            if (upcoming) CountdownPill(m.startMs)
        }
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.Top) {
            TeamCell(m, m.home, m.percent, "home", likely, Modifier.weight(1f), onTeam)
            if (m.draw != null) TeamCell(m, "Draw", m.draw, "draw", likely, Modifier.weight(0.55f), onTeam)
            TeamCell(m, m.away, m.awayPercent, "away", likely, Modifier.weight(1f), onTeam)
        }
        if (m.percent != null)
            GradientBar(m.percent / 100f, if (likely) SolidColor(Ui.Green) else Ui.accentH, Modifier.padding(top = 10.dp), 6.dp)
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (m.percent == null) Dim("Not enough data", Modifier.weight(1f))
            else if (showOdds && s.showOdds) Dim(L("Fair odds", "ضریب") + " ${m.odds}", Modifier.weight(1f))
            else Spacer(Modifier.weight(1f))
            if (m.result.isNotEmpty()) {
                val ok = m.pick == m.result
                Text((if (ok) L("✅ Correct", "✅ درست") else L("❌ Wrong", "❌ غلط")) + " · " +
                    (if (m.result == "draw") tr("Draw") else L("Winner: ", "برنده: ") + m.sideName(m.result)),
                    color = if (ok) Ui.Green else Ui.Red, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun TeamCell(m: Match, name: String, p: Int?, side: String, likely: Boolean, modifier: Modifier,
                     onTeam: (Match, String) -> Unit) {
    val chosen = side == m.pick
    Column(modifier.then(if (side == "draw") Modifier else Modifier.clickable { onTeam(m, name) }).padding(horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text(if (side == "draw") tr(name) else name, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            fontWeight = if (chosen) FontWeight.Bold else FontWeight.Normal,
            color = if (chosen) Ui.Text else Ui.TextDim)
        val label = p?.let { "$it%" } ?: "—"
        when {
            chosen && likely -> GradientText(label, 22, brush = SolidColor(Ui.Green))
            chosen -> GradientText(label, 22)
            else -> Text(label, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Ui.TextDim)
        }
    }
}

// ---------------------------------------------------------------- charts (performance)

@Composable
fun GaugeRing(fraction: Float, value: String, label: String, modifier: Modifier = Modifier, size: Dp = 150.dp) {
    val f by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(900), label = "ring")
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize().neu(size / 2, 8.dp))
        Canvas(Modifier.fillMaxSize().padding(10.dp)) {
            val w = 14.dp.toPx()
            val arcSize = Size(this.size.width - w, this.size.height - w)
            val tl = Offset(w / 2, w / 2)
            drawArc(Ui.Inset, 135f, 270f, false, tl, arcSize, style = Stroke(w, cap = StrokeCap.Round))
            if (f > 0.001f) rotate(135f) {
                drawArc(Brush.sweepGradient(0f to Ui.Blue, 0.75f to Ui.Pink, 1f to Ui.Pink),
                    0f, 270f * f, false, tl, arcSize, style = Stroke(w, cap = StrokeCap.Round))
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Dim(label, size = 12)
        }
    }
}

/** Vertical gradient bars, like the chart tile in the theme. values are 0..1, null = no data. */
@Composable
fun BarChart(labels: List<String>, values: List<Float?>, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(horizontal = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.Bottom) {
        labels.forEachIndexed { i, l ->
            val v = values[i]
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Dim(if (v == null) "—" else "${(v * 100).toInt()}%", size = 10)
                Spacer(Modifier.height(4.dp))
                Box(Modifier.height(110.dp).width(14.dp).clip(RoundedCornerShape(50)).background(Ui.Inset), contentAlignment = Alignment.BottomCenter) {
                    Box(Modifier.fillMaxWidth().fillMaxHeight((v ?: 0f).coerceIn(0.04f, 1f)).clip(RoundedCornerShape(50)).background(Ui.accent))
                }
                Spacer(Modifier.height(4.dp))
                Dim(l, size = 9)
            }
        }
    }
}

// ---------------------------------------------------------------- small helpers

fun Modifier.gradientBg(radius: Dp = 18.dp): Modifier =
    this.clip(RoundedCornerShape(radius)).background(Ui.accentH, RoundedCornerShape(radius))

fun Modifier.clickableNoRipple(onClick: () -> Unit): Modifier = composed {
    this.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
}
