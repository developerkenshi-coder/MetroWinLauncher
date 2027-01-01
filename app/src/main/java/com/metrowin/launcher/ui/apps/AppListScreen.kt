package com.metrowin.launcher.ui.apps

import com.metrowin.launcher.ui.tablet.dragOut
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.draw.drawWithContent
import com.metrowin.launcher.ui.anim.featherIn
import com.metrowin.launcher.ui.components.scrollIndicator
import com.metrowin.launcher.ui.components.pageSide
import com.metrowin.launcher.data.AppList
import com.metrowin.launcher.data.LaunchPlans
import com.metrowin.launcher.ui.anim.MotionStyle
import com.metrowin.launcher.data.SystemCommands
import com.metrowin.launcher.ui.components.hideKeyboardWhenGone
import com.metrowin.launcher.ui.anim.metroTween
import com.metrowin.launcher.notifications.NotificationEntry
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import com.metrowin.launcher.data.QuickAnswer
import com.metrowin.launcher.data.TodayAction
import com.metrowin.launcher.data.TodayInfo
import com.metrowin.launcher.data.QuickAnswerActions
import com.metrowin.launcher.data.SearchEngine
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import com.metrowin.launcher.R
import com.metrowin.launcher.model.Glyph
import com.metrowin.launcher.ui.components.GlyphIcon
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.fieldTextStyle
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import java.util.Locale
import com.metrowin.launcher.data.EventMatch
import com.metrowin.launcher.data.MiniLink
import com.metrowin.launcher.data.NoteMatch
import com.metrowin.launcher.data.TodoMatch
import com.metrowin.launcher.data.ClockFormat
import com.metrowin.launcher.data.CalendarSearch
import com.metrowin.launcher.data.FileMatch
import com.metrowin.launcher.data.FileSearch
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.data.AppSection
import com.metrowin.launcher.data.ContactMatch
import com.metrowin.launcher.data.LauncherSettingMatch
import com.metrowin.launcher.data.TileMatch
import com.metrowin.launcher.data.GlobalResults
import com.metrowin.launcher.data.GlobalSearch
import com.metrowin.launcher.data.SystemSetting
import com.metrowin.launcher.model.Launch
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import com.metrowin.launcher.model.AppItem
import com.metrowin.launcher.ui.anim.Motion
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.theme.LocalReduceMotion
import com.metrowin.launcher.ui.components.ReorderSpring
import com.metrowin.launcher.ui.anim.screenTurnstile
import com.metrowin.launcher.ui.components.AppSquare
import com.metrowin.launcher.ui.components.MetroToggle
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.sectionHeader
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalStyle
import com.metrowin.launcher.ui.theme.litFill
import com.metrowin.launcher.ui.theme.onAccent
import com.metrowin.launcher.ui.theme.panel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter

sealed interface ListRow {
    val key: String

    /** The search box at the top of the list. */
    data object Search : ListRow {
        override val key = "search"
    }

    /** The card with the day, the next event, the weather and the reminders, above the search box. */
    data object Today : ListRow {
        override val key = "today"
    }

    data class Header(val letter: String) : ListRow {
        override val key = "header:$letter"
    }

    /** An app. [group] is empty in the alphabetical list and names the group ("f" most used, "n" new) at the top. */
    data class App(val item: AppItem, val group: String = "") : ListRow {
        override val key = if (group.isEmpty()) "app:${item.id}" else "app:$group:${item.id}"
    }

    /** A line of the grid of a wide list (tablets): up to as many apps as there are columns. */
    data class Apps(val items: List<AppItem>, val group: String = "") : ListRow {
        override val key = "apps:$group:${items.first().id}"
    }

    /** What the search box answers by itself: a sum, a conversion, a number to call, a link, a timer. */
    data class Answer(val answer: QuickAnswer) : ListRow {
        override val key = "answer:${answer::class.simpleName}:${answer.hashCode()}"
    }

    /** A search made before, offered while the search box is empty and touched. */
    data class Recent(val query: String) : ListRow {
        override val key = "recent:$query"
    }

    /** The chips under the search box that filter the list by category. */
    data object Categories : ListRow {
        override val key = "categories"
    }

    /** The heading of a group of results that are not apps. */
    data class Section(@param:StringRes val title: Int) : ListRow {
        override val key = "section:$title"
    }

    data class Contact(val match: ContactMatch) : ListRow {
        override val key = "contact:${match.lookupUri}"
    }

    data class Setting(val setting: SystemSetting) : ListRow {
        override val key = "setting:${setting.id}"
    }

    data class Web(val query: String) : ListRow {
        override val key = "web"
    }

    data class Notification(val entry: NotificationEntry) : ListRow {
        override val key = "notification:${entry.key}"
    }

    data class File(val match: FileMatch) : ListRow {
        override val key = "file:${match.uri}"
    }

    data class NoteResult(val match: NoteMatch) : ListRow {
        override val key = "note:${match.id}"
    }

    data class Message(val match: com.metrowin.launcher.messages.Conversation) : ListRow {
        override val key = "message:${match.threadId}"
    }

    data class TodoResult(val match: TodoMatch) : ListRow {
        override val key = "todo:${match.id}"
    }

    /** An app of the F-Droid catalog on the phone (F364), and the offer to look for the words in F-Droid (F368). */
    data class FdroidApp(val match: com.metrowin.launcher.data.FdroidMatch) : ListRow {
        override val key = "fdroid:${match.id}"
    }

    data class FdroidSearch(val query: String) : ListRow {
        override val key = "fdroidsearch"
    }

    /** The row that opens the map for an address, a place, coordinates or a link of a map. */
    data class MapsRow(val match: com.metrowin.launcher.data.MapsMatch) : ListRow {
        override val key = "maps"
    }

    data class Event(val match: EventMatch) : ListRow {
        override val key = "event:${match.eventId}:${match.startMillis}"
    }

    /** A setting of the launcher itself (or a whole section of them): touching it opens the settings where it is. */
    data class LauncherSetting(val match: LauncherSettingMatch) : ListRow {
        override val key = "lsetting:${match.key}"
    }

    /** The line at the end of the plain list that shows (or puts away again) the apps the user hid; [open] says which. */
    data class HiddenToggle(val count: Int, val open: Boolean) : ListRow {
        override val key = "hidden:toggle"
    }

    /** A note, a list, a countdown or a site pinned to Start. */
    data class Tile(val match: TileMatch) : ListRow {
        override val key = "tile:${match.item.id}"
    }
}

/**
 * The alphabetical app list flattened into rows: a letter header, then the apps under it. Above the letters: the chips of
 * the [lists], the apps opened last ([recent]), the ones opened most often ([frequent]) and the ones installed lately ([fresh]), when there are any.
 */
