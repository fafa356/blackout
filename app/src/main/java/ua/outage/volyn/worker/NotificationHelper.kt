package ua.outage.volyn.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import ua.outage.volyn.MainActivity
import ua.outage.volyn.worker.NotificationContract.CHANNEL_ID
import ua.outage.volyn.worker.NotificationContract.CHANNEL_NAME
import ua.outage.volyn.worker.NotificationContract.NEWS_CHANNEL_ID
import ua.outage.volyn.worker.NotificationContract.NEWS_CHANNEL_NAME

object NotificationHelper {

    fun show(
        context: Context,
        title: String,
        message: String,
        queueId: String,
        startMinute: Int,
        notificationId: Int,
    ) {
        if (!canNotify(context)) return

        createChannel(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            data = Uri.parse("outage://queue/${Uri.encode(queueId)}?highlightStart=$startMinute")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = android.app.PendingIntent.getActivity(
            context,
            NotificationIds.alert(notificationId),
            intent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        NotificationManagerCompat.from(context).notify(NotificationIds.alert(notificationId), notification)
    }

    /** Change notification: lower priority, deep-links to the changed day/slot. */
    fun showScheduleChange(
        context: Context,
        title: String,
        message: String,
        queueId: String,
        day: String,
        dayKey: String,
        startMinute: Int,
    ) {
        if (!canNotify(context)) return
        createNewsChannel(context)
        val id = NotificationIds.scheduleChange(queueId, dayKey)

        val link = "outage://queue/${Uri.encode(queueId)}?day=$day&highlightStart=$startMinute"
        val intent = Intent(context, MainActivity::class.java).apply {
            data = Uri.parse(link)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = android.app.PendingIntent.getActivity(
            context,
            id,
            intent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, NEWS_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        NotificationManagerCompat.from(context).notify(id, notification)
    }

    private fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED

    private fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Нагадування перед відключенням і про повернення світла"
                enableVibration(true)
            },
        )
    }

    private fun createNewsChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(NEWS_CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                NEWS_CHANNEL_ID,
                NEWS_CHANNEL_NAME,
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply { description = "Коли з'являється або змінюється графік відключень" },
        )
    }
}
