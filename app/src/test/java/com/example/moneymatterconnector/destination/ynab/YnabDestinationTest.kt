package com.example.moneymatterconnector.destination.ynab

import com.example.moneymatterconnector.data.TxType
import com.example.moneymatterconnector.destination.GeoPoint
import com.example.moneymatterconnector.destination.OutgoingTransaction
import com.example.moneymatterconnector.net.HttpStatusException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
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

class YnabDestinationTest {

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

    private fun destination(token: String = "test-token", planId: String = PLAN) =
        YnabDestination(YnabApi(server.url("/v1/"), token), planId)

    private fun transaction(
        id: Long = 42,
        type: TxType = TxType.EXPENSE,
        amountMinor: Long = 1250,
        merchant: String? = "Shop",
        accountId: String? = ACCOUNT,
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

    /** Stored-transaction response, trimmed from the 201 SaveTransactionsResponse shape in the spec. */
    private fun stored(id: String) = json(
        """{"data":{"transaction_ids":["$id"],"transaction":{"id":"$id"},"transactions":[{"id":"$id"}],
           "duplicate_import_ids":[],"server_knowledge":900}}""",
    )

    private fun bodyOf(request: RecordedRequest): JsonObject =
        Json.parseToJsonElement(request.body.readUtf8()).jsonObject

    private fun transactionOf(request: RecordedRequest): JsonObject = bodyOf(request)["transaction"]!!.jsonObject

    private fun JsonObject.text(key: String): String? = this[key]?.jsonPrimitive?.content

    // connect

    @Test
    fun connectReadsTheOpenAccountsAndTheUsableCategoriesOfTheBudget() = runTest {
        server.enqueue(
            json(
                """{"data":{"accounts":[
                     {"id":"acc-1","name":"Checking","type":"checking","on_budget":true,"closed":false,"deleted":false},
                     {"id":"acc-2","name":"Old card","type":"creditCard","on_budget":true,"closed":true,"deleted":false},
                     {"id":"acc-3","name":"Gone","type":"cash","on_budget":true,"closed":false,"deleted":true}
                   ],"server_knowledge":12}}""",
            ),
        )
        server.enqueue(
            json(
                """{"data":{"category_groups":[
                     {"id":"grp-1","name":"Everyday","hidden":false,"deleted":false,"internal":false,"categories":[
                       {"id":"cat-1","category_group_id":"grp-1","name":"Groceries","hidden":false,"deleted":false},
                       {"id":"cat-2","category_group_id":"grp-1","name":"Old","hidden":false,"deleted":true},
                       {"id":"cat-3","category_group_id":"grp-1","name":"Hidden one","hidden":true,"deleted":false}
                     ]},
                     {"id":"grp-2","name":"Internal Master Category","hidden":false,"deleted":false,"internal":true,"categories":[
                       {"id":"cat-4","category_group_id":"grp-2","name":"Inflow: Ready to Assign","hidden":false,"deleted":false}
                     ]}
                   ],"server_knowledge":13}}""",
            ),
        )

        val catalog = destination().connect()

        assertEquals(listOf("acc-1"), catalog.accounts.map { it.id })
        assertEquals(listOf("Checking"), catalog.accounts.map { it.name })
        assertEquals(listOf("cat-1"), catalog.categories.map { it.id })
        assertEquals("grp-1", catalog.categories.single().parentId)

        val accounts = server.takeRequest()
        assertEquals("/v1/plans/$PLAN/accounts", accounts.requestUrl!!.encodedPath)
        assertEquals("Bearer test-token", accounts.getHeader("Authorization"))
        assertEquals("/v1/plans/$PLAN/categories", server.takeRequest().requestUrl!!.encodedPath)
    }

    @Test
    fun aRejectedTokenIsAnHttpStatusException() = runTest {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"id":"401","name":"unauthorized"}}"""))

        val error = runCatching { destination(token = "wrong").connect() }.exceptionOrNull()

        assertTrue(error is HttpStatusException)
        assertTrue(error!!.message!!.contains("401"))
    }

    @Test
    fun pingListsTheBudgetsWithTheBearerToken() = runTest {
        server.enqueue(json("""{"data":{"plans":[],"default_plan":null}}"""))

        destination().ping()

        val request = server.takeRequest()
        assertEquals("/v1/plans", request.requestUrl!!.encodedPath)
        assertEquals("Bearer test-token", request.getHeader("Authorization"))
    }

    @Test
    fun theBudgetPickerListsTheBudgetsTheTokenCanSee() = runTest {
        server.enqueue(
            json(
                """{"data":{"plans":[
                     {"id":"$PLAN","name":"Household","last_modified_on":"2026-12-01T10:00:00Z","first_month":"2026-01-01","last_month":"2026-12-01"},
                     {"id":"plan-2","name":"Travel"}
                   ],"default_plan":null}}""",
            ),
        )

        val choices = YnabApi(server.url("/v1/"), "test-token").budgets()

        assertEquals(listOf(PLAN, "plan-2"), choices.map { it.id })
        assertEquals(listOf("Household", "Travel"), choices.map { it.label })
    }

    // send

    @Test
    fun anExpenseIsPostedAsANegativeMilliunitAmountWithItsImportId() = runTest {
        server.enqueue(stored("txn-555"))

        val remoteId = destination().send(transaction())

        assertEquals("txn-555", remoteId)
        val post = server.takeRequest()
        assertEquals("POST", post.method)
        assertEquals("/v1/plans/$PLAN/transactions", post.requestUrl!!.encodedPath)
        assertEquals("Bearer test-token", post.getHeader("Authorization"))

        val split = transactionOf(post)
        assertEquals(ACCOUNT, split.text("account_id"))
        assertEquals("-12500", split.text("amount"))
        assertEquals("Shop", split.text("payee_name"))
        assertEquals(CATEGORY, split.text("category_id"))
        assertEquals("Card payment at Shop", split.text("memo"))
        assertEquals("mmc-install001-42", split.text("import_id"))
        assertEquals(OCCURRED_DATE, split.text("date"))
    }

    @Test
    fun incomeIsPostedAsAPositiveMilliunitAmount() = runTest {
        server.enqueue(stored("txn-556"))

        destination().send(transaction(id = 43, type = TxType.INCOME, amountMinor = 10000, merchant = "Employer", categoryId = null))

        val split = transactionOf(server.takeRequest())
        assertEquals("100000", split.text("amount"))
        assertEquals("Employer", split.text("payee_name"))
        assertEquals("mmc-install001-43", split.text("import_id"))
        assertNull(split["category_id"])
    }

    @Test
    fun aTransferLegIsAnOutflowLikeAnExpense() = runTest {
        server.enqueue(stored("txn-557"))

        destination().send(transaction(id = 44, type = TxType.TRANSFER, amountMinor = 500))

        assertEquals("-5000", transactionOf(server.takeRequest()).text("amount"))
    }

    @Test
    fun aMissingMerchantLeavesThePayeeOut() = runTest {
        server.enqueue(stored("txn-558"))

        destination().send(transaction(merchant = "  "))

        assertNull(transactionOf(server.takeRequest())["payee_name"])
    }

    @Test
    fun aLongMemoAndPayeeAreCutToTheLimits() = runTest {
        server.enqueue(stored("txn-559"))

        destination().send(transaction(merchant = "P".repeat(300), note = "N".repeat(900)))

        val split = transactionOf(server.takeRequest())
        assertEquals(YnabDestination.MAX_PAYEE_NAME, split.text("payee_name")!!.length)
        assertEquals(YnabDestination.MAX_MEMO, split.text("memo")!!.length)
    }

    @Test
    fun anImportIdThatAlreadyExistsIsNotPostedAgain() = runTest {
        // The first POST may have stored the transaction before a timeout. YNAB lists the repeated import id.
        server.enqueue(
            json(
                """{"data":{"transaction_ids":[],"transactions":[],"duplicate_import_ids":["mmc-install001-42"],"server_knowledge":901}}""",
            ),
        )

        assertNull(destination().send(transaction()))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun aConflictOnTheImportIdIsTreatedAsAlreadyImported() = runTest {
        // The spec's import_id text says a repeated import id returns 409. Either answer means nothing new is stored.
        server.enqueue(MockResponse().setResponseCode(409).setBody("""{"error":{"id":"409","name":"conflict"}}"""))

        assertNull(destination().send(transaction()))
    }

    @Test
    fun aRejectedPostIsAnHttpStatusException() = runTest {
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":{"id":"400","name":"bad_request"}}"""))

        try {
            destination().send(transaction())
            fail("expected HttpStatusException")
        } catch (e: HttpStatusException) {
            assertTrue(e.message!!.contains("400"))
        }
    }

    @Test
    fun aRateLimitedPostIsAnHttpStatusExceptionWithTheCode() = runTest {
        server.enqueue(MockResponse().setResponseCode(429).setBody("""{"error":{"id":"429","name":"too_many_requests"}}"""))

        val error = runCatching { destination().send(transaction()) }.exceptionOrNull()

        assertTrue(error is HttpStatusException)
        assertTrue(error!!.message!!.contains("429"))
    }

    @Test
    fun sendingWithoutAnAccountFailsBeforeAnyRequest() = runTest {
        val error = runCatching { destination().send(transaction(accountId = null)) }.exceptionOrNull()

        assertTrue(error is IllegalArgumentException)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun milliunitsAreTenPerCentAndTheSignFollowsTheDirection() {
        assertEquals(-12500L, transaction(amountMinor = 1250).run { with(YnabDestination.Companion) { milliunits() } })
        assertEquals(
            100000L,
            transaction(type = TxType.INCOME, amountMinor = 10000).run { with(YnabDestination.Companion) { milliunits() } },
        )
    }

    companion object {
        private const val PLAN = "plan-1"
        private const val ACCOUNT = "acc-1"
        private const val CATEGORY = "cat-1"
        private const val OCCURRED_AT = 1_700_000_000_000L
        private val OCCURRED_DATE = Instant.ofEpochMilli(OCCURRED_AT).atZone(ZoneId.systemDefault()).toLocalDate().toString()
    }
}
