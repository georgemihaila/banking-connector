package com.example.bankingconnector.destination.moneymatter

import com.example.bankingconnector.data.TxType
import com.example.bankingconnector.destination.DestinationMemo
import com.example.bankingconnector.destination.OutgoingTransaction
import com.example.bankingconnector.net.HttpStatusException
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
import java.io.IOException

class MoneyMatterDestinationTest {

    private lateinit var server: MockWebServer
    private val memo = MapMemo()

    @Before
    fun start() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun stop() {
        server.shutdown()
    }

    private fun destination(base: String = baseUrl()) =
        MoneyMatterDestination(base, "user@example.com", "not-a-real-password", memo)

    private fun baseUrl() = server.url("/").toString().trimEnd('/')

    private fun json(body: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(body)

    private fun signIn() = json("{}").setHeader("Set-Cookie", "session=s1; Path=/")

    /** Takes the next request and returns it as "METHOD /path". */
    private fun next(): String {
        val request = server.takeRequest()
        return "${request.method} ${request.path}"
    }

    private fun body(request: RecordedRequest): JsonObject =
        Json.parseToJsonElement(request.body.readUtf8()).jsonObject

    private fun transaction(
        type: TxType = TxType.EXPENSE,
        note: String? = "Card payment at Shop",
        categoryId: String? = "food",
    ) = OutgoingTransaction(
        id = 42,
        installId = "install001",
        type = type,
        amountMinor = 1250,
        currency = "RON",
        merchant = "Shop",
        cardLast4 = "1234",
        occurredAt = 1_700_000_000_000,
        accountId = "bank",
        categoryId = categoryId,
        note = note,
        location = null,
    )

    @Test
    fun vehicleAndAssetAccountsAreLeftOutOfTheCatalog() = runTest {
        server.enqueue(signIn())
        server.enqueue(
            json(
                """[
                    {"id":"bank","name":"Bank","accountCategory":"general"},
                    {"id":"car","name":"Car","accountCategory":"vehicle"},
                    {"id":"flat","name":"Flat","accountCategory":"asset"},
                    {"id":"cash","name":"Cash"}
                ]""",
            ),
        )
        server.enqueue(json("""{"response":[]}"""))

        val catalog = destination().connect()

        assertEquals(listOf("bank", "cash"), catalog.accounts.map { it.id })
    }

    @Test
    fun archivedAccountsAreLeftOutOfTheCatalog() = runTest {
        server.enqueue(signIn())
        server.enqueue(
            json(
                """{"data":[
                    {"id":"bank","name":"Bank","status":"active"},
                    {"id":"old","name":"Old card","status":"archived"},
                    {"id":"cash","name":"Cash"}
                ]}""",
            ),
        )
        server.enqueue(json("""{"response":[]}"""))

        val catalog = destination().connect()

        assertEquals(listOf("bank", "cash"), catalog.accounts.map { it.id })
    }

    @Test
    fun connectSignsInAndReadsAccountsAndCategories() = runTest {
        server.enqueue(signIn())
        server.enqueue(json("""{"response":[{"id":"bank","name":"Bank"}]}"""))
        server.enqueue(json("""{"response":[{"id":"food","name":"Food","parentId":null}]}"""))

        val catalog = destination().connect()

        assertEquals(listOf("bank"), catalog.accounts.map { it.id })
        assertEquals(listOf("food"), catalog.categories.map { it.id })
        assertEquals("POST /api/v1/auth/sign-in/email", next())
        assertEquals("GET /api/v1/accounts", next())
        assertEquals("GET /api/v1/categories", next())
    }

    @Test
    fun pingReadsOnlyTheAccounts() = runTest {
        server.enqueue(signIn())
        server.enqueue(json("""[{"id":"bank","name":"Bank"}]"""))

        destination().ping()

        assertEquals("POST /api/v1/auth/sign-in/email", next())
        assertEquals("GET /api/v1/accounts", next())
        assertEquals(2, server.requestCount)
    }

    /** The "bank" account in RON, as MoneyMatter lists it. */
    private fun ronAccount() = json("""[{"id":"bank","name":"Bank","currencyCode":"RON"}]""")

    @Test
    fun expenseIsSentWithTheAutoImportTagAndReturnsTheServerId() = runTest {
        server.enqueue(signIn())
        server.enqueue(json("[]"))
        server.enqueue(json("""{"response":{"id":"tag-1"}}"""))
        server.enqueue(ronAccount())
        server.enqueue(json("""{"response":[{"id":"srv-1","type":"expense"}]}"""))

        val remoteId = destination().send(transaction())

        assertEquals("srv-1", remoteId)
        assertEquals("tag-1", memo.get(MoneyMatterDestination.TAG_MEMO))
        assertEquals("POST /api/v1/auth/sign-in/email", next())
        assertEquals("GET /api/v1/tags", next())
        assertEquals("POST /api/v1/tags", next())
        assertEquals("GET /api/v1/accounts", next())
        assertEquals("POST /api/v1/transactions", next())
    }

    @Test
    fun sentExpenseHasTheMoneyMatterFields() = runTest {
        memo.put(MoneyMatterDestination.TAG_MEMO, "tag-1")
        server.enqueue(signIn())
        server.enqueue(ronAccount())
        server.enqueue(json("""{"id":"srv-2"}"""))

        destination().send(transaction())

        server.takeRequest() // sign-in
        server.takeRequest() // accounts
        val request = server.takeRequest()
        val body = body(request)
        assertEquals("12.50", body["amount"]!!.jsonPrimitive.content)
        assertEquals("RON", body["currency"]!!.jsonPrimitive.content)
        assertEquals("expense", body["transactionType"]!!.jsonPrimitive.content)
        assertEquals("bank", body["accountId"]!!.jsonPrimitive.content)
        assertEquals("food", body["categoryId"]!!.jsonPrimitive.content)
        assertEquals("not_transfer", body["transferNature"]!!.jsonPrimitive.content)
        assertEquals(listOf("tag-1"), body["tagIds"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals("Card payment at Shop", body["note"]!!.jsonPrimitive.content)
        assertTrue(body["time"]!!.jsonPrimitive.content.startsWith("2023-11-14T"))
    }

    @Test
    fun incomeLegIsSentAsIncomeWithoutCategory() = runTest {
        memo.put(MoneyMatterDestination.TAG_MEMO, "tag-1")
        server.enqueue(signIn())
        server.enqueue(ronAccount())
        server.enqueue(json("""{"id":"srv-3"}"""))

        destination().send(transaction(type = TxType.INCOME, categoryId = null))

        server.takeRequest() // sign-in
        server.takeRequest() // accounts
        val body = body(server.takeRequest())
        assertEquals("income", body["transactionType"]!!.jsonPrimitive.content)
        assertNull(body["categoryId"])
    }

    @Test
    fun longNoteIsCutToTheServerLimit() = runTest {
        memo.put(MoneyMatterDestination.TAG_MEMO, "tag-1")
        server.enqueue(signIn())
        server.enqueue(ronAccount())
        server.enqueue(json("""{"id":"srv-4"}"""))

        destination().send(transaction(note = "x".repeat(1500)))

        server.takeRequest() // sign-in
        server.takeRequest() // accounts
        val note = body(server.takeRequest())["note"]!!.jsonPrimitive.content
        assertEquals(1000, note.length)
    }

    @Test
    fun refusedSignInIsAnHttpStatusException() = runTest {
        server.enqueue(MockResponse().setResponseCode(401))

        try {
            destination().connect()
            fail("A refused sign-in must throw")
        } catch (e: HttpStatusException) {
            assertTrue(e.message!!.contains("401"))
        }
    }

    @Test
    fun refusedSendIsAnHttpStatusException() = runTest {
        memo.put(MoneyMatterDestination.TAG_MEMO, "tag-1")
        server.enqueue(signIn())
        server.enqueue(ronAccount())
        server.enqueue(MockResponse().setResponseCode(500).setBody("boom"))

        try {
            destination().send(transaction())
            fail("A refused send must throw")
        } catch (e: HttpStatusException) {
            assertTrue(e.message!!.contains("500"))
        }
    }

    @Test
    fun unreachableServerIsAnIoExceptionThatIsNotAHttpRefusal() = runTest {
        val gone = MockWebServer()
        gone.start()
        val url = gone.url("/").toString().trimEnd('/')
        gone.shutdown()

        try {
            destination(url).connect()
            fail("An unreachable server must throw")
        } catch (e: IOException) {
            assertTrue(e !is HttpStatusException)
        }
    }

    @Test
    fun `remote delete sends DELETE for the transaction, after signing in`() = runTest {
        server.enqueue(signIn())
        server.enqueue(json("{}"))
        destination().deleteRemote("tx-123")
        assertEquals("POST /api/v1/auth/sign-in/email", next())
        assertEquals("DELETE /api/v1/transactions/tx-123", next())
    }

    @Test
    fun `remote delete refuses an id that is not a plain identifier`() = runTest {
        var failed = false
        try {
            destination().deleteRemote("../accounts")
        } catch (e: IllegalArgumentException) {
            failed = true
        }
        assertTrue(failed)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun foreignCurrencyIsConvertedToTheAccountCurrencyAndTheOriginalIsKept() = runTest {
        memo.put(MoneyMatterDestination.TAG_MEMO, "tag-1")
        server.enqueue(signIn())
        server.enqueue(ronAccount())
        server.enqueue(json("""{"data":{"baseCode":"USD","quoteCode":"RON","rate":0.2}}"""))
        server.enqueue(json("""{"id":"srv-5"}"""))

        destination().send(transaction().copy(currency = "USD", amountMinor = 731))

        server.takeRequest() // sign-in
        server.takeRequest() // accounts
        val rate = next()
        assertTrue(rate, rate.startsWith("GET /api/v1/currencies/rates/pair?from=USD&to=RON&date="))
        val body = body(server.takeRequest())
        assertEquals("1.46", body["amount"]!!.jsonPrimitive.content)
        assertEquals("RON", body["currency"]!!.jsonPrimitive.content)
        assertEquals("7.31", body["originalAmount"]!!.jsonPrimitive.content)
        assertEquals("USD", body["originalCurrencyCode"]!!.jsonPrimitive.content)
    }

    @Test
    fun sameCurrencyIsSentWithoutAnyOriginalAmount() = runTest {
        memo.put(MoneyMatterDestination.TAG_MEMO, "tag-1")
        server.enqueue(signIn())
        server.enqueue(ronAccount())
        server.enqueue(json("""{"id":"srv-6"}"""))

        destination().send(transaction())

        server.takeRequest() // sign-in
        server.takeRequest() // accounts
        val body = body(server.takeRequest())
        assertEquals("12.50", body["amount"]!!.jsonPrimitive.content)
        assertNull(body["originalAmount"])
        assertNull(body["originalCurrencyCode"])
    }

    @Test
    fun accountWithoutAReportedCurrencyIsSentAsItIs() = runTest {
        memo.put(MoneyMatterDestination.TAG_MEMO, "tag-1")
        server.enqueue(signIn())
        server.enqueue(json("""[{"id":"bank","name":"Bank"}]"""))
        server.enqueue(json("""{"id":"srv-7"}"""))

        destination().send(transaction().copy(currency = "USD", amountMinor = 731))

        server.takeRequest() // sign-in
        server.takeRequest() // accounts
        val body = body(server.takeRequest())
        assertEquals("7.31", body["amount"]!!.jsonPrimitive.content)
        assertEquals("USD", body["currency"]!!.jsonPrimitive.content)
        assertNull(body["originalAmount"])
    }

    @Test
    fun missingRateFailsTheSendSoItIsRetried() = runTest {
        memo.put(MoneyMatterDestination.TAG_MEMO, "tag-1")
        server.enqueue(signIn())
        server.enqueue(ronAccount())
        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"message":"no rate"}"""))

        try {
            destination().send(transaction().copy(currency = "USD", amountMinor = 731))
            fail("A missing rate must fail the send")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("USD to RON"))
        }
        // Nothing was created: the last request was the rate lookup, not a transaction.
        assertEquals(3, server.requestCount)
    }

    private class MapMemo : DestinationMemo {
        private val values = mutableMapOf<String, String>()
        override fun get(key: String): String? = values[key]
        override fun put(key: String, value: String?) {
            if (value == null) values.remove(key) else values[key] = value
        }
    }
}
