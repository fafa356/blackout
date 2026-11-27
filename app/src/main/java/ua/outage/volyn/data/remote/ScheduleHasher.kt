package ua.outage.volyn.data.remote

import ua.outage.volyn.domain.model.DaySchedule

/**
 * 64-bit FNV-1a over the complete semantic content of a day.
 * Includes day, status and interval kinds so that e.g. NOT_PUBLISHED -> PUBLISHED
 * or a kind change is never mistaken for "no change".
 */
object ScheduleHasher {
    fun hash(schedule: DaySchedule): String {
        val input = buildString {
            append(schedule.day.toString()).append('|')
            append(schedule.status.name).append('|')
            schedule.intervals
                .sortedWith(compareBy({ it.startMinuteOfDay }, { it.endMinuteOfDay }, { it.kind.name }))
                .forEach {
                    append(it.startMinuteOfDay).append('-')
                        .append(it.endMinuteOfDay).append(':')
                        .append(it.kind.name).append(';')
                }
        }

        var value = FNV_OFFSET_BASIS
        for (byte in input.toByteArray(Charsets.UTF_8)) {
            value = (value xor (byte.toULong() and 0xFFUL)) * FNV_PRIME
        }
        return value.toString(16).padStart(16, '0')
    }

    private val FNV_OFFSET_BASIS = 0xcbf29ce484222325UL
    private val FNV_PRIME = 0x100000001b3UL
}
