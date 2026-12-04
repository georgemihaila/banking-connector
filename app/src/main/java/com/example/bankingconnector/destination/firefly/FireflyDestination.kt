package com.example.bankingconnector.destination.firefly

import com.example.bankingconnector.data.TxType
import com.example.bankingconnector.destination.Catalog
import com.example.bankingconnector.destination.Destination
import com.example.bankingconnector.destination.DestinationType
import com.example.bankingconnector.destination.OutgoingTransaction
import com.example.bankingconnector.net.Account
import com.example.bankingconnector.net.Category
import com.example.bankingconnector.net.LenientJson
import com.example.bankingconnector.net.call
import com.example.bankingconnector.net.orThrow
import com.example.bankingconnector.net.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit

/**
 * A Firefly III server, reached with a personal access token. Expenses and the expense leg of a transfer are
 * withdrawals from the chosen asset account; income is a deposit into it. The external id is searched for before
 * each POST, because Firefly does not reject a second transaction with the same external id. See
 * docs/destinations/firefly.md.
 */
class FireflyDestination(
    private val baseUrl: HttpUrl,
    private val token: String,
) : Destination {

    override val type: DestinationType = DestinationType.FIREFLY

    override val capabilities = FireflyProvider.CAPABILITIES

    /** Reads the asset accounts and the categories. That proves both the address and the token. */
    override suspend fun connect(): Catalog = withContext(Dispatchers.IO) {
        val accounts = pages("/api/v1/accounts", mapOf("type" to "asset", "active" to "true")).mapNotNull { obj ->
            val id = obj.str("id") ?: return@mapNotNull null
            Account(id, obj.attribute("name") ?: id)
        }
        val categories = pages("/api/v1/categories").mapNotNull { obj ->
            val id = obj.str("id") ?: return@mapNotNull null
            Category(id = id, name = obj.attribute("name") ?: id)
        }
        Catalog(accounts, categories)
    }

    /** One cheap authenticated call. */
    override suspend fun ping() {
        withContext(Dispatchers.IO) { get("/api/v1/about/user", emptyMap()) }
    }

    override suspend fun send(tx: OutgoingTransaction): String? = withContext(Dispatchers.IO) {
        val accountId = requireNotNull(tx.accountId) { "No account is chosen for this transaction" }
        // A retry after a timeout may find the first POST already stored. Then its id is the answer.
        findByExternalId(tx.externalId)?.let { return@withContext it }

        val body = buildJsonObject {
            put("apply_rules", false)
            put("fire_webhooks", true)
            put("error_if_duplicate_hash", false)
            put("transactions", buildJsonArray { add(splitFor(tx, accountId)) })
        }
        val root = LenientJson.parseToJsonElement(
            http.call(
                authorized(baseUrl.newBuilder().addPathSegments("api/v1/transactions").build())
                    .post(body.toString().toRequestBody(JSON_TYPE))
                    .build(),
            ).orThrow("Firefly III"),
        ).jsonObject
        (root["data"] as? JsonObject)?.str("id")
    }

    override suspend fun deleteRemote(remoteId: String) = withContext(Dispatchers.IO) {
        http.call(
            authorized(baseUrl.newBuilder().addPathSegments("api/v1/transactions").addPathSegment(remoteId).build())
                .delete()
                .build(),
        ).orThrow("Firefly III")
        Unit
    }

    /** The one transaction split of a store request. */
    private fun splitFor(tx: OutgoingTransaction, accountId: String): JsonObject {
        val income = tx.type == TxType.INCOME
        val party = tx.merchant?.takeIf { it.isNotBlank() } ?: UNKNOWN_MERCHANT
        return buildJsonObject {
            put("type", if (income) "deposit" else "withdrawal")
            put("date", tx.occurredAt.toFireflyDate())
            put("amount", tx.amount.toPlainString())
            put("description", party)
            put("currency_code", tx.currency.uppercase())
            if (income) {
                put("destination_id", accountId)
                put("source_name", party)
            } else {
                put("source_id", accountId)
                put("destination_name", party)
            }
            tx.categoryId?.takeIf { it.isNotBlank() }?.let { put("category_id", it) }
            tx.note?.take(MAX_NOTES)?.takeIf { it.isNotBlank() }?.let { put("notes", it) }
            put("external_id", tx.externalId)
        }
    }

    /** The group id of a transaction already stored with this external id, or null. */
    private fun findByExternalId(externalId: String): String? {
        val root = LenientJson.parseToJsonElement(
            get("/api/v1/search/transactions", mapOf("query" to "external_id_is:\"$externalId\"")),
        ).jsonObject
        val first = root["data"]?.jsonArray?.firstOrNull() as? JsonObject ?: return null
        return first.str("id")
    }

    /** Reads every page of a list endpoint and returns the items of "data". */
    private fun pages(path: String, params: Map<String, String> = emptyMap()): List<JsonObject> {
        val items = mutableListOf<JsonObject>()
        var page = 1
        while (true) {
            val root = LenientJson.parseToJsonElement(get(path, params + ("page" to page.toString()))).jsonObject
            items += root["data"]?.jsonArray.orEmpty().filterIsInstance<JsonObject>()
            val total = (root["meta"] as? JsonObject)
                ?.get("pagination")?.let { it as? JsonObject }
                ?.get("total_pages")?.jsonPrimitive?.intOrNull ?: 1
            if (page >= total || page >= MAX_PAGES) return items
            page++
        }
    }

    private fun get(path: String, params: Map<String, String>): String {
        val url = baseUrl.newBuilder().addPathSegments(path.removePrefix("/")).apply {
            params.forEach { (key, value) -> addQueryParameter(key, value) }
        }.build()
        return http.call(authorized(url).get().build()).orThrow("Firefly III")
    }

    private fun authorized(url: HttpUrl): Request.Builder = Request.Builder()
        .url(url)
        .header("Accept", "application/json")
        .header("Authorization", "Bearer $token")

    /** The `attributes.name` of a list item. */
    private fun JsonObject.attribute(key: String): String? = (this["attributes"] as? JsonObject)?.str(key)

    /** Firefly's `date` is an ISO 8601 date-time. Seconds are enough, and the device's time zone is kept. */
    private fun Long.toFireflyDate(): String = Instant.ofEpochMilli(this)
        .truncatedTo(ChronoUnit.SECONDS)
        .atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)

    companion object {
        private val JSON_TYPE = "application/json".toMediaType()

        /** Used when a transaction has no merchant. Firefly needs a name for the other side of the entry. */
        const val UNKNOWN_MERCHANT = "Unknown merchant"

        /** Firefly's limit on the notes field. */
        const val MAX_NOTES = 32768

        /** Safety stop for the paging loop. Far above any real account or category count. */
        private const val MAX_PAGES = 50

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

        /** The address the user typed, as an HTTP URL, or an error that says what to fix. */
        fun parseBaseUrl(raw: String): HttpUrl = raw.trim().trimEnd('/').toHttpUrlOrNull()
            ?: throw IllegalArgumentException("The Firefly III address must start with http:// or https://")
    }
}
