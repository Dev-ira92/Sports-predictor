package com.devira.predictor

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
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
import kotlinx.coroutines.delay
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
                 val percent: Int?, val draw: Int?, val result: String, val league: String, val strong: Boolean,
                 val country: String = "", val competition: String = "",
                 val competitionType: String = "", val gender: String = "")

private fun load(file: String): List<Match> {
    val c = URL(BASE + file).openConnection().apply { connectTimeout = 15000; readTimeout = 15000 }
    val a = JSONArray(c.getInputStream().bufferedReader().use { it.readText() })
    return List(a.length()) { i ->
        val o = a.getJSONObject(i)
        Match(o.getString("sport"), o.getString("date"), o.getString("home"), o.getString("away"),
            if (o.isNull("home_percent")) null else o.getInt("home_percent"),
            if (o.isNull("draw_percent")) null else o.getInt("draw_percent"), o.optString("result"), o.optString("league"), o.optBoolean("strong"),
            o.optString("country"), o.optString("competition"),
            o.optString("competition_type"), o.optString("gender"))
    }
}

private fun startsAt(s: String): Instant? = runCatching {
    LocalDateTime.parse(s.removeSuffix("Z").removeSuffix("+00:00")).toInstant(ZoneOffset.UTC)
}.getOrNull()

private val tehran = ZoneOffset.ofHoursMinutes(3, 30)

// Iran time and the Persian (Jalali) calendar.
private fun localTime(s: String): String {
    val t = startsAt(s) ?: return s
    val f = android.icu.text.SimpleDateFormat("MM/dd  HH:mm", android.icu.util.ULocale("en_US@calendar=persian"))
    f.timeZone = android.icu.util.TimeZone.getTimeZone("GMT+03:30")
    return f.format(java.util.Date.from(t))
}

private fun countdown(start: Instant, now: Instant): String {
    val min = java.time.Duration.between(now, start).toMinutes()
    if (min < 1) return "Starts in less than a minute"
    val parts = listOf(min / 1440 to "d", min / 60 % 24 to "h", min % 60 to "m")
    return "Starts in " + parts.filter { it.first > 0 }.joinToString(" ") { "${it.first}${it.second}" }
}

private fun day(s: String): LocalDate? = startsAt(s)?.atZone(tehran)?.toLocalDate()

private fun isOpen(m: Match) = startsAt(m.date)?.isAfter(Instant.now()) == true

private fun awayPercent(m: Match) = m.percent?.let { 100 - it - (m.draw ?: 0) }

private fun best(m: Match) = maxOf(m.percent ?: 0, m.draw ?: 0, awayPercent(m) ?: 0)

private fun pickOf(m: Match) = when (best(m)) { m.percent -> "home"; awayPercent(m) -> "away"; else -> "draw" }

private fun sideName(m: Match, side: String) = when (side) { "home" -> m.home; "away" -> m.away; else -> "Draw" }

private fun isBasketball(s: String) = s.startsWith("nba") || s in listOf("basketball", "nbl", "wnba", "ncaa", "ncaaw")

// Country, gender and competition grouping are independent filters.
private fun countryOf(m: Match): String {
    if (m.country.isNotBlank()) return m.country
    val l = (m.competition + " " + m.league).lowercase()
    val known = listOf(
        "England" to listOf("english", "efl", "fa cup"),
        "Spain" to listOf("laliga", "la liga", "copa del rey"),
        "Italy" to listOf("italian", "coppa italia"),
        "Germany" to listOf("german", "dfb pokal"),
        "France" to listOf("french", "ligue 1", "ligue 2", "coupe de france"),
        "Netherlands" to listOf("eredivisie", "dutch"), "Portugal" to listOf("portuguese", "primeira liga"),
        "Turkey" to listOf("turkish", "super lig"), "Scotland" to listOf("scottish"),
        "Saudi Arabia" to listOf("saudi"), "South Korea" to listOf("korean"),
        "Japan" to listOf("j1 league", "japan"), "Australia" to listOf("a-league", "australia", "nbl"),
        "USA" to listOf("mls", "nfl", "nba", "wnba", "ncaa", "mlb"),
        "Canada" to listOf("canadian", "cfl"), "Brazil" to listOf("brazil", "brasileiro"),
        "Argentina" to listOf("argentina", "liga profesional"), "Belgium" to listOf("belgian"),
        "Greece" to listOf("greek", "super league greece"), "Russia" to listOf("russian"),
        "South Africa" to listOf("south african"), "India" to listOf("indian super league")
    )
    return known.firstOrNull { (_, keys) -> keys.any { l.contains(it) } }?.first ?:
        if (m.sport in listOf("atp", "wta")) "International" else "Unknown country"
}

