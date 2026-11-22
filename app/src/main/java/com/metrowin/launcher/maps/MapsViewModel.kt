package com.metrowin.launcher.maps

import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import org.json.JSONObject

/** What the screen shows that is worth taking back after the system has ended the process: the place chosen, the plan of the route and the page. */
internal class MapsSnapshot(val selected: Place?, val plan: Plan, val page: MapsPage?) {
    companion object {
        val EMPTY = MapsSnapshot(null, Plan(), null)
    }
}

/** The snapshot as text (the saved state of Android keeps it) and back; text that is not a snapshot gives [MapsSnapshot.EMPTY]. */
internal object MapsRestore {
    fun encode(s: MapsSnapshot): String = JSONObject().apply {
        s.selected?.let { put("s", MapsStore.encode(listOf(it))) }
        s.plan.start?.let { put("a", MapsStore.encode(listOf(it))) }
        if (s.plan.stops.isNotEmpty()) put("p", MapsStore.encode(s.plan.stops))
        s.page?.let { put("g", it.name) }
    }.toString()

    fun decode(text: String?): MapsSnapshot = runCatching {
        val o = JSONObject(text ?: return MapsSnapshot.EMPTY)
        MapsSnapshot(
            MapsStore.decode(o.optString("s")).firstOrNull(),
            Plan(MapsStore.decode(o.optString("a")).firstOrNull(), MapsStore.decode(o.optString("p"))),
            MapsPage.entries.firstOrNull { it.name == o.optString("g") },
        )
    }.getOrDefault(MapsSnapshot.EMPTY)
}

/**
 * The state of the map that outlives the screen: it lives in the ViewModel (the activity of Maps handles the turning of the phone itself, so nothing is made
 * again then) and in the saved state of Android (it comes back when the system has ended the process in the background). The routes are not kept: they are asked again.
 */
internal class MapsViewModel(private val handle: SavedStateHandle) : ViewModel() {
    private val first = MapsRestore.decode(handle.get<String>(KEY))
    val selected = mutableStateOf(first.selected)
    val plan = mutableStateOf(first.plan)
    val page = mutableStateOf(first.page)

    /** Puts the state in the saved state; called when one of the three changes. */
    fun keep() { handle[KEY] = MapsRestore.encode(MapsSnapshot(selected.value, plan.value, page.value)) }

    companion object {
        const val KEY = "maps_state"
    }
}
