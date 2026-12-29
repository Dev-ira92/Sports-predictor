package com.devira.predictor

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Alignment
import android.os.Bundle
import androidx.compose.foundation.verticalScroll
import android.content.Context
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private const val BASE = "https://raw.githubusercontent.com/Dev-ira92/Sports-predictor/main/docs/"

data class Match(val sport: String, val date: String, val home: String, val away: String,
                 val percent: Int?, val draw: Int?, val result: String, val league: String, val strong: Boolean) {
    val start by lazy { startsAt(date) }
}

private fun load(file: String, dir: java.io.File): List<Match> {
    val cache = java.io.File(dir, file)
    val text = runCatching {
        val c = URL(BASE + file).openConnection().apply { connectTimeout = 15000; readTimeout = 15000 }
        c.getInputStream().bufferedReader().use { it.readText() }.also { JSONArray(it); cache.writeText(it) }
    }.getOrElse { if (cache.exists()) cache.readText() else throw it }
    val a = JSONArray(text)
    return List(a.length()) { i ->
        val o = a.getJSONObject(i)
        Match(o.getString("sport"), o.getString("date"), o.getString("home"), o.getString("away"),
            if (o.isNull("home_percent")) null else o.getInt("home_percent"),
            if (o.isNull("draw_percent")) null else o.getInt("draw_percent"), o.optString("result"), o.optString("league"), o.optBoolean("strong"))
    }
}

private fun startsAt(s: String): Instant? = runCatching {
    LocalDateTime.parse(s.removeSuffix("Z").removeSuffix("+00:00")).toInstant(ZoneOffset.UTC)
}.getOrNull()

private val tehran = ZoneOffset.ofHoursMinutes(3, 30)

private fun fa(s: String) = s.map { if (it in '0'..'9') '۰' + (it - '0') else it }.joinToString("")

private fun localTime(s: String): String {
    val t = startsAt(s) ?: return s
    val f = android.icu.text.SimpleDateFormat("EEEE d MMMM، HH:mm", android.icu.util.ULocale("fa_IR@calendar=persian"))
    f.timeZone = android.icu.util.TimeZone.getTimeZone("GMT+03:30")
    return f.format(java.util.Date.from(t))
}

private fun countdown(start: Instant, now: Instant): String {
    val min = java.time.Duration.between(now, start).toMinutes()
    if (min < 1) return "کمتر از یک دقیقه"
    val parts = listOf(min / 1440 to "روز", min / 60 % 24 to "ساعت", min % 60 to "دقیقه")
    return fa(parts.filter { it.first > 0 }.joinToString(" و ") { "${it.first} ${it.second}" }) + " مانده"
}

private fun day(s: String): LocalDate? = startsAt(s)?.atZone(tehran)?.toLocalDate()

private fun awayPercent(m: Match) = m.percent?.let { 100 - it - (m.draw ?: 0) }

private fun best(m: Match) = maxOf(m.percent ?: 0, m.draw ?: 0, awayPercent(m) ?: 0)

private fun pickOf(m: Match) = when (best(m)) { m.percent -> "home"; awayPercent(m) -> "away"; else -> "draw" }

private fun sideName(m: Match, side: String) = when (side) { "home" -> m.home; "away" -> m.away; else -> "Draw" }

private fun isBasketball(s: String) = s.startsWith("nba") || s in listOf("basketball", "nbl", "wnba", "ncaa", "ncaaw")

private fun leagueInfo(m: Match): String {
    val gender = if (m.league.contains("Women", true)) "Women" else "Men"
    return when (m.sport) {
        "nba" -> "USA/Canada, Men, NBA"
        "wnba" -> "USA, Women, WNBA"
        "nbl" -> "Australia, Men, NBL"
        "ncaa" -> "USA, Men, College NCAA"
        "ncaaw" -> "USA, Women, College NCAA"
        "nhl" -> "USA/Canada, Men, NHL"
        "nfl" -> "USA, Men, NFL"
        "mlb" -> "USA/Canada, Men, MLB"
        "atp" -> "Men, ATP, ${m.league}"
        "wta" -> "Women, WTA, ${m.league}"
        "volleyball-men" -> "Men, ${m.league}"
        "volleyball-women" -> "Women, ${m.league}"
        else -> m.league
    }
}

