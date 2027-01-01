package com.metrowin.launcher.ui.start

import android.content.Context
import android.content.Intent
import android.provider.ContactsContract
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.data.CalendarSearch
import com.metrowin.launcher.data.ClockFormat
import com.metrowin.launcher.data.Favourite
import com.metrowin.launcher.data.LiveTileData
import com.metrowin.launcher.data.MiniTiles
import com.metrowin.launcher.data.NewsItem
import com.metrowin.launcher.data.PeopleReader
import com.metrowin.launcher.data.PhoneCalls
import com.metrowin.launcher.data.TabletOptions
import com.metrowin.launcher.data.TabletTiles
import com.metrowin.launcher.data.WeatherData
import com.metrowin.launcher.mail.MailRepository
import com.metrowin.launcher.model.AppItem
import com.metrowin.launcher.model.LiveKind
import com.metrowin.launcher.model.TileData
import com.metrowin.launcher.model.TileSize
import com.metrowin.launcher.news.NewsHub
import com.metrowin.launcher.news.NewsImages
import com.metrowin.launcher.news.RemoteImage
import com.metrowin.launcher.notes.NoteStore
import com.metrowin.launcher.notes.NotesActivity
import com.metrowin.launcher.notifications.MediaSessions
import com.metrowin.launcher.people.PeopleActions
import com.metrowin.launcher.todo.TodoQuick
import com.metrowin.launcher.todo.TodoStore
import com.metrowin.launcher.todo.Todos
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.theme.LocalMetroColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * What the giant tiles of a large screen say (6×4 and 8×4): the whole list where a smaller tile has a line. Null when the
 * tile is not that big, the screen is not a large one, or there is no richer face for it: the usual face is drawn.
 */
@Composable
internal fun rememberBigFace(
    item: AppItem, width: Dp, height: Dp, live: LiveTileData, seed: Int, interactive: Boolean,
): (@Composable () -> Unit)? {
    if (!TabletTiles.big(width.value, height.value)) return null
    val context = LocalContext.current
    val mode = TabletOptions.mode
    if (!remember(mode, context) { TabletOptions.active(context) }) return null
    if (item.note != null) return { BigNotes(item, height, interactive) }
    // Tiles that keep something of their own (an info tile, a counter, a contact) keep their face.
    if (item.data != null && item.data !is TileData.News) return null
    return when {
        item.id == MiniTiles.tileId("mail") -> ({ BigMail(item, height, live.unreadMail) })
        item.id == MiniTiles.tileId("notes") -> ({ BigNotes(item, height, interactive) })
        (item.live == LiveKind.Music || item.id == MiniTiles.tileId("nowplaying")) && live.nowPlaying != null -> ({ BigMusic(item, height, live, interactive) })
        item.live == LiveKind.Calendar -> ({ BigCalendar(item, height, live) })
        item.live == LiveKind.Weather && live.weather != null -> ({ BigWeather(item, height, live.weather) })
        item.live == LiveKind.Photos && live.photos.isNotEmpty() -> ({ CollectionFace(item, live.photos, TileSize.Large, seed) })
        item.live == LiveKind.Todo -> ({ BigTodo(item, height, live, interactive) })
        item.live == LiveKind.News && live.news != null -> ({ BigNews(item, height, live) })
        item.live == LiveKind.People -> ({ BigContacts(item, height, interactive) })
        else -> null
    }
}

/** How many rows [each] high fit a tile [height] high, under its margins and over its name. */
private fun rows(height: Dp, each: Dp): Int = ((height - FACE_MARGIN - NAME_ROOM) / each).toInt().coerceAtLeast(1)

@Composable
private fun BigColumn(item: AppItem, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().testTag("big:face")) {
        Column(Modifier.fillMaxSize().padding(start = FACE_MARGIN, top = FACE_MARGIN, end = FACE_MARGIN, bottom = NAME_ROOM)) { content() }
        TileLabel(item.label, Modifier.align(Alignment.BottomStart))
    }
}

