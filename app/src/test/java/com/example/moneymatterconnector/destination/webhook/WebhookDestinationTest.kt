package com.example.moneymatterconnector.destination.webhook

import com.example.moneymatterconnector.data.TxType
import com.example.moneymatterconnector.destination.GeoPoint
import com.example.moneymatterconnector.destination.OutgoingTransaction
import com.example.moneymatterconnector.net.HttpStatusException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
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
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

class WebhookDestinationTest {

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

    private fun destination(
        secret: String? = null,
        accounts: List<String> = listOf("Bank"),
        categories: List<String> = listOf("Food"),
    ) = WebhookDestination(server.url("/hook").toString(), secret, accounts, categories)

    private fun transaction(
        id: Long = 42,
        type: TxType = TxType.EXPENSE,
        accountId: String? = "Bank",
        categoryId: String? = "Food",
        location: GeoPoint? = null,
    ) = OutgoingTransaction(
        id = id,
        installId = "install001",
        type = type,
        amountMinor = 1250,
        currency = "RON",
        merchant = "Shop",
        cardLast4 = "1234",
        occurredAt = 1_700_000_000_000,
        accountId = accountId,
        categoryId = categoryId,
        note = "Card payment at Shop",
        location = location,
    )

    private fun json(body: String = "") = MockResponse().setHeader("Content-Type", "application/json").setBody(body)

    private fun received(): RecordedRequest = server.takeRequest()

    private fun bodyOf(request: RecordedRequest): JsonObject =
        Json.parseToJsonElement(request.body.readUtf8()).jsonObject

    @Test
    fun connectReturnsTheTypedListsWithTheNameAsId() = runTest {
        val catalog = destination(accounts = listOf("Bank", "Cash"), categories = listOf("Food")).connect()

        assertEquals(listOf("Bank", "Cash"), catalog.accounts.map { it.id })
        assertEquals(listOf("Bank", "Cash"), catalog.accounts.map { it.name })
        assertEquals(listOf("Food"), catalog.categories.map { it.id })
        assertEquals(0, server.requestCount)
    }

    @Test
    fun connectRejectsAnAddressThatIsNotHttp() = runTest {
        val error = runCatching {
            WebhookDestination("ftp://example.test/hook", null, emptyList(), emptyList()).connect()
        }.exceptionOrNull()

        assertTrue(error is IllegalArgumentException)
    }

    @Test
    fun anExpenseIsPostedAsJsonWithTheVersionAndExternalId() = runTest {
        server.enqueue(json("""{"id":"hook-1"}"""))

        val remoteId = destination().send(transaction(location = GeoPoint(44.4, 26.1)))

        assertEquals("hook-1", remoteId)
        val request = received()
        assertEquals("POST", request.method)
        assertEquals("/hook", request.path)
        assertTrue(request.getHeader("Content-Type")!!.startsWith("application/json"))
        val body = bodyOf(request)
        assertEquals("1", body["version"]!!.jsonPrimitive.content)
        assertEquals("mmc-install001-42", body["externalId"]!!.jsonPrimitive.content)
        assertEquals("42", body["id"]!!.jsonPrimitive.content)
        assertEquals("EXPENSE", body["type"]!!.jsonPrimitive.content)
        assertEquals("-1250", body["amountMinor"]!!.jsonPrimitive.content)
        assertEquals("-12.50", body["amount"]!!.jsonPrimitive.content)
        assertEquals("RON", body["currency"]!!.jsonPrimitive.content)
        assertEquals("Shop", body["merchant"]!!.jsonPrimitive.content)
        assertEquals("1234", body["cardLast4"]!!.jsonPrimitive.content)
        assertEquals("1700000000000", body["occurredAt"]!!.jsonPrimitive.content)
        assertEquals("Bank", body["accountId"]!!.jsonPrimitive.content)
        assertEquals("Food", body["categoryId"]!!.jsonPrimitive.content)
        assertEquals("Card payment at Shop", body["note"]!!.jsonPrimitive.content)
        assertEquals("44.4", body["location"]!!.jsonObject["latitude"]!!.jsonPrimitive.content)
        assertEquals("26.1", body["location"]!!.jsonObject["longitude"]!!.jsonPrimitive.content)
    }