private fun sportName(s: String) = when {
    isBasketball(s) -> "Basketball"
    s.startsWith("volleyball") -> "Volleyball"
    s == "atp" || s == "wta" -> "Tennis"
    s == "soccer" -> "Football"
    s == "nhl" || s == "hockey" -> "Hockey"
    s == "nfl" -> "American Football"
    s == "mlb" || s == "baseball" -> "Baseball"
    s == "handball" -> "Handball"
    s == "rugby" -> "Rugby"
    else -> s
}

private fun report(list: List<Match>) = list.joinToString("\n\n") { m ->
    val p = m.percent
    val result = if (p == null) "Not enough data" else
        "\u2068${m.home}\u2069: $p%" + (m.draw?.let { "\nDraw: $it%" } ?: "") + "\n\u2068${m.away}\u2069: ${100 - p - (m.draw ?: 0)}%"
    "${sportName(m.sport)}  ${localTime(m.date)}\n${leagueInfo(m)}\n${m.home} - ${m.away}\n$result"
}

private val sports = listOf("all" to "همه", "soccer" to "⚽ فوتبال", "nba" to "🏀 بسکتبال",
    "volleyball" to "🏐 والیبال", "tennis" to "🎾 تنیس", "nhl" to "🏒 هاکی", "nfl" to "🏈 فوتبال آمریکایی",
    "mlb" to "⚾ بیسبال", "handball" to "🤾 هندبال", "rugby" to "🏉 راگبی")