@Composable
private fun Line(text: String, size: Int = 15, bold: Boolean = false, modifier: Modifier = Modifier) =
    MetroText(text, size = size.sp, weight = if (bold) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, modifier = modifier)

/** A button on a face, with a touch of its own so it does not open the app. */
@Composable
private fun FaceButton(text: String, label: String, tag: String, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val current by rememberUpdatedState(onClick)
    Box(
        modifier.size(40.dp).border(2.dp, LocalMetroColors.current.tileContent.copy(alpha = 0.8f)).testTag(tag)
            .semantics {
                contentDescription = label
                role = Role.Button
                if (enabled) onClick { current(); true }
            }
            .then(if (enabled) Modifier.pointerInput(Unit) { detectTapGestures { current() } } else Modifier),
        contentAlignment = Alignment.Center,
    ) { MetroText(text, size = 18.sp, weight = FontWeight.Normal, maxLines = 1) }
}

private fun Context.start(intent: Intent) {
    runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** The last five messages the accounts of the Mail app have on the phone. */
@Composable
private fun BigMail(item: AppItem, height: Dp, unread: Int) {
    val context = LocalContext.current
    val mail by produceState(emptyList<com.metrowin.launcher.mail.MailMessage>(), unread, rememberNowMinute()) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val repository = MailRepository(context)
                repository.loadAccounts().flatMap { repository.cached(it.id, "INBOX").orEmpty() }.sortedByDescending { it.timestamp }.take(5)
            }.getOrDefault(emptyList())
        }
    }
    BigColumn(item) {
        if (mail.isEmpty()) Line(stringResource(R.string.tablet_big_no_mail))
        mail.take(rows(height, 48.dp)).forEach {
            Line(it.senderName.ifBlank { it.senderAddress }, bold = it.isUnread, modifier = Modifier.testTag("big:mail"))
            Line(listOf(it.subject, it.snippet).filter(String::isNotBlank).joinToString(" · "), size = 13, modifier = Modifier.padding(bottom = 8.dp))
        }
    }
}

// shortcut: an event of several days shows on its first day only, spread it if that is missed.
/** The seven days from today, each with what it holds. */
@Composable
private fun BigCalendar(item: AppItem, height: Dp, live: LiveTileData) {
    val context = LocalContext.current
    val today = rememberToday()
    val zone = ZoneId.systemDefault()
    val days by produceState(emptyMap<LocalDate, List<String>>(), today, live.events) {
        value = withContext(Dispatchers.IO) {
            val from = today.atStartOfDay(zone).toInstant().toEpochMilli()
            val to = today.plusDays(7).atStartOfDay(zone).toInstant().toEpochMilli()
            CalendarSearch(context).between(from, to, 60).groupBy(
                { maxOf(Instant.ofEpochMilli(it.startMillis).atZone(zone).toLocalDate(), today) },
                { if (it.allDay) it.title else ClockFormat.time(Instant.ofEpochMilli(it.startMillis).atZone(zone).toLocalTime(), android.text.format.DateFormat.is24HourFormat(context), Locale.getDefault()) + " " + it.title },
            )
        }
    }
    val each = (height - FACE_MARGIN - NAME_ROOM) / 7
    BigColumn(item) {
        repeat(7) { n ->
            val day = today.plusDays(n.toLong())
            val events = days[day].orEmpty()
            Row(Modifier.weight(1f).testTag("big:day")) {
                Line(day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()) + " " + day.dayOfMonth, bold = n == 0, modifier = Modifier.width(64.dp))
                // A tall tile has room for a second event under the first.
                Column(Modifier.weight(1f)) {
                    events.take(if (each > 40.dp) 2 else 1).forEach { Line(it, size = 14) }
                    if (events.isEmpty() && n == 0) Line(stringResource(R.string.tablet_big_no_events), size = 14)
                }
            }
        }
    }
}

