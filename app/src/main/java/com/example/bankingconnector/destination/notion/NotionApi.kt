package com.example.bankingconnector.destination.notion

import com.example.bankingconnector.net.HttpResult
import com.example.bankingconnector.net.HttpStatusException
import com.example.bankingconnector.net.LenientJson
import com.example.bankingconnector.net.orThrow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/** A data source of the integration: a database as Notion now names it, with the id the API uses. */
data class NotionDataSource(val id: String, val title: String)

/** One property of a data source. [options] are the names of a select or status property's options. */
data class NotionProperty(val id: String, val name: String, val type: String, val options: List<String>)

/**
 * Spaces requests so that the average stays under [intervalMs]. Notion allows about 3 requests a second on the
 * standard plan. One instance is shared by every Notion call in the process, because a destination is built again on
 * each send.
 */
class RequestPacer(private val intervalMs: Long) {
    private val mutex = Mutex()
    private var nextStart = 0L

    suspend fun await() = mutex.withLock {
        val now = System.currentTimeMillis()
        val start = maxOf(now, nextStart)
        if (start > now) delay(start - now)
        nextStart = start + intervalMs
    }
}

/**
 * The Notion HTTP calls, with an integration token sent as a Bearer header and the pinned `Notion-Version`. A 429 or
 * 529 is retried after the `Retry-After` wait, up to [MAX_ATTEMPTS] times. See docs/destinations/notion.md.
 */
