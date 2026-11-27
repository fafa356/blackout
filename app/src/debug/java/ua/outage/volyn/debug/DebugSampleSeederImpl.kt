package ua.outage.volyn.debug

import kotlinx.coroutines.flow.first
import ua.outage.volyn.domain.model.OperatorId
import ua.outage.volyn.domain.model.Queue
import ua.outage.volyn.domain.repository.ScheduleRepository
import ua.outage.volyn.domain.repository.SettingsRepository

/** Debug-only queue list so the selector is testable offline. No fake schedule data. */
class DebugSampleSeederImpl(
    private val repository: ScheduleRepository,
    private val settings: SettingsRepository,
) : DebugSampleSeeder {

    override suspend fun seedIfNeeded() {
        if (repository.observeAllQueues().first().isNotEmpty()) return

        val queues = listOf(
            Queue("volynoblenergo:1.1", OperatorId.VOLYNOBLENERGO, "1.1", "Луцьк"),
            Queue("volynoblenergo:1.2", OperatorId.VOLYNOBLENERGO, "1.2", "Луцьк"),
            Queue("volynoblenergo:5.1", OperatorId.VOLYNOBLENERGO, "5.1", "Луцьк"),
        )
        repository.seedQueues(queues)
        settings.setSelectedQueue(queues.first())
    }
}
