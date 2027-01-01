package com.metrowin.launcher.metrogram

import androidx.compose.runtime.Composable
import com.metrowin.launcher.ui.mini.MiniActivity

/** MetroGram, the Telegram client that is an app of its own: this page explains it and downloads it from GitHub when the user asks. With it installed the tile opens the app itself, not this page. */
class MetroGramActivity : MiniActivity() {
    @Composable
    override fun Content() = MetroGramScreen(::finish)
}
