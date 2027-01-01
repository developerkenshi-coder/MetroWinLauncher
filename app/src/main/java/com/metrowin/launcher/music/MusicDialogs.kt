package com.metrowin.launcher.music

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.player.PlayerEngine
import com.metrowin.launcher.player.PlayerPrefs
import com.metrowin.launcher.ui.components.DialogButtons
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.components.MetroToggle
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A song the user touched for long: what it is called, its key in the playlists, the song of MediaStore when it is one, and the address of its file. */
internal class Addable(val title: String, val key: String, val track: Track?, val uri: Uri?)

internal fun addable(track: Track) = Addable(track.title, track.id.toString(), track, MusicReader.uriOf(track.id))

/** The long touch on a song: the queue, the favourites, the playlists, the card of the song, sharing its file, the ringtone and the alarm sound. */
@Composable
internal fun SongDialog(
    song: Addable, playlists: MusicPlaylists, onQueue: ((Track, Boolean) -> Unit)?, onChanged: () -> Unit, onNewList: () -> Unit, onCard: () -> Unit, onClose: () -> Unit,
) {
    val context = LocalContext.current
    var favorite by remember(song.key) { mutableStateOf(playlists.isFavorite(song.key)) }
    DialogFrame(onCancel = onClose) {
        MetroText(song.title.ifEmpty { stringResource(R.string.music_unknown) }, size = 22.sp, maxLines = 2)
        Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val track = song.track
            if (onQueue != null && track != null) {
                MetroButton(stringResource(R.string.music_play_next), Modifier.fillMaxWidth().testTag("music:queue:next")) { onQueue(track, true); onClose() }
                MetroButton(stringResource(R.string.music_add_queue), Modifier.fillMaxWidth().testTag("music:queue:end")) { onQueue(track, false); onClose() }
            }
            MetroButton(stringResource(if (favorite) R.string.music_unfavorite else R.string.music_favorite), Modifier.fillMaxWidth().testTag("music:favorite")) {
                favorite = playlists.toggleFavorite(song.key); onChanged()
            }
            MetroText(stringResource(R.string.music_add_to), size = 16.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle)
            playlists.names().forEach { name ->
                MetroButton(name, Modifier.fillMaxWidth().testTag("music:add:$name")) { playlists.addEntry(name, song.key); onChanged(); onClose() }
            }
            MetroButton(stringResource(R.string.music_new_list), Modifier.fillMaxWidth().testTag("music:add:new")) { onNewList() }
            if (song.uri != null) {
                MetroButton(stringResource(R.string.music_card), Modifier.fillMaxWidth().testTag("music:card")) { onCard() }
                MetroButton(stringResource(R.string.music_share_file), Modifier.fillMaxWidth().testTag("music:share")) { MusicActions.share(context, song.uri, song.title); onClose() }
            }
            if (track != null) {
                MetroButton(stringResource(R.string.music_ringtone), Modifier.fillMaxWidth().testTag("music:ringtone")) { MusicActions.setSound(context, track, alarm = false); onClose() }
                MetroButton(stringResource(R.string.music_alarm_sound), Modifier.fillMaxWidth().testTag("music:alarm")) { MusicActions.setSound(context, track, alarm = true); onClose() }
            }
        }
    }
}

/** The card of a song: its format, bitrate, rate, year, genre, length, size and path, read from the file. */
@Composable
internal fun CardDialog(song: Addable, onClose: () -> Unit) {
    val context = LocalContext.current
    val uri = song.uri ?: return
    val lines by produceState<List<Pair<Int, String>>?>(null, song.key) { value = withContext(Dispatchers.IO) { MusicActions.card(context, song.track, uri) } }
    DialogFrame(onCancel = onClose) {
        MetroText(song.title.ifEmpty { stringResource(R.string.music_unknown) }, size = 22.sp, maxLines = 2)
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()).testTag("music:card:lines")) {
            val shown = lines
            if (shown == null) MetroText(stringResource(R.string.music_loading), size = 16.sp, color = LocalMetroColors.current.subtle)
            else shown.forEach { (label, value) ->
                MetroText(stringResource(label), size = 14.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, modifier = Modifier.padding(top = 6.dp))
                MetroText(value, size = 18.sp, maxLines = 3)
            }
        }
        MetroButton(stringResource(android.R.string.ok), Modifier.fillMaxWidth(), onClick = onClose)
    }
}

/** A name to type (to rename a playlist, to name a copy). */
@Composable
internal fun NameDialog(title: Int, initial: String, tag: String, onCancel: () -> Unit, onOk: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    DialogFrame(onCancel = onCancel) {
        MetroText(stringResource(title), size = 22.sp)
        MetroTextField(name, { name = it.take(MusicPlaylists.MAX_NAME) }, stringResource(R.string.music_list_name), Modifier.fillMaxWidth().testTag("$tag:name"), onSearch = { onOk(name) })
        DialogButtons({ onOk(name) }, onCancel, "$tag:ok", "$tag:cancel")
    }
}

