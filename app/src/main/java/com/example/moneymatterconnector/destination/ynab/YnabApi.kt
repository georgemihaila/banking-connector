package com.example.moneymatterconnector.destination.ynab

import com.example.moneymatterconnector.destination.Choice
import com.example.moneymatterconnector.net.HttpResult
import com.example.moneymatterconnector.net.LenientJson
import com.example.moneymatterconnector.net.call
import com.example.moneymatterconnector.net.orThrow
import com.example.moneymatterconnector.net.str
import com.example.moneymatterconnector.net.toJsonBody
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * The YNAB HTTP calls, with a personal access token sent as a Bearer header. The budget is called a "plan" in
 * the current API. See docs/destinations/ynab.md.
 */
class YnabApi(
    private val baseUrl: HttpUrl,
    private val token: String,
) {
    /** The budgets the token can see, for the budget picker. */
    fun budgets(): List<Choice> = dataOf(get("plans")).objects("plans").mapNotNull { plan ->
        val id = plan.str("id") ?: return@mapNotNull null
        Choice(id, plan.str("name") ?: id)
    }

    fun get(path: String): String = http.call(request(path).get().build()).orThrow("YNAB")

    fun post(path: String, body: JsonObject): HttpResult = http.call(request(path).post(body.toJsonBody()).build())

    private fun request(path: String): Request.Builder = Request.Builder()
        .url(baseUrl.newBuilder().addPathSegments(path).build())
        .header("Accept", "application/json")
        .header("Authorization", "Bearer $token")

    companion object {
        /** The current API root. The older api.youneedabudget.com still works, but YNAB asks clients to use this one. */
        val BASE_URL: HttpUrl = "https://api.ynab.com/v1/".toHttpUrl()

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

/** The "data" object of a YNAB response. */
internal fun dataOf(body: String): JsonObject =
    LenientJson.parseToJsonElement(body).jsonObject.obj("data")

internal fun JsonObject.obj(key: String): JsonObject = this[key] as? JsonObject ?: JsonObject(emptyMap())

internal fun JsonObject.objects(key: String): List<JsonObject> =
    (this[key] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()

internal fun JsonObject.strings(key: String): List<String> =
    (this[key] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }

internal fun JsonObject.bool(key: String): Boolean = (this[key] as? JsonPrimitive)?.booleanOrNull == true
