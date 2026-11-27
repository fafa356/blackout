package ua.outage.volyn.data.remote

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import kotlinx.datetime.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import kotlinx.serialization.json.JsonArray

interface OfficialOptionsDataSource {
    /** Never throws: any failure is treated as "metadata unavailable". */
    suspend fun fetchTodayMarker(): OfficialSourceMetadata?
}

/**
 * Reads the official publication timestamp/path from
 * GET /api/options?option_key=pw_gpv_image_today (verified endpoint).
 * Short timeouts and full exception swallowing: this call is best-effort only.
 */
class KtorOfficialOptionsDataSource(
    private val json: Json,
    private val baseUrl: String = "https://api-voe-poweron.inneti.net/api",
    private val client: HttpClient = defaultClient(),
) : OfficialOptionsDataSource {

    override suspend fun fetchTodayMarker(): OfficialSourceMetadata? = try {
        val body = client.get("$baseUrl/options?option_key=pw_gpv_image_today") {
            header("User-Agent", "volyn-outage-app/1.0 (Android)")
            header("Accept", "application/json")
        }.bodyAsText()

        // The endpoint has been observed in two shapes: a Hydra collection
        // {"hydra:member":[...]} and a plain JSON array [...]. Support both.
        val element = json.parseToJsonElement(body)
        val options = if (element is JsonArray) {
            json.decodeFromJsonElement(serializer<List<OfficialOptionDto>>(), element)
        } else {
            json.decodeFromJsonElement(serializer<HydraCollectionDto>(), element).member
        }
        val option = options.firstOrNull { it.option_key == OPTION_KEY }
            ?: return null

        val publishedAt = option.date?.let(::parseOfficialPublication)
        val imagePath = option.value?.takeIf { it.isNotBlank() }

        if (publishedAt == null && imagePath == null) null
        else OfficialSourceMetadata(publishedAt, imagePath)
    } catch (e: Exception) {
        // Timeout, DNS, 5xx, malformed JSON — metadata is optional, keep the cached data.
        null
    }

    private companion object {
        const val OPTION_KEY = "pw_gpv_image_today"

        fun defaultClient(): HttpClient = HttpClient(OkHttp) {
            install(HttpTimeout) {
                connectTimeoutMillis = 3_000
                requestTimeoutMillis = 5_000
                socketTimeoutMillis = 5_000
            }
        }
    }
}

private const val FUTURE_TOLERANCE_MS = 2 * 60_000L
private const val LOCAL_PART_LENGTH = 19

/**
 * The operator writes Kyiv wall-clock time into this field but labels it
 * `+00:00`. Parsed as a true UTC instant it lands 2–3 hours in the future
 * ("графік від 23:09" at 22:41). Re-interpret only those future values as
 * Kyiv local time; genuine UTC instants are left untouched.
 */
internal fun parseOfficialPublication(
    raw: String,
    nowMs: Long = java.time.Instant.now().toEpochMilli(),
): Instant? {
    val parsed = runCatching { Instant.parse(raw) }.getOrNull() ?: return null
    if (parsed.toEpochMilliseconds() <= nowMs + FUTURE_TOLERANCE_MS) return parsed
    return runCatching {
        val local = java.time.LocalDateTime.parse(raw.take(LOCAL_PART_LENGTH))
        Instant.fromEpochMilliseconds(
            local.atZone(ua.outage.volyn.domain.time.ScheduleTime.KYIV_ZONE_ID)
                .toInstant().toEpochMilli(),
        )
    }.getOrNull()?.takeIf { it.toEpochMilliseconds() <= nowMs + FUTURE_TOLERANCE_MS }
}
