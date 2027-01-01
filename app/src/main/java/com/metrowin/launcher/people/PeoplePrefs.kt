package com.metrowin.launcher.people

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.metrowin.launcher.data.ContactSource

/**
 * The own choices of the People app, in its own file of preferences (not the settings of the launcher): the switches of its options menu,
 * the favourites and the call-back list the user keeps here. Everything that shows more of a person than before (the words of a
 * notification, a notification in a card) starts off. Every value is state: the screen follows a change at once.
 */
class PeoplePrefs(context: Context) {
    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** The birthdays that come within a month, under "what's new" and in the card. */
    var birthdays by flag("birthdays", true)

    /** The words of a notification under "what's new" (off: only who it is from). Private: off. */
    var newsText by flag("news_text", false)

    /** The notifications of a person among its history. Private: off. */
    var historyNotifications by flag("history_notifications", false)

    /** The chips of the groups of the phone over the list. */
    var groupChips by flag("group_chips", false)

    /** A thin line between two people of the list. */
    var dividers by flag("dividers", true)

    /** The letter of the list as a plain accent letter, like the phone, not a square. */
    var plainLetters by flag("plain_letters", true)

    /** A dot of the colour of the place (Google, phone, SIM) after the name, when the contacts come from more than one. */
    var sourceDots by flag("source_dots", true)

    /** How big the favourites are: 0 small, 1 medium, 2 large. */
    var tileSize by number("tile_size", 1)

    /** The places of the contacts shown (a mask of [ContactSource]). */
    var sources by number("sources", ContactSource.ALL)

    /** The names as "Surname, Name", in that order. */
    var surnameFirst by flag("surname_first", false)

    /** The list in the order of the people met last, without letters. */
    var recentOrder by flag("recent_order", false)

    /** The chips of the companies over the list. */
    var orgChips by flag("org_chips", false)

    /** Under each name, how long ago the last call or text was, and a chip that keeps the people not heard for a while. Reads the call log and the texts the hub already reads: off. */
    var lastHeard by flag("last_heard", false)

    /** On the speed dial tiles on Start, the number of calls missed and texts unread from that person (only the number). Reads the call log and the texts: off. */
    var tileNumbers by flag("tile_numbers", false)

    /** A notification on the morning of a birthday. Shows a name: off. */
    var birthdayReminder by flag("birthday_reminder", false)

    /** A notification on the evening before too. */
    var birthdayEve by flag("birthday_eve", false)

    /** After how many days without a call or a text a favourite is listed under "what's new" as one to hear again; 0 is never. */
    var staleDays by number("stale_days", 30)

    /** The hint of the first time, once read. */
    var hintSeen by flag("hint_seen", false)

    /** The order of the four pages of the hub: a permutation of "0123" (all, what's new, favourites, recent); see [PeopleRecents.pageOrder]. */
    var order by text("order", PeopleRecents.FIRST_ORDER_TEXT)
    private var favouriteKeys by mutableStateOf(prefs.getStringSet(FAVOURITES, emptySet()).orEmpty())
    private var hiddenRaw by mutableStateOf(prefs.getStringSet("hidden", emptySet()).orEmpty())
    private var labelRaw by mutableStateOf(prefs.getStringSet("labels", emptySet()).orEmpty())
    private var laterRaw by mutableStateOf(prefs.getStringSet("later", emptySet()).orEmpty())
    private var callBackRaw by mutableStateOf(prefs.getStringSet("call_back", emptySet()).orEmpty())

    /** Favourites kept here as well as the starred ones of the contacts: the contacts of the phone are only read, never written. */
    fun isFavourite(key: String) = key in favouriteKeys

    val favourites: Set<String> get() = favouriteKeys

    fun toggleFavourite(key: String) {
        favouriteKeys = if (key in favouriteKeys) favouriteKeys - key else favouriteKeys + key
        prefs.edit().putStringSet(FAVOURITES, favouriteKeys).apply()
    }

    /** Puts a person on the speed dial page or takes them off; a starred contact taken off keeps its star, the contacts are only read. */
    fun setQuickDial(key: String, lookupKey: String, on: Boolean) {
        favouriteKeys = if (on) favouriteKeys + key else favouriteKeys - key
        val removed = prefs.getStringSet(REMOVED, emptySet()).orEmpty()
        prefs.edit().putStringSet(FAVOURITES, favouriteKeys).putStringSet(REMOVED, if (on) removed - lookupKey else removed + lookupKey).apply()
    }

