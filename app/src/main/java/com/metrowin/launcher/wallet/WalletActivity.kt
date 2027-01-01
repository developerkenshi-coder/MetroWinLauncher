package com.metrowin.launcher.wallet

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.metrowin.launcher.ui.mini.MiniActivity

/** The wallet of the launcher: loyalty cards and tickets as barcodes and QR codes, kept encrypted, with a backup to keep and to restore. */
class WalletActivity : MiniActivity() {
    /** A `.pkpass` another app opened or shared with the wallet, until the screen has taken it. */
    private var incoming by mutableStateOf<Uri?>(null)

    /** The card a tile of Start asked for, until the screen has taken it. */
    private var wanted by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        if (savedInstanceState == null) { incoming = passOf(intent); wanted = intent?.getStringExtra(EXTRA_CARD) }
        super.onCreate(savedInstanceState)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        passOf(intent)?.let { incoming = it }
        intent.getStringExtra(EXTRA_CARD)?.let { wanted = it }
    }

    @Composable
    override fun Content() = WalletScreen(incoming = incoming, onIncomingTaken = { incoming = null }, wantedCard = wanted, onWantedTaken = { wanted = null })

    private fun passOf(intent: Intent): Uri? = when (intent.action) {
        Intent.ACTION_VIEW -> intent.data
        Intent.ACTION_SEND -> if (android.os.Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM)
        else -> null
    }?.takeIf { com.metrowin.launcher.files.FilePick.incoming(this, it) }

    companion object {
        /** The id of the card to open at once (behind the lock, when it is on), put by the tile of a card on Start. */
        const val EXTRA_CARD = "card"
    }
}
