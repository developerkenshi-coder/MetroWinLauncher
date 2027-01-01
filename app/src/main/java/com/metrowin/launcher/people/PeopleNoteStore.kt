package com.metrowin.launcher.people

import android.content.Context
import com.metrowin.launcher.data.SecureStore
import org.json.JSONObject

/** The private notes of the user on people, kept encrypted ([SecureStore]) in a file of their own; the contacts of the phone never see them and no backup carries them. */
class PeopleNoteStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun note(key: String): String = all()[key].orEmpty()

    /** Keeps [text] as the note of [key] (a blank one takes it away); when the Keystore cannot seal the notes nothing is written and the old ones stay. */
    fun save(key: String, text: String) {
        val notes = PeopleTools.withNote(all(), key, text)
        SecureStore.putSecure(prefs, NOTES, JSONObject(notes as Map<*, *>).toString())
    }

    private fun all(): Map<String, String> = runCatching {
        val raw = prefs.getString(NOTES, null) ?: return emptyMap()
        val plain = SecureStore.decrypt(raw) ?: return emptyMap()
        JSONObject(plain).let { json -> json.keys().asSequence().associateWith { json.getString(it) } }
    }.getOrDefault(emptyMap())

    private companion object {
        const val FILE = "people_notes"
        const val NOTES = "notes"
    }
}
