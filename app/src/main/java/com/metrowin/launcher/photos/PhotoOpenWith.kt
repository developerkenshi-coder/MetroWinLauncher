package com.metrowin.launcher.photos

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.components.MetroText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The hub as an app that opens pictures for other apps. It is the user's choice and it is off: the alias in the manifest that carries the "view a picture" filter is disabled, and
 * only [set] turns it on (and off again). With it on, Android lists the hub among the apps that open a picture and the user picks it, once or always, there.
 */
object PhotoOpenWith {
    private const val ALIAS = "com.metrowin.launcher.photos.PhotoViewAlias"

    private fun alias(context: Context) = ComponentName(context.packageName, ALIAS)

    fun on(context: Context): Boolean = runCatching {
        context.packageManager.getComponentEnabledSetting(alias(context)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
    }.getOrDefault(false)

    fun set(context: Context, on: Boolean) {
        runCatching {
            context.packageManager.setComponentEnabledSetting(
                alias(context), if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP,
            )
        }
    }

    /** The picture another app asked the hub to show, or null when the hub was started any other way. */
    fun viewed(intent: Intent?): Uri? = intent?.takeIf { it.action == Intent.ACTION_VIEW }?.data

    /** The MediaStore number of a video's address ("content://media/external/video/media/42"), or null for any other address. */
    fun videoId(address: String): Long? = Regex("^content://media/[^/]+/video/media/(\\d+)$").find(address)?.groupValues?.get(1)?.toLongOrNull()

    /** True when what another app asked to open is a video: by its type, or by the address when the type is not told. */
    fun isVideo(address: String, type: String?): Boolean = type?.startsWith("video/") == true || (type.isNullOrEmpty() && videoId(address) != null)

    /** The MediaStore number of a picture's address ("content://media/external/images/media/42"), or null for any other address. */
    fun mediaId(address: String): Long? = Regex("^content://media/[^/]+/images/media/(\\d+)$").find(address)?.groupValues?.get(1)?.toLongOrNull()
}

/** A picture of another app (or one the hub does not list), alone on a black page; Back closes it. */
@Composable
internal fun ExternalImage(uri: Uri, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val context = LocalContext.current
    val loaded by produceState<Pair<Boolean, ImageBitmap?>>(false to null, uri) { value = true to withContext(Dispatchers.IO) { decodeFull(context, uri) } }
    Box(Modifier.fillMaxSize().background(Color.Black).testTag("photos:external")) {
        ZoomImage(loaded.second, "")
        if (loaded.first && loaded.second == null) MetroText(stringResource(R.string.hf_open_failed), color = Color.White, modifier = Modifier.align(Alignment.Center))
    }
}
