package com.metrowin.launcher.people

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Phone
import androidx.core.net.toUri

/** What another app asks the People hub to pick: a contact, one of its numbers, or one of its addresses. */
enum class PickKind { Contact, Phone, Email }

/** The pure part of the contact picker that other apps open (PICK, GET_CONTENT). Tested. */
object PeoplePick {
    /** The kind a request asks for, from its action and MIME type; null when it is not a request for one of the three (the picker then answers "cancelled"). */
    fun kind(action: String?, type: String?): PickKind? {
        if (action != "android.intent.action.PICK" && action != "android.intent.action.GET_CONTENT") return null
        return when (type) {
            "vnd.android.cursor.dir/contact", "vnd.android.cursor.item/contact" -> PickKind.Contact
            "vnd.android.cursor.dir/phone_v2", "vnd.android.cursor.item/phone_v2" -> PickKind.Phone
            "vnd.android.cursor.dir/email_v2", "vnd.android.cursor.item/email_v2" -> PickKind.Email
            else -> null
        }
    }

    /** True when [person] has what [kind] asks for: nobody without a number is offered when a number is wanted. */
    fun eligible(kind: PickKind, person: Person) = when (kind) {
        PickKind.Contact -> true
        PickKind.Phone -> person.numbers.isNotEmpty()
        PickKind.Email -> person.emails.isNotEmpty()
    }

    /** What to give back for [person]: the address of the contact, or of each of its numbers or mail addresses (with their text). Reads the contacts: not on the main thread. */
    fun rows(context: Context, kind: PickKind, person: Person): List<Pair<Uri, String>> {
        if (kind == PickKind.Contact) return listOf(person.key.toUri() to person.name)
        val key = PeopleBook.lookupKey(person.key) ?: return emptyList()
        val phone = kind == PickKind.Phone
        val base = if (phone) Phone.CONTENT_URI else Email.CONTENT_URI
        val column = if (phone) Phone.NUMBER else Email.ADDRESS
        return runCatching {
            context.contentResolver.query(base, arrayOf("_id", column), "lookup = ?", arrayOf(Uri.decode(key)), null)?.use { c ->
                buildList { while (c.moveToNext()) add(ContentUris.withAppendedId(base, c.getLong(0)) to c.getString(1).orEmpty()) }
            }.orEmpty()
        }.getOrDefault(emptyList()).distinctBy { it.second }
    }
}