@Immutable
class AppListModel(
    sections: List<AppSection>,
    frequent: List<AppItem> = emptyList(),
    fresh: List<AppItem> = emptyList(),
    /** The lists of the chips: null hides the row, even none (only "all" and "+") shows it. */
    lists: List<AppList>? = null,
    /** The Today card goes above the search box. */
    today: Boolean = false,
    /** The apps opened last, newest first; empty (the default) leaves the group out. */
    recent: List<AppItem> = emptyList(),
    /** More than one (wide lists of tablets): the apps go side by side under their letter. */
    val columns: Int = 1,
) {
    /** How many rows come before the first one that belongs to the apps: the search box, and the Today card when there is one. */
    val head: Int = if (today) 2 else 1

    val rows: List<ListRow> = grid(buildList {
        if (today) add(ListRow.Today)
        add(ListRow.Search)
        if (lists != null) add(ListRow.Categories)
        if (recent.isNotEmpty()) {
            add(ListRow.Section(R.string.list_recent))
            recent.forEach { add(ListRow.App(it, GROUP_RECENT)) }
        }
        if (frequent.isNotEmpty()) {
            add(ListRow.Section(R.string.list_frequent))
            frequent.forEach { add(ListRow.App(it, GROUP_FREQUENT)) }
        }
        if (fresh.isNotEmpty()) {
            add(ListRow.Section(R.string.list_new))
            fresh.forEach { add(ListRow.App(it, GROUP_NEW)) }
        }
        sections.forEach { section ->
            add(ListRow.Header(section.key))
            section.items.forEach { add(ListRow.App(it)) }
        }
    })

    private fun grid(plain: List<ListRow>): List<ListRow> {
        if (columns <= 1) return plain
        val out = ArrayList<ListRow>()
        val run = ArrayList<ListRow.App>()
        fun flush() {
            run.chunked(columns).forEach { line -> out += ListRow.Apps(line.map { it.item }, line[0].group) }
            run.clear()
        }
        plain.forEach { row ->
            if (row is ListRow.App) {
                if (run.isNotEmpty() && run[0].group != row.group) flush()
                run += row
            } else {
                flush()
                out += row
            }
        }
        flush()
        return out
    }
    val headerIndex: Map<String, Int> =
        rows.withIndex().filter { it.value is ListRow.Header }.associate { (it.value as ListRow.Header).letter to it.index }
    val letters: Set<String> get() = headerIndex.keys

    /**
     * The list while the search box is touched and there are searches to offer: the chips stay right under the box, the searches made
     * before come next, and the list follows them.
     */
    fun withRecents(recent: List<String>): List<ListRow> =
        rows.take(head) + rows.filter { it === ListRow.Categories } + ListRow.Section(R.string.search_section_recent) +
            recent.map { ListRow.Recent(it) } + rows.drop(head).filter { it !== ListRow.Categories }

    /** Position of the row of app [id], or null when the list does not show it. */
    fun indexOfApp(id: String): Int? = rows.indexOfFirst {
        (it is ListRow.App && it.group.isEmpty() && it.item.id == id) || (it is ListRow.Apps && it.group.isEmpty() && it.items.any { app -> app.id == id })
    }.takeIf { it >= 0 }

    companion object {
        const val GROUP_FREQUENT = "f"
        const val GROUP_NEW = "n"
        const val GROUP_RECENT = "r"
    }
}

/** An app row that glows for a moment: where the star of the jump list took you. [token] makes a repeat glow again. */
@Immutable
data class ListHighlight(val appId: String, val token: Int)

/** Whether the list is the compact one: smaller squares and tighter rows. */
val LocalCompactList = staticCompositionLocalOf { false }

private val RowHeight: Dp @Composable get() = if (LocalCompactList.current) 48.dp else 64.dp
private val SquareSize: Dp @Composable get() = if (LocalCompactList.current) 38.dp else 52.dp

/**
 * The Windows Phone app list: every app in alphabetical order under its letter. Tapping a letter
 * opens the jump list. Rows swing in like a turnstile when the page opens and swing out when an app
 * is launched.
 *
 * [replayToken] restarts the entrance, used after the jump list moves the list somewhere else.
 */
