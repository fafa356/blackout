package ua.outage.volyn.domain.time

/** All sync cadence knobs in one place. The official site may change a schedule
 * at an arbitrary minute (e.g. 17:30), so its hourly label is never a trigger. */
object SyncSchedule {
    const val BACKGROUND_PERIOD_MINUTES = 15L
    const val FORM_PERIOD_MINUTES = 30L
    const val MANUAL_REFRESH_COOLDOWN_MINUTES = 5L
    const val RESUME_CHECK_MINUTES = 5L
}