/** The choices of the player that the Music hub shows: the pause between songs, the fade, the volume of the tags, and what the launcher remembers. */
@Composable
internal fun MusicOptionsDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { PlayerPrefs(context) }
    var gapless by remember { mutableStateOf(prefs.gapless) }
    var fade by remember { mutableStateOf(prefs.crossfade) }
    var replay by remember { mutableStateOf(prefs.replayGain) }
    var history by remember { mutableStateOf(prefs.history) }
    var books by remember { mutableStateOf(prefs.audiobooks) }
    val scrobble = remember { ScrobbleStore(context) }
    var scrobbling by remember { mutableStateOf(scrobble.enabled) }
    var hasToken by remember { mutableStateOf(scrobble.hasToken) }
    var typed by remember { mutableStateOf("") }
    var badToken by remember { mutableStateOf(false) }
    var waiting by remember { mutableStateOf(scrobble.queue().size) }
    DialogFrame(onCancel = onClose) {
        MetroText(stringResource(R.string.music_options), size = 22.sp)
        Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MetroText(stringResource(R.string.music_opt_note), size = 14.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, maxLines = Int.MAX_VALUE)
            MetroToggle(stringResource(R.string.music_opt_gapless), gapless, onChange = { gapless = it; prefs.gapless = it; PlayerEngine.optionsChanged() }, modifier = Modifier.testTag("music:opt:gapless"))
            MetroButton(
                stringResource(R.string.music_opt_crossfade, if (fade == 0) stringResource(R.string.pl_off) else stringResource(R.string.music_seconds, fade)),
                Modifier.fillMaxWidth().testTag("music:opt:crossfade"),
            ) { fade = CROSSFADE_STEPS[(CROSSFADE_STEPS.indexOf(fade) + 1) % CROSSFADE_STEPS.size]; prefs.crossfade = fade; PlayerEngine.optionsChanged() }
            MetroToggle(stringResource(R.string.music_opt_replay), replay, onChange = { replay = it; prefs.replayGain = it; PlayerEngine.optionsChanged() }, modifier = Modifier.testTag("music:opt:replay"))
            MetroToggle(
                stringResource(R.string.music_opt_history), history,
                onChange = { history = it; prefs.history = it; if (!it) prefs.forgetPlayed() }, modifier = Modifier.testTag("music:opt:history"),
            )
            MetroToggle(
                stringResource(R.string.music_opt_books), books,
                onChange = { books = it; prefs.audiobooks = it; PlayerEngine.optionsChanged() }, modifier = Modifier.testTag("music:opt:books"),
            )
            MetroText(stringResource(R.string.music_opt_books_note), size = 14.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, maxLines = Int.MAX_VALUE)
            MetroToggle(
                stringResource(R.string.music_opt_scrobble), scrobbling,
                onChange = { scrobbling = it; scrobble.enabled = it; if (!it) waiting = 0 else Scrobbler.flush(context) }, modifier = Modifier.testTag("music:opt:scrobble"),
            )
            MetroText(stringResource(R.string.music_opt_scrobble_note), size = 14.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, maxLines = Int.MAX_VALUE)
            if (hasToken) {
                MetroText(stringResource(R.string.music_opt_scrobble_have), size = 14.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, maxLines = Int.MAX_VALUE)
                MetroButton(stringResource(R.string.music_opt_scrobble_forget), Modifier.fillMaxWidth().testTag("music:opt:scrobble:forget")) { scrobble.forgetToken(); hasToken = false }
            } else {
                MetroTextField(typed, { typed = it.take(80); badToken = false }, stringResource(R.string.music_opt_scrobble_token), Modifier.fillMaxWidth().testTag("music:opt:scrobble:token"))
                if (badToken) MetroText(stringResource(R.string.music_opt_scrobble_bad), size = 14.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle)
                MetroButton(stringResource(R.string.music_opt_scrobble_save), Modifier.fillMaxWidth().testTag("music:opt:scrobble:save")) {
                    if (scrobble.saveToken(typed)) { typed = ""; hasToken = true; Scrobbler.flush(context) } else badToken = true
                }
            }
            if (scrobbling && waiting > 0) MetroText(stringResource(R.string.music_opt_scrobble_waiting, waiting), size = 14.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle)
        }
        Row(Modifier.fillMaxWidth()) { MetroButton(stringResource(android.R.string.ok), Modifier.fillMaxWidth().testTag("music:opt:ok"), onClick = onClose) }
    }
}

/** The seconds the crossfade goes through: off, then up to twelve. */
internal val CROSSFADE_STEPS = listOf(0, 3, 6, 9, 12)
