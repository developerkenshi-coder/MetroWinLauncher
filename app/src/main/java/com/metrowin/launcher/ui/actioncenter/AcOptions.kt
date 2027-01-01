package com.metrowin.launcher.ui.actioncenter

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.edit
import com.metrowin.launcher.data.Prefs
import kotlin.reflect.KProperty

/** The sliders of the panel, in the order they come until the user changes it. */
enum class AcSlider { Volume, Ring, Alarm, Brightness, Torch }

/** What a swipe to the left of a notification does. */
enum class SwipeLeft { Off, Snooze, Mute }

/**
 * The choices of the Action Center about itself, made in the panel and kept in preferences of their own. Read by the launcher's panel and by
 * the one over other apps alike.
 */
class AcOptions(private val prefs: SharedPreferences) {
    private inner class Kept<T>(private val read: () -> T, private val write: SharedPreferences.Editor.(T) -> Unit) {
        private val state: MutableState<T> = mutableStateOf(read())
        operator fun getValue(owner: Any?, property: KProperty<*>): T = state.value
        operator fun setValue(owner: Any?, property: KProperty<*>, value: T) {
            state.value = value
            prefs.edit { write(value) }
        }
    }

    private fun flag(key: String, default: Boolean) = Kept({ prefs.getBoolean(key, default) }, { putBoolean(key, it) })
    private fun number(key: String, default: Int) = Kept({ prefs.getInt(key, default) }, { putInt(key, it) })
    private fun words(key: String) = Kept({ prefs.getStringSet(key, null)?.toSet().orEmpty() }, { putStringSet(key, it) })
    private fun text(key: String, default: String) = Kept({ prefs.getString(key, default) ?: default }, { putString(key, it) })

    var columns by number("columns", 4)
    var hiddenButtons by words("hidden_buttons")
    var haptic by flag("haptic", true)
    var battery by flag("head_battery", true)
    var alarm by flag("head_alarm", true)
    var event by flag("head_event", false)
    var weather by flag("head_weather", false)
    var sliderOrder by text("slider_order", AcSlider.entries.joinToString(",") { it.name })
    var hiddenSliders by words("hidden_sliders")
    var swipeLeft by text("swipe_left", SwipeLeft.Off.name)
    var compact by flag("compact", false)
    var undo by flag("undo", true)
    var ongoing by flag("ongoing", true)
    var hiddenContent by words("hidden_content")
    var pinned by words("pinned")
    var opacity by number("opacity", 100)
    var sides by flag("sides", false)
    var appButton by text("app_button", "")

    fun sliders(): List<AcSlider> = sliders(sliderOrder)

    companion object {
        /** The names of [saved] that are sliders, then the ones it does not name. */
        fun sliders(saved: String): List<AcSlider> =
            (saved.split(',').mapNotNull { n -> AcSlider.entries.firstOrNull { it.name == n } } + AcSlider.entries).distinct()

        fun prefs(context: Context): SharedPreferences = Prefs.open(context, NAME)

        const val NAME = "action_center"
    }
}

/** What can be picked out of the words of a notification. Pure, so it is tested. */
object AcText {
    private val cue = Regex("(?i)\\b(code|codice|otp|passcode|password|pin|verif\\w*|c[oó]digo|kennwort|best[äa]tigung\\w*|code de)\\b")
    private val digits = Regex("(?<![\\d.,:/+€$])(\\d{4,8}|\\d{3}[- ]\\d{3})(?![\\d%€$]|[.,:/]\\d)")
    private val link = Regex("https?://[^\\s<>\"]+[^\\s<>\"'.,;:!?)\\]]")
    private val phone = Regex("(?<![\\w.,])\\+?\\d[\\d ().-]{6,}\\d(?![\\w])")

    /** The one-time code of a message that says it is one; null otherwise, so that a price or a year is not offered. */
    fun code(text: String): String? {
        if (!cue.containsMatchIn(text)) return null
        return digits.find(text)?.value?.filter(Char::isDigit)
    }

    fun link(text: String): String? = link.find(text)?.value

    fun phone(text: String): String? = phone.findAll(link.replace(text, " ")).map { it.value }
        // Dates and amounts have the shape of short numbers: a phone number has at least nine digits, or a plus.
        .firstOrNull { n -> n.count(Char::isDigit) >= 9 || (n.startsWith("+") && n.count(Char::isDigit) >= 8) }?.trim()
}
