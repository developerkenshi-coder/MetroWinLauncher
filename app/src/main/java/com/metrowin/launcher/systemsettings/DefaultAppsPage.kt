package com.metrowin.launcher.systemsettings

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.pages.PageNote

/** Who answers each role of the phone now, read with public APIs only; changing it is the job of the screen of Android. */
internal object DefaultApps {
    /** The package of an answer: the chooser of Android ("android") and nothing at all mean no app was picked. */
    fun real(pkg: String?): String? = pkg?.takeIf { it.isNotBlank() && it != "android" }

    private fun resolved(pm: PackageManager, intent: Intent) = real(pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName)

    /** The packages of browser, phone, SMS and launcher, in that order; null where none is chosen. */
    fun packages(context: Context): List<String?> {
        val pm = context.packageManager
        return listOf(
            runCatching { resolved(pm, Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE)) }.getOrNull(),
            runCatching { real(context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage) }.getOrNull(),
            runCatching { real(Telephony.Sms.getDefaultSmsPackage(context)) }.getOrNull(),
            runCatching { resolved(pm, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)) }.getOrNull(),
        )
    }

    fun label(context: Context, pkg: String?): String? = pkg?.let { p ->
        runCatching { context.packageManager.let { it.getApplicationLabel(it.getApplicationInfo(p, 0)).toString() } }.getOrDefault(p)
    }

    /** Whether a network of the phone goes through a VPN. */
    fun vpnOn(context: Context): Boolean = runCatching {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        @Suppress("DEPRECATION")
        cm.allNetworks.any { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true }
    }.getOrDefault(false)
}

/** The apps that answer browser, phone, SMS and launcher, and the button to the screen of Android where they are changed. */
@Composable
internal fun DefaultAppsPage() {
    val context = LocalContext.current
    val apps = watched(fallbackMs = 3_000) { DefaultApps.packages(context).map { DefaultApps.label(context, it) } }
    val none = stringResource(R.string.ssx_def_none)
    listOf(R.string.ssx_def_browser, R.string.ssx_def_phone, R.string.ssx_def_sms, R.string.ssx_def_launcher).forEachIndexed { i, role ->
        InfoLine(stringResource(role), apps.getOrNull(i) ?: none)
    }
    MetroButton(stringResource(R.string.ssx_def_change), Modifier.fillMaxWidth()) {
        runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
    PageNote(stringResource(R.string.ssx_def_hint))
}

/** Whether a VPN carries the traffic now, and the screen of Android that sets one up. */
@Composable
internal fun VpnBlock() {
    val context = LocalContext.current
    val on = watched(fallbackMs = 3_000) { DefaultApps.vpnOn(context) }
    InfoLine(stringResource(R.string.ssx_vpn), stringResource(if (on) R.string.ssx_vpn_on else R.string.ssx_vpn_off))
    MetroButton(stringResource(R.string.ssx_vpn_open), Modifier.fillMaxWidth()) {
        runCatching { context.startActivity(Intent(Settings.ACTION_VPN_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}
