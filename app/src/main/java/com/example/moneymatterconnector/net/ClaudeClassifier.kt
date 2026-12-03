package com.example.moneymatterconnector.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.addJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/** Asks Claude whether a notification is a money movement and, if so, how to read it and which category fits. */
class ClaudeClassifier(
    private val http: OkHttpClient,
    private val apiKey: String,
    private val model: String,
) {
    suspend fun classify(
        appLabel: String,
        title: String,
        text: String,
        categories: List<Category>,
        hints: String = "",
    ): Classification = withContext(Dispatchers.IO) {
        val categoryLines = categories.joinToString("\n") { "${it.id}: ${it.name}" }
        val hintText = if (hints.isBlank()) "" else "\n\nUser instructions for this kind of notification (follow them): $hints"
        val user = "App: $appLabel\nTitle: $title\nText: $text\n\nCategories (use only these ids, or null):\n$categoryLines$hintText"

        val body = buildJsonObject {
            put("model", model)
            put("max_tokens", 800)
            put("system", SYSTEM_PROMPT)
            putJsonArray("messages") {
                addJsonObject {
                    put("role", "user")
                    put("content", user)
                }
            }
        }.toString()

        val request = Request.Builder()
            .url("https://api.anthropic.com/v1/messages")
            .header("x-api-key", apiKey)
            .header("anthropic-version", "2023-06-01")
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()

        http.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IOException("Claude HTTP ${response.code}: ${raw.take(200)}")
            val root = Json.parseToJsonElement(raw).jsonObject
            val text = root["content"]!!.jsonArray
                .first { it.jsonObject["type"]?.jsonPrimitive?.content == "text" }
                .jsonObject["text"]!!.jsonPrimitive.content
            val json = text.substring(text.indexOf('{'), text.lastIndexOf('}') + 1)
            LENIENT_JSON.decodeFromString(Classification.serializer(), json)
        }
    }

    companion object {
        private val LENIENT_JSON = Json { ignoreUnknownKeys = true }

        private val SYSTEM_PROMPT = """
            You read one phone notification from a bank, payment or wallet app and decide whether it records money
            spent (EXPENSE) or money received (INCOME). Reply with JSON only, no prose, with these keys:
            isTransaction (boolean), type ("EXPENSE", "INCOME" or null), amount (decimal string with a dot, e.g. "44.00"),
            currency (ISO 4217 code), merchant (string or null), cardLast4 (4 digits or null),
            categoryId (one id from the list given by the user, or null), reason (short),
            regex (a Java regex that matches notifications of this same kind; use named groups: amount is required,
            currency, merchant and card are optional; generalise the values so it matches future notifications,
            do not hard-code this notification's amount or merchant).
            If the notification is not a money movement (one-time codes, login alerts, promotions, etc.), set
            isTransaction to false and still give a regex that matches this kind of notification.
        """.trimIndent()
    }
}
