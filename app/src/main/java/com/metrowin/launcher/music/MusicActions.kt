package com.metrowin.launcher.music

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.Formatter
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.actioncenter.MetroToast

/** What a long touch on a song can do besides playlists and the queue: the ringtone, the card, sharing the file. */
object MusicActions {
    /**
     * Makes [track] the ringtone of the phone, or the sound of the alarms of the clock of the system ([alarm]). It needs the right to change the
     * system settings, which the user gives in the page Android opens; nothing is changed before that, and only by a touch on this button.
     */
    fun setSound(context: Context, track: Track, alarm: Boolean) {
        if (!Settings.System.canWrite(context)) {
            MetroToast.show(context, R.string.music_sound_need)
            runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            return
        }
        val ok = runCatching {
            RingtoneManager.setActualDefaultRingtoneUri(context, if (alarm) RingtoneManager.TYPE_ALARM else RingtoneManager.TYPE_RINGTONE, MusicReader.uriOf(track.id))
            true
        }.getOrDefault(false)
        MetroToast.show(context, if (!ok) R.string.music_sound_fail else if (alarm) R.string.music_alarm_done else R.string.music_ringtone_done)
    }

    /** Offers the file of a song to the apps the user picks from (the address of MediaStore, readable by the app that receives it). */
    fun share(context: Context, uri: Uri, title: String) {
        val send = Intent(Intent.ACTION_SEND).setType("audio/*").putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_TITLE, title)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { context.startActivity(Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
    }

    /** The lines of the card of a song: the label (a string of the launcher) and the value. Blocking, off the main thread. */
    fun card(context: Context, track: Track?, uri: Uri): List<Pair<Int, String>> {
        val out = ArrayList<Pair<Int, String>>()
        val r = MediaMetadataRetriever()
        runCatching {
            r.setDataSource(context, uri)
            fun meta(key: Int) = r.extractMetadata(key).orEmpty()
            CardText.format(meta(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)).takeIf { it.isNotEmpty() }?.let { out += R.string.music_card_format to it }
            CardText.bitrate(meta(MediaMetadataRetriever.METADATA_KEY_BITRATE).toLongOrNull() ?: 0L).takeIf { it.isNotEmpty() }?.let { out += R.string.music_card_bitrate to it }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                CardText.rate(meta(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE).toLongOrNull() ?: 0L).takeIf { it.isNotEmpty() }?.let { out += R.string.music_card_rate to it }
            }
            val year = meta(MediaMetadataRetriever.METADATA_KEY_YEAR).ifEmpty { track?.year?.takeIf { it > 0 }?.toString().orEmpty() }
            if (year.isNotEmpty()) out += R.string.music_card_year to year
            meta(MediaMetadataRetriever.METADATA_KEY_GENRE).ifEmpty { track?.genre.orEmpty() }.takeIf { it.isNotEmpty() }?.let { out += R.string.music_card_genre to it }
            MusicLibrary.duration(meta(MediaMetadataRetriever.METADATA_KEY_DURATION).toLongOrNull() ?: track?.durationMs ?: 0L).takeIf { it.isNotEmpty() }?.let { out += R.string.music_card_length to it }
        }
        runCatching { r.release() }
        if (track != null) {
            if (track.size > 0) out += R.string.music_card_size to Formatter.formatShortFileSize(context, track.size)
            if (track.fileName.isNotEmpty()) out += R.string.music_card_path to track.folder + track.fileName
        }
        return out
    }
}
