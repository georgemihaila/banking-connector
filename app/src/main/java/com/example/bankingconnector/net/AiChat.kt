package com.example.bankingconnector.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.OkHttpClient
import okhttp3.Request

/** Which service answers the notifications that no rule matches. */
enum class AiProvider(val label: String) {
    CLAUDE("Claude (Anthropic)"),
    OPENAI("OpenAI"),
    CUSTOM("Custom (OpenAI-compatible)");

    companion object {
        /** The provider saved under [stored]; Claude when the saved name is missing or unknown. */
        fun fromStored(stored: String?): AiProvider = entries.firstOrNull { it.name == stored } ?: CLAUDE
    }
}

/**
 * The reply to one chat request: its text, and the tokens the service counted for it. The counts are null when the
 * service did not report them.
 */
data class AiReply(val text: String, val inputTokens: Int?, val outputTokens: Int?)

/** One request to a chat model: a system message and a user message in, the reply out. */
interface AiChat {
    /**
     * One request. [cachedContext] is text that stays the same from call to call, such as the category list. It is
     * sent after [system] and cached with it, so only [user] is new on each call.
     */
    suspend fun complete(system: String, user: String, maxTokens: Int, cachedContext: String = ""): AiReply
}

/** Anthropic's Messages API. */
class AnthropicChat(
    private val http: OkHttpClient,
    private val apiKey: String,
    private val model: String,
    private val endpoint: String = "https://api.anthropic.com/v1/messages",
) : AiChat {
    override suspend fun complete(system: String, user: String, maxTokens: Int, cachedContext: String): AiReply =
        withContext(Dispatchers.IO) {
        val parts = listOfNotNull(system, cachedContext.takeIf { it.isNotBlank() })
        val body = buildJsonObject {
            put("model", model)
            put("max_tokens", maxTokens)
            // The system prompt and the cached context are the same on every call. The breakpoint on the last block
            // caches everything before it. Anthropic caches only prefixes above its minimum length; a shorter prefix is
            // processed normally, with no error.
            put("system", buildJsonArray {
                parts.forEachIndexed { i, part ->
                    addJsonObject {
                        put("type", "text")
                        put("text", part)
                        if (i == parts.lastIndex) putJsonObject("cache_control") { put("type", "ephemeral") }
                    }
                }
            })
            putJsonArray("messages") {
                addJsonObject {
                    put("role", "user")
                    put("content", user)
                }
            }
        }
        val request = Request.Builder()
            .url(endpoint)
            .header("x-api-key", apiKey)
            .header("anthropic-version", "2023-06-01")
            .post(body.toJsonBody())
            .build()
        val root = LenientJson.parseToJsonElement(http.call(request).orThrow("Claude")).jsonObject
        val text = root["content"]!!.jsonArray
            .first { it.jsonObject["type"]?.jsonPrimitive?.contentOrNull == "text" }
            .jsonObject["text"]!!.jsonPrimitive.content
        val usage = root["usage"]?.jsonObject
        // input_tokens leaves out the cached parts, so the three input counts are added to give the whole input.
        val input = usage?.let {
            listOf("input_tokens", "cache_creation_input_tokens", "cache_read_input_tokens")
                .sumOf { key -> it.intOrNull(key) ?: 0 }
        }
        AiReply(text, input, usage?.intOrNull("output_tokens"))
    }
}

/**
 * Any service that speaks OpenAI's chat completions API: OpenAI itself, or a server such as a local model runner.
 * [baseUrl] is the address up to the version, such as https://api.openai.com/v1. The key is optional, for servers
 * that do not check one.
 */
class OpenAiCompatibleChat(
    private val http: OkHttpClient,
    private val baseUrl: String,
    private val apiKey: String?,
    private val model: String,
) : AiChat {
    override suspend fun complete(system: String, user: String, maxTokens: Int, cachedContext: String): AiReply =
        withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("model", model)
            put("max_tokens", maxTokens)
            putJsonArray("messages") {
                addJsonObject {
                    put("role", "system")
                    put("content", listOf(system, cachedContext).filter { it.isNotBlank() }.joinToString("\n\n"))
                }
                addJsonObject {
                    put("role", "user")
                    put("content", user)
                }
            }
        }
        val builder = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/chat/completions")
            .post(body.toJsonBody())
        if (!apiKey.isNullOrBlank()) builder.header("Authorization", "Bearer $apiKey")
        val root = LenientJson.parseToJsonElement(http.call(builder.build()).orThrow("AI service")).jsonObject
        val text = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
            ?.get("message")?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull
            ?: error("The AI service sent no reply text")
        val usage = root["usage"]?.jsonObject
        AiReply(text, usage?.intOrNull("prompt_tokens"), usage?.intOrNull("completion_tokens"))
    }
}

private fun JsonObject.intOrNull(key: String): Int? = this[key]?.jsonPrimitive?.intOrNull
