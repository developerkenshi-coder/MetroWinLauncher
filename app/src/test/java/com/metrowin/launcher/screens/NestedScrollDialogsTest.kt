package com.metrowin.launcher.screens

import com.metrowin.launcher.ui.components.DialogSlot
import com.metrowin.launcher.ui.components.LocalDialogSlot
import com.metrowin.launcher.ui.components.PageDialog
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.files.CompressDialog
import com.metrowin.launcher.files.ConflictDialog
import com.metrowin.launcher.files.FilesPrefs
import com.metrowin.launcher.files.HomePage
import com.metrowin.launcher.files.NewDialog
import com.metrowin.launcher.files.OpenAsDialog
import com.metrowin.launcher.files.Place
import com.metrowin.launcher.files.PropertiesPage
import com.metrowin.launcher.files.Sort
import com.metrowin.launcher.files.SplitDialog
import com.metrowin.launcher.files.TagDialog
import com.metrowin.launcher.files.ViewDialog
import com.metrowin.launcher.news.NewsPresets
import com.metrowin.launcher.news.NewsSourceList
import com.metrowin.launcher.news.SourcesDialog
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.components.MetroText
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * A dialog of the launcher scrolls by itself (see `DialogFrame`): a list or a column that scrolls inside it, with no height of its own, is
 * measured with no limit and crashes ("Vertically scrollable component was measured with an infinity maximum height"). A phone
 * did that when these were opened; opening each one here is what keeps it from coming back.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h760dp-xxhdpi")
class NestedScrollDialogsTest : ScreenshotBase() {
    @Test
    fun thePlacesOfTheFileManagerOpenWithAManyPlaces() {
        val many = (1..40).map { Place("Folder $it", File("/sdcard/f$it"), Place.Kind.Bookmark) }
        show {
            HomePage(
                listOf(Place("Phone", File("/sdcard"), Place.Kind.Storage)), many, many.map { it.file }, emptyList(), trash = true,
                onGo = {}, onSaved = { _, _ -> }, onTrash = {}, onEject = {}, onClose = {},
            )
        }
        advance(500)
    }

    @Test
    fun theDialogsOfTheFileManagerOpen() {
        var at by mutableStateOf(0)
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        show {
            when (at) {
                0 -> NewDialog(onFolder = {}, onFile = { _, _ -> }, onCancel = {})
                1 -> ViewDialog(Sort(), hidden = false, tiles = false, details = false, tileSide = 3, perFolder = true, {}, {}, { _, _ -> }, {}, {})
                2 -> CompressDialog("a", onOk = { _, _, _, _ -> }, onCancel = {})
                3 -> TagDialog(0, FilesPrefs(context), onTag = {}, onCancel = {})
                4 -> OpenAsDialog({}, {}, {}, {}, {})
                5 -> SplitDialog(8L shl 30, onOk = {}, onCancel = {})
                6 -> ConflictDialog(listOf(File("/sdcard/a.txt")), onChoose = { _, _ -> }, onCancel = {})
                else -> PropertiesPage(File("/sdcard/a.txt"), onClose = {})
            }
        }
        for (i in 0..7) { at = i; advance(500) }
    }

    @Test
    fun theSourcesOfTheNewsOpenWithAllThePresetsAdded() {
        val all = NewsPresets.feeds.fold(listOf(NewsSourceList.googleTop())) { list, p -> NewsSourceList.add(list, p) }
        show { SourcesDialog(all, mapOf("WORLD" to "World"), onChange = {}, onRemove = {}, showImages = true, onImages = {}, onClose = {}) }
        advance(500)
        compose.onNodeWithTag("nws:add", useUnmergedTree = true).assertIsDisplayedOrExists()
    }

    @Test
    fun aDialogOfASettingsPageOpensOutsideTheScrollingPage() {
        // The pages of the settings scroll: a Wi-Fi password or the manual time asked in them used to crash the app (26.10.3S).
        show {
            val slot = remember { DialogSlot() }
            CompositionLocalProvider(LocalDialogSlot provides slot) {
                Box(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        PageDialog { DialogFrame(onCancel = {}) { MetroText("password", Modifier.testTag("ss:dlg")) } }
                    }
                    slot.content?.invoke()
                }
            }
        }
        advance(500)
        compose.onNodeWithTag("ss:dlg", useUnmergedTree = true).assertIsDisplayedOrExists()
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertIsDisplayedOrExists() = assertExists()
}