private fun place(m: Match): String = "${countryOf(m)} · ${m.competition.ifBlank { m.league.ifBlank { "Unknown league" } }}"

private fun genderOf(m: Match): String {
    val s = m.sport.lowercase()
    val l = (m.league + " " + m.competition).lowercase()
    return when {
        m.gender.equals("Women", true) || s in listOf("ncaaw", "wnba", "wta") ||
            s.endsWith("-women") || listOf("women", "woman", "female", "ladies").any { l.contains(it) } -> "Women"
        m.gender.equals("Men", true) || s in listOf("ncaa", "nba", "nbl", "nfl", "nhl", "mlb", "atp") ||
            s.endsWith("-men") || listOf("men's", "mens", "men ").any { l.contains(it) } -> "Men"
        else -> "Open / Unspecified"
    }
}

private fun competitionGroup(m: Match): String {
    val s = m.sport.lowercase()
    val l = (m.league + " " + m.competition).lowercase()
    val declared = m.competitionType.trim()
    if (declared.isNotBlank() && declared != "Other / Unclassified") return declared
    return when {
        s in listOf("ncaa", "ncaaw") || l.contains("college") || l.contains("ncaa") -> "College"
        listOf("u17", "u18", "u19", "u20", "u21", "u23", "youth", "junior", "under-").any { l.contains(it) } -> "Youth"
        s in listOf("atp", "wta") -> "Individual tour"
        listOf("fifa", "world cup", "worldq", "nations league", "olympic", "qualifier", "qualifying", "copa america", "international friendly").any { l.contains(it) } -> "National / International"
        listOf("champions league", "europa league", "conference league").any { l.contains(it) } -> "Continental club"
        listOf("cup", "pokal", "copa", "coupe").any { l.contains(it) } -> "Domestic cup"
        listOf("premier", "serie", "bundesliga", "liga", "league", "championship", "nba", "nhl", "mlb", "nfl").any { l.contains(it) } -> "Domestic league"
        else -> "Other / Unclassified"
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

private val dayFormat = DateTimeFormatter.ofPattern("EEE d MMM", java.util.Locale.US)
private val utcFormat = DateTimeFormatter.ofPattern("d MMM HH:mm 'UTC'", java.util.Locale.US).withZone(ZoneOffset.UTC)

// Fair odds implied by the app's own percentage; not a bookmaker's price.
private fun odds(m: Match) = if (best(m) == 0) "—" else String.format(java.util.Locale.US, "%.2f", 100.0 / best(m))

private fun band(m: Match) = when (best(m)) {
    in 90..100 -> "Odds up to 1.11"
    in 80..89 -> "Odds 1.12 – 1.25"
    in 70..79 -> "Odds 1.26 – 1.43"
    else -> "Odds 1.44 and higher"
}

private fun writePdf(list: List<Match>, out: java.io.OutputStream) {
    val pdf = android.graphics.pdf.PdfDocument()
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    list.chunked(10).forEachIndexed { n, part ->
        val page = pdf.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(595, 842, n + 1).create())
        var y = 40f
        fun line(text: String, size: Float, bold: Boolean = false) {
            paint.textSize = size
            paint.isFakeBoldText = bold
            val fits = paint.breakText(text, true, 523f, null)
            page.canvas.drawText(text.take(fits), 36f, y, paint)
            y += size + 4f
        }
        line("Sports Predictor — page ${n + 1}", 14f, true)
        y += 6f
        part.forEach { m ->
            line("${m.home} - ${m.away}", 12f, true)
            line("${sportName(m.sport)} · ${place(m)}", 9f)
            line("${startsAt(m.date)?.let { utcFormat.format(it) } ?: m.date}  |  Iran ${localTime(m.date)}", 9f)
            line(if (m.percent == null) "Not enough data" else
                "Pick: ${sideName(m, pickOf(m))}  ${best(m)}%  (fair odds ${odds(m)})", 10f)
            y += 14f
        }
        pdf.finishPage(page)
    }
    pdf.writeTo(out)
    pdf.close()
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

private val nightBlue = darkColorScheme(
    primary = Color(0xFF8AB4FF), onPrimary = Color(0xFF06122B), background = Color(0xFF0A1128),
    surface = Color(0xFF0A1128), surfaceVariant = Color(0xFF17234A), surfaceContainer = Color(0xFF111B3A),
    surfaceContainerHigh = Color(0xFF17234A), surfaceContainerHighest = Color(0xFF17234A),
    secondaryContainer = Color(0xFF24366B), onBackground = Color(0xFFE6ECFF), onSurface = Color(0xFFE6ECFF))

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme = nightBlue) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { App() }
        } }
    }
}

