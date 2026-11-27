package ua.outage.volyn.worker

object NotificationContract {
    const val CHANNEL_ID = "outage_alerts"
    const val CHANNEL_NAME = "Нагадування про світло"
    const val NEWS_CHANNEL_ID = "schedule_news"
    const val NEWS_CHANNEL_NAME = "Зміни графіка"
    const val EXTRA_TITLE = "title"
    const val EXTRA_MESSAGE = "message"
    const val EXTRA_QUEUE_ID = "queue_id"
    const val EXTRA_START_MIN = "start_min"
    const val EXTRA_NOTIFICATION_ID = "notification_id"
}
