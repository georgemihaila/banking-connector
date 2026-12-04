package com.example.bankingconnector.destination.lunchmoney

import com.example.bankingconnector.net.call
import com.example.bankingconnector.net.orThrow
import com.example.bankingconnector.net.toJsonBody
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * The Lunch Money v2 HTTP calls, with an access token sent as a Bearer header. See docs/destinations/lunchmoney.md.
 */
class LunchMoneyApi(
    private val baseUrl: HttpUrl,
    private val token: String,
) {
    /** The body of a GET, or an IOException that starts with "Lunch Money". */
    fun get(path: String): String = http.call(request(path).get().build()).orThrow("Lunch Money")

    /** The body of a POST that succeeded, or an IOException that starts with "Lunch Money". */
    fun post(path: String, body: JsonObject): String =
        http.call(request(path).post(body.toJsonBody()).build()).orThrow("Lunch Money")

    /** Deletes what [path] names, or throws an IOException that starts with "Lunch Money". */
    fun delete(path: String): String = http.call(request(path).delete().build()).orThrow("Lunch Money")

    private fun request(path: String): Request.Builder = Request.Builder()
        .url(baseUrl.newBuilder().addPathSegments(path).build())
        .header("Accept", "application/json")
        .header("Authorization", "Bearer $token")

    companion object {
        /** The current generation (v2). New projects should use it, per the Lunch Money developer docs. */
        val BASE_URL: HttpUrl = "https://api.lunchmoney.dev/v2/".toHttpUrl()

        /** Redirects are not followed, so the token never goes to an address the user did not enter. */
        private val http: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .writeTimeout(20, TimeUnit.SECONDS)
                .followRedirects(false)
                .followSslRedirects(false)
                .build()
        }
    }
}
