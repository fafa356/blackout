package ua.outage.volyn.worker

/** Stable, collision-free IDs for notifications and their PendingIntents. */
object NotificationIds {
    /** [requestId] already encodes queue + day + interval start + alert type. */
    fun alert(requestId: Int): Int = requestId and 0x7FFFFFFF

    /** [dayKey] must be yyyy-MM-dd: DD.MM collides across years. */
    fun scheduleChange(queueId: String, dayKey: String): Int =
        ("news$dayKey$queueId".hashCode() and 0x7FFFFFFF)
}
