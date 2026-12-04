package com.example.moneymatterconnector.destination.actual

import com.example.moneymatterconnector.net.LenientJson
import com.example.moneymatterconnector.net.call
import com.example.moneymatterconnector.net.orThrow
import com.example.moneymatterconnector.net.toJsonBody
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * The HTTP calls to the actual-http-api wrapper, which the user runs next to their Actual Budget server. The API key
 * goes in the `x-api-key` header. A budget with end-to-end encryption also needs `budget-encryption-password`.
 * See docs/destinations/actual.md.
 */
class ActualApi(
    private val wrapperUrl: HttpUrl,
    private val apiKey: String,
    private val budgetSyncId: String,
    private val encryptionPassword: String?,
) {
    /** The open and closed accounts of the budget. The body is `{"data": [account]}`. */
    fun accounts(): String = get("budgets", budgetSyncId, "accounts")

    /** The category groups, each with its categories nested under `categories`. The body is `{"data": [group]}`. */
    fun categoryGroups(): String = get("budgets", budgetSyncId, "categorygroups")

    /**
     * Adds transactions through the import route, which skips a transaction whose `imported_id` is already in the
     * account. The POST route for one transaction does not do that check, so it is not used.
     */
    fun importTransactions(accountId: String, body: JsonObject): String = http
        .call(request(url("budgets", budgetSyncId, "accounts", accountId, "transactions", "import")).post(body.toJsonBody()).build())
        .orThrow("Actual Budget")

    private fun get(vararg segments: String): String = http.call(request(url(*segments)).get().build()).orThrow("Actual Budget")

    /** The wrapper's /v1 root plus [segments], one path segment each, so an id cannot change the path. */
    private fun url(vararg segments: String): HttpUrl {
        val builder = wrapperUrl.newBuilder().addPathSegment("v1")
        segments.forEach { builder.addPathSegment(it) }
        return builder.build()
    }

    private fun request(url: HttpUrl): Request.Builder = Request.Builder()
        .url(url)
        .header("Accept", "application/json")
        .header("x-api-key", apiKey)
        .apply { encryptionPassword?.let { header("budget-encryption-password", it) } }

    companion object {
        /** The address the user typed, as an HTTP URL, or an error that says what to fix. */
        fun parseWrapperUrl(raw: String): HttpUrl = raw.trim().trimEnd('/').toHttpUrlOrNull()
            ?: throw IllegalArgumentException("The actual-http-api address must start with http:// or https://")

        /** Redirects are not followed, so the API key never goes to an address the user did not enter. */
        private val http: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .followRedirects(false)
                .followSslRedirects(false)
                .build()
        }
    }
}

/** The root object of a wrapper response, or an empty object when the body is not an object. */
internal fun rootOf(body: String): JsonObject =
    LenientJson.parseToJsonElement(body) as? JsonObject ?: JsonObject(emptyMap())

/** The `data` array of a wrapper response, as objects. Anything else is an empty list. */
internal fun dataObjects(body: String): List<JsonObject> = rootOf(body).objects("data")

/** The `data` object of a wrapper response, or an empty object. */
internal fun dataObject(body: String): JsonObject = rootOf(body)["data"] as? JsonObject ?: JsonObject(emptyMap())

internal fun JsonObject.objects(key: String): List<JsonObject> =
    (this[key] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()

internal fun JsonObject.strings(key: String): List<String> =
    (this[key] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }

/** A string member, or null when it is missing or JSON null. The shared `str` would turn JSON null into "null". */
internal fun JsonObject.text(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull

internal fun JsonObject.bool(key: String): Boolean = (this[key] as? JsonPrimitive)?.booleanOrNull == true