class NotionApi(
    private val token: String,
    private val pacer: RequestPacer = SHARED_PACER,
    private val baseUrl: HttpUrl = BASE_URL,
    private val http: OkHttpClient = CLIENT,
) {
    /** The bot the token belongs to. Proves the token and costs one cheap call. */
    suspend fun me(): JsonObject = call(listOf("users", "me"))

    /** The data sources the integration can see, for the database picker. Reads up to [MAX_PAGES] pages of 100. */
    suspend fun dataSources(): List<NotionDataSource> {
        val found = mutableListOf<NotionDataSource>()
        var cursor: String? = null
        for (page in 1..MAX_PAGES) {
            val body = buildJsonObject {
                put("filter", buildJsonObject {
                    put("property", "object")
                    put("value", "data_source")
                })
                put("page_size", 100)
                cursor?.let { put("start_cursor", it) }
            }
            val root = call(listOf("search"), body)
            root.objects("results").forEach { result ->
                val id = result.text("id") ?: return@forEach
                found += NotionDataSource(id, result.plainTitle().ifBlank { id })
            }
            cursor = root.text("next_cursor")
            if (!root.bool("has_more") || cursor == null) break
        }
        return found
    }

    /** The properties of one data source, with the options of its select and status properties. */
    suspend fun properties(dataSourceId: String): List<NotionProperty> {
        val root = call(listOf("data_sources", dataSourceId))
        val properties = root["properties"] as? JsonObject ?: return emptyList()
        return properties.mapNotNull { (key, value) ->
            val property = value as? JsonObject ?: return@mapNotNull null
            val type = property.text("type") ?: return@mapNotNull null
            NotionProperty(
                id = property.text("id") ?: return@mapNotNull null,
                name = property.text("name") ?: key,
                type = type,
                options = (property[type] as? JsonObject)?.objects("options")?.mapNotNull { it.text("name") }.orEmpty(),
            )
        }
    }

    /** The id of the first page whose [property] text equals [value], archived pages included, or null. */
    suspend fun findPage(dataSourceId: String, property: String, value: String): String? {
        val body = buildJsonObject {
            put("filter", buildJsonObject {
                put("property", property)
                put("rich_text", buildJsonObject { put("equals", value) })
            })
            put("page_size", 1)
            put("archive_status", "all")
        }
        return call(listOf("data_sources", dataSourceId, "query"), body).objects("results").firstOrNull()?.text("id")
    }

    /** Creates one page in the data source. Returns the new page id. */
    suspend fun createPage(dataSourceId: String, properties: JsonObject): String? {
        val body = buildJsonObject {
            put("parent", buildJsonObject { put("data_source_id", dataSourceId) })
            put("properties", properties)
        }
        return call(listOf("pages"), body).text("id")
    }

    /** One call with the given path segments. A body makes it a POST, otherwise a GET. */
    /** Archives a page, which is how Notion removes one from a database. It can be restored in Notion. */
    suspend fun archivePage(pageId: String) {
        exchange {
            Request.Builder()
                .url(baseUrl.newBuilder().addPathSegment("pages").addPathSegment(pageId).build())
                .header("Accept", "application/json")
                .header("Authorization", "Bearer $token")
                .header("Notion-Version", NOTION_VERSION)
                .patch(JsonObject(mapOf("archived" to JsonPrimitive(true))).toString().toRequestBody(JSON_TYPE))
        }
    }

    private suspend fun call(segments: List<String>, body: JsonObject? = null): JsonObject {
        val url = segments.fold(baseUrl.newBuilder()) { builder, segment -> builder.addPathSegment(segment) }.build()
        val text = exchange {
            Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("Authorization", "Bearer $token")
                .header("Notion-Version", NOTION_VERSION)
                .method(if (body == null) "GET" else "POST", body?.toString()?.toRequestBody(JSON_TYPE))
        }
        return LenientJson.parseToJsonElement(text) as? JsonObject ?: JsonObject(emptyMap())
    }

    /** Sends the request, waiting for the server's Retry-After when it is rate limited. Returns the body on success. */
    private suspend fun exchange(request: () -> Request.Builder): String {
        for (attempt in 1..MAX_ATTEMPTS) {
            pacer.await()
            val reply = withContext(Dispatchers.IO) {
                http.newCall(request().build()).execute().use { response ->
                    Reply(response.code, response.header("Retry-After"), response.body?.string().orEmpty())
                }
            }
            val rateLimited = reply.code == HTTP_TOO_MANY_REQUESTS || reply.code == HTTP_OVERLOADED
            if (!rateLimited || attempt == MAX_ATTEMPTS) {
                return HttpResult(reply.code, reply.body).orThrow("Notion")
            }
            delay(retryWaitMs(reply.retryAfter))
        }
        throw HttpStatusException("Notion: no attempt was made")
    }

    private class Reply(val code: Int, val retryAfter: String?, val body: String)

    companion object {
        /** The API root. Redirects are not followed, so the token never goes to an address the user did not enter. */
        val BASE_URL: HttpUrl = "https://api.notion.com/v1/".toHttpUrl()

        /** The version the request and response shapes in docs/destinations/notion.md were read from. */
        const val NOTION_VERSION = "2026-12-01"

        /** About 3 requests a second on the standard plan, so 350 ms between requests keeps the average under it. */
        const val MIN_INTERVAL_MS = 350L

        val SHARED_PACER = RequestPacer(MIN_INTERVAL_MS)

        const val MAX_ATTEMPTS = 4
        const val MAX_PAGES = 5
        private const val HTTP_TOO_MANY_REQUESTS = 429
        private const val HTTP_OVERLOADED = 529

        /** Never wait longer than this for one Retry-After, so a bad header cannot stall a send for minutes. */
        private const val MAX_RETRY_WAIT_SECONDS = 30L

        private val JSON_TYPE = "application/json".toMediaType()

        private val CLIENT: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .followRedirects(false)
                .followSslRedirects(false)
                .build()
        }

        /** The wait before a retry: the Retry-After seconds, or one second when the header is missing or unreadable. */
        internal fun retryWaitMs(retryAfter: String?): Long {
            val seconds = retryAfter?.trim()?.toLongOrNull() ?: 1L
            return seconds.coerceIn(0L, MAX_RETRY_WAIT_SECONDS) * 1000L
        }
    }
}

private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

private fun JsonObject.bool(key: String): Boolean = (this[key] as? JsonPrimitive)?.booleanOrNull == true

private fun JsonObject.objects(key: String): List<JsonObject> =
    (this[key] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()

/** A data source's title: the plain text of its rich text array. */
private fun JsonObject.plainTitle(): String =
    (this["title"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.text("plain_text") }.joinToString("")