@Composable
fun AppListScreen(
    model: AppListModel,
    listState: LazyListState,
    replayToken: Int,
    exiting: Boolean,
    onLaunch: (AppItem) -> Unit,
    onLongPress: (item: AppItem, top: Float, height: Float) -> Unit,
    onHeaderClick: () -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    results: List<AppItem>,
    modifier: Modifier = Modifier,
    highlight: ListHighlight? = null,
    /** What the search finds besides apps: contacts, screens of the Android settings, a web search. */
    global: GlobalResults = GlobalResults.Empty,
    /** Bumped to put the cursor in the search box (and show the keyboard), as the "search the apps" gesture asks. */
    searchFocus: Int = 0,
    /** The box took the focus asked by [searchFocus]: the caller drops the request, so a box composed again later does not ask for the keyboard once more. */
    onSearchFocusDone: () -> Unit = {},
    /** Shown as a microphone in the search box while it is empty; null for no microphone. */
    onVoice: (() -> Unit)? = null,
    /** The button next to the search box that starts picking several apps to put on Start together; null leaves it out. */
    onSelect: (() -> Unit)? = null,
    /** The lists of the chips under the search box (the model decides whether they show), the chosen one, a choice, "new list" and a long press on a list. */
    lists: List<AppList> = emptyList(),
    selectedList: String? = null,
    onList: (String?) -> Unit = {},
    onNewList: () -> Unit = {},
    onListLongPress: (AppList) -> Unit = {},
    /** What the search box answers by itself for the typed text, and what touching an answer does. */
    answers: List<QuickAnswer> = emptyList(),
    onAnswer: (QuickAnswer) -> Unit = {},
    /** What touching a setting of the launcher found by the search does: the caller opens the settings there. */
    onOpenSetting: (LauncherSettingMatch) -> Unit = {},
    /** A notification that waits, found by the search. */
    onOpenNotification: (NotificationEntry) -> Unit = {},
    /** The searches made before, offered while the box is touched and empty; the way to forget them. */
    recentSearches: List<String> = emptyList(),
    onClearRecents: () -> Unit = {},
    /** The web search engine the row that offers a web search uses. */
    engine: SearchEngine = SearchEngine.DuckDuckGo,
    /** The search was confirmed from the keyboard. */
    onSearchSubmit: (String) -> Unit = {},
    /** Smaller squares and tighter rows. */
    compact: Boolean = false,
    /** A touch on a contact found by digits (the smart dial) calls its number. */
    onDial: (String) -> Unit = {},
    /** What the Today card (the model decides whether it shows) tells, and what a touch on one of its lines does. */
    today: TodayInfo? = null,
    onToday: (TodayAction) -> Unit = {},
    /** The apps picked to pin together (a touch picks or drops one); null when nothing is being picked. */
    picked: Set<String>? = null,
    /** A double tap on an empty spot of the list (a row that takes the touch does not count); null leaves it out. */
    onDoubleTap: (() -> Unit)? = null,
    /** The apps the user hid, and whether they are shown now; null (or none hidden) leaves the line that shows them out. A touch on the line calls [onToggleHidden]. */
    hiddenApps: List<AppItem> = emptyList(),
    hiddenOpen: Boolean = false,
    onToggleHidden: () -> Unit = {},
    /** The state of an on/off setting of the launcher found by the search (by its id), or null when it is not one that can be flipped there. */
    settingState: (String) -> Boolean? = { null },
    /** Flips such a setting without opening its page. */
    onFlipSetting: (String, Boolean) -> Unit = { _, _ -> },
    /** The search box stays at the top while the list scrolls under it (tablets). */
    pinnedSearch: Boolean = false,
    /** Where on the screen (pixels of the window) the letter header just touched is, told before [onHeaderClick]. */
    onHeaderAt: (Offset) -> Unit = {},
) {
    // The camera hole counts at the top too: with the status bar turned off the bar leaves no room, the hole is still there.
    val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout.only(WindowInsetsSides.Top)).asPaddingValues()
    val buttons = com.metrowin.launcher.ui.components.navigationButtonsRoom()
    val bottomInset = (insets.calculateBottomPadding() - buttons).coerceAtLeast(0.dp)
    // In landscape the camera cutout sits on a side.
    val sides = WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal).asPaddingValues()
    val direction = LocalLayoutDirection.current
    // While searching the list is just the matches, without letter headers, followed by what else was found.
    var searchFocused by remember { mutableStateOf(false) }
    val rows = remember(model, query, results, global, answers, recentSearches, searchFocused, hiddenApps, hiddenOpen) {
        if (query.isBlank()) {
            if (searchFocused && recentSearches.isNotEmpty()) {
                // The chips come right under the box, the searches made before under them; the list stays below.
                model.withRecents(recentSearches)
            } else if (hiddenApps.isEmpty()) {
                model.rows
            } else {
                model.rows + ListRow.HiddenToggle(hiddenApps.size, hiddenOpen) + if (hiddenOpen) hiddenApps.map { ListRow.App(it, "h") } else emptyList()
            }
        } else {
            buildList {
                add(ListRow.Search)
                answers.forEach { add(ListRow.Answer(it)) }
                results.forEach { add(ListRow.App(it)) }
                if (global.launcherSettings.isNotEmpty()) {
                    add(ListRow.Section(R.string.search_section_launcher))
                    global.launcherSettings.forEach { add(ListRow.LauncherSetting(it)) }
                }
                if (global.tiles.isNotEmpty()) {
                    add(ListRow.Section(R.string.search_section_tiles))
                    global.tiles.forEach { add(ListRow.Tile(it)) }
                }
                if (global.contacts.isNotEmpty()) {
                    add(ListRow.Section(R.string.search_section_contacts))
                    global.contacts.forEach { add(ListRow.Contact(it)) }
                }
                if (global.settings.isNotEmpty()) {
                    add(ListRow.Section(R.string.search_section_settings))
                    global.settings.forEach { add(ListRow.Setting(it)) }
                }
                if (global.events.isNotEmpty()) {
                    add(ListRow.Section(R.string.search_section_events))
                    global.events.forEach { add(ListRow.Event(it)) }
                }
                if (global.notes.isNotEmpty()) {
                    add(ListRow.Section(R.string.search_section_notes))
                    global.notes.forEach { add(ListRow.NoteResult(it)) }
                }
                if (global.todos.isNotEmpty()) {
                    add(ListRow.Section(R.string.search_section_todos))
                    global.todos.forEach { add(ListRow.TodoResult(it)) }
                }
                if (global.fdroid.isNotEmpty() || global.fdroidSearch != null) {
                    add(ListRow.Section(R.string.search_section_fdroid))
                    global.fdroid.forEach { add(ListRow.FdroidApp(it)) }
                    global.fdroidSearch?.let { add(ListRow.FdroidSearch(it)) }
                }
                if (global.messages.isNotEmpty()) {
                    add(ListRow.Section(R.string.search_section_messages))
                    global.messages.forEach { add(ListRow.Message(it)) }
                }
                if (global.notifications.isNotEmpty()) {
                    add(ListRow.Section(R.string.search_section_notifications))
                    global.notifications.forEach { add(ListRow.Notification(it)) }
                }
                if (global.files.isNotEmpty()) {
                    add(ListRow.Section(R.string.search_section_files))
                    global.files.forEach { add(ListRow.File(it)) }
                }
                global.webQuery?.let {
                    add(ListRow.Section(R.string.search_section_web))
                    add(ListRow.Web(it))
                }
                // After the web, so that the keyboard's confirm still opens the web search first.
                global.maps?.let {
                    add(ListRow.Section(R.string.search_section_maps))
                    add(ListRow.MapsRow(it))
                }
            }
        }
    }
    // Scrolling the list puts the keyboard away, and a new search starts from the top.
    val focus = LocalFocusManager.current
    LaunchedEffect(listState, focus) {
        snapshotFlow { listState.isScrollInProgress }.filter { it }.collect { focus.clearFocus() }
    }
    LaunchedEffect(query) { listState.scrollToItem(0) }
    // A fresh request for the search box (the double touch above Start, the double press of the home button, the
    // search button of the navigation bar): a list left scrolled down composes no search row, and the request
    // would wait unheard before it. The scroll goes back to the top first, where the box is.
    LaunchedEffect(searchFocus) {
        if (searchFocus > 0) listState.scrollToItem(0)
    }
    // What a touch on a row does. One definition, used by the rows themselves and by the confirm of the keyboard, which
    // opens the first row as its touch would.
    val activate: (ListRow) -> Unit = { row ->
        when (row) {
            is ListRow.App -> onLaunch(row.item)
            is ListRow.Answer -> onAnswer(row.answer)
            is ListRow.Recent -> onQueryChange(row.query)
            is ListRow.Contact -> {
                val number = row.match.number
                if (number != null) onDial(number) else onLaunch(AppItem("search:contact", row.match.name, Launch.Link(row.match.lookupUri)))
            }
            is ListRow.Setting -> onLaunch(AppItem("search:setting", row.setting.label, Launch.Action(row.setting.action)))
            is ListRow.Web -> onLaunch(AppItem("search:web", row.query, Launch.Link(GlobalSearch.webUrl(row.query, engine))))
            is ListRow.LauncherSetting -> onOpenSetting(row.match)
            is ListRow.Tile -> onLaunch(row.match.item)
            is ListRow.Notification -> onOpenNotification(row.entry)
            is ListRow.File -> onLaunch(AppItem("search:file", row.match.name, Launch.Link(row.match.uri)))
            is ListRow.NoteResult -> onLaunch(AppItem("search:note", row.match.title, Launch.Link(MiniLink.note(row.match.id))))
            is ListRow.Message -> onLaunch(AppItem("search:message", row.match.title, Launch.Link(MiniLink.sms(row.match.address))))
            is ListRow.TodoResult -> onLaunch(AppItem("search:todo", row.match.text, Launch.Link(MiniLink.todo(row.match.id))))
            is ListRow.FdroidApp -> onLaunch(AppItem("search:fdroid", row.match.name, Launch.Link(MiniLink.fdroid(row.match.id))))
            is ListRow.FdroidSearch -> onLaunch(AppItem("search:fdroid", row.query, Launch.Link(MiniLink.fdroidSearch(row.query))))
            is ListRow.MapsRow -> onLaunch(AppItem("search:maps", row.match.text, Launch.Link(MiniLink.maps(row.match.text))))
            is ListRow.Event -> onLaunch(AppItem("search:event", row.match.title, Launch.Link(CalendarSearch.uri(row.match.eventId))))
            is ListRow.HiddenToggle -> onToggleHidden()
            ListRow.Search, ListRow.Today, ListRow.Categories, is ListRow.Header, is ListRow.Section, is ListRow.Apps -> Unit
        }
    }
    // A list that changes its columns (the screen turned, the window resized) stays on the same app: the line numbers are not the same any more.
    val firstShown = remember { arrayOfNulls<String>(1) }
    LaunchedEffect(model.columns) {
        val index = firstShown[0]?.let(model::indexOfApp) ?: return@LaunchedEffect
        listState.scrollToItem(index)
    }
    LaunchedEffect(rows) {
        snapshotFlow { listState.firstVisibleItemIndex }.collect { i ->
            firstShown[0] = when (val row = rows.getOrNull(i)) {
                is ListRow.App -> row.item.id.takeIf { row.group.isEmpty() }
                is ListRow.Apps -> row.items[0].id.takeIf { row.group.isEmpty() }
                else -> null
            }
        }
    }
    val searchRow: @Composable () -> Unit = {
        SearchRow(query, onQueryChange, searchFocus, onSearchFocusDone, onVoice, onSelect, onFocusChange = { searchFocused = it }, onSubmit = { typed ->
            onSearchSubmit(typed)
            // The confirm of the keyboard opens the first row, as a touch on it would (in a pick of apps, it
            // picks that one). With nothing typed there is no result, and the plain list is not one.
            if (query.isNotBlank()) rows.firstOrNull { it.isActionable() }?.let(activate)
        })
    }
    val glide = LocalStyle.current.isClassic && !LocalReduceMotion.current
    // Rows composed within this window after the page opens animate in; rows that scroll into view later do not.
    val openedAt = remember(replayToken) { System.nanoTime() }

    // The word searched for is in the accent colour in the results of every style; only the classic look has them come in one after the other.
    CompositionLocalProvider(LocalCompactList provides compact, LocalSearchQuery provides query, LocalSearchFeather provides (LocalStyle.current.isClassic && query.isNotBlank())) {
    val currentDoubleTap by rememberUpdatedState(onDoubleTap)
    Box(modifier.fillMaxSize().padding(bottom = buttons).then(if (onDoubleTap != null) Modifier.pointerInput(Unit) { detectTapGestures(onDoubleTap = { currentDoubleTap?.invoke() }) } else Modifier)) {
    Column(Modifier.fillMaxSize().padding(top = insets.calculateTopPadding())) {
    if (pinnedSearch) {
        Box(Modifier.padding(start = sides.calculateStartPadding(direction), end = sides.calculateEndPadding(direction), top = 12.dp)) { searchRow() }
    }
    LazyColumn(
        state = listState,
        // The top inset shrinks the list itself, not its content padding: a sticky heading sticks to the top of the list and
        // ignores the content padding, so it would sit under the status bar and cover the first row.
        modifier = Modifier.weight(1f).fillMaxWidth().scrollIndicator(listState),
        contentPadding = PaddingValues(
            start = sides.calculateStartPadding(direction),
            end = sides.calculateEndPadding(direction),
            top = 12.dp,
            bottom = bottomInset + 12.dp,
        ),
    ) {
        rows.forEachIndexed { index, row ->
            if (row is ListRow.Header) {
                sectionHeader(row.key, onClick = onHeaderClick, animated = glide) {
                    var at by remember { mutableStateOf(Offset.Zero) }
                    val touch = { onHeaderAt(at); onHeaderClick() }
                    Box(Modifier.onGloballyPositioned { at = it.positionInWindow() }) { HeaderRow(row.letter, index, listState, openedAt, exiting, touch) }
                }
                return@forEachIndexed
            }
            val content: @Composable () -> Unit = {
            when (row) {
                ListRow.Today -> if (today != null) TodayCard(today, index, listState, openedAt, exiting, onToday)
                ListRow.Search -> if (!pinnedSearch) searchRow()
                is ListRow.Answer -> AnswerRow(row.answer, index, listState, openedAt, exiting) { activate(row) }
                is ListRow.Recent -> ResultRow(
                    Glyph.Search, row.query, null, index, listState, openedAt, exiting, tag = "recent:${row.query}",
                ) { activate(row) }
                ListRow.Categories -> ListChips(lists, selectedList, onList, onNewList, onListLongPress)
                is ListRow.HiddenToggle -> ResultRow(
                    Glyph.Lock, stringResource(if (row.open) R.string.apps_hidden_put_away else R.string.apps_hidden_show, row.count), null,
                    index, listState, openedAt, exiting, tag = "hidden:toggle",
                ) { activate(row) }
                is ListRow.Header -> Unit
                is ListRow.App -> AppRow(
                    row.item, index, listState, openedAt, exiting, onLaunch, onLongPress,
                    highlight?.takeIf { it.appId == row.item.id && row.group.isEmpty() }, row.group,
                    picked = picked != null && row.item.id in picked,
                )
                is ListRow.Apps -> Row(Modifier.fillMaxWidth()) {
                    row.items.forEach { item ->
                        Box(Modifier.weight(1f)) {
                            AppRow(
                                item, index, listState, openedAt, exiting, onLaunch, onLongPress,
                                highlight?.takeIf { it.appId == item.id && row.group.isEmpty() }, row.group,
                                picked = picked != null && item.id in picked,
                            )
                        }
                    }
                    repeat(model.columns - row.items.size) { Spacer(Modifier.weight(1f)) }
                }
                is ListRow.Section -> SectionRow(row.title, if (row.title == R.string.search_section_recent) onClearRecents else null)
                is ListRow.Contact -> ResultRow(
                    if (row.match.number != null) Glyph.Phone else Glyph.People, row.match.name,
                    row.match.number ?: stringResource(R.string.search_contact_subtitle), index, listState, openedAt, exiting,
                    tag = "result:contact:${row.match.lookupUri}",
                ) { activate(row) }
                is ListRow.Setting -> ResultRow(
                    row.setting.glyph, row.setting.label, stringResource(R.string.search_setting_subtitle), index, listState, openedAt, exiting,
                    tag = "result:setting:${row.setting.id}", accent = true,
                ) { activate(row) }
                is ListRow.Web -> ResultRow(
                    Glyph.Globe, stringResource(R.string.search_web_for, row.query, engine.label), null, index, listState, openedAt, exiting,
                    tag = "result:web", accent = true,
                ) { activate(row) }
                is ListRow.LauncherSetting -> {
                    val settingId = row.match.id
                    val state = settingId?.let(settingState)
                    ResultRow(
                        Glyph.Settings, row.match.title, row.match.where, index, listState, openedAt, exiting,
                        tag = "result:lsetting:${row.match.key}", accent = true,
                        trailing = if (settingId != null && state != null) {
                            {
                                // The switch is flipped here; a touch on the rest of the row opens the page.
                                MetroToggle(
                                    "", state, { on -> onFlipSetting(settingId, on) },
                                    Modifier.width(TOGGLE_ROOM).testTag("result:lsetting:toggle:$settingId").semantics { contentDescription = row.match.title },
                                )
                            }
                        } else {
                            null
                        },
                    ) { activate(row) }
                }
                is ListRow.Tile -> ResultRow(
                    row.match.item.glyph ?: Glyph.Star, row.match.item.label, row.match.snippet ?: stringResource(R.string.search_tile_subtitle),
                    index, listState, openedAt, exiting, tag = "result:tile:${row.match.item.id}",
                ) { activate(row) }
                is ListRow.Notification -> ResultRow(
                    Glyph.Bell, row.entry.title.ifBlank { row.entry.text }, row.entry.text.takeIf { row.entry.title.isNotBlank() },
                    index, listState, openedAt, exiting, tag = "result:notification:${row.entry.key}",
                ) { activate(row) }
                is ListRow.File -> ResultRow(
                    row.match.type.glyph, row.match.name,
                    stringResource(row.match.type.label) + " · " + FileSearch.sizeText(row.match.size),
                    index, listState, openedAt, exiting, tag = "result:file:${row.match.uri}", accent = true,
                ) { activate(row) }
                is ListRow.Event -> ResultRow(
                    Glyph.Calendar, row.match.title, eventWhen(row.match), index, listState, openedAt, exiting,
                    tag = "result:event:${row.match.eventId}", accent = true,
                ) { activate(row) }
                // The square of a mini app's result is the one of the app: its glyph, in the accent colour.
                is ListRow.NoteResult -> ResultRow(
                    Glyph.Notes, row.match.title, row.match.snippet.takeIf { it.isNotBlank() }, index, listState, openedAt, exiting,
                    tag = "result:note:${row.match.id}", accent = true,
                ) { activate(row) }
                is ListRow.Message -> ResultRow(
                    Glyph.Messaging, row.match.title, row.match.snippet.takeIf { it.isNotBlank() }, index, listState, openedAt, exiting,
                    tag = "result:message:${row.match.threadId}", accent = true,
                ) { activate(row) }
                is ListRow.TodoResult -> ResultRow(
                    Glyph.Todo, row.match.text, row.match.list.takeIf { it.isNotBlank() }, index, listState, openedAt, exiting,
                    tag = "result:todo:${row.match.id}", accent = true,
                ) { activate(row) }
                is ListRow.FdroidApp -> ResultRow(
                    Glyph.FDroid, row.match.name, row.match.summary.takeIf { it.isNotBlank() }, index, listState, openedAt, exiting,
                    tag = "result:fdroid:${row.match.id}", accent = true,
                ) { activate(row) }
                is ListRow.FdroidSearch -> ResultRow(
                    Glyph.FDroid, stringResource(R.string.search_fdroid_for, row.query), null, index, listState, openedAt, exiting,
                    tag = "result:fdroidsearch", accent = true,
                ) { activate(row) }
                is ListRow.MapsRow -> ResultRow(
                    Glyph.Maps, stringResource(if (row.match.point) R.string.search_maps_open else R.string.search_maps_for, row.match.text), null, index, listState, openedAt, exiting,
                    tag = "result:maps", accent = true,
                ) { activate(row) }
            }
            }
            // The headings of the results stay at the top while their results scroll under them (not those of the plain list: they would never leave).
            if (query.isNotBlank() && row is ListRow.Section) {
                stickyHeader(key = row.key, contentType = row::class) { Box(Modifier.background(LocalMetroColors.current.background)) { content() } }
            } else {
                item(key = row.key, contentType = row::class) {
                    // A new order (by name, by use) is a reshuffle you see: the rows glide to their places, the groups with them.
                    Box(if (glide) Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null, placementSpec = ReorderSpring) else Modifier) { content() }
                }
            }
        }
    }
    }
    // Where the list is, as a letter at the edge that can be dragged; only for the plain list, whose rows are the model's.
    if (query.isBlank() && !(searchFocused && recentSearches.isNotEmpty())) {
        val headers = remember(model) { model.headerIndex.entries.map { it.value to it.key }.sortedBy { it.first } }
        AlphaScroller(
            listState, headers, rows.size,
            top = insets.calculateTopPadding() + 12.dp, bottom = bottomInset + 12.dp,
            modifier = Modifier.padding(end = sides.calculateEndPadding(direction)),
        )
    }
    }
    }
}

