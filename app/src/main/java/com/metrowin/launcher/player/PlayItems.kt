package com.metrowin.launcher.player

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.metrowin.launcher.R
import com.metrowin.launcher.files.FileKinds
import com.metrowin.launcher.music.MusicReader
import com.metrowin.launcher.music.NowPlayingActivity
import com.metrowin.launcher.music.Track
import com.metrowin.launcher.music.VideoItem
import com.metrowin.launcher.music.VideoReader
import java.io.File

/** Makes the things to play, and starts the screens that show them. */
object PlayItems {
    fun of(context: Context, track: Track) = PlayItem(
        MusicReader.uriOf(track.id).toString(), track.title.ifEmpty { context.getString(R.string.music_unknown) }, track.artist, track.album,
        track.albumId, track.durationMs, video = false, mediaId = track.id,
    )

    fun of(video: VideoItem) = PlayItem(VideoReader.uriOf(video.id).toString(), video.title, album = video.folder, durationMs = video.durationMs, video = true, mediaId = video.id)

    /** A file the Files app lists: through the provider of the launcher, so no other app has to be asked. */
    fun ofFile(context: Context, file: File) = PlayItem(
        com.metrowin.launcher.files.FilesSupport.uri(context, file).toString(), file.nameWithoutExtension, album = file.parentFile?.name.orEmpty(), video = FileKinds.isVideo(file.name),
    )

    /**
     * What a file or content address holds, read from its tags (blocking, off the main thread): its name if it has no title, its length, and whether
     * it has a picture. [video] is only a guess from the name or type of the file, used when the tags say nothing.
     */
    fun of(context: Context, uri: Uri, name: String?, video: Boolean): PlayItem {
        var title = ""
        var artist = ""
        var album = ""
        var duration = 0L
        var hasVideo = video
        val retriever = MediaMetadataRetriever()
        runCatching {
            retriever.setDataSource(context, uri)
            title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE).orEmpty()
            artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST).orEmpty()
            album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM).orEmpty()
            duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            hasVideo = video || retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes"
        }
        runCatching { retriever.release() }
        val shown = title.ifBlank { (name ?: PlayerEngine.displayName(context, uri) ?: uri.lastPathSegment.orEmpty()).substringBeforeLast('.') }
        return PlayItem(uri.toString(), shown, artist, album, 0L, duration, hasVideo, 0L)
    }

    /** Plays [items] from [start] and shows the right screen: the player for a video, Now Playing for a song (not when [show] is off). */
    fun open(context: Context, items: List<PlayItem>, start: Int, shuffle: Boolean? = null, show: Boolean = true) {
        PlayerEngine.play(context, items, start, shuffle)
        if (!show) return
        val target = if (items.getOrNull(start)?.video == true) PlayerActivity::class.java else NowPlayingActivity::class.java
        context.startActivity(Intent(context, target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
