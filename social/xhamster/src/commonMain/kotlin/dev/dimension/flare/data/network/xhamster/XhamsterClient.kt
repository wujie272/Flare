package dev.dimension.flare.data.network.xhamster

import dev.dimension.flare.data.platform.XhamsterCredential
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess

/**
 * Thin HTML fetcher.
 *
 * Deliberately not ktorfit: every endpoint we need returns a full page whose data lives
 * inside an embedded JSON blob, so the parsing step lives in [XhamsterParser].
 */
internal class XhamsterClient(
    private val credential: suspend () -> XhamsterCredential,
    private val httpClient: HttpClient,
) {
    suspend fun getPage(
        url: String,
        accept: String = "text/html,application/xhtml+xml",
    ): String {
        val response: HttpResponse =
            httpClient.get(url) {
                header(HttpHeaders.UserAgent, XHAMSTER_USER_AGENT)
                header(HttpHeaders.Referrer, XHAMSTER_REFERER)
                header(HttpHeaders.Accept, accept)
                header(HttpHeaders.AcceptLanguage, "en-US,en;q=0.9")
                credential().cookie.takeIf { it.isNotBlank() }?.let { cookie ->
                    header(HttpHeaders.Cookie, cookie)
                }
            }
        if (!response.status.isSuccess()) {
            throw XhamsterHttpException(url, response.status.value)
        }
        return response.bodyAsText()
    }
}

internal class XhamsterHttpException(
    val url: String,
    val statusCode: Int,
) : IllegalStateException("xhamster request failed: $statusCode ($url)")