/**
 * Whether touching the row opens something, which the confirm of the keyboard can do too: the search box, the headings,
 * the chips and the card of today do not, and neither does a search made before (it only puts its text in the box).
 */
private fun ListRow.isActionable(): Boolean = when (this) {
    is ListRow.App, is ListRow.Answer, is ListRow.Contact, is ListRow.Setting, is ListRow.Web,
    is ListRow.LauncherSetting, is ListRow.Tile, is ListRow.Notification, is ListRow.File, is ListRow.Event, is ListRow.NoteResult, is ListRow.TodoResult, is ListRow.Message, is ListRow.FdroidApp, is ListRow.FdroidSearch, is ListRow.MapsRow -> true
    ListRow.Search, ListRow.Today, ListRow.Categories, is ListRow.Header, is ListRow.Section, is ListRow.Recent, is ListRow.HiddenToggle, is ListRow.Apps -> false
}

/** "Thu 12 November, 15:30" (or without the time for an event of the whole day), in the language and clock of the phone. */
@Composable
private fun eventWhen(event: EventMatch): String = momentText(event.startMillis, event.allDay)

/** A moment as the list says it: the date and the time of the day, in the language and the clock of the phone. [allDay] has no time. */
@Composable
private fun momentText(millis: Long, allDay: Boolean): String {
    val context = androidx.compose.ui.platform.LocalContext.current
    val locale = Locale.getDefault()
    val day = java.time.Instant.ofEpochMilli(millis).atZone(if (allDay) java.time.ZoneOffset.UTC else java.time.ZoneId.systemDefault())
    val date = ClockFormat.date(day.toLocalDate(), locale)
    if (allDay) return date
    val is24 = android.text.format.DateFormat.is24HourFormat(context)
    val meridiem = ClockFormat.meridiem(day.toLocalTime(), is24, locale)
    return date + ", " + ClockFormat.time(day.toLocalTime(), is24, locale) + if (meridiem.isEmpty()) "" else " $meridiem"
}

