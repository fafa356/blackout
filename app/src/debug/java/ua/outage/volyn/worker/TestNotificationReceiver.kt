package ua.outage.volyn.worker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Debug-only: fire notifications manually via adb to verify channels and deep links. */
class TestNotificationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_ALERT -> NotificationHelper.show(
                context,
                "Відключення через 30 хв",
                "Волинська область · Черга 5.1 · з 20:30 до 24:00",
                "volynoblenergo:5.1",
                1230,
                NotificationIds.alert(1230),
            )
            ACTION_FORM -> NotificationHelper.showScheduleChange(
                context,
                "Перевірка офіційного графіка",
                "Офіційна форма відповіла. Черга 5.1 · дані з сайту Волиньобленерго",
                "volynoblenergo:5.1",
                "25.11",
                "2026-11-25",
                210,
            )
            ACTION_CHANGE -> NotificationHelper.showScheduleChange(
                context,
                "Графік на 21.11 з'явився",
                "Волинська область · Черга 5.1 · перевірте оновлений розклад",
                "volynoblenergo:5.1",
                "21.11",
                "2026-11-21",
                210,
            )
        }
    }

    companion object {
        const val ACTION_ALERT = "ua.outage.volyn.TEST_ALERT"
        const val ACTION_CHANGE = "ua.outage.volyn.TEST_CHANGE"
        const val ACTION_FORM = "ua.outage.volyn.TEST_FORM"
    }
}
