package com.devira.predictor

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Alignment
import android.os.Bundle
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

private fun sideName(m: Match, side: String) = when (side) { "home" -> m.home; "away" -> m.away; else -> "مساوی" }

private fun isBasketball(s: String) = s.startsWith("nba") || s in listOf("basketball", "nbl", "wnba", "ncaa", "ncaaw")

private fun leagueInfo(m: Match): String {
    val gender = if (m.league.contains("Women", true)) "زنان" else "مردان"
    return when (m.sport) {
        "nba" -> "آمریکا/کانادا، مردان، NBA"
        "wnba" -> "آمریکا، زنان، WNBA"
        "nbl" -> "استرالیا، مردان، NBL"
        "ncaa" -> "آمریکا، مردان، دانشگاهی NCAA"
        "ncaaw" -> "آمریکا، زنان، دانشگاهی NCAA"
        "nhl" -> "آمریکا/کانادا، مردان، NHL"
        "nfl" -> "آمریکا، مردان، NFL"
        "mlb" -> "آمریکا/کانادا، مردان، MLB"
        "atp" -> "مردان، ATP، ${m.league}"
        "wta" -> "زنان، WTA، ${m.league}"
        "volleyball-men" -> "مردان، ${m.league}"
        "volleyball-women" -> "زنان، ${m.league}"
        else -> m.league
    }
}

private fun sportName(s: String) = when {
    isBasketball(s) -> "بسکتبال"
    s.startsWith("volleyball") -> "والیبال"
    s == "atp" || s == "wta" -> "تنیس"
    s == "soccer" -> "فوتبال"
    s == "nhl" -> "هاکی"
    s == "nfl" -> "فوتبال آمریکایی"
    s == "mlb" -> "بیسبال"
    s == "handball" -> "هندبال"
    s == "rugby" -> "راگبی"
    else -> s
}

private fun report(list: List<Match>) = list.joinToString("\n\n") { m ->
    val p = m.percent
    val result = if (p == null) "داده کافی نیست" else
        "\u2068${m.home}\u2069: $p%" + (m.draw?.let { "\nمساوی: $it%" } ?: "") + "\n\u2068${m.away}\u2069: ${100 - p - (m.draw ?: 0)}%"
    "${sportName(m.sport)}  ${localTime(m.date)}\n${leagueInfo(m)}\n${m.home} - ${m.away}\n$result"
}

private val sports = listOf("all" to "همه ورزش‌ها", "soccer" to "فوتبال", "nba" to "بسکتبال",
    "volleyball" to "والیبال", "tennis" to "تنیس", "nhl" to "هاکی", "nfl" to "فوتبال آمریکایی", "mlb" to "بیسبال",
    "handball" to "هندبال", "rugby" to "راگبی")

private fun inSport(m: Match, id: String) = when (id) {
    "all" -> true
    "tennis" -> m.sport == "atp" || m.sport == "wta"
    "nba" -> isBasketball(m.sport)
    else -> m.sport.startsWith(id)
}

private val nightBlue = darkColorScheme(
    primary = Color(0xFF8AB4FF), onPrimary = Color(0xFF06122B), background = Color(0xFF0A1128),
    surface = Color(0xFF0A1128), surfaceVariant = Color(0xFF17234A), surfaceContainer = Color(0xFF111B3A),
    surfaceContainerHigh = Color(0xFF17234A), surfaceContainerHighest = Color(0xFF17234A),
    secondaryContainer = Color(0xFF24366B), onBackground = Color(0xFFE6ECFF), onSurface = Color(0xFFE6ECFF))

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme = nightBlue) { App() } }
    }
}

