package com.devira.predictor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
private fun SettingRow(title: String, subtitle: String? = null, onClick: (() -> Unit)? = null, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
        .padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(tr(title), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            if (subtitle != null) Dim(subtitle, size = 12, maxLines = 2)
        }
        trailing()
    }
}

@Composable
private fun Group(content: @Composable () -> Unit) {
    Panel(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) { Column { content() } }
}

@Composable
fun SettingsScreen(
    s: AppSettings, allLeagues: List<Match>, sub: Int, onSub: (Int) -> Unit,
    onRefresh: () -> Unit, onClearCache: () -> Unit
) {
    if (sub == 1) { LeagueVisibility(s, allLeagues) { onSub(0) }; return }
    val visibleCount = remember(allLeagues, s.hidden) { allLeagues.map { it.leagueKey }.distinct().count { it !in s.hidden } }
    val total = remember(allLeagues) { allLeagues.map { it.leagueKey }.distinct().size }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val version = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "" }

    LazyColumn(Modifier.fillMaxWidth()) {
        item { ScreenTitle("Settings") }

        item { SectionLabel("Leagues") }
        item {
            Group {
                SettingRow("Choose leagues to show", "$visibleCount of $total leagues are visible. Hidden leagues disappear from every screen.",
                    onClick = { onSub(1) }) { Text("›", fontSize = 26.sp, color = Ui.TextDim) }
            }
        }

        item { SectionLabel("Time & date") }
        item {
            Group {
                SettingRow("زبان فارسی / Persian") { NeuSwitch(s.persian) { s.persian = it } }
                Box(Modifier.padding(horizontal = 18.dp, vertical = 8.dp)) { DateChip(s) }
                SettingRow("24-hour clock") { NeuSwitch(s.clock24) { s.clock24 = it } }
                SettingRow("Show seconds on the clock") { NeuSwitch(s.clockSeconds) { s.clockSeconds = it } }
            }
        }

        item { SectionLabel("Predictions") }
        item {
            Group {
                SettingRow("Show fair odds", "Odds implied by the app's own percentage, not a bookmaker price.") { NeuSwitch(s.showOdds) { s.showOdds = it } }
                Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                    Text(tr("Minimum chance (Mix and green highlight)"), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(10.dp))
                    ChipRow(Modifier.padding(horizontal = 0.dp)) {
                        listOf(55, 60, 65, 70, 75, 80, 90).forEach { NeuChip("$it%+", s.minimum == it, { s.minimum = it }) }
                    }
                }
            }
        }

        item { SectionLabel("Display") }
        item {
            Group {
                Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                    Text(tr("Text size"), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(10.dp))
                    ChipRow {
                        listOf(1f to "Normal", 1.15f to "Large", 1.3f to "XL", 1.5f to "XXL").forEach { (v, l) ->
                            NeuChip(l, s.fontScale == v, { s.fontScale = v })
                        }
                    }
                }
            }
        }

        item { SectionLabel("Data") }
        item {
            Group {
                SettingRow("Last updated", if (Repo.updatedAt == 0L) "Not loaded yet" else "Iran time · " + Fmt.stamp(Repo.updatedAt)) {
                    GradientButton("Refresh", onRefresh)
                }
                SettingRow("Offline cache", "Saved data lets the app open instantly and work without internet.",
                    onClick = onClearCache) { Text("Clear", color = Ui.Pink, fontWeight = FontWeight.SemiBold) }
            }
        }

        item { SectionLabel("About") }
        item {
            Group {
                SettingRow("Sports Predictor", "Version $version · Model probabilities are estimates, not guarantees.")
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun LeagueVisibility(s: AppSettings, all: List<Match>, onBack: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val q = query.trim()
    // key -> (sport label, league name, number of games)
    val leagues = remember(all) {
        all.groupBy { it.leagueKey }.map { (k, ms) -> Triple(k, ms.first().sportLabel, ms.first().place) to ms.size }
            .sortedWith(compareBy({ it.first.second }, { it.first.third }))
    }
    val shown = remember(leagues, q) {
        if (q.isEmpty()) leagues else leagues.filter { it.first.third.contains(q, true) || it.first.second.contains(q, true) }
    }
    val hidden = s.hidden

    LazyColumn(Modifier.fillMaxWidth()) {
        item {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                NeuIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onBack)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Leagues", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Dim("${leagues.count { it.first.first !in hidden }} of ${leagues.size} visible")
                }
            }
        }
        item { SearchField(query, { query = it }, "Find a league or sport", Modifier.padding(horizontal = 16.dp)) }
        item {
            ChipRow(Modifier.padding(top = 10.dp)) {
                NeuChip("Show all" + if (q.isNotEmpty()) " shown" else "", false, { s.setLeagues(shown.map { it.first.first }, true) })
                NeuChip("Hide all" + if (q.isNotEmpty()) " shown" else "", false, { s.setLeagues(shown.map { it.first.first }, false) })
            }
        }
        if (shown.isEmpty()) item { EmptyState("No leagues found") }
        var lastSport = ""
        shown.forEach { (l, n) ->
            val (key, sport, name) = l
            if (sport != lastSport) {
                lastSport = sport
                val keys = shown.filter { it.first.second == sport }.map { it.first.first }
                item(key = "sport-$sport") {
                    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 18.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(sport.uppercase(), Modifier.weight(1f), color = Ui.Pink, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                        Text("All on", Modifier.clickable { s.setLeagues(keys, true) }.padding(8.dp), color = Ui.TextDim, fontSize = 12.sp)
                        Text("All off", Modifier.clickable { s.setLeagues(keys, false) }.padding(8.dp), color = Ui.TextDim, fontSize = 12.sp)
                    }
                }
            }
            item(key = key) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(name, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            color = if (key in hidden) Ui.TextDim else Ui.Text)
                        Dim("$n game" + if (n != 1) "s" else "", size = 11)
                    }
                    NeuSwitch(key !in hidden) { s.setLeagues(listOf(key), it) }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}
