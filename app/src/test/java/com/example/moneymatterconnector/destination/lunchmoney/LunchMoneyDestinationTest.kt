package com.example.moneymatterconnector.destination.lunchmoney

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
import java.time.Instant
import java.time.ZoneId

class LunchMoneyDestinationTest {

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

    private fun destination(token: String = "test-token") =
        LunchMoneyDestination(LunchMoneyApi(server.url("/v2/"), token))

    private fun transaction(
        id: Long = 42,
        type: TxType = TxType.EXPENSE,
        amountMinor: Long = 1250,
        merchant: String? = "Shop",
        accountId: String? = MANUAL_ACCOUNT,
        categoryId: String? = CATEGORY,
        note: String? = "Card payment at Shop",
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
        note = note,
        location = GeoPoint(44.4, 26.1),
    )

    private fun json(body: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(body)

    /** A 201 with one inserted transaction, trimmed from the insertTransactionsResponseObject schema. */
    private fun inserted(id: Long) = json(
        """{"transactions":[{"id":$id,"date":"$OCCURRED_DATE","amount":"12.50","currency":"ron","payee":"Shop"}],
           "skipped_duplicates":[]}""",
    )

    private fun bodyOf(request: RecordedRequest): JsonObject =
        Json.parseToJsonElement(request.body.readUtf8()).jsonObject

    private fun insertedOf(request: RecordedRequest): JsonObject =
        bodyOf(request)["transactions"]!!.jsonArray.single().jsonObject

    private fun JsonObject.text(key: String): String? = this[key]?.jsonPrimitive?.content

    // connect

    @Test
    fun connectReadsTheManualAndPlaidAccountsAndTheCategories() = runTest {
        server.enqueue(
            json(
                """{"manual_accounts":[
                     {"id":12,"name":"Cash","display_name":null,"type":"cash","currency":"ron","status":"active"},
                     {"id":13,"name":"Old card","display_name":"Visa old","type":"credit","currency":"ron","status":"closed"},
                     {"id":14,"name":"Savings","display_name":"Rainy day","type":"cash","currency":"ron","status":"active"}
                   ]}""",
            ),
        )
        server.enqueue(
            json(
                """{"plaid_accounts":[
                     {"id":7,"name":"Checking","display_name":null,"status":"active","currency":"ron","allow_transaction_modifications":true},
                     {"id":8,"name":"Locked","display_name":null,"status":"active","currency":"ron","allow_transaction_modifications":false}
                   ]}""",
            ),
        )
        server.enqueue(
            json(
                """{"categories":[
                     {"id":100,"name":"Food","is_group":true,"group_id":null,"archived":false,"is_income":false,
                      "children":[
                        {"id":101,"name":"Groceries","is_group":false,"group_id":100,"archived":false,"is_income":false},
                        {"id":102,"name":"Old","is_group":false,"group_id":100,"archived":true,"is_income":false}
                      ]},
                     {"id":200,"name":"Salary","is_group":false,"group_id":null,"archived":false,"is_income":true}
                   ]}""",
            ),
        )

        val catalog = destination().connect()

        assertEquals(listOf("manual:12", "manual:14", "plaid:7"), catalog.accounts.map { it.id })
        assertEquals(listOf("Cash", "Rainy day", "Checking"), catalog.accounts.map { it.name })
        assertEquals(listOf("101", "200"), catalog.categories.map { it.id })
        assertEquals("100", catalog.categories.first().parentId)
        assertNull(catalog.categories.last().parentId)

        val manual = server.takeRequest()
        assertEquals("/v2/manual_accounts", manual.requestUrl!!.encodedPath)
        assertEquals("Bearer test-token", manual.getHeader("Authorization"))
        assertEquals("/v2/plaid_accounts", server.takeRequest().requestUrl!!.encodedPath)
        assertEquals("/v2/categories", server.takeRequest().requestUrl!!.encodedPath)
    }

    @Test
    fun aRejectedTokenIsAnHttpStatusException() = runTest {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"message":"Unauthorized"}"""))

        val error = runCatching { destination(token = "wrong").connect() }.exceptionOrNull()

        assertTrue(error is HttpStatusException)
        assertTrue(error!!.message!!.contains("401"))
    }

    @Test
    fun pingReadsTheUserWithTheBearerToken() = runTest {
        server.enqueue(json("""{"user_name":"me","user_email":"me@example.test"}"""))

        destination().ping()

        val request = server.takeRequest()
        assertEquals("/v2/me", request.requestUrl!!.encodedPath)
        assertEquals("Bearer test-token", request.getHeader("Authorization"))
    }

    // send

    @Test
    fun anExpenseIsPostedAsAPositiveAmountWithItsExternalId() = runTest {
        server.enqueue(inserted(555))

        val remoteId = destination().send(transaction())

        assertEquals("555", remoteId)
        val post = server.takeRequest()
        assertEquals("POST", post.method)
        assertEquals("/v2/transactions", post.requestUrl!!.encodedPath)
        assertEquals("Bearer test-token", post.getHeader("Authorization"))
        val inserted = insertedOf(post)
        assertEquals("12.50", inserted.text("amount"))
        assertEquals("ron", inserted.text("currency"))
        assertEquals(OCCURRED_DATE, inserted.text("date"))
        assertEquals("Shop", inserted.text("payee"))
        assertEquals("Card payment at Shop", inserted.text("notes"))
        assertEquals("101", inserted.text("category_id"))
        assertEquals("12", inserted.text("manual_account_id"))
        assertNull(inserted["plaid_account_id"])
        assertEquals("mmc-install001-42", inserted.text("external_id"))
    }

    @Test
    fun anIncomeIsPostedAsANegativeAmount() = runTest {
        // The API calls a positive amount a debit (money going out), so income is the negative one.
        server.enqueue(inserted(556))

        destination().send(transaction(id = 43, type = TxType.INCOME, amountMinor = 10000, merchant = "Employer", categoryId = null))

        val inserted = insertedOf(server.takeRequest())
        assertEquals("-100.00", inserted.text("amount"))
        assertEquals("Employer", inserted.text("payee"))
        assertNull(inserted["category_id"])
    }

    @Test
    fun aTransferLegIsAnOutflowLikeAnExpense() = runTest {
        server.enqueue(inserted(557))

        destination().send(transaction(id = 44, type = TxType.TRANSFER, amountMinor = 500))

        assertEquals("5.00", insertedOf(server.takeRequest()).text("amount"))
    }

    @Test
    fun aPlaidAccountIsSentAsThePlaidAccountField() = runTest {
        server.enqueue(inserted(558))

        destination().send(transaction(accountId = "plaid:7"))

        val inserted = insertedOf(server.takeRequest())
        assertEquals("7", inserted.text("plaid_account_id"))
        assertNull(inserted["manual_account_id"])
    }

    @Test
    fun aMissingMerchantLeavesThePayeeOut() = runTest {
        server.enqueue(inserted(559))

        destination().send(transaction(merchant = "  ", note = null))

        val inserted = insertedOf(server.takeRequest())
        assertNull(inserted["payee"])
        assertNull(inserted["notes"])
    }

    @Test
    fun aRepeatedExternalIdReturnsTheTransactionThatAlreadyHasIt() = runTest {
        // The first POST may have stored the transaction before a timeout. The repeat is skipped and the
        // response names the stored transaction, so nothing is inserted twice.
        server.enqueue(
            json(
                """{"transactions":[],"skipped_duplicates":[{"reason":"duplicate_external_id",
                     "request_transactions_index":0,"existing_transaction_id":987,
                     "request_transaction":{"date":"$OCCURRED_DATE","amount":"12.50","external_id":"mmc-install001-42"}}]}""",
            ),
        )

        assertEquals("987", destination().send(transaction()))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun aRejectedPostIsAnHttpStatusException() = runTest {
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"message":"Bad Request","errors":[{"errMsg":"date"}]}"""))

        try {
            destination().send(transaction())
            fail("expected HttpStatusException")
        } catch (e: HttpStatusException) {
            assertTrue(e.message!!.contains("400"))
        }
    }

    @Test
    fun aRateLimitedPostIsAnHttpStatusExceptionWithTheCode() = runTest {
        server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "45").setBody("""{"message":"Too Many Requests"}"""))

        val error = runCatching { destination().send(transaction()) }.exceptionOrNull()

        assertTrue(error is HttpStatusException)
        assertTrue(error!!.message!!.contains("429"))
    }

    @Test
    fun sendingWithoutAnAccountOrAKnownAccountPrefixFailsBeforeAnyRequest() = runTest {
        val noAccount = runCatching { destination().send(transaction(accountId = null)) }.exceptionOrNull()
        val unknownPrefix = runCatching { destination().send(transaction(accountId = "acc-1")) }.exceptionOrNull()

        assertTrue(noAccount is IllegalArgumentException)
        assertTrue(unknownPrefix is IllegalArgumentException)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun theAmountSignFollowsTheDirectionAndKeepsTwoDecimals() {
        with(LunchMoneyDestination.Companion) {
            assertEquals("12.50", transaction(amountMinor = 1250).lunchMoneyAmount())
            assertEquals("0.05", transaction(amountMinor = 5).lunchMoneyAmount())
            assertEquals("-100.00", transaction(type = TxType.INCOME, amountMinor = 10000).lunchMoneyAmount())
        }
    }

    companion object {
        private const val MANUAL_ACCOUNT = "manual:12"
        private const val CATEGORY = "101"
        private const val OCCURRED_AT = 1_700_000_000_000L
        private val OCCURRED_DATE = Instant.ofEpochMilli(OCCURRED_AT).atZone(ZoneId.systemDefault()).toLocalDate().toString()
    }
}
