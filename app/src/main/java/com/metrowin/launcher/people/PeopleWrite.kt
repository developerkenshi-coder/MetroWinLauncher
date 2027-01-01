package com.metrowin.launcher.people

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import com.metrowin.launcher.R
import com.metrowin.launcher.data.ContactImporter
import com.metrowin.launcher.data.ContactSource
import com.metrowin.launcher.data.LivePermissions
import com.metrowin.launcher.data.SimReader
import com.metrowin.launcher.ui.actioncenter.MetroToast

/** The only places where the People hub changes the contacts: each one is a tap of the user, and the right to write is asked at the first. */
object PeopleWrite {
    private fun contactUri(context: Context, lookupUri: String): Uri? = runCatching { ContactsContract.Contacts.lookupContact(context.contentResolver, lookupUri.toUri()) }.getOrNull()

    /** Takes the contact out of the phone, from every account that keeps it. Not on the main thread. True when it went. */
    fun delete(context: Context, lookupUri: String): Boolean = runCatching { contactUri(context, lookupUri)?.let { context.contentResolver.delete(it, null, null) > 0 } == true }.getOrDefault(false)

    /** The address of the ringtone kept for the contact; null when it has none (the phone's own is used). Not on the main thread. */
    fun ringtone(context: Context, lookupUri: String): String? = runCatching {
        contactUri(context, lookupUri)?.let { uri ->
            context.contentResolver.query(uri, arrayOf(ContactsContract.Contacts.CUSTOM_RINGTONE), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() } else null }
        }
    }.getOrNull()

    /** Keeps [sound] (an address; null is the phone's own) as the ringtone of the contact. Not on the main thread. True when it went. */
    fun setRingtone(context: Context, lookupUri: String, sound: String?): Boolean = runCatching {
        contactUri(context, lookupUri)?.let { context.contentResolver.update(it, ContentValues().apply { put(ContactsContract.Contacts.CUSTOM_RINGTONE, sound) }, null, null) > 0 } == true
    }.getOrDefault(false)

    /**
     * The contacts on the SIM, or null when the phone does not let an app read them (the provider is missing, empty by policy or refused). With two SIMs each one is read too.
     * Not on the main thread. shortcut: only the name and the number are read (no mail, no second number), upgrade if a phone is met that keeps them.
     */
    fun readSim(context: Context): List<SimEntry>? {
        val uris = listOf("content://icc/adn") + SimReader.read(context).map { "content://icc/adn/subId/${it.subId}" }
        val rows = ArrayList<Pair<String?, String?>>()
        var any = false
        uris.forEach { u ->
            runCatching {
                context.contentResolver.query(u.toUri(), arrayOf("name", "number"), null, null, null)?.use { c ->
                    any = true
                    while (c.moveToNext()) rows += c.getString(0) to c.getString(1)
                }
            }
        }
        return if (any) PeopleTools.parseAdn(rows) else null
    }

    /** Puts [entries] in the contacts of the phone itself (not on the SIM); returns how many went in. Not on the main thread. */
    fun importSim(context: Context, entries: List<SimEntry>): Int = entries.count { ContactImporter.insertContact(context, it.name, it.number, ContactSource.Phone) }
}

/**
 * Runs what it is given at once when the right to change the contacts is there, else asks for it (once, with the phone's own question) and runs it only
 * if the user agrees; a refusal says so and changes nothing.
 */
@Composable
internal fun rememberWriteGate(): (() -> Unit) -> Unit {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val action = pending
        pending = null
        if (ok) action?.invoke() else MetroToast.show(context, R.string.pp_write_denied)
    }
    return { action -> if (LivePermissions.isGranted(context, Manifest.permission.WRITE_CONTACTS)) action() else { pending = action; ask.launch(Manifest.permission.WRITE_CONTACTS) } }
}
