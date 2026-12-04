package com.example.moneymatterconnector.destination.sheets

import com.example.moneymatterconnector.data.TxType
import com.example.moneymatterconnector.destination.Catalog
import com.example.moneymatterconnector.destination.Destination
import com.example.moneymatterconnector.destination.DestinationType
import com.example.moneymatterconnector.destination.OutgoingTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Appends each transaction as one row of the "Transactions" tab of a spreadsheet the app created. Amounts are signed
 * like the CSV destination: income positive, expenses and transfer legs negative. See docs/destinations/sheets.md.
 *
 * Duplicates: before appending, the external id column is read and the send is skipped when the id is already there,
 * so a retry after a timeout does not add a second row. The check is by value in the sheet, so it stops working if
 * the user edits or deletes that column.
 */
class GoogleSheetsDestination(
    private val api: SheetsApi,
    private val access: GoogleAccess,
    private val spreadsheetId: String,
    private val catalog: Catalog,
    private val zone: ZoneId = ZoneId.systemDefault(),
) : Destination {

    override val type: DestinationType = DestinationType.GOOGLE_SHEETS

    override val capabilities = GoogleSheetsProvider.CAPABILITIES

    /** Checks the sign-in and that the spreadsheet is reachable, and returns the typed lists. Writes nothing. */
    override suspend fun connect(): Catalog {
        ping()
        return catalog
    }

    /** Refreshes the token and reads the spreadsheet id. Nothing is written. */
    override suspend fun ping() {
        val token = access.token()
        withContext(Dispatchers.IO) { api.checkSpreadsheet(token, spreadsheetId) }
    }

    /**
     * Writes the header row when the tab is empty, then the transaction row, in one append. Returns null because the
     * sheet has no per-row ids to return.
     */
    override suspend fun send(tx: OutgoingTransaction): String? {
        val token = access.token()
        return withContext(Dispatchers.IO) {
            val ids = api.firstColumn(token, spreadsheetId, TAB)
            if (tx.externalId in ids) return@withContext null
            val row = tx.toSheetRow(zone)
            val rows = if (ids.isEmpty()) listOf(headerRow(), row) else listOf(row)
            api.append(token, spreadsheetId, "$TAB!A:${LAST_COLUMN}", rows)
            null
        }
    }

    companion object {
        /** The tab the app writes to. The spreadsheet is created with this tab name. */
        const val TAB = "Transactions"

        /** Title of the spreadsheet the app creates. */
        const val TITLE = "Transactions"

        /** The last column of the header, so the append range covers every column. */
        private const val LAST_COLUMN = "M"

        /** The column names, in the order of [toSheetRow]. Same as the CSV destination. */
        val HEADER = listOf(
            "external_id", "date", "time", "type", "amount", "currency", "merchant",
            "card_last4", "account", "category", "note", "latitude", "longitude",
        )

        /** Stored in the cell as-is (RAW). The cell limit is 50,000 characters; longer notes are cut. */
        internal const val MAX_NOTE = 50_000

        private val DATE = DateTimeFormatter.ISO_LOCAL_DATE
        private val TIME = DateTimeFormatter.ofPattern("HH:mm:ss")

        internal fun headerRow(): JsonArray = buildJsonArray { HEADER.forEach { add(JsonPrimitive(it)) } }

        /**
         * The cells of one row, in [HEADER] order. The amount is a JSON number, so the sheet can sum it. Text cells are
         * JSON strings. Empty values are empty strings, so the columns stay aligned.
         */
        internal fun OutgoingTransaction.toSheetRow(zone: ZoneId): JsonArray {
            val local = Instant.ofEpochMilli(occurredAt).atZone(zone)
            val signed: BigDecimal = if (type == TxType.INCOME) amount else amount.negate()
            return buildJsonArray {
                add(JsonPrimitive(externalId))
                add(JsonPrimitive(local.format(DATE)))
                add(JsonPrimitive(local.format(TIME)))
                add(JsonPrimitive(type.name))
                add(JsonPrimitive(signed))
                add(JsonPrimitive(currency))
                add(JsonPrimitive(merchant.orEmpty()))
                add(JsonPrimitive(cardLast4.orEmpty()))
                add(JsonPrimitive(accountId.orEmpty()))
                add(JsonPrimitive(categoryId.orEmpty()))
                add(JsonPrimitive(note.orEmpty().take(MAX_NOTE)))
                add(location?.let { JsonPrimitive(it.latitude) } ?: JsonPrimitive(""))
                add(location?.let { JsonPrimitive(it.longitude) } ?: JsonPrimitive(""))
            }
        }
    }
}
