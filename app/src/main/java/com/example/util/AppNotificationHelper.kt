package com.example.util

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
import com.example.MainActivity
import com.example.R
import com.example.model.AppNotification

object AppNotificationHelper {

    private const val CHANNEL_ID = "kp_project_movie_updates"
    private const val CHANNEL_NAME = "KP PROJECT MOVIE Notifikasi"
    const val EXTRA_MOVIE_ID = "extra_movie_id"
    const val EXTRA_OPEN_CHAT_USER_ID = "extra_open_chat_user_id"

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Pemberitahuan film baru, balasan komentar admin, chat bantuan & status unduhan"
            }
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            manager?.createNotificationChannel(channel)
        }
    }

    fun showSystemNotification(context: Context, notification: AppNotification) {
        if (!hasNotificationPermission(context)) return
        if (!NotificationPreferencesStore.shouldNotifyForType(context, notification.type)) return
        ensureChannel(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (notification.movieId.isNotBlank()) {
                putExtra(EXTRA_MOVIE_ID, notification.movieId)
            }
            if (notification.chatUserId.isNotBlank()) {
                putExtra(EXTRA_OPEN_CHAT_USER_ID, notification.chatUserId)
            }
        }
        val reqCode = notification.id.hashCode()
        val pendingIntent = PendingIntent.getActivity(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(notification.title.ifBlank { "KP PROJECT MOVIE" })
            .setContentText(notification.message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(notification.message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        runCatching {
            NotificationManagerCompat.from(context).notify(reqCode, builder.build())
        }
    }

    fun showTransferNotification(
        context: Context,
        title: String,
        message: String,
        movieId: String = ""
    ) {
        if (!hasNotificationPermission(context)) return
        if (!NotificationPreferencesStore.shouldNotifyTransfer(context)) return
        ensureChannel(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (movieId.isNotBlank()) {
                putExtra(EXTRA_MOVIE_ID, movieId)
            }
        }
        val reqCode = ("transfer_" + movieId + "_" + title).hashCode()
        val pendingIntent = PendingIntent.getActivity(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        runCatching {
            NotificationManagerCompat.from(context).notify(reqCode, builder.build())
        }
    }
}
