package com.devira.predictor

import android.util.JsonReader
import android.util.JsonToken
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.File
import java.io.StringReader
import java.net.URL
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

const val BASE = "https://raw.githubusercontent.com/Dev-ira92/Sports-predictor/main/docs/"

/** Iran has no daylight saving time: Tehran is always UTC+03:30. */
val Tehran: ZoneOffset = ZoneOffset.ofHoursMinutes(3, 30)
private const val TEHRAN_MS = 12_600_000L
private const val DAY_MS = 86_400_000L

fun tehranDay(ms: Long): Long = Math.floorDiv(ms + TEHRAN_MS, DAY_MS)

// ---------------------------------------------------------------- model

/** Everything that is expensive (country, gender, group, percentages) is computed once, when loading. */
@Immutable
class Match(
    val id: String,
    val sport: String, val date: String, val home: String, val away: String,
    val percent: Int?, val draw: Int?, val result: String, val league: String, val strong: Boolean,
    val country: String = "", val competition: String = "",
    val competitionType: String = "", val gender: String = ""
) {
    val start: Instant? = parseStart(date)
    val startMs: Long = start?.toEpochMilli() ?: Long.MAX_VALUE
    val awayPercent: Int? = percent?.let { 100 - it - (draw ?: 0) }
    val best: Int = maxOf(percent ?: 0, draw ?: 0, awayPercent ?: 0)
    val pick: String = when {
        percent == null -> ""
        best == percent -> "home"
        best == awayPercent -> "away"
        else -> "draw"
    }
    val category: String = categoryOf(sport)
    val sportLabel: String = categoryLabel(category, sport)
    val countryName: String = countryOf(this)
    val genderName: String = genderOf(this)
    val group: String = competitionGroup(this)
    val place: String = "$countryName · ${competition.ifBlank { league.ifBlank { "Unknown league" } }}"
    val leagueKey: String = "$sportLabel|$place"
    val odds: String = if (best == 0) "—" else String.format(Locale.US, "%.2f", 100.0 / best)
}

fun teamKey(sport: String, name: String) = "$sport|$name"

fun Match.sideName(side: String) = when (side) { "home" -> home; "away" -> away; else -> "Draw" }

private fun parseStart(s: String): Instant? = runCatching {
    LocalDateTime.parse(s.removeSuffix("Z").removeSuffix("+00:00")).toInstant(ZoneOffset.UTC)
}.getOrNull()

private fun isBasketball(s: String) = s.startsWith("nba") || s in listOf("basketball", "nbl", "wnba", "ncaa", "ncaaw")

fun categoryOf(s: String) = when {
    s.startsWith("esports") -> "esports"
    isBasketball(s) -> "basketball"
    s.startsWith("volleyball") -> "volleyball"
    s == "atp" || s == "wta" -> "tennis"
    s == "soccer" -> "soccer"
    s == "nhl" || s == "hockey" -> "hockey"
    s == "nfl" || s == "ncaaf" -> "nfl"
    s == "mlb" || s == "baseball" -> "baseball"
    s == "handball" -> "handball"
    s == "rugby" -> "rugby"
    else -> s
}

private fun categoryLabel(c: String, raw: String) = when (c) {
    "esports" -> "Esports"
    "soccer" -> "Football"; "basketball" -> "Basketball"; "volleyball" -> "Volleyball"
    "tennis" -> "Tennis"; "hockey" -> "Hockey"; "nfl" -> "American Football"
    "baseball" -> "Baseball"; "handball" -> "Handball"; "rugby" -> "Rugby"
    else -> raw
}

fun categoryEmoji(c: String) = when (c) {
    "soccer" -> "⚽"; "basketball" -> "🏀"; "volleyball" -> "🏐"; "tennis" -> "🎾"
    "hockey" -> "🏒"; "nfl" -> "🏈"; "baseball" -> "⚾"; "handball" -> "🤾"; "rugby" -> "🏉"
    "esports" -> "🎮"
    else -> "🏅"
}

val categoryOrder = listOf("soccer", "basketball", "volleyball", "tennis", "hockey", "nfl", "baseball", "handball", "rugby", "esports")