@Composable
fun <T> Picker(title: String, options: List<Pair<T, String>>, value: T, onPick: (T) -> Unit) {
    var show by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { show = true }) { Text(options.first { it.first == value }.second + " ▾") }
    if (show) AlertDialog(
        onDismissRequest = { show = false },
        confirmButton = { TextButton(onClick = { show = false }) { Text("Close") } },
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

/** Multiple choice; an empty selection means everything. */
@Composable
private fun MultiPicker(title: String, options: List<Pair<String, String>>, chosen: Set<String>, onChange: (Set<String>) -> Unit) {
    var show by remember { mutableStateOf(false) }
    val label = when (chosen.size) {
        0 -> "All ${title.lowercase()}"
        1 -> options.firstOrNull { it.first == chosen.first() }?.second ?: chosen.first()
        else -> "$title (${chosen.size})"
    }
    OutlinedButton(onClick = { show = true }) { Text("$label ▾", maxLines = 1) }
    if (show) AlertDialog(
        onDismissRequest = { show = false },
        confirmButton = { TextButton(onClick = { show = false }) { Text("Done") } },
        dismissButton = { TextButton(onClick = { onChange(emptySet()) }) { Text("Clear") } },
        title = { Text(title) },
        text = {
            LazyColumn {
                items(options) { (id, name) ->
                    val on = id in chosen
                    val toggle = { onChange(if (on) chosen - id else chosen + id) }
                    Row(Modifier.fillMaxWidth().clickable(onClick = toggle), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(on, { toggle() })
                        Text(name)
                    }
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
    // One selection per tab: Games, Mix, History.
    var picked by remember { mutableStateOf(List(3) { emptySet<String>() }) }
    var leagues by remember { mutableStateOf(List(3) { emptySet<String>() }) }
    var countries by remember { mutableStateOf(List(3) { emptySet<String>() }) }
    var genders by remember { mutableStateOf(List(3) { emptySet<String>() }) }
    var competitionGroups by remember { mutableStateOf(List(3) { emptySet<String>() }) }
    var byOdds by remember { mutableStateOf(false) }
    var outcome by remember { mutableIntStateOf(0) }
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
    var export by remember { mutableStateOf(emptyList<Match>()) }
    val saveFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) context.contentResolver.openOutputStream(uri)?.use { writePdf(export, it) }
    }

    val open = games.orEmpty().filter { isOpen(it) }
    val source = when (page) { 0, 1 -> open; else -> past.asReversed() }
    val chosenSports = picked[page]
    val chosenLeagues = leagues[page]
    val inSports = source.filter { m -> chosenSports.isEmpty() || chosenSports.any { inSport(m, it) } }
    val chosenCountries = countries[page]
    val chosenGenders = genders[page]
    val chosenGroups = competitionGroups[page]
    val countryOptions = inSports.map { countryOf(it) }.distinct().sorted().map { it to it }
    val inCountries = inSports.filter { chosenCountries.isEmpty() || countryOf(it) in chosenCountries }
    val genderOptions = inCountries.map { genderOf(it) }.distinct().sorted().map { it to it }
    val inGenders = inCountries.filter { chosenGenders.isEmpty() || genderOf(it) in chosenGenders }
    val groupOptions = inGenders.map { competitionGroup(it) }.distinct().sorted().map { it to it }
    val inGroups = inGenders.filter { chosenGroups.isEmpty() || competitionGroup(it) in chosenGroups }
    val leagueOptions = inGroups.map { place(it) }.distinct().sorted().map { it to it }
    val filtered = inGroups.filter { chosenLeagues.isEmpty() || place(it) in chosenLeagues }
    val list = when (page) {
        0 -> filtered.filter { m -> (team == null || m.home == team || m.away == team) &&
                (m.home.contains(query.trim(), true) || m.away.contains(query.trim(), true)) }
            .sortedBy { startsAt(it.date) }
            .let { l -> if (strongest) l.sortedByDescending { best(it) } else l }
        1 -> {
            val last = LocalDate.now(tehran).plusDays(days - 1L)
            filtered.filter { m -> best(m) >= minimum && day(m.date)?.let { it <= last } == true }
                .let { l -> if (byOdds) l.sortedByDescending { best(it) } else l.sortedBy { startsAt(it.date) } }
        }
        else -> filtered.filter { outcome == 0 || view == 1 || (pickOf(it) == it.result) == (outcome == 1) }
            .sortedByDescending { startsAt(it.date) }
    }
    // Section headers: by odds or day in Mix, by day in History.
    val header: ((Match) -> String)? = when {
        page == 1 && byOdds -> ::band
        page > 0 -> { m -> day(m.date)?.format(dayFormat) ?: "Unknown date" }
        else -> null
    }

    if (search) AlertDialog(
        onDismissRequest = { search = false },
        confirmButton = { TextButton(onClick = { search = false }) { Text("OK") } },
        dismissButton = { TextButton(onClick = { query = ""; search = false }) { Text("Clear") } },
        text = { OutlinedTextField(query, { query = it }, label = { Text("Team or player") }, singleLine = true) })

    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale * font)) {
    Scaffold(bottomBar = {
        NavigationBar {
            listOf("⚽" to "Games", "🎯" to "Mix", "📊" to "History").forEachIndexed { i, t ->
                NavigationBarItem(selected = page == i, onClick = { page = i; team = null },
                    icon = { Text(t.first) }, label = { Text(t.second) })
            }
        }
    }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Row(Modifier.padding(horizontal = 12.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MultiPicker("Sports", sports.drop(1), chosenSports) { new ->
                    picked = picked.toMutableList().also { it[page] = new }
                    countries = countries.toMutableList().also { it[page] = emptySet() }
                    genders = genders.toMutableList().also { it[page] = emptySet() }
                    competitionGroups = competitionGroups.toMutableList().also { it[page] = emptySet() }
                    leagues = leagues.toMutableList().also { it[page] = emptySet() }
                    team = null
                }
                MultiPicker("Country", countryOptions, chosenCountries) { new ->
                    countries = countries.toMutableList().also { it[page] = new }
                    genders = genders.toMutableList().also { it[page] = emptySet() }
                    competitionGroups = competitionGroups.toMutableList().also { it[page] = emptySet() }
                    leagues = leagues.toMutableList().also { it[page] = emptySet() }
                }
                MultiPicker("Gender", genderOptions, chosenGenders) { new ->
                    genders = genders.toMutableList().also { it[page] = new }
                    competitionGroups = competitionGroups.toMutableList().also { it[page] = emptySet() }
                    leagues = leagues.toMutableList().also { it[page] = emptySet() }
                }
                MultiPicker("Competition", groupOptions, chosenGroups) { new ->
                    competitionGroups = competitionGroups.toMutableList().also { it[page] = new }
                    leagues = leagues.toMutableList().also { it[page] = emptySet() }
                }
                MultiPicker("Leagues", leagueOptions, chosenLeagues) { new ->
                    leagues = leagues.toMutableList().also { it[page] = new }
                }
                if (page < 2) Picker("Min chance", listOf(55, 60, 65, 70, 75, 80, 90).map { it to "$it%+" }, minimum) { minimum = it; prefs.edit().putInt("minimum", it).apply() }
                if (page == 0) {
                    Picker("Sort", listOf(false to "Time", true to "Highest chance"), strongest) { strongest = it }
                    OutlinedButton(onClick = { search = true }) { Text(if (query.isBlank()) "🔍" else "🔍 ●") }
                }
                if (page == 1) {
                    Picker("Date", listOf(1 to "Today", 2 to "Until tomorrow", 3 to "3 days", 7 to "1 week"), days) { days = it }
                    Picker("Group by", listOf(false to "By date", true to "By odds"), byOdds) { byOdds = it }
                }
                if (page == 2 && view == 0) Picker("Show", listOf(0 to "All results", 1 to "Correct", 2 to "Wrong"), outcome) { outcome = it }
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
                        DropdownMenuItem(text = { Text("Export PDF") }, enabled = list.isNotEmpty(),
                            onClick = { menu = false; export = list; saveFile.launch("predictions.pdf") })
                    }
                }
            }
            if (list.isNotEmpty()) Text(
                "${list.size} " + if (page == 1) "mix picks" else if (page == 2) "saved predictions" else "games",
                Modifier.padding(horizontal = 16.dp))
            if (page == 2) TabRow(selectedTabIndex = view) {
                listOf("Results", "Performance").forEachIndexed { i, t ->
                    Tab(selected = view == i, onClick = { view = i }, text = { Text(t) })
                }
            }
            when {
                page == 2 && view == 1 -> Performance(list)
                page < 2 && failed -> Text("Could not load data", Modifier.padding(16.dp))
                page < 2 && games == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                list.isEmpty() -> Text(if (page == 2) "No history yet" else "No games", Modifier.padding(16.dp))
                else -> LazyColumn {
                    var last = ""
                    list.forEach { m ->
                        val title = header?.invoke(m)
                        if (title != null && title != last) {
                            last = title
                            item { Text(title, Modifier.padding(16.dp, 10.dp, 16.dp, 4.dp),
                                style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
                        }
                        item { MatchCard(m, minimum, page == 1) { if (page == 0) team = it } }
                    }
                }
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
    Column(Modifier.padding(16.dp)) {
        line(listOf("Chance", "Games", "Correct", "Rate"), FontWeight.Bold)
        rows.forEach { (label, group) ->
            val hit = group.count { pickOf(it) == it.result }
            line(listOf(label, "${group.size}", "$hit",
                if (group.isEmpty()) "—" else "${100 * hit / group.size}%"), FontWeight.Normal)
        }
    }
}

@Composable
fun MatchCard(m: Match, minimum: Int, showOdds: Boolean, pick: (String) -> Unit) {
    val green = Color(0xFF4CD964)
    val favourite = if (m.percent == null) "" else pickOf(m)
    val likely = favourite.isNotEmpty() && best(m) >= minimum
    val accent = if (likely) green else MaterialTheme.colorScheme.primary
    val small = MaterialTheme.typography.labelMedium
    Card(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 3.dp)) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            val start = startsAt(m.date)
            Row(Modifier.fillMaxWidth()) {
                Text(sportName(m.sport) + " • " + place(m), Modifier.weight(1f).padding(end = 8.dp),
                    style = small, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(start?.let { utcFormat.format(it) } ?: m.date, style = small)
            }
            if (start != null) {
                val now by produceState(Instant.now()) { while (true) { delay(20_000); value = Instant.now() } }
                val left = if (m.result.isEmpty() && start.isAfter(now)) " • " + countdown(start, now) else ""
                Text("⏳ Iran " + localTime(m.date) + left, Modifier.padding(top = 4.dp),
                    style = small, color = MaterialTheme.colorScheme.primary)
            }
            if (showOdds) Text("Fair odds " + odds(m), style = small)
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
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp).height(3.dp),
                    color = accent)
            }
            if (m.result.isNotEmpty()) Text(
                (if (pickOf(m) == m.result) "✅ " else "❌ ") + "Result: " +
                    (if (m.result == "draw") "Draw" else "Winner: " + sideName(m, m.result)), style = small)
        }
    }
}
