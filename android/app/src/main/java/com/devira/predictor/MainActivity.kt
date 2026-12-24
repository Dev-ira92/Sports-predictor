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

data class Match(val sport: String, val league: String, val date: String, val home: String, val away: String,
                 val percent: Int?, val draw: Int?, val homeForm: Int?, val awayForm: Int?,
                 val homeFormGames: Int, val awayFormGames: Int,
                 val homeAvgScored: Double?, val homeAvgConceded: Double?,
                 val awayAvgScored: Double?, val awayAvgConceded: Double?,
                 val homeScoreGames: Int, val awayScoreGames: Int,
                 val expectedHomeFinalPoints: Double?, val expectedAwayFinalPoints: Double?,
                 val expectedFinalPointMargin: Double?) {
    val away100 get() = percent?.let { 100 - it - (draw ?: 0) }
    val best get() = maxOf(percent ?: 0, draw ?: 0, away100 ?: 0)
    val start: Instant? get() = runCatching { Instant.parse(date) }.getOrElse {
        runCatching { OffsetDateTime.parse(date).toInstant() }.getOrElse {
            runCatching { LocalDateTime.parse(date).toInstant(ZoneOffset.UTC) }.getOrNull()
        }
    }
}

private fun parse(text: String): List<Match> {
    val a = JSONArray(text)
    return List(a.length()) { i ->
        val o = a.getJSONObject(i)
        Match(o.getString("sport"), o.optString("league"), o.getString("date"), o.getString("home"), o.getString("away"),
            if (o.isNull("home_percent")) null else o.getInt("home_percent"),
            if (o.isNull("draw_percent")) null else o.getInt("draw_percent"),
            if (o.isNull("home_form")) null else o.getInt("home_form"),
            if (o.isNull("away_form")) null else o.getInt("away_form"),
            o.optInt("home_form_games", 0), o.optInt("away_form_games", 0),
            if (o.isNull("home_avg_scored")) null else o.getDouble("home_avg_scored"),
            if (o.isNull("home_avg_conceded")) null else o.getDouble("home_avg_conceded"),
            if (o.isNull("away_avg_scored")) null else o.getDouble("away_avg_scored"),
            if (o.isNull("away_avg_conceded")) null else o.getDouble("away_avg_conceded"),
            o.optInt("home_score_games", 0), o.optInt("away_score_games", 0),
            if (o.isNull("expected_home_final_points")) null else o.getDouble("expected_home_final_points"),
            if (o.isNull("expected_away_final_points")) null else o.getDouble("expected_away_final_points"),
            if (o.isNull("expected_final_point_margin")) null else o.getDouble("expected_final_point_margin"))
    }
}

private fun download(file: String): String {
    val c = URL(BASE + file).openConnection().apply { connectTimeout = 15000; readTimeout = 15000 }
    return c.getInputStream().bufferedReader().use { it.readText() }
}

private val themes = listOf(
    "استادیوم" to darkColorScheme(primary = Color(0xFFB8F36B), onPrimary = Color(0xFF17220A), secondary = Color(0xFF65D6C4), background = Color(0xFF080E18), onBackground = Color(0xFFEAF0F8), surface = Color(0xFF101A29), onSurface = Color(0xFFEAF0F8), surfaceVariant = Color(0xFF1A293B), onSurfaceVariant = Color(0xFFB3C0D0), outline = Color(0xFF34465D)),
    "شب آبی" to darkColorScheme(primary = Color(0xFF69C8FF), onPrimary = Color(0xFF062033), secondary = Color(0xFF9B9DFF), background = Color(0xFF09111E), onBackground = Color(0xFFEAF2FF), surface = Color(0xFF111D2D), onSurface = Color(0xFFEAF2FF), surfaceVariant = Color(0xFF1C2C42), onSurfaceVariant = Color(0xFFB8C7DA), outline = Color(0xFF344A66)),
    "زمردی" to darkColorScheme(primary = Color(0xFF65E0AD), onPrimary = Color(0xFF06271A), secondary = Color(0xFF9DDC8B), background = Color(0xFF07130F), onBackground = Color(0xFFE8F5EE), surface = Color(0xFF102019), onSurface = Color(0xFFE8F5EE), surfaceVariant = Color(0xFF1A3025), onSurfaceVariant = Color(0xFFB5CCBE), outline = Color(0xFF345344)),
    "طلایی" to darkColorScheme(primary = Color(0xFFFFD166), onPrimary = Color(0xFF2A1D00), secondary = Color(0xFFE7B85C), background = Color(0xFF100E0A), onBackground = Color(0xFFF6F0E4), surface = Color(0xFF1B1811), onSurface = Color(0xFFF6F0E4), surfaceVariant = Color(0xFF2C261A), onSurfaceVariant = Color(0xFFD0C3A7), outline = Color(0xFF51452D)))

