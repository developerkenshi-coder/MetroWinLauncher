package com.metrowin.launcher.messages

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat

/** The position of the phone for a text: the last one if it is under two minutes old, else a fresh one from the network or the GPS of the phone (no outside service). Null when there is none. */
@SuppressLint("MissingPermission")
internal fun whereAmI(context: Context, done: (Location?) -> Unit) {
    val manager = context.getSystemService(LocationManager::class.java) ?: return done(null)
    val last = runCatching { manager.getProviders(true).mapNotNull { p -> runCatching { manager.getLastKnownLocation(p) }.getOrNull() }.maxByOrNull { it.time } }.getOrNull()
    if (last != null && System.currentTimeMillis() - last.time < 120_000) return done(last)
    val provider = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER).firstOrNull { runCatching { manager.isProviderEnabled(it) }.getOrDefault(false) } ?: return done(last)
    // A GPS asked with only the coarse permission throws: the old position is then the answer.
    // shortcut: before Android 11 only the last known position is used, there is no one-shot request; upgrade with requestLocationUpdates if that is too stale.
    if (android.os.Build.VERSION.SDK_INT < 30) return done(last)
    val executor = ContextCompat.getMainExecutor(context)
    val consumer = java.util.function.Consumer<Location> { done(it ?: last) }
    try {
        manager.getCurrentLocation(provider, null, executor, consumer)
    } catch (_: SecurityException) {
        done(last)
    }
}

/** [text] followed by [piece] (a space between), or [piece] alone when the box is empty. */
internal fun addTo(text: String, piece: String): String = if (text.isBlank()) piece else "${text.trimEnd()} $piece"
