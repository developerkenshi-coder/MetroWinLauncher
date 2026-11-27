package com.metrowin.launcher

import android.content.Context
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.data.Prefs
import com.metrowin.launcher.maps.Geo
import com.metrowin.launcher.maps.MapsBackup
import com.metrowin.launcher.maps.MapsClean
import com.metrowin.launcher.maps.MapsDb
import com.metrowin.launcher.maps.MapsMigrations
import com.metrowin.launcher.maps.MapsOption
import com.metrowin.launcher.maps.MapsSpace
import com.metrowin.launcher.maps.MapsStore
import com.metrowin.launcher.maps.NetService
import com.metrowin.launcher.maps.Place
import com.metrowin.launcher.maps.PlaceMedia
import com.metrowin.launcher.maps.Route
import com.metrowin.launcher.maps.SavedRoute
import com.metrowin.launcher.maps.Sealer
import com.metrowin.launcher.maps.Travel
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Random

/**
 * What the map keeps (MT37 to MT48): the move from the preferences to SQLite starts from the data of the version before (written below as that version wrote them) and loses nothing,
 * a step that cannot finish leaves the old data in use, Home and Work sealed and unsealed, the copy with its sum, the atomic write, the names of the photos, the tidying and the room.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MapsDataSafeTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val prefs get() = Prefs.open(context, "metrowin_maps")

    @Before fun fresh() { MapsDb.reset() }

    @After fun close() { MapsDb.reset() }

    /** The data as 26.11.10B kept them in the file of the map. */
    private val oldFavorites = """[{"n":"Casa di Anna","la":45.4642,"lo":9.19,"ca":"Amici","co":2,"no":"citofono 12"},{"n":"Farmacia","la":45.47,"lo":9.2,"k":"pharmacy","ph":"+39 02 123","oh":"Mo-Fr 09:00-19:00"},{"n":"Ponte","la":45.5,"lo":9.25,"ca":"Da provare"}]"""
    private val oldRecents = """["duomo","via roma 12"]"""
    private val oldViewed = """[{"n":"Stazione","la":45.48,"lo":9.2}]"""
    private val oldIcons = """{"Amici":"heart","Da provare":"star"}"""

    private fun putOld() = prefs.edit {
        putString("favorites", oldFavorites); putString("recents", oldRecents); putString("viewed", oldViewed); putString("list_icons", oldIcons)
        putString("special_home", """[{"n":"Casa","la":45.46,"lo":9.18}]""")
    }

    // --- the move to SQLite (MT37, MT40)

    @Test fun theDataOfTheVersionBeforeSurviveTheMoveToSqlite() {
        putOld()
        val store = MapsStore(context)
        assertEquals("both steps of the schema are done", 2, prefs.getInt("schema_version", 0))
        val favorites = store.favorites()
        assertEquals(listOf("Casa di Anna", "Farmacia", "Ponte"), favorites.map { it.name })
        assertEquals("Amici", favorites[0].category)
        assertEquals(2, favorites[0].color)
        assertEquals("citofono 12", favorites[0].note)
        assertEquals("pharmacy", favorites[1].kind)
        assertEquals("+39 02 123", favorites[1].phone)
        assertEquals("Mo-Fr 09:00-19:00", favorites[1].hours)
        assertEquals(listOf("duomo", "via roma 12"), store.recents())
        assertEquals(listOf("Stazione"), store.viewed().map { it.name })
        assertEquals(mapOf("Amici" to "heart", "Da provare" to "star"), store.listIcons())
        assertEquals("Home stays where it was", "Casa", store.special("home")?.name)
        // the saved places and the signs of the lists stay in the preferences for a version, the histories do not
        assertEquals(oldFavorites, prefs.getString("favorites", null))
        assertEquals(oldIcons, prefs.getString("list_icons", null))
        assertFalse(prefs.contains("recents"))
        assertFalse(prefs.contains("viewed"))
    }

    @Test fun whatIsSavedAfterTheMoveGoesToSqliteAndComesBack() {
        putOld()
        val store = MapsStore(context)
        val next = store.favorites() + Place("Nuovo", 45.0, 9.0, category = "Amici")
        store.setFavorites(next)
        store.addRecent("nuova ricerca")
        store.setListIcon("Vacanza", "sun")
        store.addViewed(Place("Piazza", 45.1, 9.1))
        val again = MapsStore(context)
        assertEquals(4, again.favorites().size)
        assertEquals("nuova ricerca", again.recents().first())
        assertEquals("sun", again.listIcons()["Vacanza"])
        assertEquals("Piazza", again.viewed().first().name)
        again.removeList("Vacanza")
        assertNull(MapsStore(context).listIcons()["Vacanza"])
        again.clearRecents(); again.clearViewed()
        assertTrue(MapsStore(context).recents().isEmpty() && MapsStore(context).viewed().isEmpty())
        assertEquals("the old copy in the preferences is not what is read", oldFavorites, prefs.getString("favorites", null))
    }

    @Test fun aNewPhoneStartsOnSqliteWithNothingToMove() {
        val store = MapsStore(context)
        assertEquals(2, prefs.getInt("schema_version", 0))
        assertTrue(store.favorites().isEmpty())
        store.setFavorites(listOf(Place("A", 1.0, 2.0)))
        assertEquals(1, MapsStore(context).favorites().size)
    }

    @Test fun aListThatCannotBeReadStopsTheMoveAndTheOldWayStaysInUse() {
        prefs.edit { putString("favorites", "{not json"); putString("recents", oldRecents) }
        val store = MapsStore(context)
        assertEquals("the number of the schema did not move", 0, prefs.getInt("schema_version", 0))
        assertEquals("the text that could not be read is still there for whoever can", "{not json", prefs.getString("favorites", null))
        assertEquals("what can be read is still read", listOf("duomo", "via roma 12"), store.recents())
        store.addRecent("nuova")
        assertEquals("nuova", store.recents().first())
        assertTrue(prefs.getString("recents", "")!!.contains("nuova"))
    }

    @Test fun aPlaceThatDoesNotDecodeIsNotLeftBehind() {
        // the second place has no name: the old reader would have shown none of them, and the move must not drop it quietly
        prefs.edit { putString("favorites", """[{"n":"A","la":1,"lo":2},{"la":3,"lo":4}]""") }
        MapsStore(context)
        assertEquals(0, prefs.getInt("schema_version", 0))
        assertTrue(prefs.getString("favorites", "")!!.contains("\"la\":3"))
    }

    @Test fun aStepThatFailsOrBreaksIsNotCountedAndTheNextOnesDoNotRun() {
        val p = context.getSharedPreferences("steps_test", Context.MODE_PRIVATE)
        var ran = 0
        MapsMigrations.run(context, p, listOf({ _, _ -> ran++; true }, { _, _ -> ran++; error("boom") }, { _, _ -> ran++; true }))
        assertEquals(2, ran)
        assertEquals("the first is counted, the one that broke is not", 1, p.getInt("schema_version", 0))
        val q = context.getSharedPreferences("steps_test_2", Context.MODE_PRIVATE)
        MapsMigrations.run(context, q, listOf({ _, _ -> false }))
        assertEquals(0, q.getInt("schema_version", 0))
    }

    @Test fun theStepToSqliteCanRunTwiceWithoutDoublingAnything() {
        prefs.edit { putString("favorites", oldFavorites); putString("recents", oldRecents) }
        MapsMigrations.steps[0](context, prefs)
        MapsMigrations.steps[0](context, prefs)
        val db = MapsDb.of(context)!!
        assertEquals(3, db.favorites().size)
        assertEquals(2, db.recents().size)
    }

    @Test fun theSqliteFileThatCannotBeOpenedLeavesTheOldDataInUse() {
        putOld()
        // a file that is not a database where the database should be
        val path = context.getDatabasePath(MapsDb.NAME)
        path.parentFile?.mkdirs()
        path.writeText("this is not a SQLite file at all, it is just some text that is long enough to be taken for a damaged one".repeat(20))
        val store = MapsStore(context)
        assertEquals(0, prefs.getInt("schema_version", 0))
        assertEquals(3, store.favorites().size)
        store.setFavorites(store.favorites() + Place("Nuovo", 1.0, 2.0))
        assertEquals("and a save is not dropped", 4, MapsStore(context).favorites().size)
    }

    // --- the grid index (MT41)

    @Test fun theGridFindsExactlyWhatALookAtEveryPlaceFinds() {
        val store = MapsStore(context)
        val r = Random(7)
        val all = List(400) { Place("p$it", 40.0 + r.nextDouble() * 12, 5.0 + r.nextDouble() * 12) } + List(10) { Place("n$it", 79.9 + r.nextDouble() * 0.1, 10.0 + r.nextDouble()) }
        store.setFavorites(all)
        listOf(Triple(45.0, 9.0, 30_000.0), Triple(45.46, 9.19, 150_000.0), Triple(79.95, 10.5, 40_000.0), Triple(41.0, 6.0, 500.0), Triple(50.0, 15.0, 2_000_000.0)).forEach { (lat, lon, m) ->
            val expected = all.filter { Geo.distance(lat, lon, it.lat, it.lon) <= m }.sortedBy { Geo.distance(lat, lon, it.lat, it.lon) }.map { it.name }.take(50)
            assertEquals("near $lat,$lon within $m", expected, store.favoritesNear(lat, lon, m).map { it.name })
        }
    }

    // --- Home and Work sealed (MT45)

    private class FakeSealer(var works: Boolean = true, var lost: Boolean = false, var corrupt: Boolean = false) : Sealer {
        override fun seal(plain: String) = if (!works) null else plain.reversed()
        override fun open(sealed: String) = if (lost) null else if (corrupt) "x" + sealed.reversed() else sealed.reversed()
    }

    private fun rawHome() = prefs.getString("special_home", null)

    @Test fun homeAndWorkAreSealedAndUnsealedWithNothingLost() {
        val sealer = FakeSealer()
        val store = MapsStore(context, sealer)
        store.setSpecial("home", Place("Casa", 45.46, 9.18, note = "secondo piano"))
        store.setSpecial("work", Place("Ufficio", 45.5, 9.2))
        val plainHome = rawHome()!!
        assertTrue(plainHome.contains("Casa"))
        assertTrue(store.set(MapsOption.EncryptSpecial, true))
        assertTrue("the address is not in the file", rawHome()!!.startsWith("enc1:") && !rawHome()!!.contains("Casa") && !rawHome()!!.contains("45.46"))
        assertTrue(prefs.getString("special_work", "")!!.startsWith("enc1:"))
        assertEquals("secondo piano", MapsStore(context, sealer).special("home")?.note)
        assertEquals("Ufficio", store.special("work")?.name)
        // a place saved while it is on is sealed too, and the city of the news is not (it is no secret)
        store.setSpecial("home", Place("Casa nuova", 45.0, 9.0))
        assertTrue(rawHome()!!.startsWith("enc1:"))
        store.setSpecial("city", Place("Milano", 45.46, 9.19))
        assertTrue(prefs.getString("special_city", "")!!.contains("Milano"))
        assertTrue(store.set(MapsOption.EncryptSpecial, false))
        assertTrue(rawHome()!!.contains("Casa nuova"))
        assertEquals("Casa nuova", store.special("home")?.name)
        assertEquals("Ufficio", store.special("work")?.name)
        assertFalse(store.on(MapsOption.EncryptSpecial))
    }

    @Test fun ifTheKeystoreFailsTurningItOnChangesNothing() {
        val sealer = FakeSealer(works = false)
        val store = MapsStore(context, sealer)
        store.setSpecial("home", Place("Casa", 45.46, 9.18))
        store.setSpecial("work", Place("Ufficio", 45.5, 9.2))
        val before = rawHome()
        assertFalse(store.set(MapsOption.EncryptSpecial, true))
        assertFalse(store.on(MapsOption.EncryptSpecial))
        assertEquals(before, rawHome())
        assertEquals("Casa", store.special("home")?.name)
    }

    @Test fun aSealedTextThatDoesNotReadBackIsNotWritten() {
        val store = MapsStore(context, FakeSealer(corrupt = true))
        store.setSpecial("home", Place("Casa", 45.46, 9.18))
        val before = rawHome()
        assertFalse(store.set(MapsOption.EncryptSpecial, true))
        assertEquals(before, rawHome())
    }

    @Test fun ifTheKeyIsLostTheSealedTextIsNeverOverwrittenByTheSwitch() {
        val sealer = FakeSealer()
        val store = MapsStore(context, sealer)
        store.setSpecial("home", Place("Casa", 45.46, 9.18))
        assertTrue(store.set(MapsOption.EncryptSpecial, true))
        val sealed = rawHome()
        sealer.lost = true
        assertNull(store.special("home"))
        assertFalse("turning it off cannot unseal what it cannot read", store.set(MapsOption.EncryptSpecial, false))
        assertEquals(sealed, rawHome())
        assertTrue(store.on(MapsOption.EncryptSpecial))
    }

    @Test fun whenTheKeystoreFailsOnASaveThePlaceIsKeptAsItIsRatherThanLost() {
        val sealer = FakeSealer()
        val store = MapsStore(context, sealer)
        assertTrue(store.set(MapsOption.EncryptSpecial, true))
        sealer.works = false
        store.setSpecial("home", Place("Casa", 45.46, 9.18))
        assertEquals("Casa", store.special("home")?.name)
    }

    // --- the copy with a sum (MT39)

    private fun filled(): MapsStore {
        val s = MapsStore(context)
        s.setFavorites(listOf(Place("Anna", 45.1, 9.1, category = "Amici"), Place("Bar", 45.2, 9.2)))
        s.setListIcon("Amici", "heart")
        s.setSavedRoutes(listOf(SavedRoute("A → B", Travel.Bike, Route(listOf(45.1 to 9.1, 45.2 to 9.2), 1500.0, 300.0), 42L)))
        s.setSpecial("home", Place("Casa", 45.0, 9.0))
        return s
    }

    @Test fun aCopyShowsWhatItAddsAndAddsOnlyThat() {
        val s = filled()
        val text = MapsBackup.write(s)
        // the phone of the copy is another one: its own data are a little different
        s.setFavorites(listOf(Place("Bar", 45.2, 9.2, note = "mio")))
        s.removeList("Amici")
        s.setSavedRoutes(emptyList())
        s.setSpecial("home", Place("Altra casa", 1.0, 1.0))
        val preview = MapsBackup.preview(s, text)!!
        assertEquals("the place that is already saved is not counted", 1, preview.places)
        assertEquals(1, preview.lists)
        assertEquals(1, preview.routes)
        assertEquals("Home is set, so it is not taken", 0, preview.homeWork)
        assertEquals("the preview changes nothing", 1, s.favorites().size)
        val done = MapsBackup.restore(s, text)!!
        assertEquals(1, done.places)
        assertEquals(listOf("Bar", "Anna"), s.favorites().map { it.name })
        assertEquals("mio", s.favorites()[0].note)
        assertEquals("heart", s.listIcons()["Amici"])
        assertEquals(1, s.savedRoutes().size)
        assertEquals("Altra casa", s.special("home")?.name)
        val twice = MapsBackup.restore(s, text)!!
        assertEquals(0, twice.places + twice.lists + twice.routes + twice.homeWork)
        assertEquals(2, s.favorites().size)
    }

    @Test fun aCopyWhoseSumDoesNotFitIsRefused() {
        val s = filled()
        val text = MapsBackup.write(s)
        val o = JSONObject(text)
        val data = o.getString("data")
        assertNull("one place changed", MapsBackup.preview(s, o.put("data", data.replace("Anna", "Anne")).toString()))
        assertNull("the sum changed", MapsBackup.preview(s, JSONObject(text).put("sum", "0".repeat(64)).toString()))
        assertNull("another file", MapsBackup.preview(s, """{"app":"other","v":1,"at":1,"sum":"x","data":"{}"}"""))
        assertNull("not a file at all", MapsBackup.preview(s, "<html>"))
        assertNull(MapsBackup.restore(s, "garbage"))
        assertNotNull(MapsBackup.preview(s, text))
    }

    // --- atomic write (MT38)

    @Test fun aFileIsWholeOrItIsTheOneBefore() {
        val dir = File(context.cacheDir, "atomic").also { it.mkdirs() }
        val f = File(dir, "a.json")
        assertTrue(com.metrowin.launcher.maps.AtomicText.write(f, "one"))
        assertTrue(com.metrowin.launcher.maps.AtomicText.write(f, "two"))
        assertEquals("two", f.readText())
        assertFalse("no temporary file is left", File(dir, "a.json.tmp").exists())
        // the temporary name is taken by a folder: the write cannot be made, and the old file is as it was
        val g = File(dir, "b.json").also { it.writeText("old") }
        File(dir, "b.json.tmp").mkdir()
        assertFalse(com.metrowin.launcher.maps.AtomicText.write(g, "new"))
        assertEquals("old", g.readText())
    }

    // --- photos and notes (MT43, MT47)

    @Test fun theFolderOfAPlaceDoesNotTellWhereItIsAndAnOldOneIsRenamed() {
        val place = Place("Casa", 45.4642, 9.19)
        val old = File(File(context.filesDir, "maps_media"), PlaceMedia.key(place)).also { it.mkdirs() }
        File(old, "photo.jpg").writeText("jpegdata")
        val photo = PlaceMedia.photo(context, place)
        assertTrue("the old folder was renamed with its photo", photo.exists() && photo.readText() == "jpegdata")
        assertFalse(old.exists())
        assertTrue(photo.parentFile!!.name.matches(Regex("[0-9a-f]{32}")))
        assertFalse(photo.path.contains("45.46"))
        assertEquals("the same each time", photo.path, PlaceMedia.photo(context, place).path)
        assertTrue("another place, another folder", PlaceMedia.photo(context, Place("B", 45.4643, 9.19)).parentFile!!.name != photo.parentFile!!.name)
        // a place that is no longer saved loses its files; one that is saved keeps them
        File(File(context.filesDir, "maps_media"), "stray").also { it.mkdirs() }.resolve("note.m4a").writeText("x")
        PlaceMedia.prune(context, listOf(place))
        assertTrue(photo.exists())
        assertFalse(File(File(context.filesDir, "maps_media"), "stray").exists())
    }

    @Test fun theOldestPhotosAndNotesGoFirstWhenOverTheLimit() {
        val root = File(context.filesDir, "maps_media").also { it.mkdirs() }
        val files = (1..3).map { i -> File(File(root, "p$i").also { it.mkdirs() }, if (i == 2) "note.m4a" else "photo.jpg").also { it.writeBytes(ByteArray(100)); it.setLastModified(1_000L * i) } }
        assertFalse(MapsSpace.full(context, 400))
        assertTrue(MapsSpace.full(context, 300))
        assertEquals(2, MapsSpace.trim(context, 150))
        assertFalse(files[0].exists() || files[1].exists())
        assertTrue(files[2].exists())
        assertEquals(1, MapsSpace.deleteKind(context, "photo.jpg"))
    }

    // --- tidying (MT42, MT48)

    @Test fun halfWrittenFilesAreTakenAwayAfterAnHourAndNothingElse() {
        val dir = File(context.filesDir, "maps").also { it.mkdirs() }
        val now = 10_000_000_000L
        val oldPart = File(dir, "big.mbtiles.part").also { it.writeText("x"); it.setLastModified(now - 2 * 3600_000L) }
        val oldTmp = File(dir, "tracks").also { it.mkdirs() }.resolve("a.gpx.tmp").also { it.writeText("x"); it.setLastModified(now - 2 * 3600_000L) }
        val freshPart = File(dir, "new.mbtiles.part").also { it.writeText("x"); it.setLastModified(now - 60_000L) }
        val map = File(dir, "city.mbtiles").also { it.writeText("x"); it.setLastModified(now - 99 * 3600_000L) }
        val track = File(dir, "tracks").resolve("t.gpx").also { it.writeText("x"); it.setLastModified(now - 99 * 3600_000L) }
        assertEquals(2, MapsClean.run(context, now))
        assertFalse(oldPart.exists() || oldTmp.exists())
        assertTrue(freshPart.exists() && map.exists() && track.exists())
    }

    // --- the count of requests (MT30)

    @Test fun theCountHoldsOnlyNumbersAndResetsByDay() {
        val s = MapsStore(context)
        s.countRequest(NetService.Search, today = 100)
        s.countRequest(NetService.Search, today = 100)
        s.countRequest(NetService.Transit, today = 100)
        assertEquals(listOf(2 to 2, 0 to 0, 1 to 1, 0 to 0, 0 to 0), s.requestCounts(100).map { it.second to it.third })
        s.countRequest(NetService.Search, today = 101)
        assertEquals("a new day starts at one, the total goes on", 1 to 3, s.requestCounts(101).first().let { it.second to it.third })
        assertTrue("no address, no place: only the keys of the numbers", prefs.all.keys.filter { it.startsWith("cnt_") }.all { it.matches(Regex("cnt_[a-z]+_(day|n|t)")) })
        s.resetRequestCounts()
        assertEquals(0, s.requestCounts(101).sumOf { it.third })
    }

    @Test fun theNewSwitchesStartOffAndAreInTheirGroups() {
        assertFalse(MapsOption.MeteredStop.default)
        assertFalse(MapsOption.EncryptSpecial.default)
        assertEquals(com.metrowin.launcher.maps.MapsGroup.Data, MapsOption.MeteredStop.group)
        assertEquals(com.metrowin.launcher.maps.MapsGroup.Privacy, MapsOption.EncryptSpecial.group)
    }
}
