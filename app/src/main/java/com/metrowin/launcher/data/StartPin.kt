package com.metrowin.launcher.data

import android.content.Context
import android.content.Intent
import com.metrowin.launcher.MainActivity

/** The intent a mini app starts to have a note or a contact kept on Start: the launcher pins it and Start comes on screen with the new tile. */
object StartPin {
    /** Asks the launcher to put an installed app on Start (the "add to Start" of the banner after an install). */
    fun pinPackage(context: Context, packageName: String): Intent =
        Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(MainActivity.EXTRA_PIN_PACKAGE, packageName)

    fun intent(context: Context, uri: String, label: String): Intent =
        Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(MainActivity.EXTRA_PIN_URI, uri)
            .putExtra(MainActivity.EXTRA_PIN_LABEL, label)

    /** A speed dial for [number] named [label]; [photoOf] is the lookup address of the contact whose photo goes on the tile (null: the letter). */
    fun speedDial(context: Context, number: String, label: String, photoOf: String?): Intent =
        intent(context, PhoneCalls.address(number), label).also { if (photoOf != null) it.putExtra(MainActivity.EXTRA_PIN_PHOTO, photoOf) }
}
