package com.devira.predictor

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Alignment
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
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
                 val percent: Int?, val draw: Int?, val result: String, val league: String, val strong: Boolean)

private fun load(file: String): List<Match> {
    val c = URL(BASE + file).openConnection().apply { connectTimeout = 15000; readTimeout = 15000 }
    val a = JSONArray(c.getInputStream().bufferedReader().use { it.readText() })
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

private fun localTime(s: String): String = startsAt(s)?.atZone(ZoneId.systemDefault())
    ?.format(DateTimeFormatter.ofPattern("MM/dd  HH:mm")) ?: s

private fun day(s: String): LocalDate? = startsAt(s)?.atZone(ZoneId.systemDefault())?.toLocalDate()

private fun isOpen(m: Match) = startsAt(m.date)?.isAfter(Instant.now()) == true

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

private val sports = listOf("all" to "All sports", "soccer" to "Football", "nba" to "Basketball",
    "volleyball" to "Volleyball", "tennis" to "Tennis", "nhl" to "Hockey", "nfl" to "American Football", "mlb" to "Baseball",
    "handball" to "Handball", "rugby" to "Rugby")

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
            val prefs = getSharedPreferences("app", 0)
            var mode by remember { mutableIntStateOf(prefs.getInt("look", 1)) } // auto, light, dark
            val dark = if (mode == 0) isSystemInDarkTheme() else mode == 2
            SideEffect {
                val bar = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                enableEdgeToEdge(bar, bar)
            }
            AppTheme(dark) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Box(Modifier.fillMaxSize().pageBackground()) {
                        App(mode) { mode = it; prefs.edit().putInt("look", it).apply() }
                    }
                }
            }
        }
    }
}

@Composable
fun <T> Picker(title: String, options: List<Pair<T, String>>, value: T, onPick: (T) -> Unit) {
    var show by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { show = true }, modifier = Modifier.panel(20, 0), border = null) { Text(options.first { it.first == value }.second + " ▾") }
    if (show) AlertDialog(
        onDismissRequest = { show = false },
        confirmButton = { GradientButton("Close") { show = false } },
        title = { Text(title) },
        text = {
            LazyColumn {
                items(options) { o ->
                    Text((if (o.first == value) "● " else "○ ") + o.second,
                        Modifier.fillMaxWidth().clickable { onPick(o.first); show = false }.padding(vertical = 12.dp))
                }
            }
        })
}

