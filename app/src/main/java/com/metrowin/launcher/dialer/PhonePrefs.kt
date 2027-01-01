package com.metrowin.launcher.dialer

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import org.json.JSONArray

/**
 * The switches of the Phone app (menu "…" → options), kept in a preferences file of their own. Each is read once and kept in a Compose state, so a
 * screen that reads it redraws when it is changed. What touches money (a text on decline), the battery or a gesture is off until the user asks.
 */
class PhonePrefs(context: Context) {
    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** A long press on a key of the keypad asks before it calls the number on it. */
    var confirmQuickDial by flag("confirm_quick_dial", true)

    /** The history has a heading for each day. */
    var dayHeaders by flag("day_headers", true)

    /** The history is drawn as a timeline: a line with a dot for each call. */
    var timeline by flag("timeline", false)

    /** A long press on a call of the history starts choosing several, to take them out together. */
    var multiSelect by flag("multi_select", false)

    /** The keys of the keypad play their tone and tick (the tone of the phone settings is not followed: it is one switch here). */
    var keyTones by flag("key_tones", false)

    /** The numbers of the quick dial, with their name, in a row over the keypad. */
    var quickRow by flag("quick_row", true)

    /** Answer and decline are a slider to drag, not two buttons to touch (nothing is answered by a touch in the pocket). */
    var swipeAnswer by flag("swipe_answer", false)

    /** A call coming in can be declined with a text message (the operator may charge it). */
    var declineMessage by flag("decline_message", false)

    /** The call screen with big buttons, and the speaker on when a call is answered. */
    var carMode by flag("car_mode", false)

    /** Bigger letters and digits, and pure black and white on the keypad and the call screen. */
    var bigText by flag("big_text", false)

    /** With two SIMs, a call from the contacts, the history or the quick dial asks which SIM to use. */
    var askSim by flag("ask_sim", true)

    /** The pages of the phone fade and slide as the finger turns them. */
    var pageFade by flag("page_fade", true)

    /** Rings spread around the picture of a caller while the phone rings. */
    var ringAnimation by flag("ring_animation", true)

    /** The button of the sound shows a list of the places the sound can go (ear, speaker, headset, Bluetooth) when there are more than two. */
    var audioPicker by flag("audio_picker", true)

    /** A call from a number that is not in the contacts (or has none) rings without sound, in the hours of [screenFrom] to [screenTo]. Never refused. */
    var silenceUnknown by flag("screen_unknown", false)

    /** The hours (0 to 23) of the silent screening; the same two mean all day. */
    var screenFrom by IntValue(prefs, "screen_from", 0)
    var screenTo by IntValue(prefs, "screen_to", 0)

    /** The numbers that start like one of these are refused (never a contact). Empty: nothing is blocked by prefix. */
    var blockPrefixes: List<String>
        get() = CallScreen.parsePrefixes(prefs.getString("block_prefixes", "").orEmpty())
        set(value) = prefs.edit { putString("block_prefixes", value.joinToString(",")) }

    /** The phone turned face down while it rings stops the ringer. */
    var flipSilence by flag("flip_silence", false)

    /** The torch of the phone blinks while it rings (for who hears little). */
    var ringFlash by flag("ring_flash", false)

    /** A short buzz at 50 seconds of each minute of a call. */
    var minuteBuzz by flag("minute_buzz", false)

    /** After a call with a number that is not in the contacts, a notification offers to add it, block it or write a note. */
    var afterCall by flag("after_call", false)

    /** A new voicemail is told in a notification with a button that listens to it (the phone app must do it). */
    var voicemailAlert by flag("voicemail_alert", true)

    /** The calls older than this many days are taken out of the log every day; 0 is off. */
    var cleanupDays by IntValue(prefs, "cleanup_days", 0)

    /** The user was asked once and said yes to the automatic cleanup. */
    var cleanupConfirmed by flag("cleanup_confirmed", false)

    /** The minutes of talk of the billing period that raise a notification; 0 is off. */
    var minutesLimit by IntValue(prefs, "minutes_limit", 0)

    /** The start of the billing period in which the minutes alert was already given (so it comes once). */
    var minutesAlerted: Long
        get() = prefs.getLong("minutes_alerted", 0L)
        set(value) = prefs.edit { putLong("minutes_alerted", value) }

    /** The numbers of the quick dial go into the backup of the launcher (they are phone numbers of people: off). */
    var backupKeys by flag("backup_keys", false)

    /** The texts offered when a call is declined with a message, or null while the user has not written their own (the ones of the app are offered). */
    var declineTexts: List<String>?
        get() = runCatching { JSONArray(prefs.getString(TEXTS, null) ?: return null).let { json -> List(json.length()) { json.getString(it) } } }.getOrNull()
        set(value) = prefs.edit { if (value == null) remove(TEXTS) else putString(TEXTS, JSONArray(value.take(TEXT_COUNT)).toString()) }

    /** The permissions of the phone were explained once. */
    var explained: Boolean
        get() = prefs.getBoolean("explained", false)
        set(value) = prefs.edit { putBoolean("explained", value) }

    private fun flag(key: String, default: Boolean) = Flag(prefs, key, default)

    companion object {
        const val FILE = "metrowin_phone_prefs"
        private const val TEXTS = "decline_texts"
        const val TEXT_COUNT = 3

        /** The switches that the backup carries (the file name and the keys of the flags above). */
        val BACKUP_FLAGS = listOf(
            "confirm_quick_dial", "day_headers", "timeline", "multi_select", "key_tones", "quick_row", "swipe_answer", "decline_message", "car_mode", "big_text", "ask_sim", "page_fade",
            "ring_animation", "audio_picker", "screen_unknown", "flip_silence", "ring_flash", "minute_buzz", "after_call", "voicemail_alert", "backup_keys",
        )
        val BACKUP_INTS = listOf("screen_from", "screen_to", "minutes_limit")
        val BACKUP_TEXTS = listOf("decline_texts", "block_prefixes")
    }
}

/** One boolean of [PhonePrefs]: a Compose state that writes itself to the preferences when it is set. */
class Flag(private val prefs: SharedPreferences, private val key: String, default: Boolean) {
    private var state by mutableStateOf(prefs.getBoolean(key, default))

    operator fun getValue(owner: Any?, property: Any?): Boolean = state

    operator fun setValue(owner: Any?, property: Any?, value: Boolean) {
        state = value
        prefs.edit { putBoolean(key, value) }
    }
}

/** One whole number of [PhonePrefs]: a Compose state that writes itself to the preferences when it is set. */
class IntValue(private val prefs: SharedPreferences, private val key: String, default: Int) {
    private var state by mutableStateOf(prefs.getInt(key, default))

    operator fun getValue(owner: Any?, property: Any?): Int = state

    operator fun setValue(owner: Any?, property: Any?, value: Int) {
        state = value
        prefs.edit { putInt(key, value) }
    }
}
