package com.example.moneymatterconnector.destination.firefly

import com.example.moneymatterconnector.data.TxType
import com.example.moneymatterconnector.destination.GeoPoint
import com.example.moneymatterconnector.destination.OutgoingTransaction
import com.example.moneymatterconnector.net.HttpStatusException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.time.OffsetDateTime

class FireflyDestinationTest {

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

    private fun destination(token: String = "test-token") = FireflyDestination(server.url("/"), token)

    private fun transaction(
        id: Long = 42,
        type: TxType = TxType.EXPENSE,
        merchant: String? = "Shop",
        accountId: String? = "2",
        categoryId: String? = "7",
    ) = OutgoingTransaction(
        id = id,
        installId = "install001",
        type = type,
        amountMinor = 1250,
        currency = "RON",
        merchant = merchant,
        cardLast4 = "1234",
        occurredAt = 1_700_000_000_000,
        accountId = accountId,
        categoryId = categoryId,
        note = "Card payment at Shop",
        location = GeoPoint(44.4, 26.1),
    )

    private fun json(body: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(body)

    private val noSearchHits = json("""{"data":[],"meta":{"pagination":{"total":0,"count":0,"per_page":50,"current_page":1,"total_pages":1}}}""")

    private fun storedAs(id: String) =
        json("""{"data":{"type":"transactions","id":"$id","attributes":{"transactions":[]}}}""")

    private fun bodyOf(request: RecordedRequest): JsonObject =
        Json.parseToJsonElement(request.body.readUtf8()).jsonObject

    private fun splitOf(body: JsonObject): JsonObject = body["transactions"]!!.jsonArray[0].jsonObject

    private fun JsonObject.text(key: String): String? = this[key]?.jsonPrimitive?.content

    // connect

    @Test
    fun connectReadsEveryPageOfAssetAccountsAndCategories() = runTest {
        server.enqueue(
            json(
                """{"data":[{"type":"accounts","id":"2","attributes":{"name":"Checking","type":"asset","active":true}}],
                   "meta":{"pagination":{"total":2,"count":1,"per_page":1,"current_page":1,"total_pages":2}}}""",
            ),
        )
        server.enqueue(
            json(
                """{"data":[{"type":"accounts","id":"3","attributes":{"name":"Cash","type":"asset","active":true}}],
                   "meta":{"pagination":{"total":2,"count":1,"per_page":1,"current_page":2,"total_pages":2}}}""",
            ),
        )
        server.enqueue(
            json(
                """{"data":[{"type":"categories","id":"7","attributes":{"name":"Groceries","color":null}}],
                   "meta":{"pagination":{"total":1,"count":1,"per_page":50,"current_page":1,"total_pages":1}}}""",
            ),
        )

        val catalog = destination().connect()

        assertEquals(listOf("2", "3"), catalog.accounts.map { it.id })
        assertEquals(listOf("Checking", "Cash"), catalog.accounts.map { it.name })
        assertEquals(listOf("7"), catalog.categories.map { it.id })
        assertEquals(listOf("Groceries"), catalog.categories.map { it.name })

        val first = server.takeRequest()
        assertEquals("/api/v1/accounts", first.requestUrl!!.encodedPath)
        assertEquals("asset", first.requestUrl!!.queryParameter("type"))
        assertEquals("true", first.requestUrl!!.queryParameter("active"))
        assertEquals("Bearer test-token", first.getHeader("Authorization"))
        assertEquals("2", server.takeRequest().requestUrl!!.queryParameter("page"))
        assertEquals("/api/v1/categories", server.takeRequest().requestUrl!!.encodedPath)
    }

    @Test
    fun aRejectedTokenIsAnHttpStatusException() = runTest {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"message":"Unauthenticated."}"""))

        val error = runCatching { destination(token = "wrong").connect() }.exceptionOrNull()

        assertTrue(error is HttpStatusException)
        assertTrue(error!!.message!!.contains("401"))
    }

    @Test
    fun pingCallsTheAuthenticatedUserEndpoint() = runTest {
        server.enqueue(json("""{"data":{"type":"users","id":"1","attributes":{"email":"x"}}}"""))

        destination().ping()

        val request = server.takeRequest()
        assertEquals("/api/v1/about/user", request.requestUrl!!.encodedPath)
        assertEquals("Bearer test-token", request.getHeader("Authorization"))
    }

    // send

    @Test
    fun anExpenseIsSearchedForThenPostedAsAWithdrawal() = runTest {
        server.enqueue(noSearchHits)
        server.enqueue(storedAs("555"))

        val remoteId = destination().send(transaction())

        assertEquals("555", remoteId)
        val search = server.takeRequest()
        assertEquals("GET", search.method)
        assertEquals("/api/v1/search/transactions", search.requestUrl!!.encodedPath)
        assertEquals("external_id_is:\"mmc-install001-42\"", search.requestUrl!!.queryParameter("query"))

        val post = server.takeRequest()
        assertEquals("POST", post.method)
        assertEquals("/api/v1/transactions", post.requestUrl!!.encodedPath)
        assertEquals("Bearer test-token", post.getHeader("Authorization"))
        assertTrue(post.getHeader("Content-Type")!!.startsWith("application/json"))

        val body = bodyOf(post)
        val split = splitOf(body)
        assertEquals("withdrawal", split.text("type"))
        assertEquals("12.50", split.text("amount"))
        assertEquals("RON", split.text("currency_code"))
        assertEquals("2", split.text("source_id"))
        assertEquals("Shop", split.text("destination_name"))
        assertNull(split["destination_id"])
        assertNull(split["source_name"])
        assertEquals("7", split.text("category_id"))
        assertEquals("Card payment at Shop", split.text("notes"))
        assertEquals("mmc-install001-42", split.text("external_id"))
        assertEquals(1_700_000_000_000L, OffsetDateTime.parse(split.text("date")).toInstant().toEpochMilli())
        assertEquals("false", body["error_if_duplicate_hash"]?.jsonPrimitive?.content)
    }

    @Test
    fun incomeIsPostedAsADepositIntoTheAccount() = runTest {
        server.enqueue(noSearchHits)
        server.enqueue(storedAs("556"))

        destination().send(transaction(id = 43, type = TxType.INCOME, merchant = "Employer", categoryId = null))

        server.takeRequest()
        val split = splitOf(bodyOf(server.takeRequest()))
        assertEquals("deposit", split.text("type"))
        assertEquals("2", split.text("destination_id"))
        assertEquals("Employer", split.text("source_name"))
        assertNull(split["source_id"])
        assertNull(split["destination_name"])
        assertNull(split["category_id"])
        assertEquals("mmc-install001-43", split.text("external_id"))
    }

    @Test
    fun aTransferLegIsSentAsAWithdrawalLikeMoneyMatterDoes() = runTest {
        server.enqueue(noSearchHits)
        server.enqueue(storedAs("557"))

        destination().send(transaction(id = 44, type = TxType.TRANSFER))

        server.takeRequest()
        assertEquals("withdrawal", splitOf(bodyOf(server.takeRequest())).text("type"))
    }

    @Test
    fun aMissingMerchantGetsAPlaceholderName() = runTest {
        server.enqueue(noSearchHits)
        server.enqueue(storedAs("558"))

        destination().send(transaction(merchant = null))

        server.takeRequest()
        assertEquals("Unknown merchant", splitOf(bodyOf(server.takeRequest())).text("destination_name"))
    }

    @Test
    fun aTransactionAlreadyStoredIsNotPostedAgain() = runTest {
        // The first POST may have succeeded before a timeout. The retry must find it, not create a second copy.
        server.enqueue(
            json("""{"data":[{"type":"transactions","id":"555","attributes":{"transactions":[{"external_id":"mmc-install001-42"}]}}]}"""),
        )

        val remoteId = destination().send(transaction())

        assertEquals("555", remoteId)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun aRejectedPostIsAnHttpStatusException() = runTest {
        server.enqueue(noSearchHits)
        server.enqueue(MockResponse().setResponseCode(422).setBody("""{"message":"The amount must be positive."}"""))

        try {
            destination().send(transaction())
            fail("expected HttpStatusException")
        } catch (e: HttpStatusException) {
            assertTrue(e.message!!.contains("422"))
        }
    }

    @Test
    fun aSuccessWithoutAnIdReturnsNull() = runTest {
        server.enqueue(noSearchHits)
        server.enqueue(json("""{"data":{}}"""))

        assertNull(destination().send(transaction()))
    }

    @Test
    fun sendingWithoutAnAccountFailsBeforeAnyRequest() = runTest {
        val error = runCatching { destination().send(transaction(accountId = null)) }.exceptionOrNull()

        assertTrue(error is IllegalArgumentException)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun aPathPrefixOnTheAddressIsKept() = runTest {
        server.enqueue(json("""{"data":{"type":"users","id":"1","attributes":{}}}"""))

        FireflyDestination(server.url("/firefly/"), "t").ping()

        assertEquals("/firefly/api/v1/about/user", server.takeRequest().requestUrl!!.encodedPath)
    }

    @Test
    fun parseBaseUrlAcceptsHttpAndRejectsOtherSchemes() {
        assertEquals("https://firefly.example.com/", FireflyDestination.parseBaseUrl(" https://firefly.example.com/ ").toString())
        val error = runCatching { FireflyDestination.parseBaseUrl("ftp://example.test") }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }
}