private const val GLOW_START = 0.5f
private const val PICKED_ALPHA = 0.45f
private const val GLOW_MS = 1_400

private fun isEntering(openedAt: Long) = System.nanoTime() - openedAt < ENTRY_WINDOW_NANOS

private const val ENTRY_WINDOW_NANOS = 700_000_000L

/** 1 = turned away, 0 = facing the screen. Handles both the entrance and the exit of a row. */
@Composable
internal fun rememberRowAway(index: Int, listState: LazyListState, openedAt: Long, exiting: Boolean, tapped: Boolean = false): Animatable<Float, *> {
    // A replay (openedAt changes) builds a new Animatable that starts turned away, so no frame shows the row in place.
    val away = remember(openedAt) { Animatable(if (isEntering(openedAt)) 1f else 0f) }
    LaunchedEffect(away) {
        if (away.value < 1f) return@LaunchedEffect
        val row = (index - listState.firstVisibleItemIndex).coerceIn(0, 14)
        delay(if (MotionStyle.original) LaunchPlans.inDelay(row) else row * 26L)
        if (MotionStyle.original) {
            away.animateTo(0f, metroTween(durationMillis = LaunchPlans.ORIGINAL_IN_MS, easing = Motion.ExpoOut))
        } else {
            away.animateTo(0f, metroTween(durationMillis = 380, easing = Motion.Decelerate))
        }
    }
    LaunchedEffect(exiting, away) {
        if (!exiting) return@LaunchedEffect
        val row = (index - listState.firstVisibleItemIndex).coerceIn(0, 14)
        // The row that was touched leaves after all the others.
        delay(if (MotionStyle.original) LaunchPlans.outDelay(row, tapped) else (if (tapped) 15 else row) * 14L)
        if (MotionStyle.original) {
            away.animateTo(1f, metroTween(durationMillis = LaunchPlans.ORIGINAL_OUT_MS, easing = Motion.ExpoIn))
        } else {
            away.animateTo(1f, metroTween(durationMillis = 220, easing = Motion.Accelerate))
        }
    }
    return away
}