@Composable
fun <T> Picker(title: String, options: List<Pair<T, String>>, value: T, onPick: (T) -> Unit) {
    var show by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { show = true }) { Text(options.first { it.first == value }.second + " ▾") }
    if (show) AlertDialog(
        onDismissRequest = { show = false },
        confirmButton = { TextButton(onClick = { show = false }) { Text("بستن") } },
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
fun App() {
    var page by remember { mutableIntStateOf(0) }
    var reload by remember { mutableIntStateOf(0) }
    var games by remember { mutableStateOf<List<Match>?>(null) }
    var past by remember { mutableStateOf(emptyList<Match>()) }
    var failed by remember { mutableStateOf(false) }
    var sport by remember { mutableStateOf("all") }
    var mixSport by remember { mutableStateOf("all") }
    var minimum by remember { mutableIntStateOf(65) }
    var days by remember { mutableIntStateOf(7) }
    var strongest by remember { mutableStateOf(false) }
    var view by remember { mutableIntStateOf(0) }
    var team by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var search by remember { mutableStateOf(false) }
    val prefs = LocalContext.current.getSharedPreferences("app", 0)
    var font by remember { mutableFloatStateOf(prefs.getFloat("font", 1f)) }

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
        confirmButton = { TextButton(onClick = { search = false }) { Text("تأیید") } },
        dismissButton = { TextButton(onClick = { query = ""; search = false }) { Text("پاک کردن") } },
        text = { OutlinedTextField(query, { query = it }, label = { Text("تیم یا بازیکن") }, singleLine = true) })

    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale * font)) {
    Scaffold(bottomBar = {
        NavigationBar {
            listOf("⚽" to "بازی", "🎯" to "میکس", "📊" to "سوابق").forEachIndexed { i, t ->
                NavigationBarItem(selected = page == i, onClick = { page = i; team = null },
                    icon = { Text(t.first) }, label = { Text(t.second) })
            }
        }
    }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Row(Modifier.padding(horizontal = 12.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (page == 1) {
                    Picker("حداقل احتمال", listOf(55, 60, 65, 70, 75, 80, 90).map { it to "$it%+" }, minimum) { minimum = it }
                    Picker("ورزش", sports, mixSport) { mixSport = it }
                    Picker("تاریخ", listOf(1 to "امروز", 2 to "تا فردا", 3 to "۳ روز", 7 to "یک هفته"), days) { days = it }
                } else {
                    Picker("ورزش", sports, sport) { sport = it; team = null }
                    if (page == 0) {
                        Picker("ترتیب", listOf(false to "زمان", true to "بیشترین احتمال"), strongest) { strongest = it }
                        OutlinedButton(onClick = { search = true }) { Text(if (query.isBlank()) "🔍" else "🔍 ●") }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (page == 0) team?.let { TextButton(onClick = { team = null }) { Text("✕ $it") } }
                Spacer(Modifier.weight(1f))
                Box {
                    var menu by remember { mutableStateOf(false) }
                    TextButton(onClick = { menu = true }) { Text("⋮ بیشتر") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("به‌روزرسانی") }, onClick = { menu = false; reload++ })
                        DropdownMenuItem(text = { Text("تغییر اندازه فونت") }, onClick = {
                            val sizes = listOf(1f, 1.15f, 1.3f, 1.5f)
                            font = sizes[(sizes.indexOf(font) + 1) % sizes.size]
                            prefs.edit().putFloat("font", font).apply()
                        })
                        if (page < 2) DropdownMenuItem(text = { Text("خروجی TXT") }, enabled = list.isNotEmpty(),
                            onClick = { menu = false; export = report(list); saveFile.launch("predictions.txt") })
                    }
                }
            }
            if (list.isNotEmpty()) Text(
                "${list.size} " + if (page == 1) "انتخاب میکس" else if (page == 2) "پیش‌بینی ثبت‌شده" else "بازی",
                Modifier.padding(horizontal = 16.dp))
            if (page == 2) TabRow(selectedTabIndex = view) {
                listOf("پیش‌بینی‌ها و نتایج", "بررسی عملکرد").forEachIndexed { i, t ->
                    Tab(selected = view == i, onClick = { view = i }, text = { Text(t) })
                }
            }
            when {
                page == 2 && view == 1 -> Performance(list)
                page < 2 && failed -> Text("دریافت اطلاعات ناموفق بود", Modifier.padding(16.dp))
                page < 2 && games == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                list.isEmpty() -> Text(if (page == 2) "هنوز سابقه‌ای ثبت نشده" else "بازی‌ای نیست", Modifier.padding(16.dp))
                else -> LazyColumn { items(list) { m -> MatchCard(m) { if (page == 0) team = it } } }
            }
        }
    }
    }
}

@Composable
fun Performance(list: List<Match>) {
    val ranges = listOf(0..49, 50..59, 60..69, 70..79, 80..89, 90..100)
    Column(Modifier.padding(16.dp)) {
        (ranges.map { r -> (if (r.first == 0) "زیر ۵۰٪" else "${r.first}% تا ${r.last}%") to list.filter { best(it) in r } } +
                ("🟢 سخت‌گیرانه" to list.filter { it.strong }) + ("مجموع" to list)).forEach { (label, group) ->
            val hit = group.count { pickOf(it) == it.result }
            val rate = if (group.isEmpty()) "—" else "${100 * hit / group.size}% درست"
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(label)
                Text("${group.size} بازی  •  $rate")
            }
            HorizontalDivider()
        }
    }
}

@Composable
fun MatchCard(m: Match, pick: (String) -> Unit) {
    val green = Color(0xFF4CD964)
    val accent = if (m.strong) green else MaterialTheme.colorScheme.primary
    val favourite = if (m.percent == null) "" else pickOf(m)
    val small = MaterialTheme.typography.labelMedium
    Card(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 3.dp)) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth()) {
                Text((if (m.strong) "🟢 " else "") + sportName(m.sport) + " • " + leagueInfo(m),
                    Modifier.weight(1f), style = small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(localTime(m.date), style = small)
            }
            // Three fixed cells (home, draw, away) keep Persian and English apart.
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                listOf(Triple("home", m.home, m.percent), Triple("draw", "مساوی", m.draw),
                    Triple("away", m.away, awayPercent(m))).forEach { (side, name, p) ->
                    if (side != "draw" || p != null) {
                        val chosen = side == favourite
                        Column(Modifier.weight(if (side == "draw") 0.5f else 1f)
                            .clickable(enabled = side != "draw") { pick(name) },
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis,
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
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp).height(3.dp),
                    color = accent)
            }
            if (m.result.isNotEmpty()) Text(
                (if (pickOf(m) == m.result) "✅ " else "❌ ") + "نتیجه: " +
                    (if (m.result == "draw") "مساوی" else "برد " + sideName(m, m.result)), style = small)
        }
    }
}
