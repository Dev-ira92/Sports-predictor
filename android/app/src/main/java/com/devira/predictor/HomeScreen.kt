package com.devira.predictor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private sealed interface Item { val key: String }
private class Header(val title: String, index: Int) : Item { override val key = "h$index" }
private class Card(val m: Match) : Item { override val key = m.id }

private fun rows(list: List<Match>, title: ((Match) -> String)?): List<Item> {
    val out = ArrayList<Item>(list.size + 16)
    var last = ""
    list.forEach { m ->
        if (title != null) {
            val t = title(m)
            if (t != last) { last = t; out.add(Header(t, out.size)) }
        }
        out.add(Card(m))
    }
    return out
}

@Composable
fun HomeScreen(
    open: List<Match>, past: List<Match>, filters: Filters, s: AppSettings,
    today: Long, tab: Int, onTab: (Int) -> Unit,
    onTeam: (Match, String) -> Unit, onClearFilters: () -> Unit,
    onRefresh: () -> Unit, onExport: (List<Match>) -> Unit
) {
    var strongest by rememberSaveable { mutableStateOf(false) }
    var byOdds by rememberSaveable { mutableStateOf(false) }
    var outcome by rememberSaveable { mutableIntStateOf(0) }
    var perf by rememberSaveable { mutableStateOf(false) }

    val list = remember(open, past, filters, tab, strongest, byOdds, outcome, s.minimum, s.mixDays, today) {
        when (tab) {
            0 -> filters.apply(open).sortedBy { it.startMs }.let { l -> if (strongest) l.sortedByDescending { it.best } else l }
            1 -> filters.apply(open).filter { it.best >= s.minimum && it.startMs != Long.MAX_VALUE &&
                tehranDay(it.startMs) <= today + s.mixDays - 1 }
                .let { l -> if (byOdds) l.sortedByDescending { it.best } else l.sortedBy { it.startMs } }
            else -> filters.apply(past).filter { outcome == 0 || (it.pick == it.result) == (outcome == 1) }
        }
    }
    val rowItems = remember(list, tab, byOdds, strongest, s.jalali, today) {
        val title: ((Match) -> String)? = when {
            tab == 0 && strongest -> null
            tab == 1 && byOdds -> ::band
            else -> { m -> dayHeader(m.startMs, s.jalali, today) }
        }
        rows(list, title)
    }

    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Sports Predictor", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Dim(if (Repo.offline) "Offline · showing saved data" else "${list.size} " +
                    when (tab) { 1 -> "mix picks"; 2 -> "saved predictions"; else -> "games" })
            }
            NeuIconButton(Icons.Default.Refresh, "Refresh", onRefresh, size = 42.dp)
            Spacer(Modifier.width(10.dp))
            NeuIconButton(Icons.Default.Share, "Export PDF", { if (list.isNotEmpty()) onExport(list) }, size = 42.dp)
        }
        IranClock(s, Modifier.padding(horizontal = 16.dp))

        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp).fillMaxWidth().neu(22.dp, 5.dp).padding(5.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("Games", "Mix", "History").forEachIndexed { i, t ->
                val on = tab == i
                Text(t, Modifier.weight(1f).then(if (on) Modifier.gradientBg() else Modifier).clickableNoRipple { onTab(i) }.padding(vertical = 10.dp),
                    color = if (on) androidx.compose.ui.graphics.Color.White else Ui.TextDim,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, fontSize = 14.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }

        if (filters.active) ChipRow {
            NeuChip("✕ Clear ${filters.count} filter" + if (filters.count > 1) "s" else "", true, onClearFilters)
        }
        when (tab) {
            0 -> ChipRow {
                NeuChip("By time", !strongest, { strongest = false })
                NeuChip("Highest chance", strongest, { strongest = true })
            }
            1 -> ChipRow {
                listOf(1 to "Today", 2 to "Until tomorrow", 3 to "3 days", 7 to "1 week").forEach { (d, l) ->
                    NeuChip(l, s.mixDays == d, { s.mixDays = d })
                }
                NeuChip("Group by odds", byOdds, { byOdds = !byOdds })
            }
            else -> ChipRow {
                NeuChip("Results", !perf, { perf = false })
                NeuChip("Performance", perf, { perf = true })
                if (!perf) {
                    NeuChip("All", outcome == 0, { outcome = 0 })
                    NeuChip("Correct", outcome == 1, { outcome = 1 })
                    NeuChip("Wrong", outcome == 2, { outcome = 2 })
                }
            }
        }

        if (Repo.loading && Repo.games == null)
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp), color = Ui.Violet, trackColor = Ui.Inset)
        when {
            tab == 2 && perf -> PerformanceView(list)
            tab < 2 && Repo.failed -> EmptyState("Could not load data.\nCheck your connection and tap refresh.")
            tab < 2 && Repo.games == null -> {}
            list.isEmpty() -> EmptyState(if (tab == 2) "No history yet" else "No games match your filters and league settings")
            else -> LazyColumn(Modifier.fillMaxWidth()) {
                items(rowItems, key = { it.key }) { item ->
                    when (item) {
                        is Header -> Text(item.title, Modifier.padding(start = 22.dp, end = 16.dp, top = 14.dp, bottom = 2.dp),
                            color = Ui.Pink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        is Card -> MatchCard(item.m, s, tab == 1, onTeam)
                    }
                }
                item { Spacer(Modifier.padding(bottom = 12.dp)) }
            }
        }
    }
}

