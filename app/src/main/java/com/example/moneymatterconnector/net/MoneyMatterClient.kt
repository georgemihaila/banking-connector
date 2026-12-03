package com.example.moneymatterconnector.net

import com.example.moneymatterconnector.data.TransactionRecord
import com.example.moneymatterconnector.data.TxType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.math.BigDecimal
import java.time.Instant
import java.util.concurrent.TimeUnit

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

    private val json = Json { ignoreUnknownKeys = true }
    private val jsonType = "application/json".toMediaType()

    suspend fun signIn() = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("email", email)
            put("password", password)
        }.toString()
        val request = baseRequest("$baseUrl/api/v1/auth/sign-in/email")
            .post(body.toRequestBody(jsonType))
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Sign-in failed: HTTP ${response.code}")
        }
    }

    suspend fun accounts(): List<Account> = getList("/api/v1/accounts") { obj ->
        val id = obj["id"]?.jsonPrimitive?.content ?: return@getList null
        Account(id, obj["name"]?.jsonPrimitive?.content ?: id)
    }

    suspend fun categories(): List<Category> = getList("/api/v1/categories") { obj ->
        val id = obj["id"]?.jsonPrimitive?.content ?: return@getList null
        Category(
            id = id,
            name = obj["name"]?.jsonPrimitive?.content ?: id,
            parentId = (obj["parentId"] as? JsonPrimitive)?.contentOrNull,
        )
    }

    /** Returns the id of the "Auto-imported" tag, creating the tag on the server if it does not exist yet. */
    suspend fun ensureAutoImportTag(): String {
        val existing = getList("/api/v1/tags") { obj ->
            val id = obj["id"]?.jsonPrimitive?.content ?: return@getList null
            id to (obj["name"]?.jsonPrimitive?.content ?: "")
        }.firstOrNull { it.second.trim().equals(AUTO_IMPORT_TAG, ignoreCase = true) }?.first
        if (existing != null) return existing

        val body = buildJsonObject {
            put("name", AUTO_IMPORT_TAG)
            put("color", AUTO_IMPORT_TAG_COLOR)
        }.toString()
        val raw = send(baseRequest("$baseUrl/api/v1/tags").post(body.toRequestBody(jsonType)))
        val root = json.parseToJsonElement(raw).jsonObject
        val created = (root["response"] as? JsonObject) ?: (root["data"] as? JsonObject) ?: root
        return created["id"]?.jsonPrimitive?.content ?: error("MoneyMatter did not return an id for the new tag")
    }

    /** Creates one transaction. Returns the server id when the response contains one. */
    suspend fun createTransaction(
        tx: TransactionRecord,
        accountId: String,
        categoryId: String?,
        tagId: String,
        note: String?,
        location: Pair<Double, Double>?,
    ): String =
        withContext(Dispatchers.IO) {
            val body = buildJsonObject {
                put("accountId", accountId)
                put("amount", BigDecimal(tx.amountMinor).movePointLeft(2))
                put("currency", tx.currency)
                put("transactionType", if (tx.type == TxType.INCOME) "income" else "expense")
                put("time", Instant.ofEpochMilli(tx.occurredAt).toString())
                note?.let { put("note", it) }
                // Required by the server. Transfers are sent as two plain legs, so each one is "not_transfer".
                put("transferNature", "not_transfer")
                put("tagIds", JsonArray(listOf(JsonPrimitive(tagId))))
                location?.let { (latitude, longitude) ->
                    put("location", buildJsonObject {
                        put("latitude", latitude)
                        put("longitude", longitude)
                    })
                }
                categoryId?.let { put("categoryId", it) }
            }
            val raw = send(
                baseRequest("$baseUrl/api/v1/transactions").post(body.toString().toRequestBody(jsonType))
            )
            runCatching { json.parseToJsonElement(raw).jsonObject.unwrap()["id"]?.jsonPrimitive?.content }
                .getOrNull() ?: "ok"
        }

    /** Signs in and reads the lists. Used by the Test connection button. */
    suspend fun testConnection(): Pair<Int, Int> {
        signIn()
        return accounts().size to categories().size
    }

    private suspend fun <T> getList(path: String, map: (JsonObject) -> T?): List<T> = withContext(Dispatchers.IO) {
        val raw = send(baseRequest("$baseUrl$path").get())
        val root = json.parseToJsonElement(raw)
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

    private fun baseRequest(url: String): Request.Builder = Request.Builder()
        .url(url)
        .header("Origin", baseUrl)
        .header("Accept", "application/json")

    /** Runs a request; on 401 signs in again once and retries. */
    private suspend fun send(builder: Request.Builder): String = withContext(Dispatchers.IO) {
        val hasSession = synchronized(cookies) { cookies.isNotEmpty() }
        if (!hasSession) signIn()
        val request = builder.build()
        val first = http.newCall(request).execute().use { it.code to it.body?.string().orEmpty() }
        if (first.first != 401) return@withContext checked(first)
        signIn()
        val retry = http.newCall(request).execute().use { it.code to it.body?.string().orEmpty() }
        checked(retry)
    }

    private fun checked(result: Pair<Int, String>): String {
        if (result.first !in 200..299) throw IOException("MoneyMatter HTTP ${result.first}: ${result.second.take(200)}")
        return result.second
    }

    companion object {
        /** Tag put on every transaction this app creates, so they can be told apart in MoneyMatter. */
        const val AUTO_IMPORT_TAG = "Auto-imported"
        private const val AUTO_IMPORT_TAG_COLOR = "#6B7280"
    }
}
