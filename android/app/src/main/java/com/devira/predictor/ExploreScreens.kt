package com.devira.predictor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ================================================================ Categories

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CategoriesScreen(all: List<Match>, filters: Filters, onFilters: (Filters) -> Unit, onShow: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        ScreenTitle("Categories")
        FlowRow(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FilterChips(all, filters, onFilters)
            if (filters.active) NeuChip("✕ " + L("Clear all", "پاک کردن همه"), true, { onFilters(Filters()) })
        }
        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
            GradientButton(L("Show", "نمایش") + " ${filters.apply(all).size} " + L("games", "بازی"), onShow)
        }
    }
}

// ================================================================ Search

@Composable
fun SearchScreen(all: List<Match>, s: AppSettings, onTeam: (Match, String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val q = query.trim()
    val results = remember(all, q) {
        if (q.length < 2) emptyList()
        else all.filter { it.home.contains(q, true) || it.away.contains(q, true) ||
            it.place.contains(q, true) || it.sportLabel.contains(q, true) }
            .sortedBy { it.startMs }.take(150)
    }
    val suggestions = remember(all) { all.filter { it.pick.isNotEmpty() }.sortedByDescending { it.best }.take(8) }

    Column(Modifier.fillMaxWidth()) {
        ScreenTitle("Search")
        SearchField(query, { query = it }, "Team, league or sport", Modifier.padding(horizontal = 16.dp), autoFocus = false)
        Spacer(Modifier.height(8.dp))
        LazyColumn(Modifier.fillMaxWidth()) {
            when {
                q.length < 2 -> {
                    item { SectionLabel("Strongest picks right now") }
                    items(suggestions, key = { it.id }) { MatchCard(it, s, true, onTeam) }
                }
                results.isEmpty() -> item { EmptyState(L("Nothing found for", "چیزی پیدا نشد:") + " $q") }
                else -> {
                    item { SectionLabel("${results.size} result" + if (results.size > 1) "s" else "") }
                    items(results, key = { it.id }) { MatchCard(it, s, true, onTeam) }
                }
            }
            item { Spacer(Modifier.height(12.dp)) }
        }
    }
}

// ================================================================ Teams

@Composable
fun TeamsScreen(
    open: List<Match>, past: List<Match>, s: AppSettings, selected: String?,
    onSelect: (String?) -> Unit, onTeam: (Match, String) -> Unit
) {
    val teams = remember(open) { buildTeams(open) }
    if (selected != null) {
        val team = teams.firstOrNull { it.key == selected }
        val name = selected.substringAfter('|')
        val sport = selected.substringBefore('|')
        val history = remember(past, selected) { past.filter { it.sport == sport && (it.home == name || it.away == name) }.take(15) }
        TeamDetail(team, name, history, s, { onSelect(null) }, onTeam)
        return
    }
    var query by rememberSaveable { mutableStateOf("") }
    val q = query.trim()
    val shown = remember(teams, q) { if (q.isEmpty()) teams else teams.filter { it.name.contains(q, true) } }
    Column(Modifier.fillMaxWidth()) {
        ScreenTitle("Teams")
        SearchField(query, { query = it }, "Find a team", Modifier.padding(horizontal = 16.dp))
        Dim("${shown.size} teams · sorted by next game", Modifier.padding(horizontal = 22.dp, vertical = 10.dp))
        LazyColumn(Modifier.fillMaxWidth()) {
            items(shown, key = { it.key }) { t -> TeamRow(t, s) { onSelect(t.key) } }
            item { Spacer(Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun TeamRow(t: TeamInfo, s: AppSettings, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    val next = t.next
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp).clip(shape)
        .background(Ui.Panel, shape).border(1.dp, Ui.hairline, shape).clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Badge(t.name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?", 42.dp)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(t.name, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Dim("${t.sportLabel} · ${t.place}")
        }
        if (next != null) Column(horizontalAlignment = Alignment.End) {
            Text(if (next.start == null) "—" else Fmt.time(next.startMs, s.clock24), fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Dim(if (next.start == null) "" else Fmt.day(next.startMs, s.jalali), size = 11)
        }
    }
}

@Composable
private fun TeamDetail(team: TeamInfo?, name: String, history: List<Match>, s: AppSettings, onBack: () -> Unit,
                       onTeam: (Match, String) -> Unit) {
    LazyColumn(Modifier.fillMaxWidth()) {
        item {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                NeuIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onBack)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(name, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Dim(team?.let { "${it.sportLabel} · ${it.place}" } ?: "No upcoming games")
                }
            }
        }
        val next = team?.next
        if (next != null && next.start != null) item {
            Panel(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Dim("Next game", size = 12)
                        Text(matchTime(next, s.jalali, s.clock24), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    }
                    CountdownPill(next.startMs)
                }
            }
        }
        if (team != null) {
            item { SectionLabel("Upcoming") }
            items(team.matches, key = { it.id }) { MatchCard(it, s, true, onTeam) }
        }
        if (history.isNotEmpty()) {
            item { SectionLabel("Recent predictions") }
            items(history, key = { it.id }) { MatchCard(it, s, false, onTeam) }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}
