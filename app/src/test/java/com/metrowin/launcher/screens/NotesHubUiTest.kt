package com.metrowin.launcher.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.metrowin.launcher.notes.NotesScreen
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h760dp-xxhdpi")
class NotesHubUiTest : ScreenshotBase() {
    private fun settle() = advance(900)

    @Test
    fun theMenuShowsTheNumbersAndFindsInTheText() {
        show { NotesScreen() }
        settle()
        compose.onNodeWithText("New").performClick()
        settle()
        compose.onNodeWithTag("notes:body").performTextInput("one two one\n☐ a\n☑ b")
        settle()
        compose.onNodeWithText("More").performClick()
        settle()
        compose.onNodeWithTag("notes:stats").assertIsDisplayed()
        compose.onNodeWithTag("notes:findopen").performClick()
        settle()
        compose.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("notes:find"))).performTextInput("one")
        settle()
        compose.onNodeWithText("1 of 2").assertIsDisplayed()
        compose.onNodeWithTag("notes:find:next").performClick()
        settle()
        compose.onNodeWithText("2 of 2").assertIsDisplayed()
    }
}