private val zones = listOf("" to "ساعت گوشی", "Asia/Tehran" to "ایران", "Asia/Kabul" to "افغانستان", "Asia/Dubai" to "امارات",
    "Europe/Istanbul" to "ترکیه", "Europe/London" to "انگلیس", "Europe/Berlin" to "آلمان", "America/New_York" to "نیویورک", "Asia/Tokyo" to "ژاپن")

private val sports = listOf("mix" to "⭐ میکس", "nba" to "🏀 بسکتبال", "soccer" to "⚽ فوتبال", "volleyball" to "🏐 والیبال",
    "tennis" to "🎾 تنیس", "nhl" to "🏒 هاکی", "nfl" to "🏈 فوتبال آمریکایی", "mlb" to "⚾ بیسبال", "set" to "⚙️ تنظیمات")

private fun group(s: String) = when (s) {
    "atp", "wta" -> "tennis"
    "wnba", "nbl", "ncaa", "ncaaw" -> "nba"
    else -> s.substringBefore("-")
}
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
            Surface(Modifier.fillMaxSize(), color = colors.background) {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(colors.surfaceVariant.copy(alpha = .58f), colors.background, colors.background)))) {
                Column(Modifier.safeDrawingPadding()) {
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 10.dp)
                        .background(Brush.horizontalGradient(listOf(colors.primary.copy(alpha = .20f), colors.surface)), RoundedCornerShape(24.dp))
                        .padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("SPORTS PREDICTOR", color = colors.primary, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.8.sp)
                            Text("مرکز پیش‌بینی مسابقات", fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, color = colors.onSurface)
                            Text("تحلیل داده‌محور • همه رشته‌ها", fontSize = 11.sp, color = colors.onSurfaceVariant)
                        }
                        Surface(shape = RoundedCornerShape(14.dp), color = colors.primary.copy(alpha = .14f)) {
                            TextButton(onClick = { force++ }) { Text("⟳  تازه‌سازی", color = colors.primary, fontWeight = FontWeight.Bold) }
                        }
                    }
                    Chips(sports.map { it.second }, tab) { tab = it; query = ""; league = "" }
                    if (failed) Text("دریافت اطلاعات ناموفق بود", Modifier.padding(horizontal = 16.dp), color = colors.error)
                    if (key == "set") {
                        LazyColumn(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            item {
                                Text("ظاهر برنامه", fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
                                Text("🎨 انتخاب پوسته رنگی", color = colors.onSurfaceVariant, fontSize = 12.sp)
                                Chips(themes.map { it.first }, theme) { theme = it; prefs.edit().putInt("theme", it).apply() }
                                Text("🕒 منطقه زمانی مسابقات", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp))
                                Chips(zones.map { it.second }, zones.indexOfFirst { it.first == zone }) { zone = zones[it].first; prefs.edit().putString("zone", zone).apply() }
                                Text("⭐ حداقل احتمال در میکس", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp))
                                val levels = listOf(55, 60, 65, 70, 75, 80)
                                Chips(levels.map { "$it%" }, levels.indexOf(min)) { min = levels[it]; prefs.edit().putInt("min", min).apply() }
                                Text("📊 عملکرد و دقت پیش‌بینی‌ها", Modifier.padding(top = 18.dp, bottom = 8.dp), fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                                val s = runCatching { JSONObject(stats) }.getOrDefault(JSONObject())
                                if (s.length() == 0) Text("هنوز بازیِ سنجیده‌شده‌ای نیست")
                                s.keys().forEach { k ->
                                    val c = s.getJSONArray(k)
                                    val name = when (k) { "all" -> "کل"; "strong" -> "بالای ۶۵٪"; else -> if (k.startsWith("league:")) k.removePrefix("league:") else sportName(k) }
                                    val total = maxOf(1, c.getInt(1))
                                    val accuracy = c.getInt(0) * 100 / total
                                    val brier = if (c.length() > 2) String.format(java.util.Locale.US, "%.3f", c.getDouble(2) / total) else "—"
                                    val logLoss = if (c.length() > 3) String.format(java.util.Locale.US, "%.3f", c.getDouble(3) / total) else "—"
                                    Text("$name: $accuracy%  (${c.getInt(0)} از ${c.getInt(1)})  •  Brier: $brier  •  LogLoss: $logLoss")
                                    if (k == "all" && c.length() >= 25) {
                                        val bands = listOf("کمتر از ۴۰٪", "۴۰ تا ۵۰٪", "۵۰ تا ۶۰٪", "۶۰ تا ۷۰٪", "۷۰ تا ۸۰٪", "۸۰ تا ۹۰٪", "۹۰ تا ۱۰۰٪")
                                        Text("کالیبراسیون احتمال‌ها", Modifier.padding(top = 8.dp), fontWeight = FontWeight.Bold)
                                        bands.forEachIndexed { index, band ->
                                            val offset = 4 + index * 3
                                            val count = c.getInt(offset)
                                            if (count > 0) {
                                                val confidence = c.getDouble(offset + 1) * 100 / count
                                                val hitRate = c.getDouble(offset + 2) * 100 / count
                                                Text("$band: اعتماد میانگین ${String.format(java.util.Locale.US, "%.1f", confidence)}٪ • موفقیت ${String.format(java.util.Locale.US, "%.1f", hitRate)}٪ • $count بازی", fontSize = 12.sp)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                            label = { Text("جست‌وجوی تیم، بازیکن یا لیگ") }, leadingIcon = { Text("⌕", fontSize = 22.sp, color = colors.primary) },
                            singleLine = true, shape = RoundedCornerShape(18.dp),
                            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = colors.primary,
                                unfocusedBorderColor = colors.outline, focusedLabelColor = colors.primary,
                                cursorColor = colors.primary, focusedContainerColor = colors.surface.copy(alpha = .75f),
                                unfocusedContainerColor = colors.surface.copy(alpha = .55f)))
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
                        Row(Modifier.padding(horizontal = 18.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("مسابقات پیش‌رو", Modifier.weight(1f), fontWeight = FontWeight.Bold, color = colors.onSurface)
                            Surface(shape = RoundedCornerShape(50), color = colors.primary.copy(alpha = .14f)) {
                                Text("${shown?.size ?: 0} بازی", Modifier.padding(horizontal = 10.dp, vertical = 5.dp), color = colors.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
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
}

@Composable
fun Chips(labels: List<String>, selected: Int, pick: (Int) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(labels.size) { i ->
            FilterChip(selected = i == selected, onClick = { pick(i) },
                label = { Text(labels[i], fontWeight = if (i == selected) FontWeight.Bold else FontWeight.Medium) },
                shape = RoundedCornerShape(14.dp),
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary, containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .72f),
                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant))
        }
    }
}

@Composable
fun MatchCard(m: Match, zone: String, pick: (String) -> Unit) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 7.dp), shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = .96f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.primary.copy(alpha = .13f)) {
                    Text(sportName(m.sport), modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), color = MaterialTheme.colorScheme.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(8.dp))
                Text(m.league, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, maxLines = 1)
                Text("◷ " + time(m, zone), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
            }
            Spacer(Modifier.height(14.dp))
            Text("احتمال نتیجه", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(3.dp))
            Side(m.home, m.percent, pick)
            m.draw?.let { Text("مساوی  •  $it%", fontSize = 12.sp, color = MaterialTheme.colorScheme.secondary, modifier = Modifier.padding(vertical = 2.dp)) }
            Side(m.away, m.away100, pick)
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = .35f), modifier = Modifier.padding(vertical = 8.dp))
            if (m.homeForm != null || m.awayForm != null) {
                Text("فرم اخیر: ${m.home} ${m.homeForm?.let { "$it/100" } ?: "—"} (${m.homeFormGames})  |  ${m.away} ${m.awayForm?.let { "$it/100" } ?: "—"} (${m.awayFormGames})",
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.secondary)
            }
            if (m.homeAvgScored != null || m.awayAvgScored != null) {
                Text("میانگین امتیاز/گل زده و خورده: ${m.home} ${m.homeAvgScored?.toString() ?: "—"}/${m.homeAvgConceded?.toString() ?: "—"} (${m.homeScoreGames})  |  ${m.away} ${m.awayAvgScored?.toString() ?: "—"}/${m.awayAvgConceded?.toString() ?: "—"} (${m.awayScoreGames})",
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.secondary)
            }
            if (m.expectedHomeFinalPoints != null && m.expectedAwayFinalPoints != null) {
                Text("امتیاز نهایی مورد انتظار (NFL): ${m.home} ${m.expectedHomeFinalPoints}  |  ${m.away} ${m.expectedAwayFinalPoints}  •  اختلاف ${m.expectedFinalPointMargin}",
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
            }
            if (m.percent == null) Text("داده کافی نیست", fontSize = 12.sp)
        }
    }
}

@Composable
fun Side(name: String, percent: Int?, pick: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().clickable { pick(name) }.padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(name, Modifier.weight(1f), fontWeight = if ((percent ?: 0) >= 65) FontWeight.Bold else FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp)
            percent?.let { Text("$it٪", fontWeight = FontWeight.ExtraBold, color = if (it >= 65) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp) }
        }
        percent?.let {
            Spacer(Modifier.height(5.dp))
            LinearProgressIndicator(progress = { it / 100f }, modifier = Modifier.fillMaxWidth().height(7.dp), color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant)
        }
    }
}
