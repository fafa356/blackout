package ua.outage.volyn.data.remote

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.cookies.HttpCookies
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import java.net.SocketTimeoutException

interface OfficialFormDataSource {
    suspend fun fetchSchedule(
        city: String,
        street: String,
        requestedDate: LocalDate,
    ): RawFormResponse

    suspend fun fetchAddressQueues(city: String, street: String): RawFormResponse
}

/**
 * Each call creates an isolated cookie container: the official server returns a
 * stale/empty page for a second POST in the same session, even for another date.
 */
class KtorOfficialFormDataSource(
    private val clientFactory: () -> HttpClient = { newClient() },
) : OfficialFormDataSource {

    override suspend fun fetchSchedule(
        city: String,
        street: String,
        requestedDate: LocalDate,
    ): RawFormResponse = request(
        getUrl = SCHEDULE_PAGE,
        postUrl = SCHEDULE_POST,
        params = mapOf(
            "formCity" to city,
            "formStreet" to street,
            "searchForm" to "searchFromForm",
        ),
        requestedDate = requestedDate,
    ) { html, dates, fetchedAt ->
        RawFormResponse(html, dates, fetchedAt)
    }

    override suspend fun fetchAddressQueues(city: String, street: String): RawFormResponse =
        request(
            getUrl = QUEUE_PAGE,
            postUrl = QUEUE_PAGE,
            params = mapOf("formCity" to city, "formStreet" to street),
            requestedDate = null,
        ) { html, dates, fetchedAt -> RawFormResponse(html, dates, fetchedAt) }

    private suspend fun request(
        getUrl: String,
        postUrl: String,
        params: Map<String, String>,
        requestedDate: LocalDate?,
        build: (String, List<LocalDate>, Instant) -> RawFormResponse,
    ): RawFormResponse {
        var lastState = AddressFormState.HTTP_ERROR
        repeat(ATTEMPTS) { attempt ->
            val client = clientFactory()
            try {
                val page = client.get(getUrl) {
                    commonHeaders()
                }.bodyAsText()
                val dates = OfficialFormParser.parseAvailableDates(page)
                val actual = if (requestedDate == null) {
                    params
                } else {
                    val chosen = dates.firstOrNull { it == requestedDate }
                        ?: dates.firstOrNull()
                        ?: requestedDate
                    params + ("formGpvDate" to chosen.toString())
                }
                val html = client.post(postUrl) {
                    commonHeaders()
                    contentType(ContentType.Application.FormUrlEncoded)
                    setBody(actual.entries.joinToString("&") { (key, value) ->
                        "${encode(key)}=${encode(value)}"
                    })
                }.bodyAsText()
                return build(html, dates, now())
            } catch (e: ClientRequestException) {
                // 4xx: retrying does not help.
                return RawFormResponse("", emptyList(), now(), AddressFormState.HTTP_ERROR)
            } catch (e: Exception) {
                lastState = if (e is SocketTimeoutException ||
                    e::class.simpleName.orEmpty().contains("Timeout")
                ) {
                    AddressFormState.TIMEOUT
                } else {
                    AddressFormState.HTTP_ERROR
                }
                if (attempt == ATTEMPTS - 1) {
                    return RawFormResponse("", emptyList(), now(), lastState)
                }
            } finally {
                client.close()
            }
        }
        return RawFormResponse("", emptyList(), now(), lastState)
    }

    private fun io.ktor.client.request.HttpRequestBuilder.commonHeaders() {
        header("User-Agent", "ua.outage.volyn/1.1 (Android)")
        header("Accept-Language", "uk")
        header("Accept", "text/html,application/xhtml+xml")
    }

    private fun encode(value: String): String = java.net.URLEncoder.encode(value, "UTF-8")

    private fun now(): Instant =
        Instant.fromEpochMilliseconds(java.time.Instant.now().toEpochMilli())

    private companion object {
        const val ATTEMPTS = 2
        const val SCHEDULE_PAGE =
            "https://energy.volyn.ua/spozhyvacham/perervy-u-elektropostachanni/hrafik-vidkliuchen/"
        const val SCHEDULE_POST = SCHEDULE_PAGE + "pagephp.php"
        const val QUEUE_PAGE =
            "https://energy.volyn.ua/spozhyvacham/perervy-u-elektropostachanni/cherga/"

        fun newClient(): HttpClient = HttpClient(OkHttp) {
            install(HttpCookies)
            install(HttpTimeout) {
                connectTimeoutMillis = 5_000
                requestTimeoutMillis = 15_000
                socketTimeoutMillis = 15_000
            }
        }
    }
}
