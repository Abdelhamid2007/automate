package com.declic.app.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.declic.app.R
import com.declic.app.ui.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.atomic.AtomicInteger

object Notifier {
    const val CHANNEL_SERVICE = "service"
    const val CHANNEL_ACTIONS = "actions"
    private val nextId = AtomicInteger(1000)

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_SERVICE, "Surveillance en arrière-plan", NotificationManager.IMPORTANCE_MIN)
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ACTIONS, "Notifications des tâches", NotificationManager.IMPORTANCE_HIGH)
        )
    }

    fun openAppIntent(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, 0,
        Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun serviceNotification(ctx: Context, text: String): Notification =
        Notification.Builder(ctx, CHANNEL_SERVICE)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Déclic surveille vos profils")
            .setContentText(text)
            .setContentIntent(openAppIntent(ctx))
            .setOngoing(true)
            .build()

    fun show(ctx: Context, title: String, text: String) {
        val n = Notification.Builder(ctx, CHANNEL_ACTIONS)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(openAppIntent(ctx))
            .setAutoCancel(true)
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(nextId.incrementAndGet(), n)
    }
}

/** Journal des exécutions affiché dans l'onglet « Journal ». */
object RunLog {
    val entries = MutableStateFlow<List<String>>(emptyList())
    private val fmt = DateTimeFormatter.ofPattern("HH:mm:ss")

    fun add(line: String) {
        val entry = "${LocalTime.now().format(fmt)}  $line"
        entries.update { (listOf(entry) + it).take(200) }
    }

    fun clear() {
        entries.value = emptyList()
    }
}
