package com.devira.predictor

import android.content.SharedPreferences
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf

/** Every setting is observable by Compose and written straight to SharedPreferences. */
class AppSettings(private val p: SharedPreferences) {
    private val _jalali = mutableStateOf(p.getBoolean("jalali", true))
    private val _h24 = mutableStateOf(p.getBoolean("h24", true))
    private val _seconds = mutableStateOf(p.getBoolean("seconds", true))
    private val _odds = mutableStateOf(p.getBoolean("odds", true))
    private val _minimum = mutableIntStateOf(p.getInt("minimum", 70))
    private val _mixDays = mutableIntStateOf(p.getInt("mixDays", 7))
    private val _font = mutableFloatStateOf(p.getFloat("font", 1f))
    private val _hidden = mutableStateOf<Set<String>>(p.getStringSet("hidden", null)?.toSet() ?: emptySet())

    private val _fa = mutableStateOf(p.getBoolean("fa", true).also { Lang.fa = it })
    private val _zone = mutableIntStateOf(p.getInt("betZone", 0))
    init { Fmt.use(_jalali.value, _zone.intValue) }

    var persian: Boolean
        get() = _fa.value
        set(v) { _fa.value = v; Lang.fa = v; p.edit().putBoolean("fa", v).apply() }
    var betZone: Int
        get() = _zone.intValue
        set(v) { _zone.intValue = v; p.edit().putInt("betZone", v).apply(); Fmt.use(jalali, v) }
    var jalali: Boolean
        get() = _jalali.value
        set(v) { _jalali.value = v; p.edit().putBoolean("jalali", v).apply(); Fmt.use(v, betZone) }
    var clock24: Boolean
        get() = _h24.value
        set(v) { _h24.value = v; p.edit().putBoolean("h24", v).apply() }
    var clockSeconds: Boolean
        get() = _seconds.value
        set(v) { _seconds.value = v; p.edit().putBoolean("seconds", v).apply() }
    var showOdds: Boolean
        get() = _odds.value
        set(v) { _odds.value = v; p.edit().putBoolean("odds", v).apply() }
    var minimum: Int
        get() = _minimum.intValue
        set(v) { _minimum.intValue = v; p.edit().putInt("minimum", v).apply() }
    var mixDays: Int
        get() = _mixDays.intValue
        set(v) { _mixDays.intValue = v; p.edit().putInt("mixDays", v).apply() }
    var fontScale: Float
        get() = _font.floatValue
        set(v) { _font.floatValue = v; p.edit().putFloat("font", v).apply() }

    /** League keys the user switched off in Settings. */
    val hidden: Set<String> get() = _hidden.value

    fun setLeagues(keys: Collection<String>, show: Boolean) {
        val n = if (show) _hidden.value - keys.toSet() else _hidden.value + keys
        _hidden.value = n
        p.edit().putStringSet("hidden", HashSet(n)).apply()
    }
}