private val knownCountries = listOf(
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

private fun countryOf(m: Match): String {
    if (m.country.isNotBlank()) return m.country
    if (m.sport.startsWith("esports")) return "International"
    val l = (m.competition + " " + m.league).lowercase()
    return knownCountries.firstOrNull { (_, keys) -> keys.any { l.contains(it) } }?.first
        ?: if (m.sport == "atp" || m.sport == "wta") "International" else "Unknown country"
}

private fun genderOf(m: Match): String {
    val s = m.sport.lowercase()
    val l = (m.league + " " + m.competition).lowercase()
    return when {
        m.gender.equals("Women", true) || s in listOf("ncaaw", "wnba", "wta") ||
            s.endsWith("-women") || listOf("women", "woman", "female", "ladies").any { l.contains(it) } -> "Women"
        m.gender.equals("Men", true) || s in listOf("ncaa", "nba", "nbl", "nfl", "ncaaf", "nhl", "mlb", "atp") ||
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
        s == "ncaa" || s == "ncaaw" || l.contains("college") || l.contains("ncaa") -> "College"
        listOf("u17", "u18", "u19", "u20", "u21", "u23", "youth", "junior", "under-").any { l.contains(it) } -> "Youth"
        s == "atp" || s == "wta" -> "Individual tour"
        listOf("fifa", "world cup", "worldq", "nations league", "olympic", "qualifier", "qualifying", "copa america", "international friendly").any { l.contains(it) } -> "National / International"
        listOf("champions league", "europa league", "conference league").any { l.contains(it) } -> "Continental club"
        listOf("cup", "pokal", "copa", "coupe").any { l.contains(it) } -> "Domestic cup"
        listOf("premier", "serie", "bundesliga", "liga", "league", "championship", "nba", "nhl", "mlb", "nfl").any { l.contains(it) } -> "Domestic league"
        else -> "Other / Unclassified"
    }
}

/** Category filters are independent; an empty set means "everything". */
data class Filters(
    val sports: Set<String> = emptySet(),
    val countries: Set<String> = emptySet(),
    val genders: Set<String> = emptySet(),
    val groups: Set<String> = emptySet(),
    val leagues: Set<String> = emptySet()
) {
    val active get() = sports.isNotEmpty() || countries.isNotEmpty() || genders.isNotEmpty() ||
        groups.isNotEmpty() || leagues.isNotEmpty()
    val count get() = sports.size + countries.size + genders.size + groups.size + leagues.size

    fun apply(list: List<Match>): List<Match> = if (!active) list else list.filter {
        (sports.isEmpty() || it.category in sports) && (countries.isEmpty() || it.countryName in countries) &&
            (genders.isEmpty() || it.genderName in genders) && (groups.isEmpty() || it.group in groups) &&
            (leagues.isEmpty() || it.place in leagues)
    }
}

class TeamInfo(val key: String, val name: String, val sportLabel: String, val category: String,
               val place: String, val matches: List<Match>) {
    val next: Match? get() = matches.firstOrNull()
}

fun buildTeams(list: List<Match>): List<TeamInfo> {
    val map = LinkedHashMap<String, MutableList<Match>>()
    for (m in list) {
        map.getOrPut(teamKey(m.sport, m.home)) { ArrayList() }.add(m)
        map.getOrPut(teamKey(m.sport, m.away)) { ArrayList() }.add(m)
    }
    return map.map { (k, ms) ->
        val sorted = ms.sortedBy { it.startMs }
        val f = sorted.first()
        TeamInfo(k, k.substringAfter('|'), f.sportLabel, f.category, f.place, sorted)
    }.sortedBy { it.next?.startMs ?: Long.MAX_VALUE }
}

// ---------------------------------------------------------------- probabilities helpers

fun band(m: Match) = when (m.best) {
    in 90..100 -> "Odds up to 1.11"
    in 80..89 -> "Odds 1.12 – 1.25"
    in 70..79 -> "Odds 1.26 – 1.43"
    else -> "Odds 1.44 and higher"
}

// ---------------------------------------------------------------- time formatting (Iran)

object Fmt {
    var zone by mutableIntStateOf(0)
        private set
    private val berlin by lazy { java.time.ZoneId.of("Europe/Berlin") }
    private val phone by lazy { java.time.ZoneId.systemDefault() }
    /** Day labels are costly to format, and the lists ask for them once per match. */
    val dayCache = HashMap<String, String>()
    val shown: java.time.ZoneId
        get() = when (zone) { 0 -> ZoneOffset.UTC; 1 -> berlin; 2 -> phone; else -> Tehran }
    fun use(jalali: Boolean, z: Int) { zone = if (jalali) 3 else z }
    fun zoneName() = when (zone) { 0 -> "UTC"; 1 -> "CET"; 2 -> L("Phone", "گوشی"); else -> L("Iran", "ایران") }
    private val t24 = DateTimeFormatter.ofPattern("HH:mm", Locale.US).withZone(Tehran)
    private val t24s = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US).withZone(Tehran)
    private val t12 = DateTimeFormatter.ofPattern("h:mm a", Locale.US).withZone(Tehran)
    private val t12s = DateTimeFormatter.ofPattern("h:mm:ss a", Locale.US).withZone(Tehran)
    private val gDay = DateTimeFormatter.ofPattern("EEE d MMM", Locale.US).withZone(Tehran)
    private val gFull = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.US).withZone(Tehran)
    private val stamp = DateTimeFormatter.ofPattern("d MMM HH:mm", Locale.US).withZone(Tehran)
    private val utc = DateTimeFormatter.ofPattern("d MMM HH:mm 'UTC'", Locale.US).withZone(ZoneOffset.UTC)
    private val icuZone = android.icu.util.TimeZone.getTimeZone("GMT+03:30")
    private val jDay = android.icu.text.SimpleDateFormat(
        "EEE d MMM", android.icu.util.ULocale("en_US@calendar=persian")).also { it.timeZone = icuZone }
    private val jFull = android.icu.text.SimpleDateFormat(
        "EEEE d MMMM y", android.icu.util.ULocale("fa_IR@calendar=persian")).also { it.timeZone = icuZone }

    private val jDayFa = android.icu.text.SimpleDateFormat(
        "EEEE d MMMM", android.icu.util.ULocale("fa_IR@calendar=persian")).also { it.timeZone = icuZone }

    private val jFullEn = android.icu.text.SimpleDateFormat(
        "EEEE d MMMM y", android.icu.util.ULocale("en_US@calendar=persian")).also { it.timeZone = icuZone }
    private fun greg(pattern: String, ms: Long): String =
        android.icu.text.SimpleDateFormat(pattern, android.icu.util.ULocale("fa_IR@calendar=gregorian"))
            .also { it.timeZone = android.icu.util.TimeZone.getTimeZone(shown.id.let { z -> if (z == "Z") "UTC" else z }) }
            .format(java.util.Date(ms))

    // The ICU formatters are not thread safe: call these from the UI thread only.
    fun time(ms: Long, h24: Boolean, seconds: Boolean = false): String {
        val f = if (h24) (if (seconds) t24s else t24) else (if (seconds) t12s else t12)
        return f.withZone(shown).format(Instant.ofEpochMilli(ms))
    }

    fun day(ms: Long, jalali: Boolean): String =
        if (jalali) (if (Lang.fa) jDayFa else jDay).format(java.util.Date(ms)) else if (Lang.fa) greg("EEEE d MMMM", ms) else gDay.withZone(shown).format(Instant.ofEpochMilli(ms))

    fun fullDate(ms: Long, jalali: Boolean): String =
        if (jalali) (if (Lang.fa) jFull else jFullEn).format(java.util.Date(ms))
        else if (Lang.fa) greg("EEEE d MMMM y", ms) else gFull.withZone(shown).format(Instant.ofEpochMilli(ms))

    fun stamp(ms: Long): String = stamp.format(Instant.ofEpochMilli(ms))
    fun utc(ms: Long): String = utc.format(Instant.ofEpochMilli(ms))
}

