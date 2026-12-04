package com.example.moneymatterconnector.destination.csv

import com.example.moneymatterconnector.data.TxType
import com.example.moneymatterconnector.destination.Catalog
import com.example.moneymatterconnector.destination.GeoPoint
import com.example.moneymatterconnector.destination.OutgoingTransaction
import com.example.moneymatterconnector.net.Account
import com.example.moneymatterconnector.net.Category
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.ZoneId

class CsvDestinationTest {

    /** Keeps the file in memory. [access] stands in for the persisted URI permission. */
    private class FakeCsvStore(var content: String = "", var access: Boolean = true) : CsvStore {
        val appended = StringBuilder()
        override fun hasAccess(): Boolean = access
        override fun readAll(): String = content
        override fun append(text: String) {
            appended.append(text)
            content += text
        }
    }

    private val header = CsvFormat.line(CsvDestination.HEADER) + CsvFormat.NEWLINE
    private val catalog = Catalog(accounts = listOf(Account("Bank", "Bank")), categories = listOf(Category("Food", "Food")))

    private fun destination(store: FakeCsvStore) = CsvDestination(store, catalog, zone = ZoneId.of("UTC"))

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

    /** The row the file should get for [transaction], without the line ending. */
    private fun expectedRow(
        amount: String = "-12.50",
        type: String = "EXPENSE",
        merchant: String = "Shop",
        note: String = "Card payment at Shop",
        latitude: String = "",
        longitude: String = "",
    ) = "mmc-install001-42,2023-11-14,22:13:20,$type,$amount,RON,$merchant,1234,Bank,Food,$note,$latitude,$longitude"

    @Test
    fun anEmptyFileGetsTheHeaderThenTheRow() = runTest {
        val store = FakeCsvStore(content = "")

        val remoteId = destination(store).send(transaction())

        assertNull(remoteId)
        assertEquals(header + expectedRow() + CsvFormat.NEWLINE, store.appended.toString())
    }

    @Test
    fun anExistingFileGetsOnlyTheRow() = runTest {
        val store = FakeCsvStore(content = header + expectedRow(amount = "-1.00").replace("mmc-install001-42", "mmc-7") + CsvFormat.NEWLINE)

        destination(store).send(transaction())

        assertEquals(expectedRow() + CsvFormat.NEWLINE, store.appended.toString())
        assertEquals(3, CsvFormat.parse(store.content).size)
    }

    @Test
    fun incomeIsPositiveAndExpensesAndTransferLegsAreNegative() = runTest {
        val income = FakeCsvStore()
        destination(income).send(transaction(id = 1, type = TxType.INCOME))
        assertTrue(income.appended.contains(",INCOME,12.50,"))

        val expense = FakeCsvStore()
        destination(expense).send(transaction(type = TxType.EXPENSE))
        assertTrue(expense.appended.contains(",EXPENSE,-12.50,"))

        val transfer = FakeCsvStore()
        destination(transfer).send(transaction(type = TxType.TRANSFER))
        assertTrue(transfer.appended.contains(",TRANSFER,-12.50,"))
    }

    @Test
    fun fieldsWithCommasQuotesAndLineBreaksRoundTripThroughTheFile() = runTest {
        val store = FakeCsvStore()

        destination(store).send(transaction(merchant = "Shop, \"Main\"", note = "line one\nline two"))

        val rows = CsvFormat.parse(store.content)
        assertEquals(CsvDestination.HEADER, rows[0])
        assertEquals("Shop, \"Main\"", rows[1][CsvDestination.HEADER.indexOf("merchant")])
        assertEquals("line one\nline two", rows[1][CsvDestination.HEADER.indexOf("note")])
        assertEquals(CsvDestination.HEADER.size, rows[1].size)
    }

    @Test
    fun aRowWhoseExternalIdIsAlreadyInTheFileIsNotWrittenAgain() = runTest {
        val store = FakeCsvStore(content = header + expectedRow() + CsvFormat.NEWLINE)

        destination(store).send(transaction())

        assertEquals("", store.appended.toString())
        assertEquals(header + expectedRow() + CsvFormat.NEWLINE, store.content)
    }

    @Test
    fun aFileWithoutAFinalLineBreakStartsTheRowOnItsOwnLine() = runTest {
        val store = FakeCsvStore(content = header + "mmc-7,2023-01-01,10:00:00,EXPENSE,-1.00,RON,,,,,,,")

        destination(store).send(transaction())

        assertEquals(CsvFormat.NEWLINE + expectedRow() + CsvFormat.NEWLINE, store.appended.toString())
        assertEquals(3, CsvFormat.parse(store.content).size)
    }

    @Test
    fun theLocationIsWrittenWhenThereIsOne() = runTest {
        val store = FakeCsvStore()

        destination(store).send(transaction(location = GeoPoint(44.4, 26.1)))

        assertTrue(store.appended.contains(",Card payment at Shop,44.4,26.1\r\n"))
    }

    @Test
    fun aFileThatIsNoLongerSharedFailsAndWritesNothing() = runTest {
        val store = FakeCsvStore(access = false)
        val destination = destination(store)

        try {
            destination.ping()
            fail("ping should fail without access")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("no longer shared"))
        }
        try {
            destination.connect()
            fail("connect should fail without access")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("no longer shared"))
        }
        try {
            destination.send(transaction())
            fail("send should fail without access")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("no longer shared"))
        }
        assertEquals("", store.appended.toString())
    }

    @Test
    fun connectReturnsTheTypedNamesWhenTheFileIsShared() = runTest {
        val store = FakeCsvStore(access = true)

        assertEquals(catalog, destination(store).connect())
        destination(store).ping()
        assertEquals("", store.appended.toString())
    }
}
