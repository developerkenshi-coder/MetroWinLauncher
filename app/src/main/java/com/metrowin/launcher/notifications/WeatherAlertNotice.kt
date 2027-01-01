package com.metrowin.launcher.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.metrowin.launcher.MainActivity
import com.metrowin.launcher.R
import com.metrowin.launcher.data.WeatherAlerts
import com.metrowin.launcher.data.WeatherData
import com.metrowin.launcher.data.WeatherExtras
import java.time.LocalDate

/** The optional notification of the local weather alerts (off until the user turns it on); the same alerts on the same day are told once. */
object WeatherAlertNotice {
    private const val CHANNEL = "weather_alert"
    private const val ID = 7412

    /** Called with a forecast just fetched. Nothing happens unless both switches are on, there is an alert, and it was not told today. */
    fun maybe(context: Context, weather: WeatherData) {
        val extras = WeatherExtras(context)
        if (!extras.alerts || !extras.notify) return
        val alerts = WeatherAlerts.of(weather)
        if (alerts.isEmpty()) return
        val key = WeatherAlerts.key(alerts, LocalDate.now())
        if (key == extras.lastKey) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.wxa_channel), NotificationManager.IMPORTANCE_DEFAULT))
        val text = alerts.joinToString("\n") { a -> context.getString(a.kind.text, a.value ?: 0) } + "\n" + context.getString(R.string.wxa_unofficial)
        val open = PendingIntent.getActivity(
            context, ID, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_metro)
            .setContentTitle(context.getString(R.string.wxa_title))
            .setContentText(text.lines().first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        if (runCatching { NotificationManagerCompat.from(context).notify(ID, notification) }.isSuccess) extras.lastKey = key
    }
}
