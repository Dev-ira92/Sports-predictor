package com.devira.predictor

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import java.time.*
import java.time.format.DateTimeFormatter

private const val BASE = "https://raw.githubusercontent.com/Dev-ira92/Sports-predictor/main/docs/"

data class Match(val sport: String, val league: String, val date: String, val home: String, val away: String, val percent: Int?, val draw: Int?) {
    val away100 get() = percent?.let { 100 - it - (draw ?: 0) }
    val best get() = maxOf(percent ?: 0, away100 ?: 0)
    val start: Instant? get() = runCatching {
        LocalDateTime.parse(date.removeSuffix("Z").removeSuffix("+00:00")).toInstant(ZoneOffset.UTC)
    }.getOrNull()
}

private fun parse(text: String): List<Match> {
    val a = JSONArray(text)
    return List(a.length()) { i ->
        val o = a.getJSONObject(i)
        Match(o.getString("sport"), o.optString("league"), o.getString("date"), o.getString("home"), o.getString("away"),
            if (o.isNull("home_percent")) null else o.getInt("home_percent"),
            if (o.isNull("draw_percent")) null else o.getInt("draw_percent"))
    }
}

private fun download(file: String): String {
    val c = URL(BASE + file).openConnection().apply { connectTimeout = 15000; readTimeout = 15000 }
    return c.getInputStream().bufferedReader().use { it.readText() }
}

private val themes = listOf(
    "شب آبی" to darkColorScheme(primary = Color(0xFF4FC3F7), background = Color(0xFF0B1220), surface = Color(0xFF0B1220), surfaceVariant = Color(0xFF172338)),
    "زمین سبز" to darkColorScheme(primary = Color(0xFF69F0AE), background = Color(0xFF07160F), surface = Color(0xFF07160F), surfaceVariant = Color(0xFF12291D)),
    "طلایی" to darkColorScheme(primary = Color(0xFFFFCA28), background = Color(0xFF14110A), surface = Color(0xFF14110A), surfaceVariant = Color(0xFF282113)))

private val zones = listOf("" to "ساعت گوشی", "Asia/Tehran" to "ایران", "Asia/Kabul" to "افغانستان", "Asia/Dubai" to "امارات",
    "Europe/Istanbul" to "ترکیه", "Europe/London" to "انگلیس", "Europe/Berlin" to "آلمان", "America/New_York" to "نیویورک", "Asia/Tokyo" to "ژاپن")

private val sports = listOf("mix" to "⭐ میکس", "nba" to "🏀 بسکتبال", "soccer" to "⚽ فوتبال", "volleyball" to "🏐 والیبال",
    "tennis" to "🎾 تنیس", "nhl" to "🏒 هاکی", "nfl" to "🏈 فوتبال آمریکایی", "mlb" to "⚾ بیسبال", "set" to "⚙️ تنظیمات")

private fun group(s: String) = if (s == "atp" || s == "wta") "tennis" else s.substringBefore("-")
private fun sportName(s: String) = sports.firstOrNull { it.first == group(s) }?.second ?: s

private fun time(m: Match, zone: String): String = m.start?.atZone(if (zone.isEmpty()) ZoneId.systemDefault() else ZoneId.of(zone))
    ?.format(DateTimeFormatter.ofPattern("MM/dd  HH:mm")) ?: m.date

private fun report(list: List<Match>, zone: String) = list.joinToString("\n\n") { m ->
    val result = m.percent?.let { "${m.home}: $it%" + (m.draw?.let { d -> " | مساوی: $d%" } ?: "") + " | ${m.away}: ${m.away100}%" } ?: "داده کافی نیست"
    "${sportName(m.sport)}  ${m.league}  ${time(m, zone)}\n${m.home} - ${m.away}\n$result"
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { App() }
    }
}

