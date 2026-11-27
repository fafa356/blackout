package ua.outage.volyn.domain.alerts

interface AlarmScheduler {
    /** Rebuild all alarms from the current Room cache and settings. */
    suspend fun reschedule()
}