/** The search box: a flat surface with a magnifier, the typed text and a button to clear it. */
@Composable
private fun SearchRow(
    query: String,
    onQueryChange: (String) -> Unit,
    focusToken: Int,
    onFocusDone: () -> Unit,
    onVoice: (() -> Unit)?,
    onSelect: (() -> Unit)? = null,
    onFocusChange: (Boolean) -> Unit = {},
    onSubmit: (String) -> Unit = {},
) {
    val colors = LocalMetroColors.current
    val focus = LocalFocusManager.current
    val requester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(focusToken) {
        if (focusToken > 0) {
            requester.requestFocus()
            keyboard?.show()
            onFocusDone()
        }
    }
    val currentChange by rememberUpdatedState(onQueryChange)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = pageSide(12.dp), vertical = 4.dp)
            .height(52.dp)
            .panel(LocalStyle.current.innerShape)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The search button of Windows Phone: a round lens in a ring. Touched, it puts the cursor in the box, or searches what is typed.
        val searchLabel = stringResource(R.string.search_apps)
        Box(
            Modifier.size(38.dp).border(2.dp, colors.subtle, CircleShape).clip(CircleShape)
                .metroPress(onClick = {
                    if (query.isEmpty()) { requester.requestFocus(); keyboard?.show() } else { onSubmit(query); focus.clearFocus() }
                })
                .semantics { contentDescription = searchLabel }.testTag("search:button"),
            contentAlignment = Alignment.Center,
        ) { GlyphIcon(Glyph.Search, 20.dp, color = colors.subtle) }
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) MetroText(stringResource(R.string.search_apps), size = 20.sp, color = colors.subtle)
            // A query set from outside (typed on Start) leaves the cursor after it.
            var field by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(query, androidx.compose.ui.text.TextRange(query.length))) }
            if (field.text != query) field = androidx.compose.ui.text.input.TextFieldValue(query, androidx.compose.ui.text.TextRange(query.length))
            BasicTextField(
                value = field,
                onValueChange = { field = it; onQueryChange(it.text) },
                singleLine = true,
                textStyle = fieldTextStyle(colors.foreground, 20.sp),
                cursorBrush = SolidColor(LocalAccent.current),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    onSubmit(query)
                    focus.clearFocus()
                }),
                modifier = Modifier.fillMaxWidth().testTag("search:field").focusRequester(requester).onFocusChanged { onFocusChange(it.isFocused) }.hideKeyboardWhenGone(),
            )
        }
        if (query.isNotEmpty()) {
            Canvas(
                Modifier
                    .size(34.dp)
                    .pointerInput(Unit) { detectTapGestures { currentChange("") } }
                    .padding(10.dp),
            ) {
                val stroke = 2.dp.toPx()
                drawLine(colors.subtle, Offset(0f, 0f), Offset(size.width, size.height), stroke, StrokeCap.Round)
                drawLine(colors.subtle, Offset(size.width, 0f), Offset(0f, size.height), stroke, StrokeCap.Round)
            }
        } else {
            if (onSelect != null) {
                val description = stringResource(R.string.menu_select)
                Box(
                    Modifier.size(48.dp).metroPress(onClick = onSelect).semantics { contentDescription = description }.testTag("search:select"),
                    contentAlignment = Alignment.Center,
                ) {
                    // Two squares, the first one ticked: pick several apps.
                    Canvas(Modifier.size(22.dp)) {
                        val u = size.width / 8f
                        val line = 1.4.dp.toPx()
                        drawRect(colors.subtle, Offset(0f, 0f), androidx.compose.ui.geometry.Size(4.4f * u, 4.4f * u), style = Stroke(line))
                        drawLine(colors.subtle, Offset(0.9f * u, 2.3f * u), Offset(1.9f * u, 3.3f * u), line)
                        drawLine(colors.subtle, Offset(1.9f * u, 3.3f * u), Offset(3.6f * u, 1.2f * u), line)
                        drawRect(colors.subtle, Offset(4.6f * u, 4.6f * u), androidx.compose.ui.geometry.Size(3.4f * u, 3.4f * u), style = Stroke(line))
                    }
                }
            }
            if (onVoice != null) {
                Box(
                    Modifier.size(48.dp).metroPress(onClick = onVoice).testTag("search:voice"),
                    contentAlignment = Alignment.Center,
                ) {
                    GlyphIcon(Glyph.Mic, 24.dp, color = colors.subtle)
                }
            }
        }
    }
}

@Composable
private fun HeaderRow(
    letter: String,
    index: Int,
    listState: LazyListState,
    openedAt: Long,
    exiting: Boolean,
    onClick: () -> Unit,
) {
    val reduced = LocalReduceMotion.current
    val away = rememberRowAway(index, listState, openedAt, exiting)
    Box(
        Modifier
            .fillMaxWidth()
            .height(RowHeight)
            .screenTurnstile(reduced) { away.value }
            .metroPress(onClick = onClick, enabled = !exiting)
            .padding(horizontal = pageSide(12.dp)),
        contentAlignment = Alignment.CenterStart,
    ) {
        // Windows Phone 8.1 draws the letter in a hollow square edged with the accent; the other styles keep it filled.
        val outlined = LocalStyle.current.isClassic
        val square = if (outlined) Modifier.border(2.dp, LocalAccent.current) else Modifier.litFill(true)
        Box(Modifier.size(SquareSize).then(square), contentAlignment = Alignment.Center) {
            MetroText(letter.lowercase(), size = if (LocalCompactList.current) 26.sp else 32.sp, color = if (outlined) LocalMetroColors.current.foreground else onAccent(), modifier = Modifier.semantics { heading() })
        }
    }
}

