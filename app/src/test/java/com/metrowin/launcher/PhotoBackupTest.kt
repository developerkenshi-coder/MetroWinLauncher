package com.metrowin.launcher

import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.data.BackupExtrasStore
import com.metrowin.launcher.data.BackupPrefs
import com.metrowin.launcher.data.LauncherSettings
import com.metrowin.launcher.data.LayoutBackup
import com.metrowin.launcher.data.LayoutBackupCodec
import com.metrowin.launcher.photos.AlbumKind
import com.metrowin.launcher.photos.HubAlbum
import com.metrowin.launcher.photos.HubCodec
import com.metrowin.launcher.photos.PhotoBackup
import com.metrowin.launcher.photos.PhotoHubFile
import com.metrowin.launcher.photos.PhotoRef
import com.metrowin.launcher.photos.TrashEntry
import com.metrowin.launcher.photos.VaultCrypt
import com.metrowin.launcher.photos.VaultEntry
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.crypto.spec.SecretKeySpec

/** The backup of the trash and the vault, and the albums that go in the backup of the launcher. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PhotoBackupTest {
    private val fast = 1_000
    private val oldKey = SecretKeySpec(ByteArray(32) { (it + 1).toByte() }, "AES")
    private val newKey = SecretKeySpec(ByteArray(32) { (it * 5).toByte() }, "AES")
    private val tmp = File.createTempFile("photos", "").let { it.delete(); it.mkdirs(); it }
    private val ids = listOf("a", "b", "c").map { it.repeat(32) }

    private fun trash(id: String) = TrashEntry(id, "$id.jpg", "image/jpeg", "DCIM/Camera/", "external_primary", 5, 6, 3, false)
    private fun vault(id: String) = VaultEntry(id, "$id.mp4", "video/mp4", "Movies/", 5, 6, 3, true)

    private fun sealed(data: ByteArray, id: String) = File(tmp, "$id.enc").also { f -> f.outputStream().use { VaultCrypt.encrypt(oldKey, ByteArrayInputStream(data), it) } }

    private class Memory(val key: SecretKeySpec?) : PhotoBackup.Sink {
        val trash = HashMap<String, ByteArray>()
        val vault = HashMap<String, ByteArray>()
        override fun trash(entry: TrashEntry, data: InputStream): Boolean { trash[entry.id] = data.readBytes(); return true }
        override fun vaultKey() = key
        override fun vault(entry: VaultEntry, plain: InputStream): Boolean { vault[entry.id] = plain.readBytes(); return true }
    }

    private fun make(passphrase: String = "correct horse"): Triple<ByteArray, Map<String, ByteArray>, Map<String, ByteArray>> {
        val trashData = mapOf(ids[0] to ByteArray(3000) { 1 }, ids[1] to ByteArray(10) { 2 })
        val vaultData = mapOf(ids[2] to ByteArray(3 * VaultCrypt.BLOCK + 17) { (it % 251).toByte() })
        val trashEntries = trashData.keys.map(::trash)
        trashData.forEach { (id, bytes) -> File(tmp, "$id.bin").writeBytes(bytes) }
        val vaultEntries = vaultData.keys.map(::vault)
        vaultData.forEach { (id, bytes) -> sealed(bytes, id) }
        val out = ByteArrayOutputStream()
        val counted = ArrayList<Long>()
        val done = PhotoBackup.write(
            PhotoBackup.Source(trashEntries, { File(tmp, "${it.id}.bin") }, vaultEntries, { File(tmp, "${it.id}.enc") }, oldKey), passphrase, out, 1L, { counted += it }, fast,
        )
        assertEquals(2 to 1, done)
        assertTrue("the bytes were counted as they went", counted.sum() >= 3000 + 10 + 3 * VaultCrypt.BLOCK)
        return Triple(out.toByteArray(), trashData, vaultData)
    }

    @Test
    fun theTrashAndTheVaultComeBackAndTheVaultIsSealedAgainWithTheKeyOfTheNewPhone() {
        val (zip, trashData, vaultData) = make()
        val peek = PhotoBackup.peek(ByteArrayInputStream(zip))!!
        assertEquals(2, peek.trash)
        assertEquals(1, peek.vault)
        val sink = Memory(newKey)
        val result = PhotoBackup.read(ByteArrayInputStream(zip), "correct horse", sink) as PhotoBackup.Result.Done
        assertEquals(2, result.trash)
        assertEquals(1, result.vault)
        assertEquals(0, result.failed)
        trashData.forEach { (id, bytes) -> assertArrayEquals(bytes, sink.trash[id]) }
        vaultData.forEach { (id, bytes) -> assertArrayEquals("the plain bytes reach the sink, which seals them with its own key", bytes, sink.vault[id]) }
    }

    @Test
    fun theVaultInsideTheBackupIsStillSealedAndItsNamesAreNotInTheClear() {
        val (zip, _, vaultData) = make()
        val text = String(zip, Charsets.ISO_8859_1)
        assertFalse("the name of a video of the vault is not in the file", text.contains(".mp4"))
        assertFalse("the bytes of the video are not in the file", text.contains(String(vaultData.values.first().copyOf(64), Charsets.ISO_8859_1)))
    }

    @Test
    fun aWrongPassphraseOpensNothingOfTheVaultAndAnythingThatIsNotABackupIsRefused() {
        val (zip, _, _) = make()
        assertTrue(PhotoBackup.read(ByteArrayInputStream(zip), "wrong one", Memory(newKey)) === PhotoBackup.Result.WrongPassphrase)
        assertTrue(PhotoBackup.read(ByteArrayInputStream(ByteArray(50) { 3 }), "x", Memory(newKey)) === PhotoBackup.Result.NotABackup)
        assertNull(PhotoBackup.peek(ByteArrayInputStream(ByteArray(50))))
        val other = ByteArrayOutputStream().also { out -> ZipOutputStream(out).use { it.putNextEntry(ZipEntry("something.txt")); it.write(1); it.closeEntry() } }.toByteArray()
        assertTrue(PhotoBackup.read(ByteArrayInputStream(other), "x", Memory(newKey)) === PhotoBackup.Result.NotABackup)
    }

    @Test
    fun withoutAnOpenVaultOnThisPhoneTheVaultOfTheBackupIsSkippedNotLost() {
        val (zip, _, _) = make()
        val sink = Memory(null)
        val result = PhotoBackup.read(ByteArrayInputStream(zip), "correct horse", sink) as PhotoBackup.Result.Done
        assertEquals(2, result.trash)
        assertEquals(0, result.vault)
        assertEquals(1, result.failed)
        assertTrue(sink.vault.isEmpty())
    }

    @Test
    fun anIdThatIsNotOursIsNeverUsedAsTheNameOfAFile() {
        val out = ByteArrayOutputStream()
        File(tmp, "x.bin").writeBytes(byteArrayOf(1, 2, 3))
        val evil = trash("../../evil".padEnd(32, 'x'))
        PhotoBackup.write(PhotoBackup.Source(listOf(evil), { File(tmp, "x.bin") }, emptyList(), { tmp }, null), "pass", out, 1L, {}, fast)
        val sink = Memory(null)
        val result = PhotoBackup.read(ByteArrayInputStream(out.toByteArray()), "anything", sink) as PhotoBackup.Result.Done
        assertEquals("the id is not made of hex digits: not restored", 0, result.trash)
        assertTrue(sink.trash.isEmpty())
        assertFalse(PhotoBackup.validId("../x"))
        assertTrue(PhotoBackup.validId("0123456789abcdef0123456789abcdef"))
    }

    @Test
    fun theAlbumsTravelInTheBackupOfTheLauncherAndAreWrittenBackOnlyWhenTheFileHasThem() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val albums = listOf(HubAlbum("1", "Trip", follows = setOf("external_primary:pictures/trip")), HubAlbum("2", "Receipts", AlbumKind.Category, members = listOf(PhotoRef(5, "x:y/z.jpg"))))
        val text = HubCodec.encode(albums, setOf("external_primary:pictures/hidden"))
        assertTrue(PhotoHubFile.write(context, text))
        val extras = BackupExtrasStore.read(context)
        assertNotNull(extras.photoHub)
        val json = LayoutBackupCodec.encode(LayoutBackup(listOf(emptyList()), emptyList(), LauncherSettings(), extras), 1L)
        val back = LayoutBackupCodec.decode(json, LauncherSettings())!!
        assertEquals(albums to setOf("external_primary:pictures/hidden"), HubCodec.decode(back.extras!!.photoHub!!))
        // Another phone: the file is written there, and a backup without albums leaves them alone.
        PhotoHubFile.write(context, HubCodec.encode(emptyList(), emptySet()))
        BackupExtrasStore.apply(context, back.extras!!)
        assertEquals(albums, HubCodec.decode(PhotoHubFile.read(context)!!).first)
        BackupExtrasStore.apply(context, back.extras!!.copy(photoHub = null))
        assertEquals(albums, HubCodec.decode(PhotoHubFile.read(context)!!).first)
    }

    @Test
    fun theOptionsOfTheHubTravelWithThePreferencesOfTheBackup() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        context.getSharedPreferences("photos_prefs", 0).edit().putInt("max_items", 15_000).putBoolean("keep_ratio", false).putString("category", "Videos").apply()
        val read = BackupPrefs.read(context)
        assertEquals(15_000, read["photos_prefs:max_items"])
        assertEquals(false, read["photos_prefs:keep_ratio"])
        assertEquals("Videos", read["photos_prefs:category"])
        context.getSharedPreferences("photos_prefs", 0).edit().clear().apply()
        BackupPrefs.apply(context, read)
        assertEquals(15_000, context.getSharedPreferences("photos_prefs", 0).getInt("max_items", 0))
    }
}
