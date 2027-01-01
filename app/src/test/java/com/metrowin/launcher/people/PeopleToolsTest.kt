package com.metrowin.launcher.people

import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.data.BackupPrefs
import com.metrowin.launcher.data.RecentCall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** The checks, selections, reminders, labels, notes and the vCard preview of the People hub. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PeopleToolsTest {
    private fun person(
        name: String, vararg numbers: String, key: String = name, alt: String = "", org: String = "", emails: List<String> = emptyList(),
        starred: Boolean = false, groups: Set<Long> = emptySet(), birthday: String? = null, events: List<PersonEvent> = emptyList(),
    ) = Person(key, name, starred, null, numbers.toList(), emails, org, 1, groups, birthday, PeopleBook.haystackOf(name, numbers.toList(), emails, org), alt, events)

    @Test
    fun surnameFirstChangesTheShownNameTheOrderAndTheLetter() {
        val mario = person("Mario Rossi", alt = "Rossi, Mario")
        val anna = person("Anna Zeta", alt = "Zeta, Anna")
        val bare = person("Pizza")
        assertEquals("Rossi, Mario", PeopleBook.shownName(mario, true))
        assertEquals("Mario Rossi", PeopleBook.shownName(mario, false))
        assertEquals("Pizza", PeopleBook.shownName(bare, true))
        assertEquals(listOf("Pizza", "Mario Rossi", "Anna Zeta"), PeopleBook.sorted(listOf(anna, mario, bare), true).map { it.name })
        assertEquals(listOf("R", "Z"), PeopleBook.grouped(listOf(mario, anna)) { PeopleBook.shownName(it, true) }.map { it.first })
    }

    @Test
    fun otherDatesComeUpWithTheBirthdays() {
        val today = LocalDate.of(2026, 5, 10)
        val a = person("A", birthday = "1980-05-12", events = listOf(PersonEvent(1, "", "--05-11"), PersonEvent(0, "Name day", "2001-06-30"), PersonEvent(2, "", "--12-25")))
        val list = PeopleBook.upcomingEvents(listOf(a), today, 30)
        assertEquals(listOf(1, 2), list.map { it.days })
        assertEquals(1, list[0].event?.type)
        assertEquals(null, list[1].event)
        assertTrue(PeopleBook.upcomingEvents(listOf(a), today, 60).any { it.event?.label == "Name day" })
    }

    @Test
    fun theCheckFindsEmptyContactsMissingPrefixesAndSharedNumbers() {
        val empty = person("Ghost")
        val local = person("Local", "333 1234567")
        val intl = person("Intl", "+39 333 7654321")
        val shortCode = person("Svc", "4455")
        val a = person("A", "+39 333 1111111")
        val b = person("B", "3331111111")
        val audit = PeopleTools.audit(listOf(empty, local, intl, shortCode, a, b))
        assertEquals(listOf("Ghost"), audit.empty.map { it.name })
        assertEquals(setOf("Local", "B"), audit.noPrefix.map { it.name }.toSet())
        assertEquals(1, audit.shared.size)
        assertEquals(setOf("A", "B"), audit.shared.single().second.map { it.name }.toSet())
        assertTrue(PeopleTools.audit(listOf(intl)).isClean)
    }

    @Test
    fun companiesAreCountedMostCommonFirst() {
        val list = listOf(person("a", org = "Zed"), person("b", org = "Acme"), person("c", org = "Acme "), person("d"), person("e", org = "Beta"))
        assertEquals(listOf("Acme", "Beta", "Zed"), PeopleTools.orgs(list))
        assertEquals(listOf("Acme"), PeopleTools.orgs(list, 1))
    }

    @Test
    fun theLastMetComeFirstAndTheRestKeepTheirOrder() {
        val a = person("A"); val b = person("B"); val c = person("C"); val d = person("D")
        assertEquals(listOf("C", "A", "B", "D"), PeopleTools.byLastTouch(listOf(a, b, c, d), mapOf("A" to 5L, "C" to 9L)).map { it.name })
    }

    @Test
    fun theLastTouchOfAPersonIsTheNewestCallOrTextAndABlockedCallDoesNotCount() {
        val a = person("A", "+39 333 1111111")
        val resolve = { n: String -> if (PeopleBook.sameNumber(n, "3331111111")) a else null }
        val calls = listOf(RecentCall("A", "3331111111", 1, 100L), RecentCall("A", "3331111111", android.provider.CallLog.Calls.BLOCKED_TYPE, 900L), RecentCall("?", "999999999", 1, 500L))
        val last = PeopleRecents.lastTouch(calls, listOf(RecentText("333 1111111", 300L, true)), resolve)
        assertEquals(mapOf("A" to 300L), last)
    }

    @Test
    fun aFavouriteSilentForDaysIsListedUnlessPutOffOrTheLogIsTooShort() {
        val day = 86_400_000L
        val now = 100 * day
        val old = person("Old"); val fresh = person("Fresh"); val never = person("Never"); val later = person("Later"); val plain = person("Plain")
        val people = listOf(old, fresh, never, later, plain)
        val last = mapOf("Old" to now - 40 * day, "Fresh" to now - 2 * day, "Later" to now - 50 * day, "Plain" to now - 90 * day)
        val chosen = { p: Person -> p.name != "Plain" }
        val out = PeopleTools.toRecontact(people, chosen, last, mapOf("Later" to now + day), now, 30, 0L)
        assertEquals(listOf("Never", "Old"), out.map { it.first.name })
        assertEquals(null, out[0].second)
        // A log that only reaches back 10 days says nothing about someone it has no line for.
        assertEquals(listOf("Old"), PeopleTools.toRecontact(people, chosen, last, emptyMap(), now, 30, now - 10 * day).map { it.first.name }.filter { it != "Later" })
        assertTrue(PeopleTools.toRecontact(people, chosen, last, emptyMap(), now, 0, 0L).isEmpty())
    }

    @Test
    fun theLogCoversOnlyAsFarAsAFullListGoes() {
        assertEquals(0L, PeopleTools.coveredSince(listOf(5L, 9L), 60, listOf(7L), 80))
        assertEquals(5L, PeopleTools.coveredSince(listOf(5L, 9L), 2, listOf(7L), 80))
        assertEquals(7L, PeopleTools.coveredSince(listOf(5L, 9L), 2, listOf(7L, 8L), 2))
    }

    @Test
    fun anExportTakesTheFavouritesAGroupOrTheSearch() {
        val a = person("Anna", starred = true, groups = setOf(1L)); val b = person("Bob", key = "kb", groups = setOf(2L)); val c = person("Carl", groups = setOf(1L))
        val all = listOf(a, b, c)
        assertEquals(3, PeopleTools.select(all, ExportScope.All, emptySet()).size)
        assertEquals(listOf("Anna", "Bob"), PeopleTools.select(all, ExportScope.Favourites, setOf("kb")).map { it.name })
        assertEquals(listOf("Anna", "Carl"), PeopleTools.select(all, ExportScope.Group(1), emptySet()).map { it.name })
        assertEquals(listOf("Bob"), PeopleTools.select(all, ExportScope.Search("bo"), emptySet()).map { it.name })
    }

    @Test
    fun theReminderIsDueAt8ThenAt20ForTheEveAndAfterThatTomorrowAt8() {
        val zone = ZoneId.of("Europe/Rome")
        fun at(h: Int, m: Int = 0) = ZonedDateTime.of(2026, 5, 10, h, m, 0, 0, zone)
        assertEquals(at(8) to false, PeopleTools.nextReminder(at(6), false))
        assertEquals(at(8).plusDays(1) to false, PeopleTools.nextReminder(at(9), false))
        assertEquals(at(20) to true, PeopleTools.nextReminder(at(9), true))
        assertEquals(at(8).plusDays(1) to false, PeopleTools.nextReminder(at(21), true))
    }

    @Test
    fun theRemindersAreTodayAndTomorrowOnlyWhenAsked() {
        val today = LocalDate.of(2026, 5, 10)
        val a = person("A", birthday = "--05-10"); val b = person("B", birthday = "--05-11"); val c = person("C", birthday = "--05-12")
        assertEquals(listOf("A"), PeopleTools.reminders(listOf(a, b, c), today, false).map { it.first.name })
        assertEquals(listOf("A", "B"), PeopleTools.reminders(listOf(a, b, c), today, true).map { it.first.name })
    }

    @Test
    fun aTextCountsItsPartsByTheAlphabet() {
        assertEquals(0, PeopleTools.smsParts(""))
        assertEquals(1, PeopleTools.smsParts("a".repeat(160)))
        assertEquals(2, PeopleTools.smsParts("a".repeat(161)))
        assertEquals(1, PeopleTools.smsParts("é".repeat(70)))
        assertEquals(2, PeopleTools.smsParts("é".repeat(71) + "ж"))
    }

    @Test
    fun labelsAreKeptApartFromTheContacts() {
        var set = emptySet<String>()
        set = PeopleTools.toggleLabel(set, "k1", " Family ")
        set = PeopleTools.toggleLabel(set, "k2", "Family")
        set = PeopleTools.toggleLabel(set, "k2", "Work")
        assertEquals(listOf("Family", "Work"), PeopleTools.labels(set))
        assertEquals(setOf("k1", "k2"), PeopleTools.membersOf(set, "Family"))
        assertEquals(listOf("Family", "Work"), PeopleTools.labelsOf(set, "k2"))
        assertTrue(PeopleTools.hasLabel(set, "k1", "Family"))
        set = PeopleTools.toggleLabel(set, "k1", "Family")
        assertFalse(PeopleTools.hasLabel(set, "k1", "Family"))
        assertEquals(set, PeopleTools.toggleLabel(set, "k1", "  "))
    }

    @Test
    fun aPrivateNoteIsCutAndTheOldestGoPastTheLimit() {
        assertEquals(mapOf("a" to "x"), PeopleTools.withNote(emptyMap(), "a", " x "))
        assertTrue(PeopleTools.withNote(mapOf("a" to "x"), "a", "  ").isEmpty())
        assertEquals(PeopleTools.MAX_NOTE, PeopleTools.withNote(emptyMap(), "a", "z".repeat(900))["a"]!!.length)
        var notes = emptyMap<String, String>()
        repeat(PeopleTools.MAX_NOTES + 5) { notes = PeopleTools.withNote(notes, "k$it", "n") }
        assertEquals(PeopleTools.MAX_NOTES, notes.size)
        assertFalse("k0" in notes)
    }

    @Test
    fun aVcfFileIsReadBeforeItIsHandedOver() {
        val text = "BEGIN:VCARD\r\nVERSION:3.0\r\nFN:Mario Rossi\r\nTEL;TYPE=CELL:+39 333 1234567\r\nTEL:0123 456\r\nEND:VCARD\r\n" +
            "BEGIN:VCARD\nN:Bianchi;Anna;;;\nitem1.TEL:111222333\nEND:VCARD\n" +
            "BEGIN:VCARD\nFN:Long\\, name that is\n  folded\nEND:VCARD\n" +
            "BEGIN:VCARD\nVERSION:3.0\nEND:VCARD\n"
        val list = PeopleTools.parseVcf(text)
        assertEquals(3, list.size)
        assertEquals(VcfEntry("Mario Rossi", listOf("+39 333 1234567", "0123 456")), list[0])
        assertEquals(VcfEntry("Anna Bianchi", listOf("111222333")), list[1])
        assertEquals("Long, name that is folded", list[2].name.replace("  ", " "))
        val snapshot = PeopleSnapshot(listOf(person("Mario", "3331234567")), emptyMap())
        assertTrue(PeopleTools.inBook(list[0], snapshot))
        assertFalse(PeopleTools.inBook(list[1], snapshot))
        assertTrue(PeopleTools.parseVcf("not a card").isEmpty())
    }

    @Test
    fun theNameAndNumbersAsPlainText() {
        assertEquals("Mario\n+39 1\n+39 2", PeopleTools.plainText("Mario", listOf("+39 1", "+39 2")))
    }

    @Test
    fun theNewOptionsStartOffOrAsBefore() {
        val prefs = PeoplePrefs(ApplicationProvider.getApplicationContext<android.app.Application>())
        assertFalse(prefs.surnameFirst); assertFalse(prefs.recentOrder); assertFalse(prefs.orgChips)
        assertFalse(prefs.birthdayReminder); assertFalse(prefs.birthdayEve)
        assertTrue(prefs.hidden.isEmpty())
        prefs.toggleHidden("k"); prefs.toggleLabel("k", "Work"); prefs.putOff("k", 77L)
        val again = PeoplePrefs(ApplicationProvider.getApplicationContext<android.app.Application>())
        assertEquals(setOf("k"), again.hidden)
        assertEquals(setOf("k"), PeopleTools.membersOf(again.labels, "Work"))
        assertEquals(mapOf("k" to 77L), again.later)
        again.putOff("k", 99L)
        assertEquals(mapOf("k" to 99L), again.later)
    }

    @Test
    fun theBackupBringsBackTheFavouritesTheCallBackListAndTheOrderButNotTheReminders() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val prefs = PeoplePrefs(context)
        prefs.toggleFavourite("fav"); prefs.toggleCallBack("cb", 3L); prefs.order = "3210"; prefs.surnameFirst = true; prefs.birthdayReminder = true
        val saved = BackupPrefs.decode(BackupPrefs.encode(BackupPrefs.read(context)))
        assertEquals(listOf("fav"), saved["people_app:favourites"])
        assertEquals("3210", saved["people_app:order"])
        assertEquals(true, saved["people_app:surname_first"])
        assertFalse("people_app:birthday_reminder" in saved)
        context.getSharedPreferences(PeoplePrefs.FILE, 0).edit().clear().commit()
        BackupPrefs.apply(context, saved)
        val back = PeoplePrefs(context)
        assertTrue(back.isFavourite("fav"))
        assertEquals(mapOf("cb" to 3L), back.callBack)
        assertEquals("3210", back.order)
        assertTrue(back.surnameFirst)
        assertFalse(back.birthdayReminder)
    }
}
