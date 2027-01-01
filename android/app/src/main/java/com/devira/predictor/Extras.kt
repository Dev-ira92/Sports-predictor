package com.devira.predictor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.unit.dp
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object Lang { var fa by mutableStateOf(false) }
fun L(en: String, f: String) = if (Lang.fa) f else en
fun tr(s: String) = if (Lang.fa) words[s] ?: s else s

private val faCountries: Map<String, String> by lazy {
    val fa = java.util.Locale("fa")
    java.util.Locale.getISOCountries().associate { code ->
        val c = java.util.Locale("", code)
        c.getDisplayCountry(java.util.Locale.ENGLISH) to c.getDisplayCountry(fa)
    } + mapOf("England" to "انگلیس", "Scotland" to "اسکاتلند", "Wales" to "ولز", "USA" to "آمریکا",
        "Russia" to "روسیه", "South Korea" to "کره جنوبی", "Turkey" to "ترکیه", "Czechia" to "چک",
        "International" to "بین‌المللی", "Unknown country" to "کشور نامشخص", "Unknown league" to "لیگ نامشخص")
}
/** Translates countries and "Country · League" labels. League and team names stay as the source gives them. */
fun placeLabel(s: String): String {
    val x = s.replace("مردان", L("Men", "مردان")).replace("زنان", L("Women", "زنان"))
    if (!Lang.fa) return x
    return x.split(" · ").joinToString(" · ") { faCountries[it] ?: tr(it) }
}

private val words: Map<String, String> = """
Games=بازی‌ها|Mix=میکس|History=تاریخچه|Home=خانه|Categories=دسته‌بندی|Search=جستجو|Teams=تیم‌ها|Settings=تنظیمات
Football=فوتبال|Basketball=بسکتبال|Volleyball=والیبال|Tennis=تنیس|Hockey=هاکی|American Football=فوتبال آمریکایی|Baseball=بیسبال|Handball=هندبال|Rugby=راگبی|Esports=ورزش‌های الکترونیک
Men=مردان|Women=زنان|Open / Unspecified=نامشخص|Domestic league=لیگ داخلی|Domestic cup=جام حذفی|Continental club=جام باشگاهی قاره‌ای|National / International=ملی و بین‌المللی|Youth=رده‌های پایه|College=دانشگاهی|Individual tour=تور انفرادی|Other / Unclassified=سایر
Draw=مساوی|Started=شروع شد|Not enough data=داده کافی نیست|Leagues=لیگ‌ها|Display=نمایش|Data=داده‌ها|About=درباره|Predictions=پیش‌بینی‌ها|Time & date=زمان و تاریخ
Choose leagues to show=انتخاب لیگ‌ها|24-hour clock=ساعت ۲۴ ساعته|Show seconds on the clock=نمایش ثانیه|Show fair odds=نمایش ضریب منصفانه|Text size=اندازه متن|Minimum chance (Mix and green highlight)=حداقل شانس (میکس و رنگ سبز)
Normal=معمولی|Large=بزرگ|Last updated=آخرین به‌روزرسانی|Refresh=تازه‌سازی|Offline cache=حافظه آفلاین|Clear=پاک کردن
Odds up to 1.11=ضریب تا 1.11|Odds 1.12 – 1.25=ضریب 1.12 تا 1.25|Odds 1.26 – 1.43=ضریب 1.26 تا 1.43|Odds 1.44 and higher=ضریب 1.44 و بالاتر
Overall accuracy=دقت کل|80%+ picks=انتخاب‌های بالای 80%|Hit rate by chance band=درصد موفقیت در هر بازه|Chance=شانس|Correct=درست|Rate=درصد|Total=مجموع|Under 65%=زیر 65%
Next game=بازی بعدی|Upcoming=پیش رو|Recent predictions=پیش‌بینی‌های اخیر|Strongest picks right now=قوی‌ترین انتخاب‌ها|Team, league or sport=تیم، لیگ یا ورزش|Find a team=جستجوی تیم|Find a league or sport=جستجوی لیگ یا ورزش
Show all games=نمایش همه بازی‌ها|No history yet=هنوز تاریخچه‌ای نیست|No games match your filters and league settings=بازی‌ای با این فیلترها نیست|No leagues found=لیگی پیدا نشد
""".trim().split('\n', '|').associate { it.substringBefore('=') to it.substringAfter('=') }