fun matchTime(m: Match, jalali: Boolean, h24: Boolean): String =
    if (m.start == null) m.date else Fmt.day(m.startMs, jalali) + " · " + Fmt.time(m.startMs, h24)

fun dayHeader(ms: Long, jalali: Boolean, today: Long): String {
    if (ms == Long.MAX_VALUE) return L("Unknown date", "تاریخ نامشخص")
    fun date(t: Long) = Instant.ofEpochMilli(t).atZone(Fmt.shown).toLocalDate().toEpochDay()
    val label = Fmt.dayCache.getOrPut("${date(ms)}|$jalali|${Lang.fa}|${Fmt.zone}") { Fmt.day(ms, jalali) }
    return when (date(ms) - date(System.currentTimeMillis())) {
        0L -> L("Today", "امروز") + " · $label"; 1L -> L("Tomorrow", "فردا") + " · $label"; else -> label }
}

/** d hh mm when it is more than a day away, otherwise HH:MM:SS. */
fun countdown(startMs: Long, nowMs: Long): String {
    val s = (startMs - nowMs) / 1000
    if (s <= 0) return "Started"
    val d = s / 86400
    val h = s % 86400 / 3600
    val m = s % 3600 / 60
    val sec = s % 60
    return if (d > 0) String.format(Locale.US, "%dd %02dh %02dm", d, h, m)
    else String.format(Locale.US, "%02d:%02d:%02d", h, m, sec)
}

// ---------------------------------------------------------------- loading (cache first, then network)

