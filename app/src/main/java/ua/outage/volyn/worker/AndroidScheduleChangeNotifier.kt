package ua.outage.volyn.worker

import android.content.Context
import kotlinx.datetime.LocalDate
import ua.outage.volyn.domain.model.Queue
import ua.outage.volyn.domain.repository.ScheduleChangeKind
import ua.outage.volyn.domain.repository.ScheduleChangeNotifier

class AndroidScheduleChangeNotifier(private val context: Context) : ScheduleChangeNotifier {
    override suspend fun notify(
        queue: Queue,
        day: LocalDate,
        kind: ScheduleChangeKind,
        highlightStart: Int?,
    ) {
        val label = "${day.dayOfMonth.toString().padStart(2, '0')}." +
            day.monthNumber.toString().padStart(2, '0')
        val title = if (kind == ScheduleChangeKind.PUBLISHED) {
            "Графік на $label з'явився"
        } else {
            "Графік змінено"
        }
        val message = "${queue.header} · перевірте оновлений розклад"
        NotificationHelper.showScheduleChange(
            context, title, message, queue.id, label, day.toString(), highlightStart ?: 0,
        )
    }
}
