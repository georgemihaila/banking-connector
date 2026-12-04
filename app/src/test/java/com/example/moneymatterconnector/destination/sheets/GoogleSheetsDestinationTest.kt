package com.example.moneymatterconnector.destination.sheets

import com.example.moneymatterconnector.data.TxType
import com.example.moneymatterconnector.destination.Catalog
import com.example.moneymatterconnector.destination.GeoPoint
import com.example.moneymatterconnector.destination.OutgoingTransaction
import com.example.moneymatterconnector.net.HttpStatusException
import com.example.moneymatterconnector.net.Account
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.time.ZoneId

class GoogleSheetsDestinationTest {

    private lateinit var server: MockWebServer

    /** Stands in for the silent AuthorizationClient refresh. */
    private class FakeAccess(var failure: Exception? = null) : GoogleAccess {
        var calls = 0
        override suspend fun token(): String {
            calls++
            failure?.let { throw it }
            return "token-1"
        }
    }

    private lateinit var access: FakeAccess

    @Before
    fun start() {
        server = MockWebServer()
        server.start()
        access = FakeAccess()
    }

    @After
    fun stop() {
        server.shutdown()
    }

    private fun destination() = GoogleSheetsDestination(
        api = SheetsApi(server.url("/")),
        access = access,
        spreadsheetId = "sheet-1",
        catalog = Catalog(accounts = listOf(Account("Bank", "Bank"))),
        zone = ZoneId.of("UTC"),
    )

    private fun transaction(
        id: Long = 42,
        type: TxType = TxType.EXPENSE,
        merchant: String? = "Shop",
        note: String? = "Card payment at Shop",
        location: GeoPoint? = null,
    ) = OutgoingTransaction(
        id = id,
        installId = "install001",
        type = type,
        amountMinor = 1250,
        currency = "RON",
        merchant = merchant,
        cardLast4 = "1234",
        // 2023-11-14T22:13:20Z, which is 22:13:20 in UTC.
        occurredAt = 1_700_000_000_000,
        accountId = "Bank",
        categoryId = "Food",
        note = note,
        location = location,
    )

    private fun json(body: String, code: Int = 200) = MockResponse().setResponseCode(code)
        .setHeader("Content-Type", "application/json").setBody(body)

    /** A values.get answer whose column A holds [ids], header first when [withHeader]. */
    private fun columnA(vararg ids: String, withHeader: Boolean = true): MockResponse {
        val rows = (if (withHeader) listOf("external_id") else emptyList()) + ids.toList()
        val values = rows.joinToString(",") { """["$it"]""" }
        return json("""{"range":"Transactions!A1:A${rows.size}","majorDimension":"ROWS","values":[$values]}""")
    }

    private val appended = json(
        """{"spreadsheetId":"sheet-1","tableRange":"Transactions!A1:M2","updates":{"spreadsheetId":"sheet-1","updatedRows":1,"updatedCells":13}}""",
    )

    private fun bodyOf(request: RecordedRequest): JsonObject =
        Json.parseToJsonElement(request.body.readUtf8()).jsonObject

    /** The row that was appended last: the last element of `values`. */
    private fun appendedRow(request: RecordedRequest): JsonArray =
        bodyOf(request)["values"]!!.jsonArray.last().jsonArray

    private fun JsonArray.text(index: Int): String = this[index].jsonPrimitive.content

    // connect and ping

    @Test
    fun connectChecksTheSpreadsheetAndReturnsTheTypedLists() = runTest {
        server.enqueue(json("""{"spreadsheetId":"sheet-1"}"""))

        val catalog = destination().connect()

        assertEquals(listOf("Bank"), catalog.accounts.map { it.id })
        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals(listOf("v4", "spreadsheets", "sheet-1"), request.requestUrl!!.pathSegments)
        assertEquals("spreadsheetId", request.requestUrl!!.queryParameter("fields"))
        assertEquals("Bearer token-1", request.getHeader("Authorization"))
        assertEquals(1, access.calls)
    }

    @Test
    fun aSpreadsheetThatIsNotSharedIsAnHttpStatusException() = runTest {
        server.enqueue(json("""{"error":{"code":404,"message":"Requested entity was not found.","status":"NOT_FOUND"}}""", 404))

        val error = runCatching { destination().ping() }.exceptionOrNull()

        assertTrue(error is HttpStatusException)
    }

    @Test
    fun aNeedToSignInAgainStopsTheSendBeforeAnyRequest() = runTest {
        access.failure = HttpStatusException("Google Sheets needs you to sign in again.")

        val error = runCatching { destination().send(transaction()) }.exceptionOrNull()

        assertTrue(error is HttpStatusException)
        assertEquals(0, server.requestCount)
    }

    // send