@Composable
private fun AppRow(
    item: AppItem,
    index: Int,
    listState: LazyListState,
    openedAt: Long,
    exiting: Boolean,
    onLaunch: (AppItem) -> Unit,
    onLongPress: (AppItem, Float, Float) -> Unit,
    highlight: ListHighlight?,
    group: String = "",
    picked: Boolean = false,
) {
    val reduced = LocalReduceMotion.current
    var tapped by remember(openedAt) { mutableStateOf(false) }
    val away = rememberRowAway(index, listState, openedAt, exiting, tapped)
    // The glow starts bright and fades; it is drawn behind the row, only while it lasts.
    val glow = remember { Animatable(0f) }
    LaunchedEffect(highlight) {
        if (highlight == null) return@LaunchedEffect
        glow.snapTo(GLOW_START)
        glow.animateTo(0f, metroTween(durationMillis = GLOW_MS))
    }
    val accent = LocalAccent.current
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    AppRowContent(
        item,
        Modifier
            .testTag(if (group.isEmpty()) "app:${item.id}" else "app:$group:${item.id}")
            .then(if (LocalSearchFeather.current) Modifier.featherIn(index) else Modifier)
            .onGloballyPositioned { coordinates = it }
            .screenTurnstile(reduced) { away.value }
            .drawBehind { if (picked) drawRect(accent.copy(alpha = PICKED_ALPHA)) else if (glow.value > 0f) drawRect(accent.copy(alpha = glow.value)) }
            .dragOut { com.metrowin.launcher.ui.tablet.Dragged.text(item.label, com.metrowin.launcher.ui.tablet.Dragged.Companion.App(item.id)) }
            .metroPress(
                onClick = { tapped = true; onLaunch(item) },
                onLongClick = {
                    coordinates?.takeIf { it.isAttached }?.boundsInRoot()?.let { onLongPress(item, it.top, it.height) }
                },
                enabled = !exiting,
                longClickLabel = stringResource(R.string.a11y_more_options),
            ),
    )
}

/** The lists as chips in a row that scrolls sideways: "all", the lists (a long press renames or deletes one) and "+" for a new one. */
@Composable
private fun ListChips(lists: List<AppList>, selected: String?, onSelect: (String?) -> Unit, onNew: () -> Unit, onLongPress: (AppList) -> Unit) {
    val state = rememberLazyListState()
    LazyRow(
        state = state,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        // A chip cut by the edge fades out: there is more to scroll to.
        modifier = Modifier.fillMaxWidth().testTag("categories")
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                if (state.canScrollForward) drawRect(
                    Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = size.width - 32.dp.toPx(), endX = size.width),
                    blendMode = BlendMode.DstIn,
                )
            },
    ) {
        item(key = "all") { Chip(stringResource(R.string.cat_all), selected == null, "cat:all") { onSelect(null) } }
        items(lists, key = { it.id }) { list ->
            val name = list.name.ifBlank { list.category?.let { stringResource(it.label) }.orEmpty() }
            Chip(name, selected == list.id, "cat:${list.id}", onLongClick = { onLongPress(list) }) { onSelect(if (selected == list.id) null else list.id) }
        }
        item(key = "new") { Chip("+", false, "cat:new", onClick = onNew) }
    }
}

@Composable
private fun Chip(text: String, selected: Boolean, tag: String, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    Box(
        Modifier.testTag(tag).metroPress(onClick = onClick, onLongClick = onLongClick).litFill(selected).padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        MetroText(text, size = 16.sp, weight = FontWeight.Normal, color = if (selected) onAccent() else LocalMetroColors.current.foreground)
    }
}

/** What was searched for, while the list shows its results in the classic look: the rows draw it in the accent colour. */
private val LocalSearchQuery = androidx.compose.runtime.compositionLocalOf { "" }
private val LocalSearchFeather = androidx.compose.runtime.compositionLocalOf { false }

