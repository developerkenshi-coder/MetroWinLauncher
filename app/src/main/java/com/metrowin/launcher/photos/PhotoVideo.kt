package com.metrowin.launcher.photos

import android.content.Context
import com.metrowin.launcher.player.PlayItem
import com.metrowin.launcher.player.PlayItems

/** The one place where the hub starts a video. It plays in the player of the launcher; to send videos somewhere else, change [play] only. */
object PhotoVideo {
    fun item(photo: Photo) = PlayItem(
        PhotoReader.uriOf(photo).toString(), photo.name.substringBeforeLast('.').ifEmpty { photo.album }, album = photo.album, durationMs = photo.durationMs, video = true, mediaId = photo.id,
    )

    /** Plays [videos] from [index] in the integrated player, which opens at once. Pictures in the list are left out. */
    fun play(context: Context, videos: List<Photo>, index: Int) {
        val only = videos.filter { it.video }
        val start = videos.getOrNull(index)?.let { chosen -> only.indexOfFirst { it.key == chosen.key } } ?: 0
        if (only.isEmpty()) return
        PlayItems.open(context, only.map(::item), start.coerceAtLeast(0))
    }
}