    @Test
    fun anEmptyTabGetsTheHeaderAndTheExpenseRowInOneAppend() = runTest {
        server.enqueue(json("""{"range":"Transactions!A:A","majorDimension":"ROWS"}"""))
        server.enqueue(appended)

        val remoteId = destination().send(transaction())

        assertNull(remoteId)
        val read = server.takeRequest()
        assertEquals("GET", read.method)
        assertEquals(listOf("v4", "spreadsheets", "sheet-1", "values", "Transactions!A:A"), read.requestUrl!!.pathSegments)
        assertEquals("Bearer token-1", read.getHeader("Authorization"))

        val write = server.takeRequest()
        assertEquals("POST", write.method)
        assertEquals(
            listOf("v4", "spreadsheets", "sheet-1", "values", "Transactions!A:M:append"),
            write.requestUrl!!.pathSegments,
        )
        // RAW: the cells are stored as given, never parsed as formulas.
        assertEquals("RAW", write.requestUrl!!.queryParameter("valueInputOption"))
        assertEquals("INSERT_ROWS", write.requestUrl!!.queryParameter("insertDataOption"))
        assertEquals("Bearer token-1", write.getHeader("Authorization"))

        val values = bodyOf(write)["values"]!!.jsonArray
        assertEquals(2, values.size)
        assertEquals(GoogleSheetsDestination.HEADER, values[0].jsonArray.map { it.jsonPrimitive.content })
        val row = values[1].jsonArray
        assertEquals("mmc-install001-42", row.text(0))
        assertEquals("2023-11-14", row.text(1))
        assertEquals("22:13:20", row.text(2))
        assertEquals("EXPENSE", row.text(3))
        assertEquals("RON", row.text(5))
        assertEquals("Shop", row.text(6))
        assertEquals("1234", row.text(7))
        assertEquals("Bank", row.text(8))
        assertEquals("Food", row.text(9))
        assertEquals("Card payment at Shop", row.text(10))
        assertEquals("", row.text(11))
        assertEquals("", row.text(12))
        assertEquals(2, server.requestCount)
    }

    @Test
    fun aTabWithDataGetsOnlyTheRow() = runTest {
        server.enqueue(columnA("mmc-install001-7"))
        server.enqueue(appended)

        destination().send(transaction())

        server.takeRequest()
        val values = bodyOf(server.takeRequest())["values"]!!.jsonArray
        assertEquals(1, values.size)
        assertEquals("mmc-install001-42", values.last().jsonArray.text(0))
    }

    @Test
    fun anAmountIsANumberAndExpensesAreNegative() = runTest {
        server.enqueue(columnA())
        server.enqueue(appended)

        destination().send(transaction(type = TxType.EXPENSE))

        server.takeRequest()
        val row = appendedRow(server.takeRequest())
        val amount = row[4].jsonPrimitive
        assertFalse(amount.isString)
        assertEquals("-12.50", amount.content)
    }

    @Test
    fun anIncomeIsPositive() = runTest {
        server.enqueue(columnA())
        server.enqueue(appended)

        destination().send(transaction(type = TxType.INCOME))

        server.takeRequest()
        val row = appendedRow(server.takeRequest())
        assertEquals("INCOME", row.text(3))
        assertEquals("12.50", row[4].jsonPrimitive.content)
    }

    @Test
    fun aTransferLegIsNegativeLikeAnExpense() = runTest {
        server.enqueue(columnA())
        server.enqueue(appended)

        destination().send(transaction(type = TxType.TRANSFER))

        server.takeRequest()
        val row = appendedRow(server.takeRequest())
        assertEquals("TRANSFER", row.text(3))
        assertEquals("-12.50", row[4].jsonPrimitive.content)
    }

    @Test
    fun aLocationIsWrittenAsNumbers() = runTest {
        server.enqueue(columnA())
        server.enqueue(appended)

        destination().send(transaction(location = GeoPoint(44.4, 26.1)))

        server.takeRequest()
        val row = appendedRow(server.takeRequest())
        assertEquals(44.4, row[11].jsonPrimitive.content.toDouble(), 0.0)
        assertEquals(26.1, row[12].jsonPrimitive.content.toDouble(), 0.0)
    }

    @Test
    fun aFormulaLikeMerchantIsSentAsTextForRawStorage() = runTest {
        server.enqueue(columnA())
        server.enqueue(appended)

        destination().send(transaction(merchant = "=HYPERLINK(\"http://example.test\")"))

        server.takeRequest()
        val row = appendedRow(server.takeRequest())
        assertTrue(row[6].jsonPrimitive.isString)
        assertEquals("=HYPERLINK(\"http://example.test\")", row.text(6))
    }

    @Test
    fun aLongNoteIsCutToTheCellLimit() = runTest {
        server.enqueue(columnA())
        server.enqueue(appended)

        destination().send(transaction(note = "x".repeat(GoogleSheetsDestination.MAX_NOTE + 1)))

        server.takeRequest()
        assertEquals(GoogleSheetsDestination.MAX_NOTE, appendedRow(server.takeRequest()).text(10).length)
    }

    // idempotency

    @Test
    fun aRetryAfterAnAppendThatWasStoredDoesNotAppendAgain() = runTest {
        // The first attempt timed out after Google stored the row. The retry finds the id in column A.
        server.enqueue(columnA("mmc-install001-42"))

        val remoteId = destination().send(transaction(id = 42))

        assertNull(remoteId)
        assertEquals(1, server.requestCount)
        assertEquals("GET", server.takeRequest().method)
    }

    @Test
    fun theSameIdInAnotherInstallIsStillAppended() = runTest {
        server.enqueue(columnA("mmc-otherinst-42"))
        server.enqueue(appended)

        destination().send(transaction(id = 42))

        server.takeRequest()
        assertEquals("mmc-install001-42", appendedRow(server.takeRequest()).text(0))
    }

    // rejected and unreachable

    @Test
    fun aRefusedAppendIsAnHttpStatusException() = runTest {
        server.enqueue(columnA())
        server.enqueue(json("""{"error":{"code":403,"message":"The caller does not have permission"}}""", 403))

        val error = runCatching { destination().send(transaction()) }.exceptionOrNull()

        assertTrue(error is HttpStatusException)
        assertTrue(error!!.message!!.contains("403"))
    }

    @Test
    fun anUnreachableGoogleIsAnIoException() = runTest {
        server.shutdown()

        try {
            destination().send(transaction())
            fail("expected an IOException")
        } catch (e: java.io.IOException) {
            assertFalse(e is HttpStatusException)
        }
    }
}
