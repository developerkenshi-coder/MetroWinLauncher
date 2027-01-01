package com.metrowin.launcher

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import androidx.compose.runtime.LaunchedEffect
import com.metrowin.launcher.data.LauncherSettings
import com.metrowin.launcher.model.AppItem

import com.metrowin.launcher.data.AppSearch
import com.metrowin.launcher.data.Assistant
import com.metrowin.launcher.data.Currencies
import com.metrowin.launcher.data.GlobalResults
import com.metrowin.launcher.data.GlobalSearch
import com.metrowin.launcher.data.LauncherSettingMatch
import com.metrowin.launcher.data.QuickAnswer
import com.metrowin.launcher.data.QuickAnswers
import com.metrowin.launcher.data.SearchIndex
import com.metrowin.launcher.data.MapsSearch
import com.metrowin.launcher.data.SearchOperators
import com.metrowin.launcher.data.SearchPicks
import com.metrowin.launcher.data.SettingSynonyms
import com.metrowin.launcher.data.StableOrder
import com.metrowin.launcher.data.SystemCommands
import com.metrowin.launcher.data.TileMatch
import com.metrowin.launcher.data.TileSearch
import com.metrowin.launcher.ui.settings.SettingHit
import com.metrowin.launcher.ui.settings.SettingsIndex

/** What the search box of the app list shows for the text typed in it: the apps, the answers it gives by itself, and the rest. */
@Stable
class SearchState(
    val results: List<AppItem>,
    val answers: List<QuickAnswer>,
    val global: GlobalResults,
    val recent: List<String>,
    /** A throw of dice or a coin is made again. */
    val roll: () -> Unit,
)

