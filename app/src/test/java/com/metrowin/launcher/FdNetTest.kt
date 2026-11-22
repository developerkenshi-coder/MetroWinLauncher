package com.metrowin.launcher

import com.metrowin.launcher.fdroid.FdDb
import com.metrowin.launcher.fdroid.FdError
import com.metrowin.launcher.fdroid.FdFailure
import com.metrowin.launcher.fdroid.FdNet
import com.metrowin.launcher.fdroid.FdRepo
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.io.IOException

/** The signed entry of f-droid.org (a copy of the real file), the waits between tries and the hosts a repository may be read from. */
class FdNetTest {
    private val jar = File(javaClass.getResource("/fdroid/entry.jar")!!.toURI())

    @Test fun theSignatureOfTheRealEntryIsReadAndItsKeyIsTheOneOfFdroid() {
        val signed = FdNet.verify(jar, setOf("entry.json"), 1L shl 20)
        assertEquals(FdDb.MAIN_KEY, signed.fingerprint)
        val entry = JSONObject(String(signed.files.getValue("entry.json"), Charsets.UTF_8))
        assertEquals("/index-v2.json", entry.getJSONObject("index").getString("name"))
        assertEquals(64, entry.getJSONObject("index").getString("sha256").length)
    }

    @Test fun aJarChangedAfterSigningIsRefused() {
        val tampered = File.createTempFile("entry", ".jar")
        val bytes = jar.readBytes()
        // The entry is stored deflated: flipping a byte in the middle of the file breaks the digest or the archive.
        bytes[bytes.size / 4] = (bytes[bytes.size / 4].toInt() xor 0x55).toByte()
        tampered.writeBytes(bytes)
        try {
            FdNet.verify(tampered, setOf("entry.json"), 1L shl 20)
            fail("a changed jar was accepted")
        } catch (e: FdFailure) {
            assertTrue(e.kind == FdError.Signature || e.kind == FdError.Format)
        } finally {
            tampered.delete()
        }
    }

    @Test fun aBigFileInsideAJarIsRefusedByItsSize() {
        try {
            FdNet.verify(jar, setOf("entry.json"), 10)
            fail("too long")
        } catch (e: FdFailure) {
            assertEquals(FdError.Format, e.kind)
        }
    }

    @Test fun retryWaitsLongerEachTimeAndGivesUp() {
        val waits = ArrayList<Long>()
        var tries = 0
        try {
            FdNet.retry(pause = { waits += it }) { tries++; throw IOException("down") }
            fail()
        } catch (e: IOException) { /* expected */ }
        assertEquals(3, tries)
        assertEquals(listOf(2000L, 4000L), waits)
    }

    @Test fun retryStopsAtOnceForAFailureNoTryWillChange() {
        var tries = 0
        try {
            FdNet.retry(pause = {}) { tries++; throw FdFailure(FdError.Signature) }
            fail()
        } catch (e: FdFailure) { assertEquals(FdError.Signature, e.kind) }
        assertEquals(1, tries)
        assertEquals("ok", FdNet.retry(pause = {}) { if (++tries < 3) throw IOException("x") else "ok" })
    }

    @Test fun aRepositoryIsReadOnlyFromItsOwnHostAndItsMirrors() {
        val repo = FdRepo(1, "R", "https://a.example/repo", "", true, 0, false, mirrors = listOf("https://b.example/repo"))
        assertEquals(setOf("a.example", "b.example"), FdNet.hostsOf(repo))
        try {
            FdNet.open("https://evil.example/x", FdNet.hostsOf(repo), null)
            fail()
        } catch (e: FdFailure) { assertEquals(FdError.Blocked, e.kind) }
        try {
            FdNet.open("http://a.example/x", FdNet.hostsOf(repo), null)
            fail()
        } catch (e: FdFailure) { assertEquals(FdError.Blocked, e.kind) }
    }
}
