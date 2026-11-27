package ua.outage.volyn.worker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import ua.outage.volyn.worker.NotificationContract.EXTRA_MESSAGE
import ua.outage.volyn.worker.NotificationContract.EXTRA_NOTIFICATION_ID
import ua.outage.volyn.worker.NotificationContract.EXTRA_QUEUE_ID
import ua.outage.volyn.worker.NotificationContract.EXTRA_START_MIN
import ua.outage.volyn.worker.NotificationContract.EXTRA_TITLE

class OutageAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "Нагадування про світло"
        val message = intent.getStringExtra(EXTRA_MESSAGE).orEmpty()
        val queueId = intent.getStringExtra(EXTRA_QUEUE_ID).orEmpty()
        val startMinute = intent.getIntExtra(EXTRA_START_MIN, 0)
        val id = if (intent.hasExtra(EXTRA_NOTIFICATION_ID)) {
            intent.getIntExtra(EXTRA_NOTIFICATION_ID, startMinute)
        } else {
            startMinute
        }
        NotificationHelper.show(context, title, message, queueId, startMinute, id)
    }
}