/** The heading of the results that are not apps (contacts, settings, web). */
@Composable
private fun SectionRow(@StringRes title: Int, onClear: (() -> Unit)? = null) {
    Row(
        Modifier.testTag("section:$title").fillMaxWidth().padding(start = pageSide(24.dp), end = pageSide(12.dp), top = 18.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MetroText(stringResource(title), size = 20.sp, color = LocalMetroColors.current.subtle, modifier = Modifier.weight(1f).semantics { heading() })
        if (onClear != null) {
            MetroText(
                stringResource(R.string.search_clear), size = 16.sp, weight = FontWeight.Normal, color = LocalAccent.current,
                modifier = Modifier.testTag("recent:clear").metroPress(onClick = onClear).padding(8.dp),
            )
        }
    }
}

private const val MAX_SHOWN_DAYS = 2_000_000L

/** A sum, a conversion, a number, a link, a timer: what it says and what touching it does, in an accent square. */
@Composable
private fun AnswerRow(answer: QuickAnswer, index: Int, listState: LazyListState, openedAt: Long, exiting: Boolean, onClick: () -> Unit) {
    val (glyph, title, subtitle) = when (answer) {
        is QuickAnswer.Calculation -> Triple(Glyph.Calculator, answer.result, "${answer.expression} · ${stringResource(R.string.answer_copy)}")
        is QuickAnswer.Conversion -> Triple(Glyph.Calculator, answer.text, stringResource(R.string.answer_copy))
        is QuickAnswer.Call -> Triple(Glyph.Phone, stringResource(R.string.answer_call, answer.number), null)
        is QuickAnswer.Message -> Triple(Glyph.Messaging, stringResource(R.string.answer_message, answer.number), null)
        is QuickAnswer.Link -> Triple(Glyph.Globe, stringResource(R.string.answer_open, answer.shown), null)
        is QuickAnswer.Email -> Triple(Glyph.Mail, stringResource(R.string.answer_email, answer.address), null)
        is QuickAnswer.Timer -> Triple(Glyph.Alarm, stringResource(R.string.answer_timer, QuickAnswerActions.length(answer.seconds)), null)
        is QuickAnswer.Alarm -> Triple(Glyph.Alarm, stringResource(R.string.answer_alarm, QuickAnswerActions.clock(answer.hour, answer.minute)), null)
        is QuickAnswer.Currency -> Triple(Glyph.Calculator, answer.text, stringResource(R.string.answer_currency_subtitle, answer.ratesDate))
        is QuickAnswer.WorldTime -> {
            val context = androidx.compose.ui.platform.LocalContext.current
            val locale = Locale.getDefault()
            val is24 = android.text.format.DateFormat.is24HourFormat(context)
            val meridiem = ClockFormat.meridiem(answer.time, is24, locale)
            val time = ClockFormat.time(answer.time, is24, locale) + if (meridiem.isEmpty()) "" else " $meridiem"
            val day = when (answer.dayOffset) {
                1 -> stringResource(R.string.live_tomorrow)
                -1 -> stringResource(R.string.worldclock_yesterday)
                else -> stringResource(R.string.answer_day_same)
            }
            Triple(Glyph.Globe, stringResource(R.string.answer_worldtime, time, answer.city), "$day · ${stringResource(R.string.answer_copy)}")
        }
        is QuickAnswer.DateOffset -> {
            val days = answer.days.coerceIn(-MAX_SHOWN_DAYS, MAX_SHOWN_DAYS).toInt()
            val how = when {
                days == 0 -> stringResource(R.string.answer_today)
                days > 0 -> pluralStringResource(R.plurals.answer_in_days, days, days)
                else -> pluralStringResource(R.plurals.answer_days_ago, -days, -days)
            }
            Triple(Glyph.Calendar, QuickAnswerActions.fullDate(answer.date), "$how · ${stringResource(R.string.answer_copy)}")
        }
        is QuickAnswer.DaysUntil -> {
            val days = answer.days.coerceIn(-MAX_SHOWN_DAYS, MAX_SHOWN_DAYS).toInt()
            val date = QuickAnswerActions.fullDate(answer.target)
            when {
                days == 0 -> Triple(Glyph.Calendar, stringResource(R.string.answer_today), date)
                days > 0 -> Triple(Glyph.Calendar, pluralStringResource(R.plurals.answer_days, days, days), stringResource(R.string.answer_until, date))
                else -> Triple(Glyph.Calendar, pluralStringResource(R.plurals.answer_days, -days, -days), stringResource(R.string.answer_since, date))
            }
        }
        is QuickAnswer.Dice -> {
            val notation = "${if (answer.count > 1) answer.count else ""}d${answer.sides}" + when {
                answer.bonus > 0 -> "+${answer.bonus}"
                answer.bonus < 0 -> "${answer.bonus}"
                else -> ""
            }
            val parts = if (answer.rolls.size > 1 || answer.bonus != 0) answer.rolls.joinToString(" + ") + (if (answer.bonus != 0) " " + (if (answer.bonus > 0) "+ " else "− ") + kotlin.math.abs(answer.bonus) else "") + " · " else ""
            Triple(Glyph.Calculator, answer.total.toString(), "$notation: $parts${stringResource(R.string.answer_roll_again)}")
        }
        is QuickAnswer.Coin -> Triple(
            Glyph.Calculator, stringResource(if (answer.heads) R.string.answer_heads else R.string.answer_tails), stringResource(R.string.answer_flip_again),
        )
        is QuickAnswer.Reminder -> Triple(
            Glyph.Bell, stringResource(R.string.answer_reminder, answer.text),
            answer.at?.let { momentText(it, allDay = false) } ?: stringResource(R.string.answer_reminder_choose),
        )
        is QuickAnswer.CalendarEvent -> Triple(
            Glyph.Calendar,
            if (answer.title.isBlank()) stringResource(R.string.answer_event_new) else stringResource(R.string.answer_event, answer.title),
            answer.start?.let { momentText(it, answer.allDay) } ?: stringResource(R.string.answer_event_where),
        )
        is QuickAnswer.Note -> Triple(Glyph.OneNote, stringResource(R.string.answer_note, answer.text), stringResource(R.string.answer_note_where))
        is QuickAnswer.NearMe -> Triple(Glyph.Maps, stringResource(R.string.answer_near, answer.what), stringResource(R.string.answer_near_where))
        QuickAnswer.Scan -> Triple(Glyph.Camera, stringResource(R.string.answer_scan), stringResource(R.string.answer_scan_where))
        is QuickAnswer.Command -> Triple(
            answer.action?.glyph ?: Glyph.Bell,
            stringResource(answer.action?.label ?: answer.ringer?.label ?: R.string.app_name),
            stringResource(if (SystemCommands.inPlace(answer)) R.string.answer_command_here else R.string.answer_command_panel),
        )
    }
    ResultRow(glyph, title, subtitle, index, listState, openedAt, exiting, tag = "answer:${answer::class.simpleName}", accent = true, onClick = onClick)
}

/** A result that is not an app: a glyph in a square, its name, and what kind of result it is. */
@Composable
private fun ResultRow(
    glyph: Glyph,
    title: String,
    subtitle: String?,
    index: Int,
    listState: LazyListState,
    openedAt: Long,
    exiting: Boolean,
    tag: String,
    accent: Boolean = false,
    /** Something at the end of the row (a switch) that takes its touch for itself. */
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val reduced = LocalReduceMotion.current
    val away = rememberRowAway(index, listState, openedAt, exiting)
    val colors = LocalMetroColors.current
    Row(
        Modifier
            .fillMaxWidth()
            // A result that says more than a line grows taller instead of being cut.
            .heightIn(min = RowHeight)
            .testTag(tag)
            .then(if (LocalSearchFeather.current) Modifier.featherIn(index) else Modifier)
            .screenTurnstile(reduced) { away.value }
            .metroPress(onClick = onClick, enabled = !exiting)
            .padding(horizontal = pageSide(12.dp), vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(SquareSize).litFill(accent),
            contentAlignment = Alignment.Center,
        ) {
            GlyphIcon(glyph, SquareSize * 0.6f, color = if (accent) onAccent() else colors.foreground)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            MetroText(title, size = 22.sp, highlight = LocalSearchQuery.current)
            if (subtitle != null) MetroText(subtitle, size = 13.sp, weight = FontWeight.Normal, color = colors.subtle)
        }
        trailing?.invoke()
    }
}

/** The room of the on/off switch at the end of a setting found by the search. */
private val TOGGLE_ROOM = 112.dp
private const val NEW_APP_MS = 24 * 60 * 60 * 1000L

/** One app: its square, then its name. Also drawn over the dimmed list by the context menu. */
@Composable
fun AppRowContent(item: AppItem, modifier: Modifier = Modifier, compact: Boolean = LocalCompactList.current) {
    CompositionLocalProvider(LocalCompactList provides compact) {
        Row(
            modifier.fillMaxWidth().height(RowHeight).padding(horizontal = pageSide(12.dp)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppSquare(item, SquareSize)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                // The names of the list of Windows Phone are SemiLight.
                MetroText(item.label, size = if (compact) 19.sp else 22.sp, weight = if (LocalStyle.current.isClassic) FontWeight(350) else FontWeight.Light, highlight = LocalSearchQuery.current)
                // Windows Phone says "new" under an app installed in the last day.
                val fresh = LocalStyle.current.isClassic && remember(item.installedAt) { item.installedAt > 0L && System.currentTimeMillis() - item.installedAt in 0..NEW_APP_MS }
                if (fresh) MetroText(stringResource(R.string.list_new_app), size = 13.sp, color = LocalAccent.current)
            }
        }
    }
}