    /** The people kept out of the lists until the owner proves it is them: lookup addresses. */
    val hidden: Set<String> get() = hiddenRaw

    fun toggleHidden(key: String) {
        hiddenRaw = if (key in hiddenRaw) hiddenRaw - key else hiddenRaw + key
        prefs.edit().putStringSet("hidden", hiddenRaw).apply()
    }

    /** The labels of the user on people ("key", then the label), see [PeopleTools.toggleLabel]. */
    val labels: Set<String> get() = labelRaw

    fun toggleLabel(key: String, label: String) {
        labelRaw = PeopleTools.toggleLabel(labelRaw, key, label)
        prefs.edit().putStringSet("labels", labelRaw).apply()
    }

    /** The people put off from "hear again": key to the time until which they are left alone. */
    val later: Map<String, Long> get() = laterRaw.mapNotNull { e -> e.substringAfterLast('|').toLongOrNull()?.let { e.substringBeforeLast('|') to it } }.toMap()

    fun putOff(key: String, until: Long) {
        laterRaw = laterRaw.filterNot { it.substringBeforeLast('|') == key }.toSet() + "$key|$until"
        prefs.edit().putStringSet("later", laterRaw).apply()
    }

    /** The people to call back: key to the time it was asked. */
    val callBack: Map<String, Long> get() = callBackRaw.mapNotNull { it.substringBefore('|').takeIf(String::isNotEmpty)?.let { k -> k to (it.substringAfter('|').toLongOrNull() ?: 0L) } }.toMap()

    fun toggleCallBack(key: String, now: Long = System.currentTimeMillis()) {
        callBackRaw = if (key in callBack) callBackRaw.filterNot { it.substringBefore('|') == key }.toSet() else callBackRaw + "$key|$now"
        prefs.edit().putStringSet("call_back", callBackRaw).apply()
    }

    /** The page [page] of the hub moved one place to the right (the last goes back to the first). */
    fun moveRight(page: Int) {
        val list = PeopleRecents.pageOrder(order).map { it.digitToChar() }.toMutableList()
        val at = list.indexOf(page.digitToChar()).takeIf { it >= 0 } ?: return
        val to = (at + 1) % list.size
        list.add(to, list.removeAt(at))
        order = list.joinToString("")
    }

    private fun flag(name: String, default: Boolean) = Backed(prefs, name, default, { p, k, d -> p.getBoolean(k, d) }, { e, k, v -> e.putBoolean(k, v) })
    private fun number(name: String, default: Int) = Backed(prefs, name, default, { p, k, d -> p.getInt(k, d) }, { e, k, v -> e.putInt(k, v) })
    private fun text(name: String, default: String) = Backed(prefs, name, default, { p, k, d -> p.getString(k, d) ?: d }, { e, k, v -> e.putString(k, v) })

    /** A value in the file that Compose follows: read once, written at every change. */
    private class Backed<T>(
        private val prefs: SharedPreferences, private val name: String, default: T,
        read: (SharedPreferences, String, T) -> T, private val write: (SharedPreferences.Editor, String, T) -> Unit,
    ) {
        private var state by mutableStateOf(read(prefs, name, default))

        operator fun getValue(thisRef: Any?, property: Any?): T = state

        operator fun setValue(thisRef: Any?, property: Any?, value: T) {
            state = value
            prefs.edit().also { write(it, name, value) }.apply()
        }
    }

    companion object {
        const val FILE = "people_app"
        private const val FAVOURITES = "favourites"
        private const val REMOVED = "quick_removed"

        /** The lookup keys taken off the speed dial page. */
        fun removedKeys(context: Context): Set<String> =
            context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).getStringSet(REMOVED, emptySet()).orEmpty()

        /** The lookup addresses the user made favourites in the hub, read without a screen (the speed dial pages use them with the starred contacts). */
        fun favouriteKeys(context: Context): Set<String> =
            context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).getStringSet(FAVOURITES, emptySet()).orEmpty()
    }
}
