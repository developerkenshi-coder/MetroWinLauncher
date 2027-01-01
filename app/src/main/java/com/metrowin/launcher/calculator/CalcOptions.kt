package com.metrowin.launcher.calculator

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import com.metrowin.launcher.R
import com.metrowin.launcher.data.CalcEngine
import com.metrowin.launcher.data.Prefs

/** The switches of the "options" of the calculator. What touches the clipboard is off until it is turned on; the looks and the tools are on. */
enum class CalcOption(val key: String, val default: Boolean, @StringRes val title: Int, @StringRes val hint: Int) {
    Shortcuts("opt_shortcuts", true, R.string.calc_opt_shortcuts, R.string.calc_opt_shortcuts_hint),
    Clipboard("opt_clipboard", false, R.string.calc_opt_clipboard, R.string.calc_opt_clipboard_hint),
    Look("opt_look", true, R.string.calc_opt_look, R.string.calc_opt_look_hint),
    KeysLook("opt_keys", true, R.string.calc_opt_keys, R.string.calc_opt_keys_hint),
    Tools("opt_tools", true, R.string.calc_opt_tools, R.string.calc_opt_tools_hint),
    OneHand("opt_onehand", false, R.string.calc_opt_onehand, R.string.calc_opt_onehand_hint),
    Tape("opt_tape", false, R.string.calc_opt_tape, R.string.calc_opt_tape_hint),
    LeftHand("opt_lefthand", false, R.string.calc_opt_lefthand, R.string.calc_opt_lefthand_hint),
    Fraction("opt_fraction", false, R.string.calc_opt_fraction, R.string.calc_opt_fraction_hint),
    /** Off: opening the money page asks nothing of the network; the rates are fetched only with the "update" button. */
    NetRates("opt_net_rates", false, R.string.calc_opt_net, R.string.calc_opt_net_hint),
    NoHistory("opt_no_history", false, R.string.calc_opt_nohistory, R.string.calc_opt_nohistory_hint),
}

/** The options and the small things the calculator remembers (the scientific keys, the favourite units, the hint seen), in its own preference file. */
class CalcOptions(context: Context) {
    private val prefs = Prefs.open(context, Prefs.CALC)
    private val values = mutableStateMapOf<CalcOption, Boolean>().apply { CalcOption.entries.forEach { put(it, prefs.getBoolean(it.key, it.default)) } }

    operator fun get(option: CalcOption): Boolean = values.getValue(option)

    operator fun set(option: CalcOption, on: Boolean) {
        values[option] = on
        prefs.edit { putBoolean(option.key, on) }
    }

    var scientific by mutableStateOf(prefs.getBoolean(KEY_SCIENTIFIC, false))
        private set

    fun keepScientific(on: Boolean) {
        scientific = on
        prefs.edit { putBoolean(KEY_SCIENTIFIC, on) }
    }

    var hintSeen by mutableStateOf(prefs.getBoolean(KEY_HINT, false))
        private set

    fun seeHint() {
        if (hintSeen) return
        hintSeen = true
        prefs.edit { putBoolean(KEY_HINT, true) }
    }

    /** The units marked as favourites, each as "kind:symbol" (money as "Currency:USD"). */
    var favorites by mutableStateOf(prefs.getStringSet(KEY_FAVORITES, emptySet()).orEmpty().toSet())
        private set

    fun toggleFavorite(id: String) {
        favorites = if (id in favorites) favorites - id else favorites + id
        prefs.edit { putStringSet(KEY_FAVORITES, favorites) }
    }

    /** The decimals of a result: [CalcEngine.AUTO], 2, 4, 6 or [CalcEngine.SCIENTIFIC]. */
    var places by mutableIntStateOf(prefs.getInt(KEY_PLACES, CalcEngine.AUTO).takeIf { it in PLACES } ?: CalcEngine.AUTO)
        private set

    fun nextPlaces() {
        places = PLACES[(PLACES.indexOf(places) + 1) % PLACES.size]
        prefs.edit { putInt(KEY_PLACES, places) }
    }

    /** Days the history is kept: 0 for ever, else 1, 7 or 30. */
    var clearDays by mutableIntStateOf(prefs.getInt(KEY_DAYS, 0).takeIf { it in DAYS } ?: 0)
        private set

    fun nextDays() {
        clearDays = DAYS[(DAYS.indexOf(clearDays) + 1) % DAYS.size]
        prefs.edit { putInt(KEY_DAYS, clearDays) }
    }

    /** The tax rates of the preset chips (%), four at first. */
    var vatPresets by mutableStateOf(prefs.getString(KEY_VAT, null)?.split(';')?.mapNotNull { it.toDoubleOrNull() }?.takeIf { it.size == 4 } ?: listOf(4.0, 5.0, 10.0, 22.0))
        private set

    fun setVatPreset(index: Int, rate: Double) {
        if (index !in 0..3 || rate !in 0.0..100.0) return
        vatPresets = vatPresets.toMutableList().also { it[index] = rate }
        prefs.edit { putString(KEY_VAT, vatPresets.joinToString(";")) }
    }

    /** The last pair of units of a kind ("Length" gives "m" and "ft"): the converter starts from it the next time. */
    fun pair(kind: String): Pair<String, String>? = prefs.getString(KEY_PAIR + kind, null)?.split('|')?.takeIf { it.size == 2 }?.let { it[0] to it[1] }

    fun rememberPair(kind: String, from: String, to: String) {
        if (pair(kind) != from to to) prefs.edit { putString(KEY_PAIR + kind, "$from|$to") }
    }

    companion object {
        val PLACES = listOf(CalcEngine.AUTO, 2, 4, 6, CalcEngine.SCIENTIFIC)
        val DAYS = listOf(0, 1, 7, 30)
        private const val KEY_PLACES = "places"
        private const val KEY_DAYS = "clear_days"
        private const val KEY_VAT = "vat_presets"
        private const val KEY_PAIR = "pair_"
        const val KEY_SCIENTIFIC = "scientific"
        const val KEY_HINT = "hint_seen"
        const val KEY_FAVORITES = "favorite_units"
    }
}
