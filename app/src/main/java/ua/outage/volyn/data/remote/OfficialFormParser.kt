package ua.outage.volyn.data.remote

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import ua.outage.volyn.domain.model.IntervalKind
import ua.outage.volyn.domain.model.OutageInterval
import ua.outage.volyn.domain.model.OperatorId
import ua.outage.volyn.domain.model.Queue
import ua.outage.volyn.domain.time.ScheduleTime
import java.time.LocalDateTime

/** Jsoup parsing of the two official HTML forms. Pure JVM code, no Android dependencies. */
object OfficialFormParser {

    private const val NOT_ENROLLED = "Не залучено"
    private val UPDATE_MARKER = Regex("""Оновлено:\s*(\d{2})-(\d{2})-(\d{4})\s+(\d{1,2}):(\d{2})""")
    private val HOURS = Regex("""^(\d{1,2}):(\d{2})\s*[-–—]\s*(\d{1,2}):(\d{2})$""")
    private val QUEUE = Regex("""^\d\.\d$""")

    /** Dates offered by `<select id="formGpvDate">` on the form page (today and tomorrow). */
    fun parseAvailableDates(html: String): List<LocalDate> = Jsoup.parse(html)
        .select("#formGpvDate option")
        .mapNotNull { option ->
            runCatching { LocalDate.parse(option.attr("value")) }.getOrNull()
        }

    fun parseSchedule(html: String, fetchedAt: Instant): FormParseResult {
        val doc = Jsoup.parse(html)
        val marker = parseMarker(doc)
        val table = doc.selectFirst("table")
            ?: return FormParseResult(AddressFormState.NO_MATCH, emptyList(), marker)

        val header = table.selectFirst("tr")
            ?.select("th, td")
            ?.map { it.text().trim().lowercase() }
            .orEmpty()
        val headerOk = header.size == 7 &&
            header[4].contains("черга") &&
            header[5].contains("дата") &&
            header[6].contains("годин")
        if (!headerOk) {
            return FormParseResult(AddressFormState.PARSE_ERROR, emptyList(), marker)
        }

        val grouped = LinkedHashMap<Triple<LocalDate, String, OutageInterval>, MutableSet<String>>()
        table.select("tr").drop(1).forEach { row ->
            val cells = row.select("td").map { it.text().trim() }
            if (cells.size != 7) return@forEach
            val rawQueue = cells[4]
            if (!QUEUE.matches(rawQueue)) return@forEach
            val day = runCatching { LocalDate.parse(cells[5]) }.getOrNull() ?: return@forEach
            val interval = parseHours(cells[6]) ?: return@forEach
            val queueId = Queue.buildId(OperatorId.VOLYNOBLENERGO, rawQueue)
            val key = Triple(day, queueId, interval)
            grouped.getOrPut(key) { LinkedHashSet() }.addAll(HouseNormalizer.normalize(cells[3]))
        }

        val results = grouped.map { (key, houses) ->
            OfficialDayResult(key.first, key.second, listOf(key.third), houses, marker, fetchedAt)
        }
        val state = if (results.isEmpty()) AddressFormState.NO_MATCH else AddressFormState.OK
        return FormParseResult(state, results, marker)
    }

    fun parseAddressQueues(html: String): AddressQueueParseResult {
        val doc = Jsoup.parse(html)
        val table = doc.selectFirst("table")
            ?: return AddressQueueParseResult.empty(AddressFormState.NO_MATCH)
        val header = table.selectFirst("tr")
            ?.select("th, td")
            ?.map { it.text().trim().lowercase() }
            .orEmpty()
        val headerOk = header.size == 6 &&
            header[3].contains("будинок") &&
            header[4].contains("черга") &&
            header[5].contains("черга")
        if (!headerOk) {
            return AddressQueueParseResult.empty(AddressFormState.PARSE_ERROR)
        }

        val rows = table.select("tr").drop(1).mapNotNull { row ->
            val cells = row.select("td").map { it.text().trim() }
            if (cells.size != 6) return@mapNotNull null
            val queue = cells[4].takeUnless { it.equals(NOT_ENROLLED, ignoreCase = true) }
                ?.takeIf { QUEUE.matches(it) }
            AddressQueueRow(
                district = cells[0],
                city = cells[1],
                street = cells[2],
                houses = HouseNormalizer.normalize(cells[3]),
                queueId = queue?.let { Queue.buildId(OperatorId.VOLYNOBLENERGO, it) },
                gavQueue = cells[5],
            )
        }
        val state = if (rows.isEmpty()) AddressFormState.NO_MATCH else AddressFormState.OK
        return AddressQueueParseResult(state, rows)
    }

    private fun parseMarker(doc: Document): Instant? {
        val text = doc.body()?.text() ?: return null
        val match = UPDATE_MARKER.find(text) ?: return null
        val year = match.groupValues[3].toIntOrNull() ?: return null
        val month = match.groupValues[2].toIntOrNull() ?: return null
        val day = match.groupValues[1].toIntOrNull() ?: return null
        val hour = match.groupValues[4].toIntOrNull() ?: return null
        val minute = match.groupValues[5].toIntOrNull() ?: return null
        return runCatching {
            val local = LocalDateTime.of(year, month, day, hour, minute)
            Instant.fromEpochMilliseconds(local.atZone(ScheduleTime.KYIV_ZONE_ID).toInstant().toEpochMilli())
        }.getOrNull()
    }

    private fun parseHours(raw: String): OutageInterval? {
        val match = HOURS.matchEntire(raw) ?: return null
        val startHour = match.groupValues[1].toIntOrNull()
        val startMin = match.groupValues[2].toIntOrNull()
        val endHour = match.groupValues[3].toIntOrNull()
        val endMin = match.groupValues[4].toIntOrNull()
        if (startHour == null || startMin == null || endHour == null || endMin == null) return null
        val start = startHour * 60 + startMin
        val end = endHour * 60 + endMin
        if (start == null || end == null) return null
        if (start !in 0 until ScheduleTime.MINUTES_PER_DAY) return null
        if (end !in (start + 1)..ScheduleTime.MINUTES_PER_DAY) return null
        return OutageInterval(start, end, IntervalKind.PLANNED)
    }
}
