package com.metrowin.launcher.music

import android.media.MediaDescription
import android.media.browse.MediaBrowser.MediaItem
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.service.media.MediaBrowserService
import com.metrowin.launcher.R
import com.metrowin.launcher.player.PlayItem
import com.metrowin.launcher.player.PlayItems
import com.metrowin.launcher.player.PlayerEngine
import com.metrowin.launcher.player.PlayerPrefs

/** Who may browse the music of the phone through [MusicBrowserService]: the car (Android Auto), the assistant, the system and the launcher itself, never another app. */
object BrowseCallers {
    private val KNOWN = setOf(
        "com.google.android.projection.gearhead", "com.google.android.autosimulator", "com.google.android.googlequicksearchbox",
        "com.google.android.carassistant", "com.android.systemui", "com.google.android.wearable.app", "com.android.bluetooth", "android",
    )

    /** True when the caller is the system, this app, or one of the known packages that the system says really owns [uid] ([ofUid]: the packages of that uid). */
    fun allowed(claimed: String, uid: Int, ofUid: List<String>, own: String, myUid: Int): Boolean =
        uid == Process.SYSTEM_UID || uid == myUid || (claimed in ofUid && (claimed == own || claimed in KNOWN))
}

/**
 * The music of the launcher for the car and for smart headphones: a media browser with two lists (what was played, the playlists of the hub) whose songs play
 * in the player of the launcher. It is the minimal version: no search by voice, no albums or artists. Only the callers of [BrowseCallers] may browse.
 * The session of this service mirrors the player (play, pause, next, previous, the song that plays); the notification and the lock screen keep the session of the player.
 */
// shortcut: no voice search (onPlayFromSearch), the minimal version; add it with an activity for MEDIA_PLAY_FROM_SEARCH when the car should be asked by voice.
@Suppress("MissingOnPlayFromSearch")
class MusicBrowserService : MediaBrowserService() {
    private lateinit var session: MediaSession
    private val main = Handler(Looper.getMainLooper())
    private var shown: Triple<String?, Boolean, Boolean>? = null
    private val tick = object : Runnable {
        override fun run() { mirror(); main.postDelayed(this, TICK_MS) }
    }

    override fun onCreate() {
        super.onCreate()
        session = MediaSession(this, "MetroWin browse").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() = PlayerEngine.resume()
                override fun onPause() = PlayerEngine.pause()
                override fun onStop() = PlayerEngine.stop()
                override fun onSkipToNext() = PlayerEngine.next()
                override fun onSkipToPrevious() = PlayerEngine.previous()
                override fun onPlayFromMediaId(mediaId: String, extras: Bundle?) { play(mediaId) }
            })
            isActive = true
        }
        sessionToken = session.sessionToken
        main.post(tick)
    }

    override fun onDestroy() {
        main.removeCallbacks(tick)
        runCatching { session.isActive = false; session.release() }
        super.onDestroy()
    }

    override fun onGetRoot(clientPackageName: String, clientUid: Int, rootHints: Bundle?): BrowserRoot? =
        if (BrowseCallers.allowed(clientPackageName, clientUid, packageManager.getPackagesForUid(clientUid)?.toList().orEmpty(), packageName, Process.myUid())) BrowserRoot(ROOT, null) else null

    override fun onLoadChildren(parentId: String, result: Result<List<MediaItem>>) {
        result.detach()
        Thread {
            val list = runCatching { children(parentId) }.getOrDefault(emptyList())
            result.sendResult(list)
        }.start()
    }

    private fun children(parent: String): List<MediaItem> = when {
        parent == ROOT -> listOf(
            row(RECENT, getString(R.string.music_history), browsable = true),
            row(LISTS, getString(R.string.music_playlists), browsable = true),
        )
        parent == RECENT -> recent().mapIndexed { i, item -> row("$RECENT:$i", item.title, item.artist) }
        parent == LISTS -> MusicPlaylists(this).names().map { row("$LIST$it", it, browsable = true) }
        parent.startsWith(LIST) -> inList(parent.removePrefix(LIST)).mapIndexed { i, item -> row("$parent:$i", item.title, item.artist) }
        else -> emptyList()
    }

    private fun row(id: String, title: String, subtitle: String = "", browsable: Boolean = false) = MediaItem(
        MediaDescription.Builder().setMediaId(id).setTitle(title).setSubtitle(subtitle.ifBlank { null }).build(),
        if (browsable) MediaItem.FLAG_BROWSABLE else MediaItem.FLAG_PLAYABLE,
    )

    private fun recent(): List<PlayItem> = PlayerPrefs(this).played().map { it.item }.filter { !it.video }.distinctBy { it.uri }.take(MAX_ROWS)

    private fun inList(name: String): List<PlayItem> {
        val byId = MusicReader.read(this).associateBy { it.id }
        return MusicPlaylists(this).idsOf(name).mapNotNull { byId[it] }.take(MAX_ROWS).map { PlayItems.of(this, it) }
    }

    /** "recent:2" is the third of what was played, "list:Name:2" the third of a playlist: the list plays from there. */
    private fun play(id: String) {
        Thread {
            val at = id.substringAfterLast(':').toIntOrNull() ?: return@Thread
            val items = when {
                id.startsWith("$RECENT:") -> recent()
                id.startsWith(LIST) -> inList(id.removePrefix(LIST).substringBeforeLast(':'))
                else -> return@Thread
            }
            if (at in items.indices) main.post { PlayItems.open(this, items, at, show = false) }
        }.start()
    }

    /** Puts what the player is doing into this session: the song, and playing, loading or paused. */
    private fun mirror() {
        val s = PlayerEngine.state
        val key = Triple(s.item?.uri, s.playing, s.loading)
        if (key == shown) return
        shown = key
        val item = s.item
        val st = when { item == null -> PlaybackState.STATE_NONE; s.loading -> PlaybackState.STATE_BUFFERING; s.playing -> PlaybackState.STATE_PLAYING; else -> PlaybackState.STATE_PAUSED }
        runCatching {
            session.setPlaybackState(
                PlaybackState.Builder().setActions(ACTIONS).setState(st, s.position, if (s.playing) s.speed else 0f, s.positionAt.takeIf { it > 0 } ?: SystemClock.elapsedRealtime()).build(),
            )
            if (item != null) session.setMetadata(
                MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_MEDIA_ID, item.uri).putString(MediaMetadata.METADATA_KEY_TITLE, item.title)
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, item.artist).putString(MediaMetadata.METADATA_KEY_ALBUM, item.album).putLong(MediaMetadata.METADATA_KEY_DURATION, s.duration)
                    .apply { s.art?.let { putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, it) } }.build(),
            )
        }
    }

    private companion object {
        const val ROOT = "root"
        const val RECENT = "recent"
        const val LISTS = "lists"
        const val LIST = "list:"
        const val MAX_ROWS = 100
        const val TICK_MS = 1_000L
        const val ACTIONS = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP or
            PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_PLAY_FROM_MEDIA_ID
    }
}