object Repo {
    var games by mutableStateOf<List<Match>?>(null)
        private set
    var history by mutableStateOf(emptyList<Match>())
        private set
    var failed by mutableStateOf(false)
        private set
    var offline by mutableStateOf(false)
        private set
    var loading by mutableStateOf(false)
        private set
    private val updated = mutableLongStateOf(0L)
    val updatedAt: Long get() = updated.longValue

    suspend fun load(dir: File) = withContext(Dispatchers.IO) {
        loading = true
        failed = false
        try {
            if (games == null) {
                val f = File(dir, "data.json")
                if (f.exists()) runCatching { parse(f.readText()) }.getOrNull()?.let {
                    games = it; updated.longValue = f.lastModified()
                }
                val h = File(dir, "history.json")
                if (h.exists()) runCatching { parse(h.readText()) }.getOrNull()?.let {
                    history = it.sortedByDescending { m -> m.startMs }
                }
            }
            coroutineScope {
                val d = async { runCatching { fetch("data.json") } }
                val h = async { runCatching { fetch("history.json") } }
                val dr = d.await()
                val hr = h.await()
                dr.getOrNull()?.let { text ->
                    runCatching { parse(text) }.getOrNull()?.let {
                        games = it
                        updated.longValue = System.currentTimeMillis()
                        runCatching { File(dir, "data.json").writeText(text) }
                    }
                }
                hr.getOrNull()?.let { text ->
                    runCatching { parse(text) }.getOrNull()?.let {
                        history = it.sortedByDescending { m -> m.startMs }
                        runCatching { File(dir, "history.json").writeText(text) }
                    }
                }
                offline = dr.isFailure
                if (dr.isFailure && games == null) failed = true
            }
        } finally {
            loading = false
        }
    }

    fun clearCache(dir: File) {
        File(dir, "data.json").delete()
        File(dir, "history.json").delete()
    }

    private fun fetch(file: String): String {
        val c = URL(BASE + file).openConnection().apply { connectTimeout = 15000; readTimeout = 20000 }
        return c.getInputStream().bufferedReader().use { it.readText() }
    }

    /** Streaming parser: skips the ~60 model fields the UI does not need. */
    private fun parse(text: String): List<Match> {
        val out = ArrayList<Match>(1500)
        val seen = HashMap<String, Int>()
        JsonReader(StringReader(text)).use { r ->
            r.beginArray()
            while (r.hasNext()) {
                var sport = ""; var date = ""; var home = ""; var away = ""
                var hp: Int? = null; var dp: Int? = null
                var result = ""; var league = ""; var strong = false
                var country = ""; var competition = ""; var ctype = ""; var gender = ""
                r.beginObject()
                while (r.hasNext()) {
                    when (r.nextName()) {
                        "sport" -> sport = r.str()
                        "date" -> date = r.str()
                        "home" -> home = r.str()
                        "away" -> away = r.str()
                        "home_percent" -> hp = r.intOrNull()
                        "draw_percent" -> dp = r.intOrNull()
                        "result" -> result = r.str()
                        "league" -> league = r.str()
                        "strong" -> strong = r.bool()
                        "country" -> country = r.str()
                        "competition" -> competition = r.str()
                        "competition_type" -> ctype = r.str()
                        "gender" -> gender = r.str()
                        else -> r.skipValue()
                    }
                }
                r.endObject()
                val base = "$sport|$date|$home|$away"
                val n = (seen[base] ?: 0) + 1
                seen[base] = n
                out.add(Match("$base#$n", sport, date, home, away, hp, dp, result, league, strong,
                    country, competition, ctype, gender))
            }
            r.endArray()
        }
        return out
    }

    private fun JsonReader.str(): String =
        if (peek() == JsonToken.NULL) { nextNull(); "" } else nextString()

    private fun JsonReader.intOrNull(): Int? =
        if (peek() == JsonToken.NULL) { nextNull(); null } else nextDouble().toInt()

    private fun JsonReader.bool(): Boolean =
        if (peek() == JsonToken.NULL) { nextNull(); false } else nextBoolean()
}

// ---------------------------------------------------------------- PDF export

fun writePdf(list: List<Match>, jalali: Boolean, h24: Boolean, out: java.io.OutputStream) {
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
            line("${m.sportLabel} · ${m.place}", 9f)
            line(Fmt.zoneName() + " " + matchTime(m, jalali, h24), 9f)
            line(if (m.percent == null) "Not enough data" else
                "Pick: ${m.sideName(m.pick)}  ${m.best}%  (fair odds ${m.odds})", 10f)
            y += 14f
        }
        pdf.finishPage(page)
    }
    pdf.writeTo(out)
    pdf.close()
}
