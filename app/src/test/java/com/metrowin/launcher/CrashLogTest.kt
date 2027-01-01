package com.metrowin.launcher

import com.metrowin.launcher.data.CrashLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CrashLogTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun theNewestCrashIsKeptAndRead() {
        assertNull(CrashLog.read(folder.root))
        CrashLog.save(folder.root, CrashLog.text(0L, "1.0 (1)", "main", IllegalStateException("first")))
        CrashLog.save(folder.root, CrashLog.text(0L, "1.0 (1)", "main", IllegalStateException("second")))
        val text = CrashLog.read(folder.root)!!
        assertTrue("second" in text && "first" !in text && "thread main" in text)
    }

    @Test
    fun aHugeStackIsCut() {
        val deep = RuntimeException("x".repeat(CrashLog.MAX_CHARS * 2))
        assertEquals(CrashLog.MAX_CHARS, CrashLog.text(0L, "v", "t", deep).length)
    }

    @Test
    fun aCrashIsToldOnlyOnce() {
        assertTrue(CrashLog.isNew(100L, 0L))
        assertTrue(!CrashLog.isNew(100L, 100L))
        assertTrue(!CrashLog.isNew(0L, 0L))
    }

    @Test
    fun onlyFailuresOfTheAppOfferTheReport() {
        val f = com.metrowin.launcher.ui.actioncenter.MetroToast::isFailure
        assertTrue(f("notes_save_failed") && f("mp_route_failed") && f("launch_failed") && f("nws_opml_error"))
        assertTrue(!f("mail_login_failed") && !f("sync_wrong_passphrase") && !f("status_last_error") && !f("backup_imported"))
    }
}
