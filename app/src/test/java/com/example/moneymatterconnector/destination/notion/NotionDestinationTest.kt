package com.example.moneymatterconnector.destination.notion

import com.example.moneymatterconnector.data.TxType
import com.example.moneymatterconnector.destination.OutgoingTransaction
import com.example.moneymatterconnector.net.HttpStatusException
import com.example.moneymatterconnector.net.LenientJson
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class NotionDestinationTest {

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

    private fun destination(config: NotionConfig = config()) = NotionDestination(
        NotionApi("ntn_test", RequestPacer(0), server.url("/v1/")),
        config,
    )

    private fun config(
        accountId: String? = ACCOUNT_PROP,
        categoryId: String? = CATEGORY_PROP,
        titleId: String = TITLE_PROP,
    ) = NotionConfig(
        dataSourceId = DATA_SOURCE,
        titlePropertyId = titleId,
        amountPropertyId = AMOUNT_PROP,
        datePropertyId = DATE_PROP,
        referencePropertyId = REFERENCE_PROP,
        categoryPropertyId = categoryId,
        accountPropertyId = accountId,
        localAccounts = listOf("Cash"),
        localCategories = listOf("Food", "Fun"),
    )

    private fun transaction(
        id: Long = 42,
        type: TxType = TxType.EXPENSE,
        amountMinor: Long = 1250,
        merchant: String? = "Shop",
        accountId: String? = "Checking",
        categoryId: String? = "Food",
    ) = OutgoingTransaction(
        id = id,
        installId = "install001",
        type = type,
        amountMinor = amountMinor,
        currency = "RON",
        merchant = merchant,
        cardLast4 = "1234",
        occurredAt = OCCURRED_AT,
        accountId = accountId,
        categoryId = categoryId,
        note = "Card payment at Shop",
        location = null,
    )

    private fun respond(code: Int, body: String, retryAfter: String? = null) {
        val response = MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body)
        if (retryAfter != null) response.setHeader("Retry-After", retryAfter)
        server.enqueue(response)
    }

    private fun queryEmpty() = respond(200, """{"object":"list","type":"page_or_data_source","results":[],"has_more":false,"next_cursor":null}""")

    private fun bodyOf(request: okhttp3.mockwebserver.RecordedRequest): JsonObject =
        LenientJson.parseToJsonElement(request.body.readUtf8()).jsonObject

    @Test
    fun connectReturnsTheOptionsOfTheSelectAndStatusProperties() = runTest {
        respond(200, SCHEMA)

        val catalog = destination().connect()

        assertEquals(listOf("Checking"), catalog.accounts.map { it.id })
        assertEquals(listOf("Food", "Rent"), catalog.categories.map { it.id })
        val request = server.takeRequest()
        assertEquals("/v1/data_sources/$DATA_SOURCE", request.path)
        assertEquals("Bearer ntn_test", request.getHeader("Authorization"))
        assertEquals("2026-12-01", request.getHeader("Notion-Version"))
    }

    @Test
    fun connectUsesTheLocalListsWhenNoAccountOrCategoryPropertyIsMapped() = runTest {
        respond(200, SCHEMA)

        val catalog = destination(config(accountId = null, categoryId = null)).connect()

        assertEquals(listOf("Cash"), catalog.accounts.map { it.id })
        assertEquals(listOf("Food", "Fun"), catalog.categories.map { it.id })
    }

    @Test
    fun aPropertyThatIsNoLongerInTheDatabaseIsReportedBeforeAnyWrite() = runTest {
        respond(200, SCHEMA)

        val error = thrownBy<IllegalStateException> { destination(config(titleId = "deleted")).send(transaction()) }

        assertTrue(error.message!!.contains("title property"))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun aPropertyOfTheWrongTypeIsReported() = runTest {
        respond(200, SCHEMA)

        val error = thrownBy<IllegalArgumentException> { destination(config(titleId = AMOUNT_PROP)).connect() }

        assertTrue(error.message!!.contains("must be title"))
    }

    @Test
    fun anExpenseIsOnePageWithANegativeAmountAndItsReferenceAndReturnsTheNewId() = runTest {
        respond(200, SCHEMA)
        queryEmpty()
        respond(200, """{"object":"page","id":"page-1"}""")

        val id = destination().send(transaction())

        assertEquals("page-1", id)
        server.takeRequest() // schema
        val query = bodyOf(server.takeRequest())
        assertEquals("Reference", query["filter"]!!.jsonObject["property"]!!.jsonPrimitive.content)
        assertEquals("mmc-install001-42", query.at("filter", "rich_text", "equals").jsonPrimitive.content)
        assertEquals("all", query["archive_status"]!!.jsonPrimitive.content)

        val create = server.takeRequest()
        assertEquals("/v1/pages", create.path)
        val body = bodyOf(create)
        assertEquals(DATA_SOURCE, body.at("parent", "data_source_id").jsonPrimitive.content)
        assertEquals("Shop", body.at("properties", "Merchant", "title").jsonArray[0].at("text", "content").jsonPrimitive.content)
        assertEquals("-12.50", body.at("properties", "Amount", "number").jsonPrimitive.content)
        assertEquals(localDay(), body.at("properties", "Date", "date", "start").jsonPrimitive.content)
        assertEquals(
            "mmc-install001-42",
            body.at("properties", "Reference", "rich_text").jsonArray[0].at("text", "content").jsonPrimitive.content,
        )
        assertEquals("Food", body.at("properties", "Category", "select", "name").jsonPrimitive.content)
        assertEquals("Checking", body.at("properties", "Account", "status", "name").jsonPrimitive.content)
    }

    @Test
    fun anIncomeIsAPositiveAmount() = runTest {
        respond(200, SCHEMA)
        queryEmpty()
        respond(200, """{"object":"page","id":"page-2"}""")

        destination().send(transaction(type = TxType.INCOME, merchant = null))

        server.takeRequest()
        server.takeRequest()
        val body = bodyOf(server.takeRequest())
        assertEquals("12.50", body.at("properties", "Amount", "number").jsonPrimitive.content)
        assertEquals(
            NotionDestination.UNKNOWN_MERCHANT,
            body.at("properties", "Merchant", "title").jsonArray[0].at("text", "content").jsonPrimitive.content,
        )
    }

    @Test
    fun aTransferLegIsSentAsItsOwnNegativePage() = runTest {
        respond(200, SCHEMA)
        queryEmpty()
        respond(200, """{"object":"page","id":"page-3"}""")

        destination().send(transaction(type = TxType.TRANSFER, id = 43))

        server.takeRequest()
        server.takeRequest()
        val body = bodyOf(server.takeRequest())
        assertEquals("-12.50", body.at("properties", "Amount", "number").jsonPrimitive.content)
        assertEquals(
            "mmc-install001-43",
            body.at("properties", "Reference", "rich_text").jsonArray[0].at("text", "content").jsonPrimitive.content,
        )
    }

    @Test
    fun aRetryFindsThePageThatExistsAndCreatesNothing() = runTest {
        respond(200, SCHEMA)
        respond(200, """{"object":"list","results":[{"object":"page","id":"page-existing"}],"has_more":false}""")

        val id = destination().send(transaction())

        assertEquals("page-existing", id)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun aRejectedTokenIsAnHttpStatusException() = runTest {
        respond(401, """{"object":"error","status":401,"code":"unauthorized","message":"API token is invalid."}""")

        thrownBy<HttpStatusException> { destination().connect() }
    }

    @Test
    fun aRateLimitedRequestIsRetriedAfterRetryAfter() = runTest {
        respond(429, """{"object":"error","status":429,"code":"rate_limited"}""", retryAfter = "0")
        respond(200, SCHEMA)

        val catalog = destination().connect()

        assertEquals(listOf("Checking"), catalog.accounts.map { it.id })
        assertEquals(2, server.requestCount)
    }

    @Test
    fun aRateLimitThatNeverClearsGivesUpAfterTheAttempts() = runTest {
        repeat(NotionApi.MAX_ATTEMPTS) { respond(429, """{"object":"error","code":"rate_limited"}""", retryAfter = "0") }

        thrownBy<HttpStatusException> { destination().connect() }
        assertEquals(NotionApi.MAX_ATTEMPTS, server.requestCount)
    }

    @Test
    fun pingReadsTheCurrentUser() = runTest {
        respond(200, """{"object":"user","type":"bot"}""")

        destination().ping()

        assertEquals("/v1/users/me", server.takeRequest().path)
    }

    @Test
    fun aSelectOptionWritesByNameAndATextPropertyWritesText() {
        val select = NotionProperty("cat1", "Category", "select", listOf("Food"))
        val text = NotionProperty("txt1", "Account", "rich_text", emptyList())

        assertEquals(
            "Food",
            NotionDestination.choiceValue(select, "Food").at("select", "name").jsonPrimitive.content,
        )
        assertEquals(
            "Cash",
            NotionDestination.choiceValue(text, "Cash").at("rich_text").jsonArray[0].at("text", "content").jsonPrimitive.content,
        )
    }

    @Test
    fun choicesFallBackToTheLocalListOnlyForAMissingOrTextProperty() {
        val local = listOf("Cash", "Cash")
        assertEquals(listOf("Cash"), NotionDestination.choicesOf(null, local))
        assertEquals(listOf("Cash"), NotionDestination.choicesOf(NotionProperty("t", "A", "rich_text", emptyList()), local))
        assertEquals(
            listOf("Food"),
            NotionDestination.choicesOf(NotionProperty("s", "C", "select", listOf("Food", "Food")), local),
        )
    }

    /** Runs [block], which must throw a [T], and returns that exception. Suspend calls are allowed inside. */
    private suspend inline fun <reified T : Throwable> thrownBy(block: () -> Unit): T {
        try {
            block()
        } catch (e: Throwable) {
            if (e is T) return e
            throw e
        }
        throw AssertionError("Expected ${T::class.java.simpleName} to be thrown")
    }

    private fun JsonElement.at(vararg keys: String): JsonElement =
        keys.fold(this) { element, key -> element.jsonObject.getValue(key) }

    private fun localDay(): String = Instant.ofEpochMilli(OCCURRED_AT).atZone(ZoneId.systemDefault()).toLocalDate().toString()

    companion object {
        const val DATA_SOURCE = "ds-1"
        const val TITLE_PROP = "title"
        const val AMOUNT_PROP = "amt1"
        const val DATE_PROP = "dt01"
        const val REFERENCE_PROP = "ref1"
        const val CATEGORY_PROP = "cat1"
        const val ACCOUNT_PROP = "acc1"
        const val OCCURRED_AT = 1_763_633_700_000L

        /** A trimmed data source, shaped like GET /v1/data_sources/{id} in the Notion reference. */
        val SCHEMA = """
            {
              "object": "data_source",
              "id": "ds-1",
              "title": [{"type": "text", "plain_text": "Expenses", "text": {"content": "Expenses"}}],
              "properties": {
                "Merchant": {"id": "title", "name": "Merchant", "type": "title", "title": {}},
                "Amount": {"id": "amt1", "name": "Amount", "type": "number", "number": {"format": "number"}},
                "Date": {"id": "dt01", "name": "Date", "type": "date", "date": {}},
                "Reference": {"id": "ref1", "name": "Reference", "type": "rich_text", "rich_text": {}},
                "Category": {
                  "id": "cat1", "name": "Category", "type": "select",
                  "select": {"options": [
                    {"id": "o1", "name": "Food", "color": "red", "description": null},
                    {"id": "o2", "name": "Rent", "color": "blue", "description": null}
                  ]}
                },
                "Account": {
                  "id": "acc1", "name": "Account", "type": "status",
                  "status": {"options": [{"id": "s1", "name": "Checking", "color": "green", "description": null}], "groups": []}
                }
              }
            }
        """.trimIndent()
    }
}
