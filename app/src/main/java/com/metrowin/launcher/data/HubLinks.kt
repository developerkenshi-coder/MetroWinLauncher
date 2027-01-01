package com.metrowin.launcher.data

import android.content.Context
import com.metrowin.launcher.R
import com.metrowin.launcher.mail.MailRepository
import com.metrowin.launcher.mail.MailSync
import com.metrowin.launcher.messages.SmsRepository
import com.metrowin.launcher.model.Glyph
import com.metrowin.launcher.people.PeopleBook
import com.metrowin.launcher.recents.OpenMiniApps
import com.metrowin.launcher.systemsettings.SettingsPrefs
import com.metrowin.launcher.wallet.WalletPrefs
import com.metrowin.launcher.wallet.WalletVault
import com.metrowin.launcher.todo.TodoStore
import com.metrowin.launcher.todo.Todos

/**
 * The tiles that open a place inside a hub (a [ShortcutKind.HubLink]): the mark each shows and the one number it may carry.
 * A tile never carries text of the hub: no message, no code of a card, only the name the user saw when pinning it.
 */
object HubLinks {
    fun glyph(uri: String): Glyph = when {
        uri.startsWith(MiniLink.SMS) -> Glyph.Messaging
        else -> when (MiniLink.parse(uri)?.first) {
            MiniLink.TODO_LIST -> Glyph.Todo
            MiniLink.WALLET -> Glyph.Wallet
            MiniLink.MAIL -> Glyph.Mail
            MiniLink.SCENE -> Glyph.Settings
            MiniLink.DATA_LIMIT -> Glyph.Data
            MiniLink.RECENTS -> Glyph.Recents
            MiniLink.APPS -> Glyph.Recents
            else -> Glyph.Star
        }
    }

    /** One line of the picker of the add menu: what to keep ([uri]), its mark, the words the user reads ([row]) and the name the tile gets ([label]). */
    data class Pick(val uri: String, val glyph: Glyph, val row: String, val label: String)

    /**
     * What the user can keep on Start from the hubs: a list of the to do, a card of the wallet (not while the wallet has its lock on: then a card is kept from inside the wallet),
     * a mail account, a scene, the data limit, the recent apps. Blocking: call it off the main thread.
     */
    fun picks(context: Context): List<Pick> {
        val app = context.applicationContext
        val out = ArrayList<Pick>()
        runCatching { Todos.lists(TodoStore(app).load()) }.getOrDefault(emptyList()).forEach {
            out += Pick(MiniLink.todoList(it), Glyph.Todo, app.getString(R.string.hub_row_todo, it), it)
        }
        if (runCatching { !WalletPrefs(app).lock.on }.getOrDefault(false)) {
            runCatching { WalletVault(app).load() }.getOrDefault(emptyList()).forEach {
                out += Pick(MiniLink.wallet(it.id), Glyph.Wallet, app.getString(R.string.hub_row_wallet, it.name), it.name)
            }
        }
        runCatching { MailRepository(app).loadAccounts() }.getOrDefault(emptyList()).forEach {
            out += Pick(MiniLink.mail(it.id), Glyph.Mail, app.getString(R.string.hub_row_mail, it.email), it.email)
        }
        runCatching { SettingsPrefs.scenes(app) }.getOrDefault(emptyList()).forEach {
            out += Pick(MiniLink.scene(it.name), Glyph.Settings, app.getString(R.string.hub_row_scene, it.name), it.name)
        }
        out += Pick(MiniLink.dataLimit(), Glyph.Data, app.getString(R.string.hub_data_limit), app.getString(R.string.hub_data_limit))
        out += Pick(MiniLink.recents(), Glyph.Recents, app.getString(R.string.hub_recents), app.getString(R.string.hub_recents))
        return out
    }

    /** The share of the limit that is used, whole percent; null with no limit. */
    fun percent(used: Long, limit: Long): Int? = if (limit <= 0L || used < 0L) null else (used * 100 / limit).coerceAtMost(999L).toInt()

    /** The things still to do in [list]. */
    fun openIn(items: List<com.metrowin.launcher.todo.TodoItem>, list: String): Int = Todos.openCount(items, list)

    /** The unread texts of the conversation with [address], or 0 when it is not found. */
    fun unreadOf(conversations: List<com.metrowin.launcher.messages.Conversation>, address: String): Int =
        conversations.firstOrNull { PeopleBook.sameNumber(it.address, address) }?.unread ?: 0

    /** How many of the numbers in [missed] are [number]. */
    fun missedFrom(missed: List<String>, number: String): Int = missed.count { PeopleBook.sameNumber(it, number) }

    /**
     * The number on the speed dial of [number] (an option of the People hub): the calls of that person missed and not seen, plus their unread texts.
     * Counts only: nothing of a text or of the log goes on the tile. Blocking: call it off the main thread.
     */
    fun personCount(context: Context, number: String): Int {
        val app = context.applicationContext
        val missed = if (!LivePermissions.isGranted(app, LivePermissions.calls)) 0 else runCatching {
            val rows = ArrayList<String>()
            app.contentResolver.query(
                android.provider.CallLog.Calls.CONTENT_URI, arrayOf(android.provider.CallLog.Calls.NUMBER),
                "${android.provider.CallLog.Calls.TYPE}=? AND ${android.provider.CallLog.Calls.NEW}=1 AND ${android.provider.CallLog.Calls.DATE}>?",
                arrayOf(android.provider.CallLog.Calls.MISSED_TYPE.toString(), MissedCalls.seenAt(app).toString()), null,
            )?.use { while (it.moveToNext()) rows += it.getString(0).orEmpty() }
            missedFrom(rows, number)
        }.getOrDefault(0)
        return missed + unreadOf(runCatching { SmsRepository(app).conversations() }.getOrDefault(emptyList()), number)
    }

    /** The number the tile of [uri] shows now, or null for a tile that has none. Blocking: call it off the main thread. */
    fun count(context: Context, uri: String): Int? {
        val app = context.applicationContext
        if (uri.startsWith(MiniLink.SMS)) {
            val address = android.net.Uri.decode(uri.removePrefix(MiniLink.SMS))
            return unreadOf(SmsRepository(app).conversations(), address)
        }
        val (kind, id) = MiniLink.parse(uri) ?: return null
        return when (kind) {
            MiniLink.TODO_LIST -> openIn(TodoStore(app).load(), id)
            MiniLink.MAIL -> MailSync.unreadOf(app, id)
            MiniLink.DATA_LIMIT -> com.metrowin.launcher.datasense.DataLimitWatch.percent(app)
            MiniLink.RECENTS -> OpenMiniApps.list().size
            else -> null
        }
    }
}
