package com.metrowin.launcher.player

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.data.BackupExtrasStore
import com.metrowin.launcher.data.LauncherSettings
import com.metrowin.launcher.data.LayoutBackup
import com.metrowin.launcher.data.LayoutBackupCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlayerBackupTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun theChoicesOfThePlayerComeBackButNotWhatItRemembersOrTheBoost() {
        val prefs = PlayerPrefs(context)
        prefs.speed = 1.5f
        prefs.aspect = AspectMode.Fill
        prefs.gestures = false
        prefs.skipSeconds = 30
        prefs.subSize = 3
        prefs.langs = "it, en"
        prefs.boostDb = 6
        prefs.saveResume(ResumeBook().also { it.put("content://secret/video", 60_000) })
        prefs.saveBookmarks(BookmarkBook().also { it.add("content://secret/video", 1000, "mark") })

        val text = LayoutBackupCodec.encode(LayoutBackup(emptyList(), emptyList(), LauncherSettings(), BackupExtrasStore.read(context)), 1L)
        assertFalse(text.contains("secret/video"))

        context.getSharedPreferences(PlayerPrefs.FILE, Context.MODE_PRIVATE).edit().clear().commit()
        BackupExtrasStore.apply(context, LayoutBackupCodec.decode(text, LauncherSettings())!!.extras!!)

        val back = PlayerPrefs(context)
        assertEquals(1.5f, back.speed, 0f)
        assertEquals(AspectMode.Fill, back.aspect)
        assertFalse(back.gestures)
        assertEquals(30, back.skipSeconds)
        assertEquals(3, back.subSize)
        assertEquals("it, en", back.langs)
        assertEquals(0, back.boostDb)
        assertTrue(back.resumeBook()["content://secret/video"] == 0L)
    }
}
