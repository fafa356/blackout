package ua.outage.volyn.data.remote

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import kotlinx.datetime.Instant
import kotlinx.serialization.json.Json

interface OutageApi {
    suspend fun fetchRawFeed(): String
}

/**
 * Live source verified 20.11.2026: public svitlo.live JSON proxy used by the
 * open-source Home Assistant integration. The official Volynoblenergo API only
 * publishes the queue schedule as a PNG, so this structured feed is the
 * best available non-fabricated source. No credentials involved.
 */
class KtorOutageApi(
    private val baseUrl: String = "https://svitlo-proxy.svitlo-proxy.workers.dev",
    private val client: HttpClient = defaultClient(),
) : OutageApi {

    override suspend fun fetchRawFeed(): String = client.get(baseUrl) {
        header("User-Agent", "volyn-outage-app/1.0 (Android)")
        header("Accept", "application/json")
    }.bodyAsText()

    companion object {
        fun defaultClient(): HttpClient = HttpClient(OkHttp) {
            install(HttpTimeout) {
                connectTimeoutMillis = 5_000
                requestTimeoutMillis = 10_000
                socketTimeoutMillis = 10_000
            }
        }
    }
}

/** Transport and parsing stay separate: malformed payloads are testable in isolation. */
class RemoteFeedDataSource(
    private val api: OutageApi,
    private val json: Json,
    private val mapper: SvitloFeedMapper,
) {
    suspend fun load(fetchedAt: Instant): NormalizedFeed =
        mapper.map(json.decodeFromString<SvitloFeedDto>(api.fetchRawFeed()), fetchedAt)
}
