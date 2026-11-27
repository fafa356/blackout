package ua.outage.volyn.debug

/** Debug builds seed local sample queues so the UI is testable while feed URL is a placeholder. */
interface DebugSampleSeeder {
    suspend fun seedIfNeeded()
}