@Composable
fun App() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("app", Context.MODE_PRIVATE) }
    var theme by remember { mutableIntStateOf(prefs.getInt("theme", 0)) }
    var zone by remember { mutableStateOf(prefs.getString("zone", "") ?: "") }
    var min by remember { mutableIntStateOf(prefs.getInt("min", 65)) }
    var tab by remember { mutableIntStateOf(0) }
    var force by remember { mutableIntStateOf(0) }
    var data by remember { mutableStateOf(prefs.getString("data", null)) }
    var stats by remember { mutableStateOf(prefs.getString("stats", "{}") ?: "{}") }
    var failed by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var range by remember { mutableIntStateOf(0) }
    var order by remember { mutableIntStateOf(0) }
    var league by remember { mutableStateOf("") }
    var export by remember { mutableStateOf("") }
    val saveFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) context.contentResolver.openOutputStream(uri)?.use { it.write(export.toByteArray()) }
    }

    // once a day: the server updates at 03:17 UTC, so a new "day" starts at 05:00 UTC
    LaunchedEffect(force) {
        val day = LocalDateTime.now(ZoneOffset.UTC).minusHours(5).toLocalDate().toString()
        if (force == 0 && data != null && prefs.getString("day", "") == day) return@LaunchedEffect
        failed = false
        try {
            val new = withContext(Dispatchers.IO) { download("data.json").also { parse(it) } }
            data = new
            val s = withContext(Dispatchers.IO) { runCatching { download("stats.json") }.getOrNull() }
            if (s != null) stats = s
            prefs.edit().putString("data", new).putString("stats", stats).putString("day", day).apply()
        } catch (e: java.io.IOException) { failed = true }
        catch (e: org.json.JSONException) { failed = true }
    }

    val matches = remember(data) { data?.let { runCatching { parse(it) }.getOrNull() } }
    val colors = themes[theme].second
    val key = sports[tab].first

    MaterialTheme(colorScheme = colors) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Surface(Modifier.fillMaxSize()) {
                Column(Modifier.safeDrawingPadding()) {
                    Row(Modifier.fillMaxWidth().padding(12.dp)
                        .background(Brush.horizontalGradient(listOf(colors.primary.copy(alpha = .35f), colors.surfaceVariant)), RoundedCornerShape(20.dp))
                        .padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("پیش‌بینی ورزشی", Modifier.weight(1f), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        TextButton(onClick = { force++ }) { Text("🔄 به‌روزرسانی") }
                    }
                    Chips(sports.map { it.second }, tab) { tab = it; query = ""; league = "" }
                    if (failed) Text("دریافت اطلاعات ناموفق بود", Modifier.padding(horizontal = 16.dp), color = colors.error)
                    if (key == "set") {
                        LazyColumn(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            item {
                                Text("🎨 تم")
                                Chips(themes.map { it.first }, theme) { theme = it; prefs.edit().putInt("theme", it).apply() }
                                Text("🕒 ساعت بازی‌ها به وقت")
                                Chips(zones.map { it.second }, zones.indexOfFirst { it.first == zone }) { zone = zones[it].first; prefs.edit().putString("zone", zone).apply() }
                                Text("⭐ حداقل درصد در میکس")
                                val levels = listOf(55, 60, 65, 70, 75, 80)
                                Chips(levels.map { "$it%" }, levels.indexOf(min)) { min = levels[it]; prefs.edit().putInt("min", min).apply() }
                                Text("📊 دقت پیش‌بینی‌ها", Modifier.padding(top = 12.dp), fontWeight = FontWeight.Bold)
                                val s = runCatching { JSONObject(stats) }.getOrDefault(JSONObject())
                                if (s.length() == 0) Text("هنوز بازیِ سنجیده‌شده‌ای نیست")
                                s.keys().forEach { k ->
                                    val c = s.getJSONArray(k)
                                    val name = when (k) { "all" -> "کل"; "strong" -> "بالای ۶۵٪"; else -> sportName(k) }
                                    Text("$name: ${c.getInt(0) * 100 / maxOf(1, c.getInt(1))}%  (${c.getInt(0)} از ${c.getInt(1)})")
                                }
                            }
                        }
                    } else {
                        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                            label = { Text("🔍 تیم، بازیکن یا لیگ") }, singleLine = true, shape = RoundedCornerShape(16.dp))
                        val q = query.trim()
                        val zoneId = if (zone.isEmpty()) ZoneId.systemDefault() else ZoneId.of(zone)
                        val today = LocalDate.now(zoneId)
                        fun day(m: Match) = m.start?.atZone(zoneId)?.toLocalDate()
                        val base = matches?.filter { m ->
                            val d = day(m)
                            (if (key == "mix") m.best >= min && m.start?.isAfter(Instant.now()) == true else group(m.sport) == key) &&
                                (range == 0 || d != null && when (range) {
                                    1 -> d == today
                                    2 -> d == today.plusDays(1)
                                    3 -> d >= today && d < today.plusDays(3)
                                    else -> d >= today && d < today.plusDays(7)
                                }) &&
                                (m.home.contains(q, true) || m.away.contains(q, true) || m.league.contains(q, true))
                        }
                        val leagues = base.orEmpty().map { it.league }.filter { it.isNotEmpty() }.distinct().sorted()
                        val chosen = if (league in leagues) league else ""
                        val filtered = base?.filter { chosen.isEmpty() || it.league == chosen }
                        val shown = when (order) {
                            0 -> filtered?.sortedByDescending { it.best }
                            1 -> filtered?.sortedBy { it.start }
                            else -> filtered?.sortedWith(compareBy<Match> { sportName(it.sport) }.thenBy { it.league }.thenBy { it.start })
                        }
                        fun header(m: Match) = when (order) {
                            1 -> day(m)?.toString() ?: ""
                            2 -> sportName(m.sport) + "  •  " + m.league
                            else -> ""
                        }
                        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${shown?.size ?: 0} بازی", Modifier.weight(1f))
                            TextButton(onClick = { export = report(shown.orEmpty(), zone); saveFile.launch("predictions.txt") },
                                enabled = !shown.isNullOrEmpty()) { Text("💾 خروجی TXT") }
                        }
                        if (shown == null && !failed) LinearProgressIndicator(Modifier.fillMaxWidth())
                        LazyColumn {
                            item {
                                Chips(listOf("همه تاریخ‌ها", "امروز", "فردا", "۳ روز", "هفته"), range) { range = it }
                                Chips(listOf("بیشترین درصد", "دسته‌بندی تاریخ", "دسته‌بندی لیگ"), order) { order = it }
                                Chips(listOf("همه لیگ‌ها") + leagues, leagues.indexOf(chosen) + 1) { league = if (it == 0) "" else leagues[it - 1] }
                            }
                            shown.orEmpty().groupBy { header(it) }.forEach { (title, list) ->
                                if (title.isNotEmpty()) item {
                                    Text("$title  (${list.size})", Modifier.padding(16.dp, 12.dp, 16.dp, 2.dp), fontWeight = FontWeight.Bold)
                                }
                                items(list) { MatchCard(it, zone) { name -> query = name } }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun Chips(labels: List<String>, selected: Int, pick: (Int) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(labels.size) { i -> FilterChip(selected = i == selected, onClick = { pick(i) }, label = { Text(labels[i]) }) }
    }
}

@Composable
fun MatchCard(m: Match, zone: String, pick: (String) -> Unit) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(14.dp)) {
            Text(sportName(m.sport) + "  •  " + m.league, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
            Text("🕒 " + time(m, zone), fontSize = 12.sp)
            Side(m.home, m.percent, pick)
            m.draw?.let { Text("مساوی  •  $it%", fontSize = 13.sp) }
            Side(m.away, m.away100, pick)
            if (m.percent == null) Text("داده کافی نیست", fontSize = 12.sp)
        }
    }
}

@Composable
fun Side(name: String, percent: Int?, pick: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().clickable { pick(name) }.padding(vertical = 6.dp)) {
        Row {
            Text(name, Modifier.weight(1f), fontWeight = if ((percent ?: 0) >= 65) FontWeight.Bold else FontWeight.Normal)
            percent?.let { Text("$it%", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) }
        }
        percent?.let { LinearProgressIndicator(progress = { it / 100f }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) }
    }
}