@Composable
fun ThemedDialog(title: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(28.dp)
    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().clip(shape).background(Ui.Bg, shape).border(1.dp, Ui.hairline, shape).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            GradientText(title, 18)
            Column(Modifier.weight(1f, false), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
            GradientButton(L("Done", "تأیید"), onDismiss, Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun PopupChip(label: String, title: String, options: List<Pair<String, String>>, chosen: Set<String>,
              multi: Boolean = false, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    NeuChip("$label ▾", multi && chosen.isNotEmpty(), { query = ""; open = true })
    if (open) ThemedDialog(title, { open = false }) {
        if (options.size > 10) SearchField(query, { query = it }, L("Search", "جستجو"))
        val shown = if (query.isEmpty()) options else options.filter { it.second.contains(query, true) }
        LazyColumn(Modifier.heightIn(max = 340.dp)) {
            items(shown, key = { it.first }) { (key, name) ->
                val on = key in chosen
                Text((if (on) "✓  " else "     ") + name,
                    Modifier.fillMaxWidth().clickable { onPick(key); if (!multi) open = false }.padding(vertical = 11.dp),
                    color = if (on) Ui.Pink else Ui.Text)
            }
        }
    }
}

private fun Set<String>.flip(x: String) = if (x in this) this - x else this + x

/** One row of the filter popup: shows the current value and opens its choices underneath. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Section(title: String, value: String, open: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(Ui.Panel, shape).border(1.dp, Ui.hairline, shape)) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(14.dp)) {
            Text(title, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
            Text(value, color = Ui.Pink, fontSize = 13.sp, maxLines = 1)
        }
        if (open) FlowRow(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

@Composable
private fun Choices(options: List<Pair<String, String>>, chosen: String, onPick: (String) -> Unit) {
    options.forEach { (k, name) -> NeuChip(name, k == chosen, { onPick(k) }) }
}

@Composable
fun FilterSheet(s: AppSettings, tab: Int, all: List<Match>, f: Filters, onFilters: (Filters) -> Unit,
                strongest: Boolean, onStrongest: (Boolean) -> Unit, byOdds: Boolean, onByOdds: (Boolean) -> Unit,
                outcome: Int, onOutcome: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var section by remember { mutableIntStateOf(0) }
    NeuChip("⚙ " + L("Filters", "فیلترها") + (if (f.count > 0) " (${f.count})" else "") + " ▾", f.count > 0, { open = true })
    if (!open) return
    fun toggle(i: Int) { section = if (section == i) 0 else i }
    ThemedDialog(L("Filters", "فیلترها"), { open = false }) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val outcomes = listOf("0" to L("All", "همه"), "1" to L("Correct", "درست"), "2" to L("Wrong", "غلط"))
            Section(L("Chance", "شانس"), when (tab) {
                1 -> "${s.minimum}%+"; 2 -> outcomes[outcome].second
                else -> if (strongest) L("Highest first", "بیشترین اول") else L("All", "همه")
            }, section == 1, { toggle(1) }) {
                when (tab) {
                    0 -> Choices(listOf("t" to L("By time", "به ترتیب زمان"), "c" to L("Highest chance", "بیشترین شانس")),
                        if (strongest) "c" else "t") { onStrongest(it == "c") }
                    1 -> {
                        Choices((50..95 step 5).map { "$it" to "$it%+" }, "${s.minimum}") { s.minimum = it.toInt() }
                        NeuChip(L("Group by odds", "گروه‌بندی با ضریب"), byOdds, { onByOdds(!byOdds) })
                    }
                    else -> Choices(outcomes, "$outcome") { onOutcome(it.toInt()) }
                }
            }
            val days = listOf("1" to L("Today", "امروز"), "2" to L("Until tomorrow", "تا فردا"), "3" to L("3 days", "۳ روز"), "7" to L("1 week", "۱ هفته"))
            Section(L("Time", "زمان"), if (tab == 1) days.firstOrNull { it.first == "${s.mixDays}" }?.second ?: "" else Fmt.zoneName(),
                section == 2, { toggle(2) }) {
                if (tab == 1) Choices(days, "${s.mixDays}") { s.mixDays = it.toInt() }
                DateChip(s)
            }
            val groups = f.countries.size + f.genders.size + f.groups.size + f.leagues.size
            fun count(n: Int) = if (n == 0) L("All", "همه") else "$n " + L("selected", "انتخاب")
            Section(L("Group", "گروه"), count(groups), section == 3, { toggle(3) }) { FilterChips(all, f, onFilters) }
            Section(L("Sport", "ورزش"), count(f.sports.size), section == 4, { toggle(4) }) {
                val sports = remember(all) { all.distinctBy { it.category } }
                sports.forEach { m ->
                    NeuChip(categoryEmoji(m.category) + " " + tr(m.sportLabel), m.category in f.sports,
                        { onFilters(Filters(sports = f.sports.flip(m.category))) })
                }
            }
        }
        if (f.active) NeuChip("✕ " + L("Clear filters", "پاک کردن فیلترها"), false, { onFilters(Filters()) })
    }
}

@Composable
fun FilterChips(all: List<Match>, f: Filters, onFilters: (Filters) -> Unit) {
    val a = remember(all, f.sports) { all.filter { f.sports.isEmpty() || it.category in f.sports } }
    val b = remember(a, f.countries) { a.filter { f.countries.isEmpty() || it.countryName in f.countries } }
    val c = remember(b, f.genders) { b.filter { f.genders.isEmpty() || it.genderName in f.genders } }
    val d = remember(c, f.groups) { c.filter { f.groups.isEmpty() || it.group in f.groups } }
    @Composable
    fun chip(title: String, values: List<String>, set: Set<String>, pick: (String) -> Unit) =
        PopupChip(if (set.isEmpty()) title else "$title (${set.size})", title, values.map { it to placeLabel(it) }, set, true, pick)

    chip(L("Country", "کشور"), remember(a) { a.map { it.countryName }.distinct().sorted() }, f.countries) {
        onFilters(Filters(f.sports, f.countries.flip(it))) }
    chip(L("Gender", "جنسیت"), remember(b) { b.map { it.genderName }.distinct().sorted() }, f.genders) {
        onFilters(Filters(f.sports, f.countries, f.genders.flip(it))) }
    chip(L("Type", "نوع مسابقه"), remember(c) { c.map { it.group }.distinct().sorted() }, f.groups) {
        onFilters(Filters(f.sports, f.countries, f.genders, f.groups.flip(it))) }
    chip(L("League", "لیگ"), remember(d) { d.map { it.place }.distinct().sorted() }, f.leagues) {
        onFilters(f.copy(leagues = f.leagues.flip(it))) }
}

@Composable
fun DateChip(s: AppSettings) {
    val options = listOf("ir" to L("Iran (Jalali)", "ایران (شمسی)"),
        "0" to L("Betting sites (UTC)", "سایت بت (UTC)"),
        "1" to L("Betting sites (Europe)", "سایت بت (اروپا)"),
        "2" to L("Gregorian, phone time", "میلادی، ساعت گوشی"),
        "3" to L("Gregorian, Tehran", "میلادی، تهران"))
    val now = if (s.jalali) "ir" else s.betZone.toString()
    PopupChip("📅 " + options.first { it.first == now }.second, L("Date and time", "تاریخ و ساعت"), options, setOf(now)) {
        if (it == "ir") s.jalali = true else { s.betZone = it.toInt(); s.jalali = false }
    }
}

private fun table(list: List<Match>, jalali: Boolean, h24: Boolean): List<List<String>> {
    val done = list.filter { it.result.isNotEmpty() && it.pick.isNotEmpty() }
    val hit = done.count { it.pick == it.result }
    val stats = if (done.isEmpty()) emptyList() else listOf(
        listOf(L("Total", "مجموع"), "${done.size}"), listOf(L("Correct", "درست"), "$hit"),
        listOf(L("Wrong", "غلط"), "${done.size - hit}"), listOf(L("Rate", "درصد موفقیت"), "${100 * hit / done.size}%"))
    return stats + listOf(listOf(L("Home", "میزبان"), L("Away", "مهمان"), L("Sport", "ورزش"), L("League", "لیگ"),
        L("Date", "تاریخ") + " (" + Fmt.zoneName() + ")", L("Pick", "انتخاب"), L("Chance %", "شانس %"), L("Fair odds", "ضریب"), L("Result", "نتیجه"))) +
    list.map { listOf(it.home, it.away, tr(it.sportLabel), it.place, matchTime(it, jalali, h24),
        if (it.percent == null) "" else tr(it.sideName(it.pick)), if (it.percent == null) "" else "${it.best}", it.odds,
        if (it.result.isEmpty()) "" else if (it.pick == it.result) L("Correct", "درست") else L("Wrong", "غلط")) }
}

fun writeTxt(list: List<Match>, jalali: Boolean, h24: Boolean, out: OutputStream) {
    val text = table(list, jalali, h24).joinToString("\r\n") { it.joinToString(" | ") }
    out.write(("\uFEFF$text").toByteArray())
}

fun writeXlsx(list: List<Match>, jalali: Boolean, h24: Boolean, out: OutputStream) {
    fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    val rows = table(list, jalali, h24).joinToString("") { row ->
        "<row>" + row.joinToString("") { "<c t=\"inlineStr\"><is><t>${esc(it)}</t></is></c>" } + "</row>" }
    val main = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
    val rel = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    val pack = "http://schemas.openxmlformats.org/package/2006"
    val type = "application/vnd.openxmlformats-officedocument.spreadsheetml"
    fun rels(kind: String, target: String) =
        "<Relationships xmlns=\"$pack/relationships\"><Relationship Id=\"rId1\" Type=\"$rel/$kind\" Target=\"$target\"/></Relationships>"
    val files = listOf(
        "[Content_Types].xml" to "<Types xmlns=\"$pack/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/xl/workbook.xml\" ContentType=\"$type.sheet.main+xml\"/><Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"$type.worksheet+xml\"/></Types>",
        "_rels/.rels" to rels("officeDocument", "xl/workbook.xml"),
        "xl/workbook.xml" to "<workbook xmlns=\"$main\" xmlns:r=\"$rel\"><sheets><sheet name=\"Predictions\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>",
        "xl/_rels/workbook.xml.rels" to rels("worksheet", "worksheets/sheet1.xml"),
        "xl/worksheets/sheet1.xml" to "<worksheet xmlns=\"$main\"><sheetViews><sheetView workbookViewId=\"0\" rightToLeft=\"${if (Lang.fa) 1 else 0}\"/></sheetViews><sheetData>$rows</sheetData></worksheet>")
    ZipOutputStream(out).use { z -> files.forEach { (name, body) ->
        z.putNextEntry(ZipEntry(name)); z.write(body.toByteArray()); z.closeEntry() } }
}
