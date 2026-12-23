package com.devira.predictor

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private const val DATA_URL =
    "https://raw.githubusercontent.com/Dev-ira92/Sports-predictor/main/docs/data.json"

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

@Composable
fun App() {
    val tabs = listOf("nba" to "بسکتبال", "volleyball" to "والیبال", "tennis" to "تنیس",
        "soccer" to "فوتبال", "nhl" to "هاکی", "nfl" to "فوتبال آمریکایی", "mlb" to "بیسبال")
    var tab by remember { mutableIntStateOf(0) }
    var reload by remember { mutableIntStateOf(0) }
    var matches by remember { mutableStateOf<List<Match>?>(null) }
    var failed by remember { mutableStateOf(false) }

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
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t.second) })
                }
            }
            TextButton(onClick = { reload++ }) { Text("به‌روزرسانی") }
            val list = matches?.filter {
                when (tabs[tab].first) {
                    "tennis" -> it.sport == "atp" || it.sport == "wta"
                    else -> it.sport.startsWith(tabs[tab].first)
                }
            }
            when {
                failed -> Text("دریافت اطلاعات ناموفق بود", Modifier.padding(16.dp))
                list == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                list.isEmpty() -> Text("فعلاً بازی‌ای نیست", Modifier.padding(16.dp))
                else -> LazyColumn { items(list) { MatchCard(it) } }
            }
        }
    }
}

@Composable
fun MatchCard(m: Match) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Column(Modifier.padding(14.dp)) {
            Text(localTime(m.date), style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.height(6.dp))
            Text(m.home + (m.percent?.let { "  •  $it%" } ?: ""))
            Text(m.away + (m.percent?.let { "  •  ${100 - it - (m.draw ?: 0)}%" } ?: ""))
            m.draw?.let { Text("مساوی  •  $it%") }
            val p = m.percent
            if (p == null) Text("داده کافی نیست", style = MaterialTheme.typography.labelSmall)
            else LinearProgressIndicator(progress = { p / 100f }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        }
    }
}
