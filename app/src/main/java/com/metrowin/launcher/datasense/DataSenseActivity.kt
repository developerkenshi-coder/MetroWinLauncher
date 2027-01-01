package com.metrowin.launcher.datasense

import androidx.compose.runtime.Composable
import com.metrowin.launcher.ui.mini.MiniActivity

/** Data Sense and Storage Sense of the launcher: the data used (by day and by app), the memory, the time on screen, the battery and the network. */
open class DataSenseActivity : MiniActivity() {
    /** The view of the storage page this entry opens on; null for Data Sense, which opens on the data. */
    protected open val firstView: String? = null

    @Composable
    override fun Content() = DataSenseScreen(intent?.getStringExtra(VIEW) ?: firstView)

    companion object {
        /** The list of Storage Sense a tile of Start asks for. */
        const val VIEW = "com.metrowin.launcher.datasense.VIEW"
    }
}

/** The Storage Sense entry: the same screen, open on the memory. */
class StorageSenseActivity : DataSenseActivity() {
    override val firstView = ""
}
