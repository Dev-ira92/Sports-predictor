package com.devira.predictor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object Lang { var fa by mutableStateOf(false) }
fun L(en: String, f: String) = if (Lang.fa) f else en
fun tr(s: String) = if (Lang.fa) words[s] ?: s else s

private val words: Map<String, String> = """
Games=بازی‌ها|Mix=میکس|History=تاریخچه|Home=خانه|Categories=دسته‌بندی|Search=جستجو|Teams=تیم‌ها|Settings=تنظیمات
Football=فوتبال|Basketball=بسکتبال|Volleyball=والیبال|Tennis=تنیس|Hockey=هاکی|American Football=فوتبال آمریکایی|Baseball=بیسبال|Handball=هندبال|Rugby=راگبی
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
fun PopupChip(label: String, title: String, options: List<Pair<String, String>>, chosen: Set<String>,
              multi: Boolean = false, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    NeuChip("$label ▾", multi && chosen.isNotEmpty(), { query = ""; open = true })
    if (!open) return
    AlertDialog(onDismissRequest = { open = false }, containerColor = Ui.PanelHi,
        confirmButton = { GradientButton(L("Done", "تأیید"), { open = false }) },
        title = { Text(title) },
        text = {
            Column {
                if (options.size > 10) SearchField(query, { query = it }, L("Search", "جستجو"))
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(options.filter { it.second.contains(query, true) }) { (key, name) ->
                        val on = key in chosen
                        Text((if (on) "✓  " else "     ") + name,
                            Modifier.fillMaxWidth().clickable { onPick(key); if (!multi) open = false }.padding(vertical = 12.dp),
                            color = if (on) Ui.Pink else Ui.Text)
                    }
                }
            }
        })
}

@Composable
fun FilterChips(all: List<Match>, f: Filters, onFilters: (Filters) -> Unit) {
    fun Set<String>.flip(x: String) = if (x in this) this - x else this + x
    val a = all.filter { f.sports.isEmpty() || it.category in f.sports }
    val b = a.filter { f.countries.isEmpty() || it.countryName in f.countries }
    val c = b.filter { f.genders.isEmpty() || it.genderName in f.genders }
    val d = c.filter { f.groups.isEmpty() || it.group in f.groups }
    @Composable
    fun chip(title: String, values: List<Pair<String, String>>, set: Set<String>, pick: (String) -> Unit) =
        PopupChip(if (set.isEmpty()) title else "$title (${set.size})", title, values, set, true, pick)
    fun plain(x: List<String>) = x.distinct().sorted().map { it to tr(it) }

    chip(L("Sport", "ورزش"), all.distinctBy { it.category }.map { it.category to categoryEmoji(it.category) + " " + tr(it.sportLabel) }, f.sports) {
        onFilters(Filters(sports = f.sports.flip(it))) }
    chip(L("Country", "کشور"), plain(a.map { it.countryName }), f.countries) {
        onFilters(Filters(f.sports, f.countries.flip(it))) }
    chip(L("Gender", "جنسیت"), plain(b.map { it.genderName }), f.genders) {
        onFilters(Filters(f.sports, f.countries, f.genders.flip(it))) }
    chip(L("Type", "نوع مسابقه"), plain(c.map { it.group }), f.groups) {
        onFilters(Filters(f.sports, f.countries, f.genders, f.groups.flip(it))) }
    chip(L("League", "لیگ"), plain(d.map { it.place }), f.leagues) {
        onFilters(f.copy(leagues = f.leagues.flip(it))) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FilterButton(count: Int, onClear: () -> Unit, content: @Composable () -> Unit) {
    var open by remember { mutableStateOf(false) }
    NeuChip("⚙ " + L("Filters", "فیلترها") + (if (count > 0) " ($count)" else "") + " ▾", count > 0, { open = true })
    if (!open) return
    AlertDialog(onDismissRequest = { open = false }, containerColor = Ui.PanelHi,
        title = { Text(L("Filters and display", "فیلتر و نمایش")) },
        confirmButton = { GradientButton(L("Done", "تأیید"), { open = false }) },
        dismissButton = { if (count > 0) NeuChip(L("Clear filters", "پاک کردن فیلترها"), false, onClear) },
        text = {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
        })
}

@Composable
fun DateChip(s: AppSettings) {
    val options = listOf("ir" to L("Iran (Jalali, Tehran)", "ایران (شمسی، تهران)"),
        "0" to L("Betting sites (UTC)", "سایت بت (میلادی، UTC)"),
        "1" to L("Betting sites (Central Europe)", "سایت بت (اروپای مرکزی)"),
        "2" to L("Gregorian, phone time", "میلادی، ساعت گوشی"),
        "3" to L("Gregorian, Tehran time", "میلادی، ساعت تهران"))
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