private fun inSport(m: Match, id: String) = when (id) {
    "all" -> true
    "tennis" -> m.sport == "atp" || m.sport == "wta"
    "nba" -> isBasketball(m.sport)
    "nhl" -> m.sport == "nhl" || m.sport == "hockey"
    "mlb" -> m.sport == "mlb" || m.sport == "baseball"
    else -> m.sport.startsWith(id)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val prefs = getSharedPreferences("app", Context.MODE_PRIVATE)
            var mode by remember { mutableIntStateOf(prefs.getInt("theme", 0)) }
            var font by remember { mutableFloatStateOf(prefs.getFloat("font", 1f)) }
            val dark = if (mode == 0) isSystemInDarkTheme() else mode == 2
            SideEffect {
                val clear = android.graphics.Color.TRANSPARENT
                val bar = if (dark) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, clear)
                enableEdgeToEdge(bar, bar)
            }
            val density = LocalDensity.current
            AppTheme(dark) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl,
                    LocalDensity provides Density(density.density, density.fontScale * font)) {
                    App(mode, { mode = it; prefs.edit().putInt("theme", it).apply() },
                        font, { font = it; prefs.edit().putFloat("font", it).apply() })
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choices(title: String, options: List<Pair<T, String>>, value: T, onPick: (T) -> Unit) {
    Text(title, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (v, label) -> FilterChip(v == value, { onPick(v) }, { Text(label) }) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun App(mode: Int, onMode: (Int) -> Unit, font: Float, onFont: (Float) -> Unit) {
    val context = LocalContext.current
    val prefs = context.getSharedPreferences("app", Context.MODE_PRIVATE)
    var minimum by remember { mutableIntStateOf(prefs.getInt("minimum", 70)) }
    var games by remember { mutableStateOf<List<Match>?>(null) }
    var past by remember { mutableStateOf(emptyList<Match>()) }
    var loading by remember { mutableStateOf(true) }
    var reload by remember { mutableIntStateOf(0) }
    var now by remember { mutableStateOf(Instant.now()) }
    var sport by remember { mutableStateOf("all") }
    var days by remember { mutableIntStateOf(7) }
    var byChance by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var view by remember { mutableIntStateOf(0) }
    var sheet by remember { mutableStateOf(false) }
    var export by remember { mutableStateOf("") }
    val pager = rememberPagerState { 3 }
    val scope = rememberCoroutineScope()
    val saveFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) context.contentResolver.openOutputStream(uri)?.use { it.write(export.toByteArray()) }
    }
    LaunchedEffect(reload) {
        loading = true
        withContext(Dispatchers.IO) {
            runCatching { load("data.json", context.filesDir) }.onSuccess { games = it }
            runCatching { load("history.json", context.filesDir) }.onSuccess { past = it }
        }
        loading = false
    }
    LaunchedEffect(Unit) { while (true) { delay(20_000); now = Instant.now() } }

    val upcoming = remember(games, sport, query, now) {
        games.orEmpty().filter { m -> m.start?.isAfter(now) == true && inSport(m, sport) &&
            (m.home.contains(query.trim(), true) || m.away.contains(query.trim(), true)) }.sortedBy { it.start }
    }
    val shown = remember(upcoming, byChance) { if (byChance) upcoming.sortedByDescending { best(it) } else upcoming }
    val mix = remember(upcoming, minimum, days, now) {
        val last = now.atZone(tehran).toLocalDate().plusDays(days - 1L)
        upcoming.filter { m -> best(m) >= minimum && day(m.date)?.let { it <= last } == true }
            .sortedByDescending { best(it) }
    }
    val history = remember(past, sport, query) {
        past.filter { inSport(it, sport) && (it.home.contains(query.trim(), true) || it.away.contains(query.trim(), true)) }.asReversed()
    }

    Scaffold(bottomBar = {
        NavigationBar(tonalElevation = 0.dp) {
            listOf("⚽" to "بازی‌ها", "🎯" to "ترکیبی", "📊" to "تاریخچه").forEachIndexed { i, t ->
                NavigationBarItem(selected = pager.targetPage == i,
                    onClick = { scope.launch { pager.animateScrollToPage(i) } },
                    icon = { Text(t.first) }, label = { Text(t.second) })
            }
        }
    }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("پیش‌بینی ورزشی", style = MaterialTheme.typography.titleLarge)
                    Text("زمان‌ها به وقت ایران", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { reload++ }, enabled = !loading) { Text("تازه‌سازی") }
                FilledTonalButton(onClick = { sheet = true }) { Text("فیلترها") }
            }
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                placeholder = { Text("جستجوی تیم یا بازیکن") }, singleLine = true, shape = CircleShape,
                trailingIcon = { if (query.isNotEmpty()) TextButton(onClick = { query = "" }) { Text("✕") } })
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                sports.forEach { (id, label) -> FilterChip(sport == id, { sport = id }, { Text(label) }, shape = CircleShape) }
            }
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            HorizontalPager(pager, Modifier.weight(1f), beyondViewportPageCount = 2) { page ->
                when (page) {
                    0 -> Matches(shown, now, minimum, if (games == null && !loading) "دریافت اطلاعات ناموفق بود. اینترنت را بررسی و تازه‌سازی کنید." else "بازی‌ای پیدا نشد") { query = it }
                    1 -> Matches(mix, now, minimum, "با این فیلترها پیشنهادی نیست. درصد یا بازه را تغییر دهید.") { query = it }
                    else -> Column {
                        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("نتایج", "عملکرد").forEachIndexed { i, t -> FilterChip(view == i, { view = i }, { Text(t) }) }
                        }
                        if (view == 0) Matches(history, now, minimum, "هنوز تاریخچه‌ای نیست") { query = it }
                        else Performance(history)
                    }
                }
            }
        }
    }
    if (sheet) ModalBottomSheet(onDismissRequest = { sheet = false }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Choices("حداقل احتمال", listOf(55, 60, 65, 70, 75, 80, 90).map { it to fa("$it%") }, minimum) {
                minimum = it; prefs.edit().putInt("minimum", it).apply() }
            Choices("بازهٔ ترکیبی", listOf(1 to "امروز", 2 to "تا فردا", 3 to "۳ روز", 7 to "یک هفته"), days) { days = it }
            Choices("ترتیب بازی‌ها", listOf(false to "زمان", true to "بیشترین احتمال"), byChance) { byChance = it }
            Choices("پوسته", listOf(0 to "خودکار", 1 to "روشن", 2 to "تیره"), mode, onMode)
            Choices("اندازهٔ متن", listOf(0.9f to "کوچک", 1f to "عادی", 1.15f to "بزرگ", 1.3f to "خیلی بزرگ"), font, onFont)
            val list = if (pager.currentPage == 1) mix else shown
            OutlinedButton(onClick = { export = report(list); saveFile.launch("predictions.txt") },
                enabled = list.isNotEmpty(), modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) { Text("خروجی متنی") }
        }
    }
}