    @Test
    fun anExpenseIsSentWithANegativeAmountInBothFields() = runTest {
        server.enqueue(json())

        destination().send(transaction(type = TxType.EXPENSE))

        val body = bodyOf(received())
        assertEquals("EXPENSE", body["type"]!!.jsonPrimitive.content)
        assertEquals("-1250", body["amountMinor"]!!.jsonPrimitive.content)
        assertEquals("-12.50", body["amount"]!!.jsonPrimitive.content)
    }

    @Test
    fun anIncomeIsSentWithAPositiveAmountInBothFields() = runTest {
        server.enqueue(json())

        destination().send(transaction(type = TxType.INCOME))

        val body = bodyOf(received())
        assertEquals("INCOME", body["type"]!!.jsonPrimitive.content)
        assertEquals("1250", body["amountMinor"]!!.jsonPrimitive.content)
        assertEquals("12.50", body["amount"]!!.jsonPrimitive.content)
    }

    @Test
    fun incomeAndTransferLegsKeepTheirTypeAndAnAbsentAccountIsNull() = runTest {
        server.enqueue(json())
        server.enqueue(json())

        destination(accounts = emptyList(), categories = emptyList())
            .send(transaction(type = TxType.INCOME, accountId = null, categoryId = null))
        destination().send(transaction(id = 43, type = TxType.TRANSFER))

        val income = bodyOf(received())
        assertEquals("INCOME", income["type"]!!.jsonPrimitive.content)
        assertTrue(income["accountId"] is JsonNull)
        assertTrue(income["categoryId"] is JsonNull)
        assertTrue(income["location"] is JsonNull)
        val transfer = bodyOf(received())
        assertEquals("TRANSFER", transfer["type"]!!.jsonPrimitive.content)
        assertEquals("-1250", transfer["amountMinor"]!!.jsonPrimitive.content)
    }

    @Test
    fun aSuccessWithoutAnIdReturnsNull() = runTest {
        server.enqueue(MockResponse().setResponseCode(204))

        assertNull(destination().send(transaction()))
    }

    @Test
    fun aSignedRequestCarriesTheHmacOfTheExactBody() = runTest {
        server.enqueue(json())

        destination(secret = "not-a-real-secret").send(transaction())

        val request = received()
        val bytes = request.body.readByteArray()
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec("not-a-real-secret".toByteArray(Charsets.UTF_8), "HmacSHA256"))
        val expected = "sha256=" + mac.doFinal(bytes).joinToString("") { "%02x".format(it) }
        assertEquals(expected, request.getHeader("X-Signature"))
    }

    @Test
    fun theSignatureMatchesAKnownHmacSha256Vector() {
        // RFC 4231, test case 2.
        assertEquals(
            "sha256=5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843",
            WebhookSignature.sign("Jefe", "what do ya want for nothing?".toByteArray()),
        )
    }

    @Test
    fun withoutASecretThereIsNoSignatureHeader() = runTest {
        server.enqueue(json())

        destination(secret = null).send(transaction())

        assertNull(received().getHeader("X-Signature"))
    }

    @Test
    fun aRefusedRequestThrowsHttpStatusException() = runTest {
        server.enqueue(MockResponse().setResponseCode(401).setBody("no"))

        try {
            destination().send(transaction())
            fail("expected HttpStatusException")
        } catch (e: HttpStatusException) {
            assertTrue(e.message!!.contains("401"))
        }
    }

    @Test
    fun aRedirectIsNotFollowed() = runTest {
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", server.url("/elsewhere").toString()))

        try {
            destination().send(transaction())
            fail("expected HttpStatusException")
        } catch (e: HttpStatusException) {
            assertEquals(1, server.requestCount)
        }
    }

    @Test
    fun aRetryOfTheSameTransactionSendsTheSameExternalId() = runTest {
        server.enqueue(MockResponse().setResponseCode(500))
        server.enqueue(json())
        val tx = transaction()

        runCatching { destination().send(tx) }
        destination().send(tx)

        assertEquals("mmc-install001-42", bodyOf(received())["externalId"]!!.jsonPrimitive.content)
        assertEquals("mmc-install001-42", bodyOf(received())["externalId"]!!.jsonPrimitive.content)
    }
}
