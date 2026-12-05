package com.example.bankingconnector.net

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class AiChatTest {

    private lateinit var server: MockWebServer

    @Before
    fun start() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun stop() {
        server.shutdown()
    }

    private val answer = """{"choices":[{"message":{"role":"assistant","content":"hello"}}],""" +
        """"usage":{"prompt_tokens":12,"completion_tokens":3}}"""

    @Test
    fun openAiCompatibleSendsTheKeyAndParsesTheReplyAndCounts() = runBlocking {
        server.enqueue(MockResponse().setBody(answer))
        val chat = OpenAiCompatibleChat(OkHttpClient(), server.url("/v1").toString(), "openai-key", "gpt-test")

        val reply = chat.complete(system = "be brief", user = "classify this", maxTokens = 100)

        assertEquals("hello", reply.text)
        assertEquals(12, reply.inputTokens)
        assertEquals(3, reply.outputTokens)
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/v1/chat/completions", request.path)
        assertEquals("Bearer openai-key", request.getHeader("Authorization"))
        val body = LenientJson.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals("gpt-test", body["model"]!!.jsonPrimitive.content)
        val messages = body["messages"]!!.jsonArray
        assertEquals("system", messages[0].jsonObject["role"]!!.jsonPrimitive.content)
        assertEquals("be brief", messages[0].jsonObject["content"]!!.jsonPrimitive.content)
        assertEquals("user", messages[1].jsonObject["role"]!!.jsonPrimitive.content)
    }

    @Test
    fun openAiCompatibleSendsNoAuthorizationWithoutAKey() = runBlocking {
        server.enqueue(MockResponse().setBody(answer))
        val chat = OpenAiCompatibleChat(OkHttpClient(), server.url("/v1/").toString(), null, "local-model")

        chat.complete(system = "s", user = "u", maxTokens = 10)

        val request = server.takeRequest()
        assertNull(request.getHeader("Authorization"))
        assertEquals("/v1/chat/completions", request.path)
    }

    @Test
    fun replyWithoutUsageGivesNoCounts() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"content":"hi"}}]}"""))
        val chat = OpenAiCompatibleChat(OkHttpClient(), server.url("/v1").toString(), null, "local-model")

        val reply = chat.complete(system = "s", user = "u", maxTokens = 10)

        assertEquals("hi", reply.text)
        assertNull(reply.inputTokens)
        assertNull(reply.outputTokens)
    }

    @Test
    fun anthropicReadsTheTextBlockAndItsCounts() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"content":[{"type":"text","text":"hi"}],"usage":{"input_tokens":7,"output_tokens":2}}""",
            ),
        )
        val chat = AnthropicChat(OkHttpClient(), "anthropic-key", "claude-test", server.url("/v1/messages").toString())

        val reply = chat.complete(system = "s", user = "u", maxTokens = 10)

        assertEquals("hi", reply.text)
        assertEquals(7, reply.inputTokens)
        assertEquals(2, reply.outputTokens)
        val request = server.takeRequest()
        assertEquals("anthropic-key", request.getHeader("x-api-key"))
        assertEquals("2023-06-01", request.getHeader("anthropic-version"))
    }
}
