package com.example.bankingconnector.net

import com.example.bankingconnector.data.ClaudePurpose
import com.example.bankingconnector.data.ClaudeUsage
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class AiClassifierUsageTest {

    private lateinit var server: MockWebServer
    private val recorded = mutableListOf<ClaudeUsage>()

    @Before
    fun start() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun stop() {
        server.shutdown()
    }

    private fun classifier() = AiClassifier(
        chat = AnthropicChat(
            http = OkHttpClient(),
            apiKey = "test-key",
            model = "claude-sonnet-5-5",
            endpoint = server.url("/v1/messages").toString(),
        ),
        model = "claude-sonnet-5-5",
        systemPrompt = "system",
        recordUsage = { recorded += it },
    )

    private fun reply(usageJson: String?): String {
        val usage = usageJson?.let { ",\"usage\":$it" }.orEmpty()
        return """{"content":[{"type":"text","text":"{\"isTransaction\":false}"}]$usage}"""
    }

    @Test
    fun recordsTokensFromAnsweredCall() = runBlocking {
        server.enqueue(MockResponse().setBody(reply("""{"input_tokens":120,"output_tokens":30}""")))

        val result = classifier().classify("App", "Title", "Text", emptyList(), purpose = ClaudePurpose.CLASSIFY)

        assertEquals(false, result.isTransaction)
        assertEquals(1, recorded.size)
        val row = recorded.single()
        assertEquals(ClaudePurpose.CLASSIFY, row.purpose)
        assertEquals("claude-sonnet-5-5", row.model)
        assertEquals(120, row.inputTokens)
        assertEquals(30, row.outputTokens)
    }

    @Test
    fun drafterCallsAreTaggedAsDraft() = runBlocking {
        server.enqueue(MockResponse().setBody(reply("""{"input_tokens":5,"output_tokens":6}""")))

        classifier().classify("App", "Title", "Text", emptyList(), purpose = ClaudePurpose.DRAFT)

        assertEquals(ClaudePurpose.DRAFT, recorded.single().purpose)
    }

    @Test
    fun replyWithoutUsageRecordsNothing() = runBlocking {
        server.enqueue(MockResponse().setBody(reply(null)))

        classifier().classify("App", "Title", "Text", emptyList(), purpose = ClaudePurpose.CLASSIFY)

        assertTrue(recorded.isEmpty())
    }

    @Test
    fun failedCallRecordsNothing() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(500).setBody("""{"error":"overloaded"}"""))

        try {
            classifier().classify("App", "Title", "Text", emptyList(), purpose = ClaudePurpose.CLASSIFY)
            fail("expected the failed call to throw")
        } catch (expected: java.io.IOException) {
            // The call did not succeed, so there is nothing to count.
        }
        assertTrue(recorded.isEmpty())
    }

    @Test
    fun openAiCompatibleCallsAreRecordedWithTheirTokenCounts() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"choices":[{"message":{"role":"assistant","content":"{\"isTransaction\":false}"}}],""" +
                    """"usage":{"prompt_tokens":210,"completion_tokens":44}}""",
            ),
        )
        val classifier = AiClassifier(
            chat = OpenAiCompatibleChat(OkHttpClient(), server.url("/v1").toString(), "openai-key", "gpt-test"),
            model = "gpt-test",
            systemPrompt = "system",
            recordUsage = { recorded += it },
        )

        val result = classifier.classify("App", "Title", "Text", emptyList(), purpose = ClaudePurpose.CLASSIFY)

        assertEquals(false, result.isTransaction)
        val row = recorded.single()
        assertEquals("gpt-test", row.model)
        assertEquals(210, row.inputTokens)
        assertEquals(44, row.outputTokens)
    }
}