/** Now, the next hours and the next days. */
@Composable
private fun BigWeather(item: AppItem, height: Dp, weather: WeatherData) {
    val context = LocalContext.current
    val is24 = android.text.format.DateFormat.is24HourFormat(context)
    BigColumn(item) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetroText("${weather.temperature}°", size = 44.sp)
            Line(stringResource(weather.condition.label), size = 18, modifier = Modifier.padding(bottom = 6.dp))
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp).testTag("big:hours")) {
            weather.hours.take(8).forEach {
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Line(ClockFormat.time(it.time, is24, Locale.getDefault()), size = 12)
                    Line("${it.temperature}°", size = 18)
                    it.rainChance?.let { chance -> Line("$chance%", size = 12) }
                }
            }
        }
        weather.days.take(rows(height - 130.dp, 22.dp).coerceAtMost(7)).forEach {
            Row(Modifier.fillMaxWidth().testTag("big:forecast")) {
                Line(it.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()), size = 14, modifier = Modifier.width(56.dp))
                Line(stringResource(it.condition.label), size = 14, modifier = Modifier.weight(1f))
                Line("${it.high}° ${it.low}°", size = 14)
            }
        }
    }
}

/** The cover, the song, the controls and what comes next. */
@Composable
private fun BigMusic(item: AppItem, height: Dp, live: LiveTileData, interactive: Boolean) {
    val context = LocalContext.current
    val song = live.nowPlaying ?: return
    val next = remember(song.title, song.artist) {
        val controller = MediaSessions.best(MediaSessions.active(context))
        val queue = runCatching { controller?.queue }.getOrNull().orEmpty()
        val at = queue.indexOfFirst { it.queueId == controller?.playbackState?.activeQueueItemId }
        queue.drop(at + 1).mapNotNull { it.description.title?.toString() }
    }
    Box(Modifier.fillMaxSize().testTag("big:face")) {
        Row(Modifier.fillMaxSize().padding(FACE_MARGIN), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            song.art?.let { Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(height - NAME_ROOM - FACE_MARGIN * 2)) }
            Column(Modifier.weight(1f).fillMaxHeight()) {
                MetroText(song.title, size = 22.sp, maxLines = 2)
                Line(song.artist, modifier = Modifier.padding(bottom = 10.dp))
                next.take(rows(height - 150.dp, 20.dp)).forEach { Line(it, size = 13, modifier = Modifier.testTag("big:queue")) }
                Spacer(Modifier.weight(1f))
                if (interactive) MusicControls(song.playing)
            }
        }
        TileLabel(item.label, Modifier.align(Alignment.BottomStart))
    }
}

/** The note of the tile in readable type, or the latest notes, with a new one a touch away. */
@Composable
private fun BigNotes(item: AppItem, height: Dp, interactive: Boolean) {
    val context = LocalContext.current
    val latest by produceState(emptyList<String>(), item.note, rememberNowMinute()) {
        if (item.note == null) value = withContext(Dispatchers.IO) {
            runCatching {
                NoteStore(context).load().filter { it.deleted == 0L && !it.locked && !it.isBlank }
                    .sortedWith(compareByDescending<com.metrowin.launcher.notes.Note> { it.pinned }.thenByDescending { it.updated })
                    .map { it.title.ifBlank { it.text.lineSequence().first() } }.take(12)
            }.getOrDefault(emptyList())
        }
    }
    Box(Modifier.fillMaxSize()) {
        BigColumn(item) {
            val note = item.note
            if (note != null) MetroText(note, size = 20.sp, weight = FontWeight.Normal, lineHeight = 26.sp, maxLines = rows(height, 26.dp))
            else latest.take(rows(height, 26.dp)).forEach { Line(it, size = 17, modifier = Modifier.padding(bottom = 4.dp).testTag("big:note")) }
        }
        FaceButton("+", stringResource(R.string.tablet_big_new_note), "big:newnote", interactive, Modifier.align(Alignment.BottomEnd).padding(FACE_MARGIN)) {
            context.start(Intent(context, NotesActivity::class.java).putExtra(NotesActivity.EXTRA_NEW, true))
        }
    }
}

