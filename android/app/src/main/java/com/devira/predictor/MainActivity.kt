package com.devira.predictor

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        val settings = AppSettings(getSharedPreferences("app", 0))
        setContent {
            PredictorTheme {
                CompositionLocalProvider(LocalLayoutDirection provides
                    if (settings.persian) LayoutDirection.Rtl else LayoutDirection.Ltr) { App(settings) }
            }
        }
    }
}

@Composable
fun App(s: AppSettings) {
    val context = LocalContext.current

    // ---- one shared clock; it stops while the app is in the background
    val now = remember { mutableLongStateOf(System.currentTimeMillis()) }
    var active by remember { mutableStateOf(true) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_START) { now.longValue = System.currentTimeMillis(); active = true }
            if (e == Lifecycle.Event.ON_STOP) active = false
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    LaunchedEffect(active) {
        while (active) {
            val t = System.currentTimeMillis()
            now.longValue = t
            delay(1000 - t % 1000)
        }
    }

    // ---- data: saved copy first, network second
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(reload) { Repo.load(context.cacheDir) }

    // ---- navigation state
    var route by rememberSaveable { mutableIntStateOf(0) }          // 0 Home 1 Categories 2 Search 3 Teams 4 Settings
    var homeTab by rememberSaveable { mutableIntStateOf(0) }        // 0 Games 1 Mix 2 History
    var team by rememberSaveable { mutableStateOf<String?>(null) }
    var settingsSub by rememberSaveable { mutableIntStateOf(0) }
    var filters by remember { mutableStateOf(Filters()) }
    BackHandler(enabled = team != null || settingsSub != 0 || route != 0) {
        when {
            route == 3 && team != null -> team = null
            route == 4 && settingsSub != 0 -> settingsSub = 0
            else -> route = 0
        }
    }

    // ---- derived lists (recomputed only when their inputs change)
    val nowMinute by remember { derivedStateOf { now.longValue / 60_000 } }
    val today = tehranDay(nowMinute * 60_000)
    val everything = Repo.games
    val open = remember(everything, nowMinute) { everything.orEmpty().filter { it.startMs > nowMinute * 60_000 } }
    val hidden = s.hidden
    val visible = remember(open, hidden) { if (hidden.isEmpty()) open else open.filter { it.leagueKey !in hidden } }
    val history = Repo.history
    val visiblePast = remember(history, hidden) { if (hidden.isEmpty()) history else history.filter { it.leagueKey !in hidden } }
    val leagueSource = remember(everything, history) { everything.orEmpty() + history }

    var export by remember { mutableStateOf(emptyList<Match>()) }
    var exportKind by rememberSaveable { mutableStateOf("pdf") }
    val saveFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) context.contentResolver.openOutputStream(uri)?.use { when (exportKind) {
            "xlsx" -> writeXlsx(export, s.jalali, s.clock24, it)
            "txt" -> writeTxt(export, s.jalali, s.clock24, it)
            else -> writePdf(export, s.jalali, s.clock24, it)
        } }
    }

    Fmt.use(s.jalali, s.betZone)
    val openTeam: (Match, String) -> Unit = { m, name -> team = teamKey(m.sport, name); route = 3 }

    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalNow provides now,
        LocalDensity provides Density(density.density, density.fontScale * s.fontScale)
    ) {
        Scaffold(
            containerColor = Ui.Bg, contentColor = Ui.Text,
            bottomBar = { BottomBar(route) { route = it } }
        ) { pad ->
            Box(Modifier.padding(pad).fillMaxSize()) {
                key(s.persian, s.jalali, s.betZone) { when (route) {
                    0 -> HomeScreen(visible, visiblePast, filters, s, today, homeTab, { homeTab = it }, openTeam,
                        { filters = it }, { reload++ }, { list, kind -> export = list; exportKind = kind; saveFile.launch("predictions.$kind") })
                    1 -> CategoriesScreen(visible, filters, { filters = it }) { route = 0 }
                    2 -> SearchScreen(visible, s, openTeam)
                    3 -> TeamsScreen(visible, visiblePast, s, team, { team = it }, openTeam)
                    else -> SettingsScreen(s, leagueSource, settingsSub, { settingsSub = it }, { reload++ },
                        { Repo.clearCache(context.cacheDir) })
                } }
            }
        }
    }
}
