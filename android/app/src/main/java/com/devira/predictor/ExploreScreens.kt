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
    val counts = remember(all) { all.groupingBy { it.category }.eachCount() }
    val cats = remember(counts) {
        (categoryOrder.filter { it in counts } + counts.keys.filter { it !in categoryOrder }.sorted())
    }
    // Options narrow step by step: sport -> country -> gender -> competition type -> league.
    val inSports = remember(all, filters.sports) { all.filter { filters.sports.isEmpty() || it.category in filters.sports } }
    val countryOpts = remember(inSports) { inSports.map { it.countryName }.distinct().sorted() }
    val inCountries = remember(inSports, filters.countries) { inSports.filter { filters.countries.isEmpty() || it.countryName in filters.countries } }
    val genderOpts = remember(inCountries) { inCountries.map { it.genderName }.distinct().sorted() }
    val inGenders = remember(inCountries, filters.genders) { inCountries.filter { filters.genders.isEmpty() || it.genderName in filters.genders } }
    val groupOpts = remember(inGenders) { inGenders.map { it.group }.distinct().sorted() }
    val inGroups = remember(inGenders, filters.groups) { inGenders.filter { filters.groups.isEmpty() || it.group in filters.groups } }
    val leagueOpts = remember(inGroups) { inGroups.map { it.place }.distinct().sorted() }

    fun <T> Set<T>.flip(x: T) = if (x in this) this - x else this + x

    LazyColumn(Modifier.fillMaxWidth()) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                ScreenTitle("Categories", Modifier.weight(1f))
                if (filters.active) NeuChip("Clear all", true, { onFilters(Filters()) }, Modifier.padding(end = 16.dp))
            }
        }
        cats.chunked(2).forEach { pair ->
            item(key = "row-" + pair.first()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    pair.forEach { c ->
                        CategoryTile(c, counts[c] ?: 0, c in filters.sports, Modifier.weight(1f)) {
                            onFilters(Filters(sports = filters.sports.flip(c)))   // a new sport resets the narrower filters
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        item { SectionLabel("Country") }
        item { FlowChips(countryOpts, filters.countries) { onFilters(filters.copy(countries = filters.countries.flip(it), genders = emptySet(), groups = emptySet(), leagues = emptySet())) } }
        item { SectionLabel("Gender") }
        item { FlowChips(genderOpts, filters.genders) { onFilters(filters.copy(genders = filters.genders.flip(it), groups = emptySet(), leagues = emptySet())) } }
        item { SectionLabel("Competition type") }
        item { FlowChips(groupOpts, filters.groups) { onFilters(filters.copy(groups = filters.groups.flip(it), leagues = emptySet())) } }
        item { SectionLabel("Leagues") }
        item { FlowChips(leagueOpts, filters.leagues) { onFilters(filters.copy(leagues = filters.leagues.flip(it))) } }
        item {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                GradientButton(if (filters.active) "Show ${filters.apply(all).size} games" else "Show all games", onShow)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowChips(options: List<String>, chosen: Set<String>, onToggle: (String) -> Unit) {
    if (options.isEmpty()) { Dim("Nothing to choose here.", Modifier.padding(horizontal = 20.dp)); return }
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { NeuChip(it, it in chosen, { onToggle(it) }) }
    }
}

@Composable
private fun CategoryTile(id: String, count: Int, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Column(modifier.neu(24.dp, 6.dp).clip(shape)
        .background(Ui.Panel, shape)
        .then(if (selected) Modifier.border(2.dp, Ui.accent, shape) else Modifier)
        .clickable(onClick = onClick).padding(16.dp)) {
        Badge(categoryEmoji(id), 46.dp)
        Spacer(Modifier.height(12.dp))
        Text(categoryLabel(id), fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1)
        Dim("$count games")
    }
}

private fun categoryLabel(id: String) = when (id) {
    "soccer" -> "Football"; "basketball" -> "Basketball"; "volleyball" -> "Volleyball"; "tennis" -> "Tennis"
    "hockey" -> "Hockey"; "nfl" -> "American Football"; "baseball" -> "Baseball"; "handball" -> "Handball"
    "rugby" -> "Rugby"; else -> id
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
                results.isEmpty() -> item { EmptyState("Nothing found for “$q”") }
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