/** The open things to do, each with its box to tick. */
@Composable
private fun BigTodo(item: AppItem, height: Dp, live: LiveTileData, interactive: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var ticks by remember { mutableIntStateOf(0) }
    val open by produceState(emptyList<com.metrowin.launcher.todo.TodoItem>(), live.todo, ticks) {
        value = withContext(Dispatchers.IO) { Todos.open(TodoStore(context).load(), null, System.currentTimeMillis()).values.flatten() }
    }
    BigColumn(item) {
        open.take(rows(height, 44.dp)).forEach { todo ->
            Row(Modifier.padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FaceButton("", stringResource(R.string.tablet_big_done) + ": " + todo.text, "big:tick:${todo.id}", interactive) {
                    scope.launch {
                        withContext(Dispatchers.IO) { TodoQuick.done(context, todo.id) }
                        ticks++
                    }
                }
                Line(todo.text, size = 17)
            }
        }
    }
}

/** Several headlines, with their pictures. */
@Composable
private fun BigNews(item: AppItem, height: Dp, live: LiveTileData) {
    val context = LocalContext.current
    val news = live.news ?: return
    val headlines: List<NewsItem> = remember(news) { NewsHub.tileLook(context, news).first }
    val images = remember { NewsImages(context) }
    BigColumn(item) {
        headlines.take(rows(height, 60.dp)).forEach {
            Row(Modifier.padding(bottom = 6.dp).testTag("big:news"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (it.image.isNotEmpty()) RemoteImage(it.image, images, Modifier.size(54.dp), 160)
                Column {
                    MetroText(it.title, size = 15.sp, weight = FontWeight.Normal, maxLines = 2, lineHeight = 19.sp)
                    if (it.source.isNotBlank()) Line(it.source, size = 12)
                }
            }
        }
    }
}

private class Contact(val person: Favourite, val email: String?)

private fun emailsOf(context: Context): Map<String, String> = runCatching {
    val found = HashMap<String, String>()
    context.contentResolver.query(
        ContactsContract.CommonDataKinds.Email.CONTENT_URI,
        arrayOf(ContactsContract.CommonDataKinds.Email.CONTACT_ID, ContactsContract.CommonDataKinds.Email.LOOKUP_KEY, ContactsContract.CommonDataKinds.Email.ADDRESS),
        "${ContactsContract.CommonDataKinds.Email.STARRED}=1", null, null,
    )?.use { while (it.moveToNext()) found.putIfAbsent(ContactsContract.Contacts.getLookupUri(it.getLong(0), it.getString(1)).toString(), it.getString(2)) }
    found
}.getOrDefault(emptyMap())

/** The favourite people, with call, message and mail beside each. */
@Composable
private fun BigContacts(item: AppItem, height: Dp, interactive: Boolean) {
    val context = LocalContext.current
    val people by produceState(emptyList<Contact>(), rememberNowMinute()) {
        value = withContext(Dispatchers.IO) {
            val emails = emailsOf(context)
            PeopleReader(context).favourites(8).map { Contact(it, emails[it.lookupUri]) }
        }
    }
    BigColumn(item) {
        people.take(rows(height, 48.dp)).forEach { c ->
            Row(Modifier.padding(bottom = 6.dp).testTag("big:contact"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                c.person.photo?.let { Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(40.dp)) }
                Line(c.person.name, size = 17, modifier = Modifier.weight(1f))
                FaceButton("✆", stringResource(R.string.tablet_big_call) + " " + c.person.name, "big:call", interactive) { context.start(PhoneCalls.intent(c.person.number, direct = false)) }
                FaceButton("✎", stringResource(R.string.tablet_big_text) + " " + c.person.name, "big:sms", interactive) {
                    context.start(Intent(Intent.ACTION_SENDTO, android.net.Uri.fromParts("smsto", c.person.number, null)))
                }
                c.email?.let { address -> FaceButton("@", stringResource(R.string.tablet_big_mail) + " " + c.person.name, "big:mail", interactive) { context.start(PeopleActions.mail(address)) } }
            }
        }
    }
}
