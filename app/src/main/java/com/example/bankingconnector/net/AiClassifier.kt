package com.example.bankingconnector.net

import com.example.bankingconnector.data.Settings
import com.example.bankingconnector.data.ClaudePurpose
import com.example.bankingconnector.data.ClaudeUsage
import com.example.bankingconnector.data.ClaudeUsageDao
import kotlinx.coroutines.CancellationException
import okhttp3.OkHttpClient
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

/** Asks the chosen AI service whether a notification is a money movement and, if so, how to read it and which category fits. */
class AiClassifier(
    private val chat: AiChat,
    private val model: String,
    private val systemPrompt: String,
    /** Called once for each call the service answered with token counts, with the tokens it used. */
    private val recordUsage: suspend (ClaudeUsage) -> Unit = {},
) {
    suspend fun classify(
        appLabel: String,
        title: String,
        text: String,
        categories: List<Category>,
        purpose: ClaudePurpose,
        hints: String = "",
    ): Classification {
        val categoryLines = categories.joinToString("\n") { "${it.id}: ${it.name}" }
        val hintText = if (hints.isBlank()) "" else "\n\nUser instructions for this kind of notification (follow them): $hints"
        val user = "App: $appLabel\nTitle: $title\nText: $text$hintText"
        // The category list is the same for every notification of this destination, so it is sent as cached context.
        val categoriesContext = "Categories (use only these ids, or null):\n$categoryLines"

        val reply = chat.complete(systemPrompt, user, MAX_REPLY_TOKENS, cachedContext = categoriesContext)
        // Counted as soon as the service answers, even if its reply is then unusable: those tokens were still spent.
        val input = reply.inputTokens
        val output = reply.outputTokens
        if (input != null && output != null) {
            recordUsage(
                ClaudeUsage(
                    at = System.currentTimeMillis(),
                    purpose = purpose,
                    model = model,
                    inputTokens = input,
                    outputTokens = output,
                ),
            )
        }
        val json = extractJsonObject(reply.text)
            ?: error("The AI service did not return JSON. Reply started with: ${reply.text.take(300)}")
        return LenientJson.decodeFromString(Classification.serializer(), json)
    }

    private companion object {
        const val MAX_REPLY_TOKENS = 1500
    }
}

/** Builds a classifier from the current settings, so a changed provider, key, model or prompt applies to the next call. */
class AiClassifierFactory @Inject constructor(
    private val http: OkHttpClient,
    private val settings: Settings,
    private val usage: ClaudeUsageDao,
) {
    fun create(): AiClassifier {
        val (chat, model) = chatFromSettings()
        return AiClassifier(
            chat,
            model,
            ClaudePrompts.compose(settings.claudeSystemPrompt, settings.claudeRegexPrompt),
            recordUsage = { row ->
                // Counting is best effort: a failed write must not throw away the answer the service has already given.
                try {
                    usage.insert(row)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Dropped. The Settings counts will be short by this call.
                }
            },
        )
    }

    /** The chat service the settings choose, and the model name it is called with. */
    private fun chatFromSettings(): Pair<AiChat, String> = when (AiProvider.fromStored(settings.aiProvider)) {
        AiProvider.CLAUDE -> AnthropicChat(http, settings.claudeKey, settings.claudeModel) to settings.claudeModel
        AiProvider.OPENAI -> OpenAiCompatibleChat(http, OPENAI_BASE_URL, settings.openAiKey, settings.openAiModel) to
            settings.openAiModel
        AiProvider.CUSTOM -> OpenAiCompatibleChat(http, settings.customUrl, settings.customKey, settings.customModel) to
            settings.customModel
    }

    companion object {
        const val OPENAI_BASE_URL = "https://api.openai.com/v1"
    }
}
