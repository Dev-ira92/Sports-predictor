package com.devira.predictor

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.URL
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private const val DATA_URL =
    "https://raw.githubusercontent.com/Dev-ira92/Sports-predictor/main/docs/data.json"

private fun startsAt(s: String): Instant? = runCatching {
    LocalDateTime.parse(s.removeSuffix("Z").removeSuffix("+00:00")).toInstant(ZoneOffset.UTC)
}.getOrNull()

private fun isOpen(m: Match) = startsAt(m.date)?.isAfter(Instant.now()) == true

private fun best(m: Match) = m.percent?.let { maxOf(it, 100 - it - (m.draw ?: 0)) } ?: 0

data class Match(val sport: String, val date: String, val home: String, val away: String, val percent: Int?, val draw: Int?)

private fun load(): List<Match> {
    val c = URL(DATA_URL).openConnection().apply { connectTimeout = 15000; readTimeout = 15000 }
    val a = JSONArray(c.getInputStream().bufferedReader().use { it.readText() })
    return List(a.length()) { i ->
        val o = a.getJSONObject(i)
        Match(o.getString("sport"), o.getString("date"), o.getString("home"), o.getString("away"),
            if (o.isNull("home_percent")) null else o.getInt("home_percent"),
            if (o.isNull("draw_percent")) null else o.getInt("draw_percent"))
    }
}

private fun localTime(s: String): String = runCatching {
    LocalDateTime.parse(s.removeSuffix("Z").removeSuffix("+00:00"))
        .atZone(ZoneOffset.UTC).withZoneSameInstant(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("MM/dd  HH:mm"))
}.getOrDefault(s)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme = darkColorScheme()) { App() } }
    }
}

private fun sportName(s: String) = when {
    s.startsWith("nba") -> "بسکتبال"
    s.startsWith("volleyball") -> "والیبال"
    s == "atp" || s == "wta" -> "تنیس"
    s == "soccer" -> "فوتبال"
    s == "nhl" -> "هاکی"
    s == "nfl" -> "فوتبال آمریکایی"
    s == "mlb" -> "بیسبال"
    else -> s
}

private fun report(list: List<Match>) = list.joinToString("\n\n") { m ->
    val p = m.percent
    val result = if (p == null) "داده کافی نیست" else
        "${m.home}: $p%" + (m.draw?.let { " | مساوی: $it%" } ?: "") + " | ${m.away}: ${100 - p - (m.draw ?: 0)}%"
    "${sportName(m.sport)}  ${localTime(m.date)}\n${m.home} - ${m.away}\n$result"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App() {
    val tabs = listOf("mix" to "میکس", "nba" to "بسکتبال", "volleyball" to "والیبال", "tennis" to "تنیس",
        "soccer" to "فوتبال", "nhl" to "هاکی", "nfl" to "فوتبال آمریکایی", "mlb" to "بیسبال")
    var tab by remember { mutableIntStateOf(0) }
    var reload by remember { mutableIntStateOf(0) }
    var matches by remember { mutableStateOf<List<Match>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var strongest by remember { mutableStateOf(false) }
    var team by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }

    val context = LocalContext.current
    var export by remember { mutableStateOf("") }
    val saveFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) context.contentResolver.openOutputStream(uri)?.use { it.write(export.toByteArray()) }
    }

    LaunchedEffect(reload) {
        matches = null
        failed = false
        try { matches = withContext(Dispatchers.IO) { load() } }
        catch (e: java.io.IOException) { failed = true }
        catch (e: org.json.JSONException) { failed = true }
    }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding()) {
            ScrollableTabRow(selectedTabIndex = tab) {
                tabs.forEachIndexed { i, t ->
                    Tab(selected = tab == i, onClick = { tab = i; team = null; query = "" }, text = { Text(t.second) })
                }
            }
            Row(Modifier.padding(horizontal = 12.dp)) {
                TextButton(onClick = { reload++ }) { Text("به‌روزرسانی") }
                FilterChip(selected = strongest, onClick = { strongest = !strongest }, label = { Text("بیشترین احتمال برد") })
            }
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                label = { Text("جست‌وجوی تیم یا بازیکن") }, singleLine = true)
            team?.let { t -> TextButton(onClick = { team = null }) { Text("✕  $t") } }
            val mix = tabs[tab].first == "mix"
            val list = if (mix) matches
                ?.filter { isOpen(it) && best(it) >= 65 }
                ?.sortedByDescending { best(it) }
            else matches?.filter {
                when (tabs[tab].first) {
                    "tennis" -> it.sport == "atp" || it.sport == "wta"
                    else -> it.sport.startsWith(tabs[tab].first)
                }
            }
            val shown = list
                ?.filter { m -> team.let { it == null || m.home == it || m.away == it } }
                ?.filter { it.home.contains(query.trim(), true) || it.away.contains(query.trim(), true) }
                ?.let { l -> if (strongest) l.filter { it.percent != null }.sortedByDescending { best(it) } else l }
            TextButton(
                onClick = { export = report(shown.orEmpty()); saveFile.launch("predictions.txt") },
                enabled = !shown.isNullOrEmpty()
            ) { Text("ذخیره خروجی TXT") }
            when {
                failed -> Text("دریافت اطلاعات ناموفق بود", Modifier.padding(16.dp))
                shown == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                shown.isEmpty() -> Text("فعلاً بازی‌ای نیست", Modifier.padding(16.dp))
                else -> {
                    Text("${shown.size} بازی", Modifier.padding(horizontal = 16.dp))
                    LazyColumn { items(shown) { m -> MatchCard(m) { team = it } } }
                }
            }
        }
    }
}

@Composable
fun MatchCard(m: Match, pick: (String) -> Unit) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Column(Modifier.padding(14.dp)) {
            Text(sportName(m.sport) + "  •  " + localTime(m.date), style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.height(6.dp))
            val away = m.percent?.let { 100 - it - (m.draw ?: 0) }
            Text((if ((m.percent ?: 0) >= 65) "🟢 " else "") + m.home + (m.percent?.let { "  •  $it%" } ?: ""),
                Modifier.fillMaxWidth().clickable { pick(m.home) }.padding(vertical = 4.dp))
            Text((if ((away ?: 0) >= 65) "🟢 " else "") + m.away + (away?.let { "  •  $it%" } ?: ""),
                Modifier.fillMaxWidth().clickable { pick(m.away) }.padding(vertical = 4.dp))
            m.draw?.let { Text("مساوی  •  $it%") }
            val p = m.percent
            if (p == null) Text("داده کافی نیست", style = MaterialTheme.typography.labelSmall)
            else LinearProgressIndicator(progress = { p / 100f }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        }
    }
}