@Composable
fun App(mode: Int, onMode: (Int) -> Unit) {
    var page by remember { mutableIntStateOf(0) }
    var reload by remember { mutableIntStateOf(0) }
    var games by remember { mutableStateOf<List<Match>?>(null) }
    var past by remember { mutableStateOf(emptyList<Match>()) }
    var failed by remember { mutableStateOf(false) }
    var sport by remember { mutableStateOf("all") }
    var mixSport by remember { mutableStateOf("all") }
        var days by remember { mutableIntStateOf(7) }
    var strongest by remember { mutableStateOf(false) }
    var view by remember { mutableIntStateOf(0) }
    var team by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var search by remember { mutableStateOf(false) }
    val prefs = LocalContext.current.getSharedPreferences("app", 0)
    var font by remember { mutableFloatStateOf(prefs.getFloat("font", 1f)) }
    var minimum by remember { mutableIntStateOf(prefs.getInt("minimum", 70)) }

    LaunchedEffect(reload) {
        games = null
        failed = false
        withContext(Dispatchers.IO) {
            runCatching { load("data.json") }.onSuccess { games = it }.onFailure { failed = true }
            past = runCatching { load("history.json") }.getOrDefault(emptyList())
        }
    }

    val context = LocalContext.current
    var export by remember { mutableStateOf("") }
    val saveFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) context.contentResolver.openOutputStream(uri)?.use { it.write(export.toByteArray()) }
    }

    val open = games.orEmpty().filter { isOpen(it) }
    val list = when (page) {
        0 -> open.filter { m -> inSport(m, sport) && (team == null || m.home == team || m.away == team) &&
                (m.home.contains(query.trim(), true) || m.away.contains(query.trim(), true)) }
            .let { l -> if (strongest) l.sortedByDescending { best(it) } else l }
        1 -> {
            val last = LocalDate.now().plusDays(days - 1L)
            open.filter { m -> inSport(m, mixSport) && best(m) >= minimum && day(m.date)?.let { it <= last } == true }
                .sortedByDescending { best(it) }
        }
        else -> past.filter { inSport(it, sport) }.asReversed()
    }

    if (search) AlertDialog(
        onDismissRequest = { search = false },
        confirmButton = { GradientButton("OK") { search = false } },
        dismissButton = { TextButton(onClick = { query = ""; search = false }) { Text("Clear") } },
        text = { OutlinedTextField(query, { query = it }, label = { Text("Team or player") }, singleLine = true, shape = MaterialTheme.shapes.extraSmall,
            modifier = Modifier.panel(20, 0),
            colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = Color.Transparent, focusedBorderColor = Color(0xFF12B1D1))) })

    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale * font)) {
    Scaffold(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground, bottomBar = {
        val last = LocalDate.now().plusDays(days - 1L)
        val mixCount = open.count { m -> inSport(m, mixSport) && best(m) >= minimum && day(m.date)?.let { it <= last } == true }
        GliderTabs(listOf("⚽ Games", "🎯 Mix", "📊 History"), page,
            Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
            badgeTab = 1, badge = mixCount) { page = it; team = null }
    }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Text("Sports Predictor", Modifier.fillMaxWidth().padding(vertical = 10.dp), textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Black)
            Row(Modifier.padding(horizontal = 12.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (page == 1) {
                    Picker("Min chance", listOf(55, 60, 65, 70, 75, 80, 90).map { it to "$it%+" }, minimum) { minimum = it; prefs.edit().putInt("minimum", it).apply() }
                    Picker("Sport", sports, mixSport) { mixSport = it }
                    Picker("Date", listOf(1 to "Today", 2 to "Until tomorrow", 3 to "3 days", 7 to "1 week"), days) { days = it }
                } else {
                    Picker("Sport", sports, sport) { sport = it; team = null }
                    if (page == 0) {
                        Picker("Min chance", listOf(55, 60, 65, 70, 75, 80, 90).map { it to "$it%+" }, minimum) { minimum = it; prefs.edit().putInt("minimum", it).apply() }
                        Picker("Sort", listOf(false to "Time", true to "Highest chance"), strongest) { strongest = it }
                        GradientButton(if (query.isBlank()) "🔍" else "🔍 ●") { search = true }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (page == 0) team?.let { TextButton(onClick = { team = null }) { Text("✕ $it") } }
                Spacer(Modifier.weight(1f))
                Box {
                    var menu by remember { mutableStateOf(false) }
                    TextButton(onClick = { menu = true }) { Text("⋮ More") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Refresh") }, onClick = { menu = false; reload++ })
                        DropdownMenuItem(text = { Text("Font size") }, onClick = {
                            val sizes = listOf(1f, 1.15f, 1.3f, 1.5f)
                            font = sizes[(sizes.indexOf(font) + 1) % sizes.size]
                            prefs.edit().putFloat("font", font).apply()
                        })
                        DropdownMenuItem(text = { Text("Theme: " + listOf("Auto", "Light", "Dark")[mode]) },
                            onClick = { onMode((mode + 1) % 3) })
                        if (page < 2) DropdownMenuItem(text = { Text("Export TXT") }, enabled = list.isNotEmpty(),
                            onClick = { menu = false; export = report(list); saveFile.launch("predictions.txt") })
                    }
                }
            }
            if (list.isNotEmpty()) Text(
                "${list.size} " + if (page == 1) "mix picks" else if (page == 2) "saved predictions" else "games",
                Modifier.padding(horizontal = 16.dp))
            if (page == 2) GliderTabs(listOf("Results", "Performance"), view,
                Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) { view = it }
            when {
                page == 2 && view == 1 -> Performance(list)
                page < 2 && failed -> Text("Could not load data", Modifier.padding(16.dp))
                page < 2 && games == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                list.isEmpty() -> Text(if (page == 2) "No history yet" else "No games", Modifier.padding(16.dp))
                else -> LazyColumn { items(list) { m -> MatchCard(m, minimum) { if (page == 0) team = it } } }
            }
        }
    }
    }
}

@Composable
fun Performance(list: List<Match>) {
    val ranges = listOf(0..64, 65..69, 70..74, 75..79, 80..84, 85..89, 90..100)
    val rows = ranges.map { r -> (if (r.first == 0) "Under 65%" else "${r.first}-${r.last}%") to list.filter { best(it) in r } } +
        ("Total" to list)
    @Composable
    fun line(cells: List<String>, weight: FontWeight) {
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
            cells.forEachIndexed { i, text ->
                Text(text, Modifier.weight(if (i == 0) 1.6f else 1f), fontWeight = weight,
                    textAlign = if (i == 0) TextAlign.Start else TextAlign.End)
            }
        }
        HorizontalDivider()
    }
    Column(Modifier.padding(12.dp).fillMaxWidth().panel().padding(horizontal = 18.dp, vertical = 10.dp)) {
        line(listOf("Chance", "Games", "Correct", "Rate"), FontWeight.Bold)
        rows.forEach { (label, group) ->
            val hit = group.count { pickOf(it) == it.result }
            line(listOf(label, "${group.size}", "$hit",
                if (group.isEmpty()) "—" else "${100 * hit / group.size}%"), FontWeight.Normal)
        }
    }
}

