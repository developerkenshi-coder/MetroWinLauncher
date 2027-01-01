package com.metrowin.launcher.photos

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import android.widget.RemoteViews
import com.metrowin.launcher.R
import kotlin.concurrent.thread

/**
 * The widget of the Photo hub for the home screen of Android: one recent picture (of the folders the hub does not leave out), another each time it is updated, and a touch opens the hub.
 * Without the permission to read pictures it stays black. Android updates it at most every half hour.
 */
class PhotoWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        val pending = goAsync()
        thread(name = "photo-widget") {
            runCatching {
                val views = views(context)
                appWidgetIds.forEach { manager.updateAppWidget(it, views) }
            }
            pending.finish()
        }
    }

    private fun views(context: Context): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.photo_widget)
        pick(context)?.let { views.setImageViewBitmap(R.id.photo_widget_image, it) }
        val open = PendingIntent.getActivity(context, 0, Intent(context, PhotosActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        views.setOnClickPendingIntent(R.id.photo_widget_image, open)
        return views
    }

    /** A small copy of one of the sixty newest pictures that are not in a folder left out; null when there is none or Android refuses to read. */
    private fun pick(context: Context): Bitmap? = runCatching {
        val excluded = PhotoHubFile.read(context)?.let { HubCodec.decode(it).second }.orEmpty()
        val photo = Folders.visible(PhotoReader.readPage(context, 0, 0, 60).photos.filter { !it.video }, excluded).randomOrNull() ?: return null
        val uri = PhotoReader.uriOf(photo)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) context.contentResolver.loadThumbnail(uri, Size(400, 400), null)
        else @Suppress("DEPRECATION") MediaStore.Images.Thumbnails.getThumbnail(context.contentResolver, photo.id, MediaStore.Images.Thumbnails.MINI_KIND, null)
    }.getOrNull()
}
