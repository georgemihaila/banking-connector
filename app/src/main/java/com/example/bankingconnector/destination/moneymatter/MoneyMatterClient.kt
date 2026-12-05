package com.example.bankingconnector.destination.moneymatter

import com.example.bankingconnector.destination.OutgoingTransaction
import com.example.bankingconnector.data.TxType
import com.example.bankingconnector.net.Account
import com.example.bankingconnector.net.Category
import com.example.bankingconnector.net.HttpResult
import com.example.bankingconnector.net.LenientJson
import com.example.bankingconnector.net.call
import com.example.bankingconnector.net.orThrow
import com.example.bankingconnector.net.str
import com.example.bankingconnector.net.toJsonBody
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/**
 * An amount in a currency other than the account's, kept on the transaction as MoneyMatter's original amount.
 * [amount] is what the bank charged, in [currency].
 */
data class ForeignAmount(val amount: BigDecimal, val currency: String)

/**
 * Talks to a MoneyMatter (budget-tracker) instance: email/password sign-in with a session cookie,
 * then the accounts, categories and transactions API under /api/v1.
 */
class MoneyMatterClient(
    private val baseUrl: String,
    private val email: String,
    private val password: String,
) {
    private val cookies = mutableListOf<Cookie>()

    private val jar = object : CookieJar {
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            synchronized(this@MoneyMatterClient.cookies) {
                this@MoneyMatterClient.cookies.removeAll { c -> cookies.any { it.name == c.name } }
                this@MoneyMatterClient.cookies.addAll(cookies)
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> =
            synchronized(this@MoneyMatterClient.cookies) {
                this@MoneyMatterClient.cookies.filter { it.matches(url) }
            }
    }

    private val http = OkHttpClient.Builder()
        .cookieJar(jar)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun signIn(): Unit = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("email", email)
            put("password", password)
        }
        http.call(baseRequest("$baseUrl/api/v1/auth/sign-in/email").post(body.toJsonBody()).build())
            .orThrow("Sign-in failed", withBody = false)
    }

    /**
     * The accounts that can take transactions. MoneyMatter returns archived accounts too, with `"status": "archived"`,
     * so they are left out here; an account with no status is treated as active. Vehicle and asset accounts are
     * left out as well: MoneyMatter only accepts its own valuations on them, so an income or expense sent there fails.
     */
    suspend fun accounts(): List<Account> = getList("/api/v1/accounts") { obj ->
        val id = obj.str("id") ?: return@getList null
        if (obj.str("status") == STATUS_ARCHIVED) return@getList null
        if (obj.str("accountCategory") in VALUE_ONLY_CATEGORIES) return@getList null
        Account(id, obj.str("name") ?: id, currency = obj.str("currencyCode")?.uppercase())
    }

    /**
     * How many [to] units one [from] unit was worth on [date], from MoneyMatter's own rates
     * (GET /api/v1/currencies/rates/pair). Null when MoneyMatter has no rate for that pair and date.
     */
    suspend fun exchangeRate(from: String, to: String, date: LocalDate): BigDecimal? = withContext(Dispatchers.IO) {
        val url = "$baseUrl/api/v1/currencies/rates/pair".toHttpUrl().newBuilder()
            .addQueryParameter("from", from)
            .addQueryParameter("to", to)
            .addQueryParameter("date", date.toString())
            .build()
        val result = sendResult(baseRequest(url.toString()).get())
        if (result.code == 404) return@withContext null
        val root = LenientJson.parseToJsonElement(result.orThrow("MoneyMatter exchange rate")).jsonObject
        val data = (root["data"] as? JsonObject) ?: (root["response"] as? JsonObject) ?: root
        (data["rate"] as? JsonPrimitive)?.contentOrNull?.toBigDecimalOrNull()
    }

    suspend fun categories(): List<Category> = getList("/api/v1/categories") { obj ->
        val id = obj.str("id") ?: return@getList null
        Category(
            id = id,
            name = obj.str("name") ?: id,
            parentId = (obj["parentId"] as? JsonPrimitive)?.contentOrNull,
        )
    }

    /** Returns the id of the "Auto-imported" tag, creating the tag on the server if it does not exist yet. */
    suspend fun ensureAutoImportTag(): String {
        val existing = getList("/api/v1/tags") { obj ->
            val id = obj.str("id") ?: return@getList null
            id to (obj.str("name") ?: "")
        }.firstOrNull { it.second.trim().equals(AUTO_IMPORT_TAG, ignoreCase = true) }?.first
        if (existing != null) return existing

        val body = buildJsonObject {
            put("name", AUTO_IMPORT_TAG)
            put("color", AUTO_IMPORT_TAG_COLOR)
        }
        val root = LenientJson.parseToJsonElement(postJson("/api/v1/tags", body)).jsonObject
        val created = (root["response"] as? JsonObject) ?: (root["data"] as? JsonObject) ?: root
        return created.str("id") ?: error("MoneyMatter did not return an id for the new tag")
    }

    /**
     * Creates one transaction. [amount] and [currency] are the account's own (the defaults are the transaction's, for
     * an account in the same currency). [original] is the amount the bank charged, when it was in another currency.
     * Returns the server id when the response contains one.
     */
    suspend fun createTransaction(
        tx: OutgoingTransaction,
        accountId: String,
        tagId: String,
        amount: BigDecimal = tx.amount,
        currency: String = tx.currency,
        original: ForeignAmount? = null,
    ): String? =
        withContext(Dispatchers.IO) {
            val body = buildJsonObject {
                put("accountId", accountId)
                put("amount", amount)
                put("currency", currency)
                // MoneyMatter stores the foreign amount next to the account amount, and wants both or neither.
                original?.let {
                    put("originalAmount", it.amount)
                    put("originalCurrencyCode", it.currency)
                }
                put("transactionType", if (tx.type == TxType.INCOME) "income" else "expense")
                put("time", Instant.ofEpochMilli(tx.occurredAt).toString())
                tx.note?.take(MAX_NOTE_LENGTH)?.takeIf { it.isNotBlank() }?.let { put("note", it) }
                // Required by the server. Transfers are sent as two plain legs, so each one is "not_transfer".
                put("transferNature", "not_transfer")
                put("tagIds", JsonArray(listOf(JsonPrimitive(tagId))))
                tx.location?.let { point ->
                    put("location", buildJsonObject {
                        put("latitude", point.latitude)
                        put("longitude", point.longitude)
                    })
                }
                tx.categoryId?.let { put("categoryId", it) }
            }
            val raw = postJson("/api/v1/transactions", body)
            runCatching { createdId(raw) }.getOrNull()
        }

    /**
     * Deletes the transaction [id] with DELETE /api/v1/transactions/{id}. MoneyMatter moves it to its Trash, where it
     * can still be restored, and removes it for good later. Throws when the id is not one MoneyMatter would return.
     */
    suspend fun deleteTransaction(id: String) {
        require(id.matches(Regex("[A-Za-z0-9_-]+"))) { "Not a MoneyMatter transaction id: $id" }
        send(baseRequest("$baseUrl/api/v1/transactions/$id").delete())
    }

    /** POSTs [body] to [path] with the session and returns the response text. */
    private suspend fun postJson(path: String, body: JsonObject): String =
        send(baseRequest("$baseUrl$path").post(body.toJsonBody()))

    private suspend fun <T> getList(path: String, map: (JsonObject) -> T?): List<T> = withContext(Dispatchers.IO) {
        val raw = send(baseRequest("$baseUrl$path").get())
        val root = LenientJson.parseToJsonElement(raw)
        findArray(root)?.mapNotNull { (it as? JsonObject)?.let(map) }.orEmpty()
    }

    private fun findArray(element: JsonElement): JsonArray? {
        if (element is JsonArray) return element
        if (element is JsonObject) {
            for (key in listOf("response", "data", "items", "results")) {
                element[key]?.let { findArray(it) }?.let { return it }
            }
        }
        return null
    }

    private fun JsonObject.unwrap(): JsonObject = (this["response"] as? JsonObject) ?: this

    /**
     * The id of the transaction that was just created. MoneyMatter answers with the new transaction as the first item of
     * an array under `response` (a transfer adds its other leg after it). An object under `response` is read the same way.
     */
    private fun createdId(raw: String): String? {
        val root = LenientJson.parseToJsonElement(raw).jsonObject
        val response = root["response"]
        val first = (response as? JsonArray)?.firstOrNull() as? JsonObject ?: response as? JsonObject
        return (first ?: root).str("id")
    }

    private fun baseRequest(url: String): Request.Builder = Request.Builder()
        .url(url)
        .header("Origin", baseUrl)
        .header("Accept", "application/json")

    /** Runs a request; on 401 signs in again once and retries. Throws on any other refusal. */
    private suspend fun send(builder: Request.Builder): String = sendResult(builder).orThrow("MoneyMatter")

    /** Like [send], but returns the response whatever its status, so a caller can treat one status as normal. */
    private suspend fun sendResult(builder: Request.Builder): HttpResult = withContext(Dispatchers.IO) {
        val hasSession = synchronized(cookies) { cookies.isNotEmpty() }
        if (!hasSession) signIn()
        val request = builder.build()
        val first = http.call(request)
        if (first.code != 401) return@withContext first
        signIn()
        http.call(request)
    }

    companion object {
        /** Tag put on every transaction this app creates, so they can be told apart in MoneyMatter. */
        const val AUTO_IMPORT_TAG = "Auto-imported"
        /** The `status` MoneyMatter gives an account that has been archived. */
        private const val STATUS_ARCHIVED = "archived"
        /** `accountCategory` values of vehicles and assets. MoneyMatter rejects income and expenses on them (v0.35.0). */
        private val VALUE_ONLY_CATEGORIES = setOf("vehicle", "asset")
        private const val AUTO_IMPORT_TAG_COLOR = "#6B7280"

        /** MoneyMatter refuses longer notes. */
        const val MAX_NOTE_LENGTH = 1000
    }
}
