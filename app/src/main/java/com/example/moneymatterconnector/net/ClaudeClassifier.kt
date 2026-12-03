package com.example.moneymatterconnector.net

import com.example.moneymatterconnector.data.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject

/**
 * Returns the first complete {...} object in [text], skipping braces that appear inside JSON strings
 * (for example a regex such as \d{4}). Returns null when there is no complete object.
 */
internal fun extractJsonObject(text: String): String? {
    val start = text.indexOf('{')
    if (start < 0) return null
    var depth = 0
    var inString = false
    var escaped = false
    for (i in start until text.length) {
        val ch = text[i]
        if (inString) {
            when {
                escaped -> escaped = false
                ch == '\\' -> escaped = true
                ch == '"' -> inString = false
            }
        } else {
            when (ch) {
                '"' -> inString = true
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return text.substring(start, i + 1)
                }
            }
        }
    }
    return null
}

/** Asks Claude whether a notification is a money movement and, if so, how to read it and which category fits. */
class ClaudeClassifier(
    private val http: OkHttpClient,
    private val apiKey: String,
    private val model: String,
    private val systemPrompt: String,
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
            put("max_tokens", 1500)
            put("system", systemPrompt)
            putJsonArray("messages") {
                addJsonObject {
                    put("role", "user")
                    put("content", user)
                }
            }
        }

        val request = Request.Builder()
            .url("https://api.anthropic.com/v1/messages")
            .header("x-api-key", apiKey)
            .header("anthropic-version", "2023-06-01")
            .post(body.toJsonBody())
            .build()

        val root = LenientJson.parseToJsonElement(http.call(request).orThrow("Claude")).jsonObject
        val text = root["content"]!!.jsonArray
            .first { it.jsonObject["type"]?.jsonPrimitive?.content == "text" }
            .jsonObject["text"]!!.jsonPrimitive.content
        val json = extractJsonObject(text)
            ?: error("Claude did not return JSON. Reply started with: ${text.take(300)}")
        LenientJson.decodeFromString(Classification.serializer(), json)
    }
}

/** Builds a classifier from the current settings, so a changed key, model or prompt applies to the next call. */
class ClaudeClassifierFactory @Inject constructor(
    private val http: OkHttpClient,
    private val settings: Settings,
) {
    fun create(): ClaudeClassifier = ClaudeClassifier(
        http,
        settings.claudeKey,
        settings.claudeModel,
        ClaudePrompts.compose(settings.claudeSystemPrompt, settings.claudeRegexPrompt),
    )
}
