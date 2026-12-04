package com.example.moneymatterconnector.destination.csv

import com.example.moneymatterconnector.data.TxType
import com.example.moneymatterconnector.destination.Catalog
import com.example.moneymatterconnector.destination.Destination
import com.example.moneymatterconnector.destination.DestinationType
import com.example.moneymatterconnector.destination.OutgoingTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Appends each transaction as one row of a CSV file the user chose. The file layout and the sign convention are in
 * docs/destinations/csv.md. There is no remote catalog: [catalog] holds the account and category names the user typed.
 */
class CsvDestination(
    private val store: CsvStore,
    private val catalog: Catalog,
    private val zone: ZoneId = ZoneId.systemDefault(),
) : Destination {

    override val type: DestinationType = DestinationType.CSV

    override val capabilities = CsvProvider.CAPABILITIES

    /** Checks that the file is still shared with the app, and returns the typed lists. */
    override suspend fun connect(): Catalog {
        requireAccess()
        return catalog
    }

    /** Checks that the file is still shared with the app. Nothing is read or written. */
    override suspend fun ping() {
        requireAccess()
    }

    /**
     * Writes a header when the file is empty, then appends the row. A row whose external id is already in the file
     * is not written again, so a retry does not duplicate it. The file has no ids of its own, so this returns null.
     */
    override suspend fun send(tx: OutgoingTransaction): String? = withContext(Dispatchers.IO) {
        requireAccess()
        val existing = store.readAll()
        if (containsExternalId(CsvFormat.parse(existing), tx.externalId)) return@withContext null

        val text = StringBuilder()
        when {
            existing.isEmpty() -> text.append(CsvFormat.line(HEADER)).append(CsvFormat.NEWLINE)
            // A file that was edited by hand may end without a line break; start the new row on its own line.
            !existing.endsWith("\n") -> text.append(CsvFormat.NEWLINE)
        }
        text.append(CsvFormat.line(tx.toCsvRow(zone))).append(CsvFormat.NEWLINE)
        store.append(text.toString())
        null
    }

    private fun requireAccess() {
        check(store.hasAccess()) { "The CSV file is no longer shared with the app. Choose the file again in the settings." }
    }

    companion object {
        /** The column names, in the order of [toCsvRow]. */
        val HEADER = listOf(
            "external_id", "date", "time", "type", "amount", "currency", "merchant",
            "card_last4", "account", "category", "note", "latitude", "longitude",
        )

        private const val EXTERNAL_ID_COLUMN = 0

        private val DATE = DateTimeFormatter.ISO_LOCAL_DATE
        private val TIME = DateTimeFormatter.ofPattern("HH:mm:ss")

        /** True when a data row of [rows] has [externalId] in the external id column. A header row is skipped. */
        internal fun containsExternalId(rows: List<List<String>>, externalId: String): Boolean {
            val hasHeader = rows.firstOrNull()?.firstOrNull() == HEADER.first()
            return rows.drop(if (hasHeader) 1 else 0).any { it.getOrNull(EXTERNAL_ID_COLUMN) == externalId }
        }

        /**
         * The fields of one row, in [HEADER] order. The amount is signed: income is positive, and expenses and
         * transfer legs are negative. The type column says which kind it is.
         */
        internal fun OutgoingTransaction.toCsvRow(zone: ZoneId): List<String> {
            val local = Instant.ofEpochMilli(occurredAt).atZone(zone)
            val signed = if (type == TxType.INCOME) amount else amount.negate()
            return listOf(
                externalId,
                local.format(DATE),
                local.format(TIME),
                type.name,
                signed.toPlainString(),
                currency,
                merchant.orEmpty(),
                cardLast4.orEmpty(),
                accountId.orEmpty(),
                categoryId.orEmpty(),
                note.orEmpty(),
                location?.latitude?.let { BigDecimal.valueOf(it).toPlainString() }.orEmpty(),
                location?.longitude?.let { BigDecimal.valueOf(it).toPlainString() }.orEmpty(),
            )
        }
    }
}