@Composable
fun rememberSearch(vm: LauncherViewModel, query: String, listItems: List<AppItem>, items: List<AppItem>, usage: Map<String, Int>, settings: LauncherSettings): SearchState {
    val appContext = LocalContext.current
    // The apps are indexed once (and again when they or the counts of the opens change), not read again for every key.
    // The names of the shortcuts the apps offer come from the system, off the main thread; the index is built again once they are there.
    val shortcutNames by produceState(emptyMap<String, List<String>>(), listItems) {
        value = withContext(Dispatchers.Default) { vm.shortcutNames(listItems) }
    }
    val appIndex = remember(listItems, usage, shortcutNames) {
        AppSearch.index(
            listItems, usage,
            categoryLabel = { appContext.getString(it.label) },
            profileWords = AppSearch.ProfileWords(appContext.getString(R.string.profile_work), appContext.getString(R.string.profile_private)),
            shortcutNames = shortcutNames,
        )
    }
    // A word and a colon in front (`app:`, `contact:`, `file:`...) narrows the search to one kind of result.
    val scoped = remember(query, settings.searchOperators) { if (settings.searchOperators) SearchOperators.parse(query) else SearchOperators.Parsed(null, query) }
    // Typing on keeps the apps already shown where they are; the new ones come after.
    val lastApps = remember { arrayOf<Pair<String, List<AppItem>>?>(null) }
    val picks by vm.searchPicks.collectAsStateWithLifecycle()
    val searchResults = remember(scoped, appIndex, listItems, picks, settings.rememberSearches) {
        val found = when {
            query.isBlank() -> listItems
            !scoped.allows(SearchOperators.Scope.Apps) -> emptyList()
            scoped.text.isBlank() -> listItems
            else -> appIndex.search(scoped.text).let { hits -> lastApps[0]?.let { (was, shown) -> StableOrder.keep(was, shown, scoped.text, hits) } ?: hits }
        }
        lastApps[0] = scoped.text to found
        // After the stable order, which would otherwise keep the old first row.
        if (query.isBlank() || !settings.rememberSearches) found else SearchPicks.first(picks, scoped.text, found) { it.id }
    }
    // Thousands of entries: built off the main thread, or the first frame after a cold start waits for it (an ANR seen with a fresh debug APK).
    val launcherSettingsIndex by produceState<SearchIndex<SettingHit>?>(null) { value = withContext(Dispatchers.Default) { SettingsIndex.searchIndex(appContext) } }
    val tileIndex = remember(items) { TileSearch.index(items) }
    val recentSearches by vm.recentSearches.collectAsStateWithLifecycle()
    // What the search box answers by itself: a sum, a conversion, a number, a link, a timer or an alarm.
    // A throw of dice or a coin is made again when it is touched.
    var rollSeed by remember { mutableIntStateOf(0) }
    val localAnswers = remember(scoped, settings.searchAnswers, rollSeed) {
        if (settings.searchAnswers && scoped.scope == null) QuickAnswers.of(query) else emptyList()
    }
    // A currency conversion needs the rates: they come once the typing pauses, and only when the user allowed it.
    var currencyAnswer by remember { mutableStateOf<QuickAnswer.Currency?>(null) }
    LaunchedEffect(scoped, settings.searchAnswers, settings.searchCurrency) {
        currencyAnswer = null
        val asked = if (settings.searchAnswers && settings.searchCurrency && scoped.scope == null) Currencies.parse(query) else null
        if (asked != null) {
            delay(CURRENCY_DELAY_MS)
            currencyAnswer = vm.currencyAnswer(asked)
        }
    }
    // A sentence that asks for something (a reminder, an event, a note, a place near, the camera) comes before the plain answers.
    val assistantAnswers = remember(scoped, settings.searchAssistant) {
        if (settings.searchAssistant && scoped.scope == null) Assistant.of(query) else emptyList()
    }
    val commandAnswers = remember(scoped, settings.searchCommands) {
        if (settings.searchCommands && scoped.scope == null) listOfNotNull(SystemCommands.of(query)) else emptyList()
    }
    val answers = commandAnswers + assistantAnswers + (currencyAnswer?.let { listOf(it) + localAnswers } ?: localAnswers)

    // What the search finds besides apps. The settings and the web offer are known at once; the contacts follow
    // when the typing pauses, so each key does not query the contacts.
    var globalResults by remember { mutableStateOf(GlobalResults.Empty) }
    var globalFor by remember { mutableStateOf("") }
    LaunchedEffect(
        scoped, settings.searchContacts, settings.searchSettings, settings.searchWeb, settings.searchCalendar,
        settings.searchLauncherSettings, launcherSettingsIndex, settings.searchTiles, settings.searchMiniApps, tileIndex, settings.searchFileTypes, settings.searchNotifications, settings.searchMessages,
        searchResults.isEmpty(),
    ) {
        // What is looked for, without the operator in front of it.
        val query = scoped.text
        if (query.isBlank()) {
            globalResults = GlobalResults.Empty
            return@LaunchedEffect
        }
        val queries = SettingSynonyms.expand(query)
        val contacts = settings.searchContacts && scoped.allows(SearchOperators.Scope.Contacts)
        val events = settings.searchCalendar && scoped.allows(SearchOperators.Scope.Events)
        val files = settings.searchFileTypes.isNotEmpty() && scoped.allows(SearchOperators.Scope.Files)
        val notes = settings.searchMiniApps && scoped.allows(SearchOperators.Scope.Notes)
        val todos = settings.searchMiniApps && scoped.allows(SearchOperators.Scope.Todos)
        val messages = settings.searchMessages && scoped.allows(SearchOperators.Scope.Messages)
        // The catalog of F-Droid on the phone: only when the switch of the mini app is on (it is off at the start), and nothing is asked of the network.
        val fdroid = scoped.allows(SearchOperators.Scope.Fdroid) && vm.fdroidSearchOn()
        // What comes later (contacts, events, files, notes) stays on screen while the typing goes on, until the new answer replaces it:
        // it does not vanish with every key and come back.
        val before = globalResults.takeIf { StableOrder.extends(globalFor, query) }
        globalFor = query
        globalResults = GlobalResults(
            contacts = if (contacts) before?.contacts.orEmpty() else emptyList(),
            events = if (events) before?.events.orEmpty() else emptyList(),
            files = if (files) before?.files.orEmpty() else emptyList(),
            notes = if (notes) before?.notes.orEmpty() else emptyList(),
            todos = if (todos) before?.todos.orEmpty() else emptyList(),
            messages = if (messages) before?.messages.orEmpty() else emptyList(),
            settings = if (settings.searchSettings && scoped.allows(SearchOperators.Scope.Settings)) {
                // A word of another language, or another name for the same thing, finds the setting as well (see [SettingSynonyms]).
                queries.flatMap { GlobalSearch.matchSettings(it) { def -> appContext.getString(def.label) } }.distinctBy { it.id }.take(MAX_SETTING_RESULTS)
            } else {
                emptyList()
            },
            launcherSettings = if (settings.searchLauncherSettings && scoped.allows(SearchOperators.Scope.Settings)) {
                // The "save these settings as..." rows are things to do, not settings: after the real ones.
                queries.flatMap { launcherSettingsIndex?.search(it).orEmpty() }.distinct().sortedBy { it.setting?.id?.startsWith("profiles.") == true }.take(MAX_SETTING_RESULTS).map { hit ->
                    // "category › page" (the category alone when it has one page): where the setting is, as the settings say it.
                    val place = if (hit.section.category.pages.size == 1) appContext.getString(hit.section.category.title)
                    else appContext.getString(R.string.settings_where, appContext.getString(hit.section.category.title), appContext.getString(hit.section.title))
                    LauncherSettingMatch(
                        id = hit.setting?.id,
                        category = hit.category != null,
                        section = hit.section.name,
                        title = appContext.getString(hit.setting?.title ?: hit.category?.title ?: hit.section.title),
                        where = when {
                            hit.category != null -> appContext.getString(hit.category.description)
                            hit.setting == null -> appContext.getString(hit.section.description)
                            else -> place
                        },
                    )
                }
            } else {
                emptyList()
            },
            tiles = if (settings.searchTiles && scoped.allows(SearchOperators.Scope.Tiles)) {
                tileIndex.search(query).take(MAX_TILE_RESULTS).map { TileMatch(it, TileSearch.snippet(it, query)) }
            } else {
                emptyList()
            },
            webQuery = query.trim().takeIf { settings.searchWeb && scoped.allows(SearchOperators.Scope.Web) },
            fdroid = if (fdroid) before?.fdroid.orEmpty() else emptyList(),
            fdroidSearch = query.trim().takeIf { fdroid && searchResults.isEmpty() },
            maps = if (scoped.allows(SearchOperators.Scope.Maps) && vm.mapsSearchOn()) MapsSearch.match(query, searchResults.isEmpty()) else null,
            notifications = if (settings.searchNotifications && scoped.allows(SearchOperators.Scope.Notifications)) vm.searchNotifications(query) else emptyList(),
        )
        if (contacts) {
            delay(CONTACT_SEARCH_DELAY_MS)
            globalResults = globalResults.copy(contacts = vm.searchContacts(query))
        }
        if (events) {
            if (!contacts) delay(CONTACT_SEARCH_DELAY_MS)
            globalResults = globalResults.copy(events = vm.searchEvents(query))
        }
        if (files) {
            if (!contacts && !events) delay(CONTACT_SEARCH_DELAY_MS)
            globalResults = globalResults.copy(files = vm.searchFiles(query))
        }
        if (notes || todos) {
            if (!contacts && !events && !files) delay(CONTACT_SEARCH_DELAY_MS)
            globalResults = globalResults.copy(
                notes = if (notes) vm.searchNotes(query) else emptyList(),
                todos = if (todos) vm.searchTodos(query) else emptyList(),
            )
        }
        if (messages) {
            if (!contacts && !events && !files && !notes && !todos) delay(CONTACT_SEARCH_DELAY_MS)
            globalResults = globalResults.copy(messages = vm.searchMessages(query))
        }
        if (fdroid) {
            if (!contacts && !events && !files && !notes && !todos && !messages) delay(CONTACT_SEARCH_DELAY_MS)
            globalResults = globalResults.copy(fdroid = vm.searchFdroid(query))
        }
    }
    return SearchState(searchResults, answers, globalResults, recentSearches, roll = { rollSeed++ })
}

/** The contacts are looked for once the typing has paused this long. */
private const val CONTACT_SEARCH_DELAY_MS = 220L

/** How many settings of Android, settings of the launcher and tiles of Start the search lists, at most: the best ones. */
private const val MAX_SETTING_RESULTS = 6
private const val MAX_TILE_RESULTS = 5
private const val CURRENCY_DELAY_MS = 350L
