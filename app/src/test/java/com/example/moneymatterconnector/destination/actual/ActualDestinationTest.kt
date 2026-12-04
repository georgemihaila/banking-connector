package com.example.moneymatterconnector.destination.actual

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
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class ActualDestinationTest {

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

    private fun destination(apiKey: String = "test-key", encryptionPassword: String? = null) = ActualDestination(
        ActualApi(
            wrapperUrl = server.url("/"),
            apiKey = apiKey,
            budgetSyncId = BUDGET,
            encryptionPassword = encryptionPassword,
        ),
    )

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

    /** The import route's success body, trimmed from the swagger example: ids of the transactions added or updated. */
    private fun imported(added: List<String> = listOf(ADDED_ID), updated: List<String> = emptyList()) = json(
        """{"data":{"added":[${added.joinToString { "\"$it\"" }}],"updated":[${updated.joinToString { "\"$it\"" }}]}}""",
    )

    private fun bodyOf(request: RecordedRequest): JsonObject = Json.parseToJsonElement(request.body.readUtf8()).jsonObject

    /** The one transaction in the import body. */
    private fun transactionOf(request: RecordedRequest): JsonObject =
        bodyOf(request)["transactions"]!!.jsonArray.single().jsonObject

    private fun JsonObject.text(key: String): String? = this[key]?.jsonPrimitive?.content

    // connect

    @Test
    fun connectReadsTheOpenAccountsAndTheVisibleCategoriesWithTheirGroupAsParent() = runTest {
        server.enqueue(
            json(
                """{"data":[
                     {"id":"$ACCOUNT","name":"Checking","offbudget":false,"closed":false},
                     {"id":"acc-2","name":"Old card","offbudget":false,"closed":true},
                     {"id":"acc-3","name":"Savings","offbudget":true,"closed":false}
                   ]}""",
            ),
        )
        server.enqueue(
            json(
                """{"data":[
                     {"id":"$GROUP","name":"Bills","is_income":false,"hidden":false,"categories":[
                       {"id":"$CATEGORY","name":"Groceries","is_income":false,"hidden":false,"group_id":"$GROUP"},
                       {"id":"cat-2","name":"Hidden one","is_income":false,"hidden":true,"group_id":"$GROUP"}
                     ]},
                     {"id":"grp-2","name":"Secret","is_income":false,"hidden":true,"categories":[
                       {"id":"cat-3","name":"Inside hidden group","is_income":false,"hidden":false,"group_id":"grp-2"}
                     ]},
                     {"id":"grp-3","name":"Income","is_income":true,"hidden":false,"categories":[
                       {"id":"cat-4","name":"Salary","is_income":true,"hidden":false,"group_id":null}
                     ]}
                   ]}""",
            ),
        )

        val catalog = destination().connect()

        assertEquals(listOf(ACCOUNT, "acc-3"), catalog.accounts.map { it.id })
        assertEquals(listOf("Checking", "Savings"), catalog.accounts.map { it.name })
        assertEquals(listOf(CATEGORY, "cat-4"), catalog.categories.map { it.id })
        assertEquals(GROUP, catalog.categories.first().parentId)
        assertEquals("grp-3", catalog.categories.last().parentId)

        val accounts = server.takeRequest()
        assertEquals("/v1/budgets/$BUDGET/accounts", accounts.requestUrl!!.encodedPath)
        assertEquals("test-key", accounts.getHeader("x-api-key"))
        assertNull(accounts.getHeader("Authorization"))
        assertNull(accounts.getHeader("budget-encryption-password"))
        assertEquals("/v1/budgets/$BUDGET/categorygroups", server.takeRequest().requestUrl!!.encodedPath)
    }

    @Test
    fun theEncryptionPasswordIsSentOnlyWhenItIsSet() = runTest {
        server.enqueue(json("""{"data":[]}"""))
        destination(encryptionPassword = "budget-secret").ping()

        val request = server.takeRequest()
        assertEquals("budget-secret", request.getHeader("budget-encryption-password"))
        assertEquals("test-key", request.getHeader("x-api-key"))
    }

    @Test
    fun aRejectedApiKeyIsAnHttpStatusException() = runTest {
        server.enqueue(MockResponse().setResponseCode(403).setBody("""{"error":"Forbidden"}"""))

        val error = runCatching { destination(apiKey = "wrong").connect() }.exceptionOrNull()

        assertTrue(error is HttpStatusException)
        assertTrue(error!!.message!!.contains("403"))
    }

    @Test
    fun aWrongBudgetSyncIdIsAnHttpStatusException() = runTest {
        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"error":"No budget found"}"""))

        val error = runCatching { destination().ping() }.exceptionOrNull()

        assertTrue(error is HttpStatusException)
        assertTrue(error!!.message!!.contains("404"))
    }

    @Test
    fun pingReadsTheAccountsOfTheBudget() = runTest {
        server.enqueue(json("""{"data":[]}"""))

        destination().ping()

        assertEquals("/v1/budgets/$BUDGET/accounts", server.takeRequest().requestUrl!!.encodedPath)
    }

    // send

    @Test
    fun anExpenseIsSentToTheImportRouteAsANegativeIntegerInCents() = runTest {
        server.enqueue(imported())

        destination().send(transaction(amountMinor = 1250))

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/v1/budgets/$BUDGET/accounts/$ACCOUNT/transactions/import", request.requestUrl!!.encodedPath)
        val transaction = transactionOf(request)
        assertEquals(-1250L, transaction["amount"]!!.jsonPrimitive.content.toLong())
        assertEquals(DATE, transaction.text("date"))
        assertEquals("Shop", transaction.text("payee_name"))
        assertEquals(CATEGORY, transaction.text("category"))
        assertEquals("Card payment at Shop", transaction.text("notes"))
        assertEquals("test-key", request.getHeader("x-api-key"))
    }

    @Test
    fun anIncomeIsSentAsAPositiveIntegerInCents() = runTest {
        server.enqueue(imported())

        destination().send(transaction(type = TxType.INCOME, amountMinor = 1250))

        assertEquals(1250L, transactionOf(server.takeRequest())["amount"]!!.jsonPrimitive.content.toLong())
    }

    @Test
    fun aTransferLegIsAnOutflowLikeAnyOtherExpense() = runTest {
        server.enqueue(imported())

        destination().send(transaction(type = TxType.TRANSFER, amountMinor = 5000))

        assertEquals(-5000L, transactionOf(server.takeRequest())["amount"]!!.jsonPrimitive.content.toLong())
    }

    @Test
    fun theImportedIdIsTheIdempotencyKeyAndThePayeeIsKeptAsWritten() = runTest {
        server.enqueue(imported())

        destination().send(transaction(id = 42))

        val body = bodyOf(server.takeRequest())
        assertEquals("mmc-install001-42", body["transactions"]!!.jsonArray.single().jsonObject.text("imported_id"))
        assertEquals("original", body.text("payeeNameNormalization"))
    }

    @Test
    fun aRetryOfTheSameTransactionReturnsTheExistingIdFromUpdated() = runTest {
        // The first attempt timed out after Actual stored it. The retry matches the imported_id, so the response lists
        // the transaction under "updated" and nothing is added.
        server.enqueue(imported(added = emptyList(), updated = listOf(ADDED_ID)))

        val remoteId = destination().send(transaction(id = 42))

        assertEquals(ADDED_ID, remoteId)
        assertEquals("mmc-install001-42", transactionOf(server.takeRequest()).text("imported_id"))
    }

    @Test
    fun theRemoteIdIsReturnedFromAddedWhenTheTransactionIsNew() = runTest {
        server.enqueue(imported(added = listOf(ADDED_ID)))

        assertEquals(ADDED_ID, destination().send(transaction()))
    }

    @Test
    fun aResponseWithNoIdsGivesNoRemoteId() = runTest {
        server.enqueue(imported(added = emptyList(), updated = emptyList()))

        assertNull(destination().send(transaction()))
    }

    @Test
    fun aMissingMerchantAndCategoryAreLeftOutOfTheBody() = runTest {
        server.enqueue(imported())

        destination().send(transaction(merchant = "  ", categoryId = null, note = null))

        val transaction = transactionOf(server.takeRequest())
        assertNull(transaction["payee_name"])
        assertNull(transaction["category"])
        assertNull(transaction["notes"])
        assertEquals("mmc-install001-42", transaction.text("imported_id"))
    }

    @Test
    fun aRejectedTransactionIsAnHttpStatusException() = runTest {
        server.enqueue(MockResponse().setResponseCode(500).setBody("""{"error":"Unknown error"}"""))

        val error = runCatching { destination().send(transaction()) }.exceptionOrNull()

        assertTrue(error is HttpStatusException)
    }

    @Test
    fun aTransactionWithNoAccountIsRefusedBeforeAnyRequest() = runTest {
        val error = runCatching { destination().send(transaction(accountId = null)) }.exceptionOrNull()

        assertTrue(error is IllegalArgumentException)
        assertEquals(0, server.requestCount)
    }

    private companion object {
        const val BUDGET = "5b1f0c2e-1111-2222-3333-444455556666"
        const val ACCOUNT = "729cb492-4eab-468b-9522-75d455cded22"
        const val GROUP = "d4394761-0427-4ad4-bde7-9a83e118541a"
        const val CATEGORY = "9fa2550c-c3ff-498b-8df6-e0fbe2a62e0e"
        const val ADDED_ID = "1a152a80-af05-4efa-ba4a-95f814a9d1d1"

        /** 2026-12-04 in the device's time zone, so the date check does not depend on where the test runs. */
        val OCCURRED_AT: Long = Instant.parse("2026-12-04T10:00:00Z").toEpochMilli()
        val DATE: String = Instant.ofEpochMilli(OCCURRED_AT).atZone(ZoneId.systemDefault()).toLocalDate().toString()
    }
}