@Composable
private fun Matches(list: List<Match>, now: Instant, minimum: Int, empty: String, pick: (String) -> Unit) {
    if (list.isEmpty()) Box(Modifier.fillMaxSize().padding(32.dp), Alignment.Center) { Text(empty, textAlign = TextAlign.Center) }
    else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(list) { MatchCard(it, now, minimum, pick) }
    }
}

@Composable
private fun MatchCard(m: Match, now: Instant, minimum: Int, pick: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val muted = colors.onSurfaceVariant
    val favourite = if (m.percent == null) "" else pickOf(m)
    val accent = if (favourite.isNotEmpty() && best(m) >= minimum)
        (if (colors.background.red < 0.5f) Color(0xFF6FCF97) else Color(0xFF1F7A4D)) else colors.primary
    Surface(shape = RoundedCornerShape(20.dp), color = colors.surface) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(sportName(m.sport).let { n -> sports.firstOrNull { inSport(m, it.first) && it.first != "all" }?.second ?: n } +
                "  |  " + leagueInfo(m), style = MaterialTheme.typography.labelMedium, color = muted,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            listOf(Triple("home", m.home, m.percent), Triple("draw", "مساوی", m.draw),
                Triple("away", m.away, awayPercent(m))).forEach { (side, name, p) ->
                if (side == "draw" && p == null) return@forEach
                val chosen = side == favourite
                Column(Modifier.clickable(enabled = side != "draw") { pick(name) }) {
                    Row {
                        Text(name, Modifier.weight(1f), style = if (side == "draw") MaterialTheme.typography.bodySmall
                            else MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = if (chosen) accent else colors.onSurface)
                        Text(p?.let { fa("$it%") } ?: "—", style = MaterialTheme.typography.titleMedium,
                            color = if (chosen) accent else muted)
                    }
                    Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(colors.surfaceVariant)) {
                        Box(Modifier.fillMaxWidth((p ?: 0) / 100f).fillMaxHeight()
                            .background(if (chosen) accent else muted.copy(alpha = 0.5f)))
                    }
                }
            }
            Text(localTime(m.date), style = MaterialTheme.typography.bodySmall, color = muted)
            val start = m.start
            val status = when {
                m.result.isNotEmpty() -> (if (pickOf(m) == m.result) "✅ " else "❌ ") +
                    (if (m.result == "draw") "نتیجه: مساوی" else "برنده: " + sideName(m, m.result))
                start != null && start.isAfter(now) -> "⏳ " + countdown(start, now)
                else -> null
            }
            status?.let { Surface(shape = CircleShape, color = colors.secondaryContainer) {
                Text(it, Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.labelLarge)
            } }
        }
    }
}

@Composable
private fun Performance(list: List<Match>) {
    val rows = listOf(0..64, 65..69, 70..74, 75..79, 80..84, 85..89, 90..100).map { r ->
        (if (r.first == 0) "زیر ۶۵٪" else fa("${r.first} تا ${r.last}%")) to list.filter { best(it) in r }
    } + ("مجموع" to list)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        (listOf(listOf("احتمال", "بازی", "درست", "دقت")) + rows.map { (label, g) ->
            val hit = g.count { pickOf(it) == it.result }
            listOf(label, fa("${g.size}"), fa("$hit"), if (g.isEmpty()) "—" else fa("${100 * hit / g.size}%"))
        }).forEach { cells ->
            Row(Modifier.padding(vertical = 10.dp)) {
                cells.forEachIndexed { i, t -> Text(t, Modifier.weight(if (i == 0) 1.6f else 1f)) }
            }
            HorizontalDivider()
        }
    }
}