@Composable
fun PerformanceView(list: List<Match>) {
    val scored = list.filter { it.pick.isNotEmpty() && it.result.isNotEmpty() }
    val ranges = listOf(0..64, 65..69, 70..74, 75..79, 80..84, 85..89, 90..100)
    val groups = ranges.map { r -> scored.filter { it.best in r } }
    val total = scored.size
    val hit = scored.count { it.pick == it.result }
    val strong = scored.filter { it.best >= 80 }
    val strongHit = strong.count { it.pick == it.result }
    LazyColumn(Modifier.fillMaxWidth()) {
        item {
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                GaugeRing(if (total == 0) 0f else hit / total.toFloat(), if (total == 0) "—" else "${100 * hit / total}%", "Overall accuracy", size = 150.dp)
                GaugeRing(if (strong.isEmpty()) 0f else strongHit / strong.size.toFloat(),
                    if (strong.isEmpty()) "—" else "${100 * strongHit / strong.size}%", "80%+ picks", size = 150.dp)
            }
        }
        item {
            Panel(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Column(Modifier.padding(vertical = 16.dp, horizontal = 8.dp)) {
                    Text("Hit rate by chance band", Modifier.padding(start = 10.dp, bottom = 12.dp), fontWeight = FontWeight.SemiBold)
                    BarChart(listOf("<65", "65", "70", "75", "80", "85", "90+"),
                        groups.map { g -> if (g.isEmpty()) null else g.count { it.pick == it.result } / g.size.toFloat() })
                }
            }
        }
        item {
            Panel(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Column(Modifier.padding(16.dp)) {
                    perfLine(listOf("Chance", "Games", "Correct", "Rate"), true)
                    ranges.forEachIndexed { i, r ->
                        val g = groups[i]
                        val h = g.count { it.pick == it.result }
                        perfLine(listOf(if (r.first == 0) "Under 65%" else "${r.first}-${r.last}%", "${g.size}", "$h",
                            if (g.isEmpty()) "—" else "${100 * h / g.size}%"), false)
                    }
                    perfLine(listOf("Total", "$total", "$hit", if (total == 0) "—" else "${100 * hit / total}%"), true)
                }
            }
        }
        item { Spacer(Modifier.padding(bottom = 12.dp)) }
    }
}

@Composable
private fun perfLine(cells: List<String>, bold: Boolean) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        cells.forEachIndexed { i, t ->
            Text(t, Modifier.weight(if (i == 0) 1.6f else 1f), fontSize = 13.sp,
                fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
                color = if (bold) Ui.Text else Ui.TextDim,
                textAlign = if (i == 0) androidx.compose.ui.text.style.TextAlign.Start else androidx.compose.ui.text.style.TextAlign.End)
        }
    }
}