@Composable
fun MatchCard(m: Match, minimum: Int, pick: (String) -> Unit) {
    val green = if (LocalDark.current) Color(0xFF2EB976) else Color(0xFF0D9A58)
    val favourite = if (m.percent == null) "" else pickOf(m)
    val likely = favourite.isNotEmpty() && best(m) >= minimum
    val accent = if (likely) green else MaterialTheme.colorScheme.primary
    val small = MaterialTheme.typography.labelMedium
    Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 7.dp).panel()) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
            Row(Modifier.fillMaxWidth()) {
                Text(sportName(m.sport) + " • " + leagueInfo(m),
                    Modifier.weight(1f), style = small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(localTime(m.date), style = small)
            }
            // Three fixed cells (home, draw, away) keep Persian and English apart.
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                listOf(Triple("home", m.home, m.percent), Triple("draw", "Draw", m.draw),
                    Triple("away", m.away, awayPercent(m))).forEach { (side, name, p) ->
                    if (side != "draw" || p != null) {
                        val chosen = side == favourite
                        Column(Modifier.weight(if (side == "draw") 0.5f else 1f)
                            .clickable(enabled = side != "draw") { pick(name) },
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = if (chosen && likely) green else Color.Unspecified,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (chosen) FontWeight.Bold else FontWeight.Normal)
                            Text(p?.let { "$it%" } ?: "—", style = MaterialTheme.typography.titleMedium,
                                color = if (chosen) accent else Color.Unspecified)
                        }
                    }
                }
            }
            m.percent?.let { p ->
                LinearProgressIndicator(progress = { p / 100f },
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(5.dp),
                    color = accent, trackColor = accent.copy(alpha = 0.15f))
            }
            if (m.result.isNotEmpty()) Text(
                (if (pickOf(m) == m.result) "✅ " else "❌ ") + "Result: " +
                    (if (m.result == "draw") "Draw" else "Winner: " + sideName(m, m.result)), style = small)
        }
    }
}
