package com.metrowin.launcher

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.data.AppRepository
import com.metrowin.launcher.data.HubLinks
import com.metrowin.launcher.data.LauncherSettings
import com.metrowin.launcher.data.LayoutBackup
import com.metrowin.launcher.data.LayoutBackupCodec
import com.metrowin.launcher.data.MiniLink
import com.metrowin.launcher.data.ShortcutCodec
import com.metrowin.launcher.data.ShortcutDef
import com.metrowin.launcher.data.ShortcutKind
import com.metrowin.launcher.mail.MailLink
import com.metrowin.launcher.messages.Conversation
import com.metrowin.launcher.model.Glyph
import com.metrowin.launcher.model.Launch
import com.metrowin.launcher.model.Tile
import com.metrowin.launcher.model.TileData
import com.metrowin.launcher.model.TileSize
import com.metrowin.launcher.todo.TodoActivity
import com.metrowin.launcher.todo.TodoItem
import com.metrowin.launcher.wallet.WalletActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The tiles of Start that open a place inside a hub: their link, how they are saved and read back (old layouts too), and where a touch goes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HubLinksTest {
    private val app: Application get() = ApplicationProvider.getApplicationContext()

    @Test
    fun aLinkKeepsAnyNameAndCardIdIntact() {
        val names = listOf("Spesa", "Casa & giardino", "50% / sconti", "perché è così", "a b\tc")
        for (name in names) {
            assertEquals(MiniLink.TODO_LIST to name, MiniLink.parse(MiniLink.todoList(name)))
            assertEquals(MiniLink.SCENE to name, MiniLink.parse(MiniLink.scene(name)))
            assertEquals(MiniLink.WALLET to name, MiniLink.parse(MiniLink.wallet(name)))
        }
        assertEquals(MiniLink.MAIL to "acc-1", MiniLink.parse(MiniLink.mail("acc-1")))
    }

    @Test
    fun theLimitAndTheRecentsNeedNoId() {
        assertEquals(MiniLink.DATA_LIMIT to "", MiniLink.parse(MiniLink.dataLimit()))
        assertEquals(MiniLink.RECENTS to "", MiniLink.parse(MiniLink.recents()))
        // A list or a card with no name is not a link.
        assertNull(MiniLink.parse("metrowin://todolist/"))
        assertNull(MiniLink.parse("metrowin://wallet/"))
        assertNull(MiniLink.parse("metrowin://nowhere/x"))
    }

    @Test
    fun onlyTheHubLinksAreKeptAsHubTiles() {
        assertTrue(MiniLink.isHub(MiniLink.todoList("Spesa")))
        assertTrue(MiniLink.isHub(MiniLink.sms("+39 333 1234567")))
        assertTrue(MiniLink.isHub(MiniLink.recents()))
        // A note and an F-Droid app have tiles of their own kinds.
        assertFalse(MiniLink.isHub(MiniLink.note("abc")))
        assertFalse(MiniLink.isHub(MiniLink.fdroid("org.example")))
        assertFalse(MiniLink.isHub("content://com.android.contacts/contacts/lookup/x"))
    }

    @Test
    fun aHubTileIsSavedAndReadBack() {
        val tile = ShortcutDef("shortcut:hublink:1", ShortcutKind.HubLink, "Spesa", MiniLink.todoList("Spesa"))
        val back = ShortcutCodec.decode(ShortcutCodec.encode(listOf(tile)))!!.single()
        assertEquals(tile, back)
        val item = back.toItem(null)
        assertTrue(item.pinOnly)
        assertEquals(Launch.Link(MiniLink.todoList("Spesa")), item.launch)
        assertEquals(TileData.Hub(MiniLink.todoList("Spesa")), item.data)
        assertEquals(Glyph.Todo, item.glyph)
        // A text of the hub never goes into the tile: only its name.
        assertNull(item.note)
    }

    @Test
    fun theGlyphFollowsThePlace() {
        assertEquals(Glyph.Wallet, HubLinks.glyph(MiniLink.wallet("c")))
        assertEquals(Glyph.Mail, HubLinks.glyph(MiniLink.mail("a")))
        assertEquals(Glyph.Data, HubLinks.glyph(MiniLink.dataLimit()))
        assertEquals(Glyph.Messaging, HubLinks.glyph(MiniLink.sms("+393331234567")))
        assertEquals(Glyph.Recents, HubLinks.glyph(MiniLink.recents()))
    }

    @Test
    fun aLayoutFromBeforeTheHubTilesReadsAsItDid() {
        val old = """[{"id":"shortcut:site:1","kind":"site","label":"Example","uri":"https://example.com"},
            {"id":"shortcut:notelink:2","kind":"notelink","label":"Shopping","uri":"metrowin://note/abc"},
            {"id":"shortcut:fdroidlink:3","kind":"fdroidlink","label":"Firefox","uri":"metrowin://fdroid/org.mozilla.fennec_fdroid"}]"""
        val read = ShortcutCodec.decode(old)!!
        assertEquals(listOf(ShortcutKind.Site, ShortcutKind.NoteLink, ShortcutKind.FdroidLink), read.map { it.kind })
        // And written again with a hub tile among them, the old ones are the same.
        val hub = ShortcutDef("shortcut:hublink:4", ShortcutKind.HubLink, "Cinema", MiniLink.scene("Cinema"))
        assertEquals(read + hub, ShortcutCodec.decode(ShortcutCodec.encode(read + hub)))
    }

    @Test
    fun aLayoutBackupCarriesTheHubTilesAndTheOldBackupStillRestores() {
        val hub = ShortcutDef("shortcut:hublink:5", ShortcutKind.HubLink, "Wallet card", MiniLink.wallet("card-9"))
        val pages = listOf(listOf<com.metrowin.launcher.model.StartEntry>(Tile(hub.id, TileSize.Medium)))
        val backup = LayoutBackupCodec.encode(LayoutBackup(pages, listOf(hub), LauncherSettings()), exportedAt = 1L)
        val restored = LayoutBackupCodec.decode(backup, LauncherSettings())!!
        assertEquals(listOf(hub), restored.shortcuts)
        assertEquals(pages, restored.pages)
        val before = """{"format": "metrowin-layout", "version": 1, "pages": [[{"id":"a","size":"m"}]]}"""
        assertTrue(LayoutBackupCodec.decode(before, LauncherSettings())!!.shortcuts.isEmpty())
    }

    @Test
    fun theNumbersOnTheTiles() {
        assertEquals(62, HubLinks.percent(620, 1000))
        assertEquals(100, HubLinks.percent(1000, 1000))
        assertEquals(999, HubLinks.percent(Long.MAX_VALUE / 200, 1))
        assertNull(HubLinks.percent(5, 0))
        assertNull(HubLinks.percent(-1, 10))
        val items = listOf(
            TodoItem(id = 1, text = "milk", list = "Spesa"), TodoItem(id = 2, text = "eggs", list = "Spesa"),
            TodoItem(id = 3, text = "done", list = "Spesa", done = true), TodoItem(id = 4, text = "paint", list = "Casa"),
        )
        assertEquals(2, HubLinks.openIn(items, "Spesa"))
        assertEquals(0, HubLinks.openIn(items, "Nowhere"))
        val chats = listOf(Conversation(1, "+39 333 1234567", "Anna", "hi", 0L, 3), Conversation(2, "0212345678", null, "x", 0L, 1))
        assertEquals(3, HubLinks.unreadOf(chats, "3331234567"))
        assertEquals(0, HubLinks.unreadOf(chats, "999"))
        assertEquals(2, HubLinks.missedFrom(listOf("+393331234567", "0212345678", "3331234567"), "333 1234567"))
    }

    @Test
    fun aTouchOpensThePlaceTheTileStandsFor() {
        val repo = AppRepository(app)
        fun go(uri: String, label: String = "x") = run {
            assertTrue(repo.launch(ShortcutDef("s", ShortcutKind.HubLink, label, uri).toItem(null), null))
            shadowOf(app).nextStartedActivity
        }
        val todo = go(MiniLink.todoList("Spesa"))
        assertEquals(TodoActivity::class.java.name, todo.component!!.className)
        assertEquals("Spesa", todo.getStringExtra(TodoActivity.EXTRA_LIST))
        val card = go(MiniLink.wallet("card-9"))
        assertEquals(WalletActivity::class.java.name, card.component!!.className)
        assertEquals("card-9", card.getStringExtra(WalletActivity.EXTRA_CARD))
        val mail = go(MiniLink.mail("acc-1"))
        assertEquals(com.metrowin.launcher.mail.MailActivity::class.java.name, mail.component!!.className)
        assertEquals("acc-1", mail.getStringExtra(MailLink.ACCOUNT))
        assertEquals(com.metrowin.launcher.datasense.DataSenseActivity::class.java.name, go(MiniLink.dataLimit()).component!!.className)
        assertEquals(com.metrowin.launcher.recents.RecentsActivity::class.java.name, go(MiniLink.recents()).component!!.className)
        val chat = go(MiniLink.sms("+393331234567"))
        assertEquals("+393331234567", chat.getStringExtra(com.metrowin.launcher.messages.MessagesActivity.EXTRA_ADDRESS))
    }

    @Test
    fun aSceneThatWasDeletedOpensNothing() {
        val repo = AppRepository(app)
        assertTrue(repo.launch(ShortcutDef("s", ShortcutKind.HubLink, "Gone", MiniLink.scene("Gone")).toItem(null), null))
        assertNull(shadowOf(app).nextStartedActivity)
    }
}
