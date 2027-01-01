package com.metrowin.launcher.screens

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.metrowin.launcher.data.NewsItem
import com.metrowin.launcher.data.NewsSources
import com.metrowin.launcher.news.MutedDialog
import com.metrowin.launcher.news.NewsFailure
import com.metrowin.launcher.news.NewsList
import com.metrowin.launcher.news.NewsOptionsDialog
import com.metrowin.launcher.news.NewsOpts
import com.metrowin.launcher.news.NewsPictures
import com.metrowin.launcher.news.NewsReader
import com.metrowin.launcher.news.NewsSourceDef
import com.metrowin.launcher.news.NewsView
import com.metrowin.launcher.news.ReadBlock
import com.metrowin.launcher.news.ReadResult
import com.metrowin.launcher.news.SourceHealth
import com.metrowin.launcher.news.SourcesDialog
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h760dp-xxhdpi")
class NewsHubMoreUiTest : ScreenshotBase() {
    private val none = NewsPictures { _, _ -> null as Bitmap? }
    private val now = System.currentTimeMillis()
    private val item = NewsItem("A story", "ANSA", "https://e.com/1", 0L)
    private val long = "A sentence of the story that goes on. ".repeat(8)
    private val blocks = listOf(ReadBlock.Para(long), ReadBlock.Para(long))

    @Test
    fun theReaderStepsToTheNeighbourHeadlinesAndShowsTheReadingTime() {
        val steps = ArrayList<Int>()
        show { NewsReader(item, none, NewsOpts(), 0L, { ReadResult.Ok(blocks) }, {}, {}, {}, onStep = { steps += it }, hasPrevious = false, hasNext = true) }
        advance(600)
        compose.onNodeWithTag("nws:read:prev", useUnmergedTree = true).assertIsNotEnabled()
        compose.onNodeWithTag("nws:read:next", useUnmergedTree = true).assertIsEnabled().performClick()
        advance(300)
        assertEquals(listOf(1), steps)
        compose.onNodeWithTag("nws:read:meta").assertTextContains("min", substring = true)
        compose.onNodeWithTag("nws:read:listen", useUnmergedTree = true).assertExists()
    }

    @Test
    fun theReaderLooksAsTheOptionsSay() {
        show { NewsReader(item, none, NewsOpts(readSerif = true, readPaper = 2, readLeading = 130), 0L, { ReadResult.Ok(blocks) }, {}, {}, {}) }
        advance(600)
        compose.onAllNodesWithTag("nws:read:para").assertCountEquals(2)
        capture("news_reader_sepia")
    }

    @Test
    fun aFailedArticleHasNoVoiceButTheStepsStay() {
        show { NewsReader(item, none, NewsOpts(), 0L, { ReadResult.Failed(NewsFailure.Offline) }, {}, {}, {}, hasPrevious = true) }
        advance(600)
        compose.onNodeWithTag("nws:read:listen", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("nws:read:prev", useUnmergedTree = true).assertIsEnabled()
    }

    @Test
    fun theSameStoryListsTheOtherSources() {
        val story = NewsItem("Budget approved", "BBC", "https://e.com/b", now - 60_000)
        show { Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) { NewsList(listOf(story), none, false, NewsView(now = now, also = mapOf(story.link to listOf("Il Post", "ANSA")))) {} } }
        advance(600)
        compose.onNodeWithTag("nws:also", useUnmergedTree = true).assertTextContains("Il Post, ANSA", substring = true)
    }

    @Test
    fun hiddenWordsAreAddedAndTakenAway() {
        var raw = "sport"
        show { MutedDialog(raw, { raw = it }, {}) }
        advance(600)
        compose.onAllNodesWithTag("nws:muted_row", useUnmergedTree = true).assertCountEquals(1)
        compose.onNodeWithTag("nws:muted_remove:sport", useUnmergedTree = true).performClick()
        advance(300)
        assertEquals("", raw)
    }

    @Test
    fun theOptionsShowTheNewSwitchesAndNoHourWhileTheDailyReadIsOff() {
        var opts by androidx.compose.runtime.mutableStateOf(NewsOpts())
        show { NewsOptionsDialog(opts, { opts = it }, {}, usage = 2_000_000L) }
        advance(600)
        compose.onAllNodesWithTag("nws:bg_hour:7", useUnmergedTree = true).assertCountEquals(0)
        compose.onNodeWithTag("nws:opt:img_unmetered", useUnmergedTree = true).assertExists()
    }

    @Test
    fun aSourceShowsItsFolderAndHowItIsDoing() {
        val list = listOf(NewsSourceDef("c", "Blog", NewsSources.CUSTOM, "https://b.example.com/f", folder = "Local"))
        val changed = ArrayList<List<NewsSourceDef>>()
        show {
            SourcesDialog(
                list, emptyMap(), onChange = { changed += it }, onRemove = {}, showImages = false, onImages = {}, onClose = {},
                health = mapOf("c" to SourceHealth(now - 3_600_000L, NewsFailure.Http, 500)), now = now,
                searches = listOf("F-Droid"), onSearchRemove = {},
            )
        }
        advance(600)
        compose.onNodeWithTag("nws:health:c", useUnmergedTree = true).assertTextContains("Local", substring = true)
        compose.onNodeWithTag("nws:health:c", useUnmergedTree = true).assertTextContains("500", substring = true)
        compose.onAllNodesWithTag("nws:topic_row", useUnmergedTree = true).assertCountEquals(1)
        compose.onNodeWithTag("nws:folder:c", useUnmergedTree = true).performClick()
        advance(300)
        // The field below is empty: the source leaves its folder.
        assertEquals("", changed.last().single().folder)
    }
}
