package com.metrowin.launcher

import com.metrowin.launcher.notifications.LiveCard
import com.metrowin.launcher.data.MiniTiles
import com.metrowin.launcher.data.MiniWords
import com.metrowin.launcher.notes.NoteCrypt
import com.metrowin.launcher.wallet.Card
import com.metrowin.launcher.wallet.CardKind
import com.metrowin.launcher.wallet.CodeFormat
import com.metrowin.launcher.wallet.Imported
import com.metrowin.launcher.wallet.Relock
import com.metrowin.launcher.wallet.SortMode
import com.metrowin.launcher.wallet.Wallet
import com.metrowin.launcher.wallet.WalletAlerts
import com.metrowin.launcher.wallet.WalletBackup
import com.metrowin.launcher.wallet.WalletCalendar
import com.metrowin.launcher.wallet.WalletPdf
import com.metrowin.launcher.wallet.WalletPhotos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** The twenty improvements of the wallet that have logic: the order, the labels, the dates, the lock, the pass, the pictures. */
class WalletHubTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val day = LocalDate.of(2030, 6, 15).toEpochDay()

    private fun card(id: String, name: String = id, expiry: Long = 0L, kind: CardKind = CardKind.Loyalty, label: String = "", order: Long = 0L, code: String = "C$id") =
        Card(id, name, code, kind = kind, expiry = expiry, label = label, order = order)

    // --- the order by hand (11)

    @Test
    fun `manual order puts moved cards first and the rest by name`() {
        val cards = listOf(card("a", order = 2), card("b", order = 1), card("c"), card("d"))
        assertEquals(listOf("b", "a", "c", "d"), Wallet.sorted(cards, SortMode.Manual).map { it.id })
        assertEquals(listOf("c", "a", "b"), Wallet.reordered(cards, listOf("c", "a", "b")).filter { it.order != 0L }.sortedBy { it.order }.map { it.id })
        assertEquals(listOf("a", "c", "b"), Wallet.moved(listOf("a", "b", "c"), "b", 1))
        assertEquals(listOf("a", "b"), Wallet.moved(listOf("a", "b"), "a", -1))
    }

    // --- the labels (12)

    @Test
    fun `labels are cleaned, reused in the case of the first, capped and grouped`() {
        val cards = listOf(card("1", label = "Trains"), card("2", label = "Groceries"), card("3"))
        assertEquals("Trains", Wallet.cleanLabel("  trains ", cards))
        assertEquals("Family tree", Wallet.cleanLabel("Family   tree", cards))
        val many = (1..Wallet.MAX_LABELS).map { card("x$it", label = "L$it") }
        assertEquals("a new label past the cap is refused", "", Wallet.cleanLabel("brand new", many))
        assertEquals("L3", Wallet.cleanLabel("l3", many))
        assertEquals(Wallet.MAX_LABEL, Wallet.cleanLabel("x".repeat(100), emptyList()).length)
        val groups = Wallet.byLabel(Wallet.sorted(cards, SortMode.Name))
        assertEquals(listOf("Groceries", "Trains", ""), groups.map { it.first })
        assertEquals(listOf("3"), groups.last().second.map { it.id })
        assertTrue(Wallet.matches(cards[0], "train", inNote = false))
    }

    // --- the same code twice (13)

    @Test
    fun `a card with the same code and format is found, but not the card itself`() {
        val cards = listOf(Card("1", "Coop", "123456", CodeFormat.Code128), Card("2", "Other", "123456", CodeFormat.Qr))
        assertEquals("1", Wallet.duplicate(cards, "123456", CodeFormat.Code128, "new")?.id)
        assertNull(Wallet.duplicate(cards, "123456", CodeFormat.Code128, "1"))
        assertEquals("2", Wallet.duplicate(cards, "123456", CodeFormat.Qr, "new")?.id)
        assertNull(Wallet.duplicate(cards, "999", CodeFormat.Code128, "new"))
    }

    // --- the lock (15)

    @Test
    fun `the lock is asked again as the user chose`() {
        val now = 10_000_000L
        assertTrue(Relock.Minute.needsToOpen(now, 0L))
        assertFalse(Relock.Minute.needsToOpen(now, now - 30_000))
        assertTrue(Relock.Minute.needsToOpen(now, now - 61_000))
        assertTrue("every time", Relock.Always.needsToOpen(now, now - 1))
        assertFalse(Relock.FiveMinutes.needsToOpen(now, now - 200_000))
        assertTrue(Relock.FiveMinutes.needsToOpen(now, now - 301_000))
        assertFalse("once while open", Relock.WhileOpen.needsToOpen(now, now - 9_000_000))
        assertTrue(Relock.WhileOpen.needsToOpen(now, 0L))
        // A card page restored by the system must not give way at once in "every time" or "while open" when the lock was given.
        assertFalse(Relock.Always.needsToStay(now, now - 5_000))
        assertFalse(Relock.WhileOpen.needsToStay(now, now - 5_000_000))
        assertTrue(Relock.Always.needsToStay(now, 0L))
        assertTrue(Relock.Minute.needsToStay(now, now - 61_000))
    }

    // --- the backup reminder (16)

    @Test
    fun `a backup is due after 90 days or 5 new cards, and never for an empty wallet`() {
        val dayMs = 86_400_000L
        val now = 1000 * dayMs
        assertFalse(Wallet.backupDue(0, 0, 0, 9, now))
        assertFalse(Wallet.backupDue(3, now - 10 * dayMs, now - 200 * dayMs, 4, now))
        assertTrue(Wallet.backupDue(3, now - 10 * dayMs, 0, 5, now))
        assertTrue(Wallet.backupDue(3, now - 91 * dayMs, 0, 0, now))
        assertTrue("never saved: counted from the first sight", Wallet.backupDue(3, 0, now - 91 * dayMs, 0, now))
        assertFalse("nothing known yet", Wallet.backupDue(3, 0, 0, 0, now))
    }

    // --- the tickets that go by themselves (8) and the count of the tile (10)

    @Test
    fun `only tickets that ended longer ago than the days chosen are dropped`() {
        val today = day
        val cards = listOf(
            card("old", expiry = today - 40, kind = CardKind.Ticket), card("recent", expiry = today - 10, kind = CardKind.Ticket),
            card("loyal", expiry = today - 400), card("open", kind = CardKind.Ticket),
        )
        assertEquals(listOf("old"), Wallet.expiredTickets(cards, today, 30).map { it.id })
        assertEquals(listOf("old", "recent"), Wallet.expiredTickets(cards, today, 7).map { it.id })
        assertTrue(Wallet.expiredTickets(cards, today, 0).isEmpty())
    }

    @Test
    fun `the tile counts the cards that end soon and says only a number`() {
        val cards = listOf(card("a", expiry = day + 3), card("b", expiry = day + 30), card("c", expiry = day + 31), card("d", expiry = day - 1), card("e"))
        assertEquals(2, Wallet.expiringCount(cards, day))
        val w = MiniWords({ "" }, { "" }, { "" }, "locked", "rec", "top", expiringCards = { "$it ending" })
        val faces = MiniTiles.wallet(w, cards, locked = false, today = day)
        assertEquals(listOf(LiveCard.Digest("2 ending", "")), faces)
        assertTrue(MiniTiles.wallet(w, cards, locked = true, today = day).isEmpty())
        assertTrue(MiniTiles.wallet(w, listOf(card("z", expiry = day + 90)), locked = false, today = day).isEmpty())
    }

    // --- the number to read (19)

    @Test
    fun `a number of digits is grouped by four and anything else is left`() {
        assertEquals("1234 5678 90", Wallet.grouped("1234567890"))
        assertEquals("1234", Wallet.grouped("1234"))
        assertEquals("AB-12345", Wallet.grouped("AB-12345"))
        assertEquals("", Wallet.grouped(""))
    }

    // --- the warning of the end date (7)

    @Test
    fun `the warning rings a week before the last day at nine, and not for a day that passed`() {
        val ring = WalletAlerts.alertAt(card("a", expiry = day), 0L, ZoneOffset.UTC)
        assertEquals(LocalDate.ofEpochDay(day - 7).atTime(9, 0).toInstant(ZoneOffset.UTC).toEpochMilli(), ring)
        assertEquals(0L, WalletAlerts.alertAt(card("a", expiry = day), ring + 1, ZoneOffset.UTC))
        assertEquals(0L, WalletAlerts.alertAt(card("a"), 0L, ZoneOffset.UTC))
    }

    // --- what is kept (3, 4, 5, 12) and what a backup leaves out

    @Test
    fun `the new fields survive the file, and a backup leaves out the pictures and the reminder`() {
        val card = Card(
            "1", "Rail", "ABC", CodeFormat.Qr, CardKind.Ticket, expiry = 5, details = listOf("Seat" to "12A", "Platform" to "4"), eventAt = 1234L, place = "Milano",
            pin = "9876", holder = "Ada", number = "55", phone = "800", label = "Trains", order = 3, front = "11111111-2222-3333-4444-555555555555.wph", back = "", reminderId = 9,
        )
        assertEquals(listOf(card), Wallet.decode(Wallet.encode(listOf(card))))
        val shared = Wallet.decode(Wallet.encode(listOf(card), local = false)).single()
        assertEquals("", shared.front)
        assertEquals(0L, shared.reminderId)
        assertEquals(card.copy(front = "", reminderId = 0), shared)
        // A name that is not one of ours never reaches the file system.
        val bad = Wallet.decode("""[{"id":"1","name":"x","code":"1","front":"../../x"}]""").single()
        assertEquals("", bad.front)
        // An older file has none of them.
        assertEquals(emptyList<Pair<String, String>>(), Wallet.decode("""[{"id":"1","name":"x","code":"1"}]""").single().details)
    }

    @Test
    fun `a restored card keeps the pictures and the reminder of this phone`() {
        val mine = Card("1", "Old", "1", front = "11111111-2222-3333-4444-555555555555.wph", reminderId = 4)
        val merged = Wallet.merge(listOf(mine), listOf(Card("1", "New", "1")))
        assertEquals("New", merged.single().name)
        assertEquals(mine.front, merged.single().front)
        assertEquals(4L, merged.single().reminderId)
    }

    // --- the pass (1, 3, 18)

    private fun zipOf(passJson: String): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { it.putNextEntry(ZipEntry("pass.json")); it.write(passJson.toByteArray()); it.closeEntry() }
        return out.toByteArray()
    }

    @Test
    fun `a pass gives its fields, its date and its place`() {
        val json = """{"organizationName":"Rail","relevantDate":"2030-06-15T10:30:00+02:00",
            "boardingPass":{"headerFields":[{"key":"gate","label":"Platform","value":"4"}],
              "primaryFields":[{"key":"from","label":"From","value":"Milano Centrale"},{"key":"empty","label":"x","value":""}],
              "secondaryFields":[{"key":"seat","label":"Seat","value":"12A"},{"key":"pax","value":"Ada Lovelace"}],
              "backFields":[{"key":"terms","label":"Terms","value":"very long text"}]},
            "barcodes":[{"format":"PKBarcodeFormatQR","message":"T-1"}]}"""
        val card = (WalletBackup.read(zipOf(json)) as Imported.Cards).cards.single()
        assertEquals(listOf("Platform" to "4", "From" to "Milano Centrale", "Seat" to "12A", "pax" to "Ada Lovelace"), card.details)
        assertEquals(java.time.OffsetDateTime.parse("2030-06-15T10:30:00+02:00").toInstant().toEpochMilli(), card.eventAt)
        assertEquals("Milano Centrale", card.place)
        assertFalse("the code is not among the details", card.details.any { it.second == "T-1" })
    }

    @Test
    fun `a pass with too many fields keeps the first twelve`() {
        val fields = (1..30).joinToString(",") { """{"key":"k$it","label":"L$it","value":"v$it"}""" }
        val json = """{"organizationName":"Rail","eventTicket":{"primaryFields":[$fields]},"barcodes":[{"format":"PKBarcodeFormatQR","message":"T-1"}]}"""
        assertEquals(Wallet.MAX_DETAILS, (WalletBackup.read(zipOf(json)) as Imported.Cards).cards.single().details.size)
    }

    @Test
    fun `the calendar event has the name and the place, never the code`() {
        val timed = WalletCalendar.slot(Card("1", "Rail", "SECRET", eventAt = 1_000_000L, place = "Milano"))!!
        assertEquals(1_000_000L, timed.start)
        assertEquals(1_000_000L + 3_600_000L, timed.end)
        assertFalse(timed.allDay)
        assertEquals(60, timed.reminderMin)
        val whole = WalletCalendar.slot(Card("2", "Pass", "SECRET", expiry = 100))!!
        assertTrue(whole.allDay)
        assertEquals(100 * 86_400_000L, whole.start)
        assertEquals(86_400_000L, whole.end - whole.start)
        assertNull(WalletCalendar.slot(Card("3", "None", "x")))
    }

    // --- the PDF (2)

    @Test
    fun `a page is drawn 1800 wide and a very tall one is kept under the pixel limit`() {
        assertEquals(1800 to 2547, WalletPdf.size(595, 842))
        val (w, h) = WalletPdf.size(100, 10_000)
        assertTrue(w.toLong() * h <= 6_000_000L)
        assertEquals(1 to 1, WalletPdf.size(0, 0))
    }

    // --- the pictures of the card (4)

    private class FakeCrypt(var working: Boolean = true) : NoteCrypt {
        override fun encrypt(plain: String) = "x" + plain.reversed()
        override fun decrypt(text: String): String? = if (working && text.startsWith("x")) text.drop(1).reversed() else null
    }

    @Test
    fun `a picture is sealed in a file, read back, and the ones no card holds are pruned`() {
        val dir = folder.newFolder("photos")
        val crypt = FakeCrypt()
        val photos = WalletPhotos(dir, crypt)
        val bytes = ByteArray(300) { it.toByte() }
        val a = photos.save(bytes)!!
        val b = photos.save(bytes)!!
        assertTrue(WalletPhotos.valid(a))
        assertTrue("the file is not the picture", !java.io.File(dir, a).readBytes().contentEquals(bytes))
        assertTrue(photos.load(a)!!.contentEquals(bytes))
        assertEquals(1, photos.prune(setOf(a)))
        assertNull(photos.load(b))
        assertNotNull(photos.load(a))
        // Without the key nothing can be read; a bad name and an empty or too big picture are refused.
        crypt.working = false
        assertNull(photos.load(a))
        assertNull(photos.load("../x"))
        assertNull(photos.save(ByteArray(0)))
        assertNull(photos.save(ByteArray(WalletPhotos.MAX_BYTES + 1)))
        photos.delete(a)
        assertFalse(java.io.File(dir, a).exists())
    }
}
