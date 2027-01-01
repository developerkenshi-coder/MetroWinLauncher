package com.metrowin.launcher.music

import android.app.SearchManager
import android.bluetooth.BluetoothManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.MediaRouter2
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Size
import com.metrowin.launcher.R

/** What Now Playing asks of the phone: where the sound goes, a cover the player did not give, sharing, searching. Every call may find nothing. */
object NpSystem {
    private fun outputs(context: Context): List<AudioDeviceInfo> =
        context.getSystemService(AudioManager::class.java)?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.toList().orEmpty()

    private val bluetooth = setOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER)
    private val wired = setOf(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET)

    /** The names of the Bluetooth devices that take the sound now. */
    fun bluetoothNames(context: Context): List<String> =
        outputs(context).filter { it.type in bluetooth }.map { it.productName.toString() }.filter { it.isNotBlank() }.distinct()

    /** Where the sound comes out: the Bluetooth device, the headphones, or the speaker of the phone. */
    fun outputName(context: Context): String = bluetoothNames(context).firstOrNull()
        ?: context.getString(if (outputs(context).any { it.type in wired }) R.string.np2_headphones else R.string.np2_speaker)

    /**
     * The charge of the Bluetooth headphones, or null. Android has no public call for it: the hidden one is asked, which needs the
     * "nearby devices" permission and may answer nothing on some phones.
     */
    fun headphoneBattery(context: Context): Int? = runCatching {
        val names = bluetoothNames(context).toSet()
        if (names.isEmpty()) return null
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return null
        try {
            adapter.bondedDevices.firstOrNull { it.name in names }?.let { device ->
                (device.javaClass.getMethod("getBatteryLevel").invoke(device) as Int).takeIf { it in 0..100 }
            }
        } catch (_: SecurityException) {
            null
        }
    }.getOrNull()

    /** Android's own chooser of the audio output. */
    fun openOutputPicker(context: Context, pkg: String) {
        if (Build.VERSION.SDK_INT >= 34 && runCatching { MediaRouter2.getInstance(context).showSystemOutputSwitcher() }.getOrDefault(false)) return
        val panel = Intent("com.android.settings.panel.action.MEDIA_OUTPUT").putExtra("com.android.settings.panel.extra.PACKAGE_NAME", pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(panel) }.isFailure) {
            context.getSystemService(AudioManager::class.java)?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI)
        }
    }

    /** A cover the player did not hand over: the picture its address names (never one on the network), or the album of the same song on the phone. */
    fun findArt(context: Context, meta: MediaMetadata?, title: String, artist: String): Bitmap? {
        val address = meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI) ?: meta?.getString(MediaMetadata.METADATA_KEY_ART_URI)
        address?.let(Uri::parse)?.takeIf { it.scheme == "content" || it.scheme == "android.resource" }?.let { uri ->
            runCatching { context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 2 }) } }.getOrNull()?.let { return it }
        }
        if (Build.VERSION.SDK_INT < 29 || title.isBlank()) return null
        return runCatching {
            context.contentResolver.query(
                MusicReader.uri, arrayOf(MediaStore.Audio.Media._ID), "${MediaStore.Audio.Media.TITLE} = ? AND ${MediaStore.Audio.Media.ARTIST} = ?", arrayOf(title, artist), null,
            )?.use { c -> if (c.moveToFirst()) context.contentResolver.loadThumbnail(ContentUris.withAppendedId(MusicReader.uri, c.getLong(0)), Size(512, 512), null) else null }
        }.getOrNull()
    }

    /** The cover written to Pictures/MetroWin; false when the phone refuses. */
    fun saveCover(context: Context, bitmap: Bitmap, name: String): Boolean = runCatching {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name.replace(Regex("[^\\p{L}\\p{N} ._-]"), "_").take(80) + ".png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/MetroWin")
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        context.contentResolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } == true
    }.getOrDefault(false)

    fun copy(context: Context, text: String) {
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("song", text))
    }

    fun share(context: Context, text: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        runCatching { context.startActivity(Intent.createChooser(send, context.getString(R.string.np2_share)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /** The search of the app that plays; an app with none is asked to play what was searched for. */
    fun searchInApp(context: Context, pkg: String, query: String) {
        for (action in listOf(Intent.ACTION_SEARCH, MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)) {
            val intent = Intent(action).setPackage(pkg).putExtra(SearchManager.QUERY, query).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(intent) }.isSuccess) return
        }
        searchWeb(context, query)
    }

    fun searchWeb(context: Context, query: String) {
        val intent = Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, query).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(intent) }.isFailure) {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://duckduckgo.com/?q=" + Uri.encode(query))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }

    fun appLabel(context: Context, pkg: String): String =
        runCatching { context.packageManager.let { it.getApplicationLabel(it.getApplicationInfo(pkg, 0)).toString() } }.getOrDefault(pkg)
}
