package com.example.moneymatterconnector.destination.actual

import com.example.moneymatterconnector.data.TxType
import com.example.moneymatterconnector.destination.Catalog
import com.example.moneymatterconnector.destination.Destination
import com.example.moneymatterconnector.destination.DestinationType
import com.example.moneymatterconnector.destination.OutgoingTransaction
import com.example.moneymatterconnector.net.Account
import com.example.moneymatterconnector.net.Category
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

/**
 * An Actual Budget budget, reached through the actual-http-api wrapper. Amounts are integer cents, negative for money
 * going out. The external id goes in `imported_id`, which the import route uses to skip a repeat. See
 * docs/destinations/actual.md.
 */
class ActualDestination(
    private val api: ActualApi,
) : Destination {

    override val type: DestinationType = DestinationType.ACTUAL

    override val capabilities = ActualProvider.CAPABILITIES

    /** The open accounts, and the visible categories with their group as the parent. */
    override suspend fun connect(): Catalog = withContext(Dispatchers.IO) {
        val accounts = dataObjects(api.accounts())
            .filter { !it.bool("closed") }
            .mapNotNull { account ->
                val id = account.text("id") ?: return@mapNotNull null
                Account(id, account.text("name") ?: id)
            }
        val categories = dataObjects(api.categoryGroups())
            .filter { !it.bool("hidden") }
            .flatMap { group ->
                val groupId = group.text("id")
                group.objects("categories")
                    .filter { !it.bool("hidden") }
                    .mapNotNull { category ->
                        val id = category.text("id") ?: return@mapNotNull null
                        Category(id = id, name = category.text("name") ?: id, parentId = groupId)
                    }
            }
        Catalog(accounts, categories)
    }

    /** Reads the account list, which proves the API key and the budget sync id. */
    override suspend fun ping() {
        withContext(Dispatchers.IO) { api.accounts() }
    }

    override suspend fun send(tx: OutgoingTransaction): String? = withContext(Dispatchers.IO) {
        val accountId = requireNotNull(tx.accountId) { "No account is chosen for this transaction" }
        val body = buildJsonObject {
            put("transactions", buildJsonArray { add(transactionOf(tx)) })
            // Keep the merchant as the notification wrote it. The wrapper's default title-cases it.
            put("payeeNameNormalization", PAYEE_AS_WRITTEN)
        }
        val result = dataObject(api.importTransactions(accountId, body))
        // A repeat of the same imported_id matches the transaction that is already there, so it comes back under
        // "updated" rather than "added". Either way the id is the one the budget holds.
        result.strings("added").firstOrNull() ?: result.strings("updated").firstOrNull()
    }

    private fun transactionOf(tx: OutgoingTransaction): JsonObject = buildJsonObject {
        put("date", tx.occurredAt.toActualDate())
        put("amount", tx.actualAmount())
        put("imported_id", tx.externalId)
        tx.merchant?.trim()?.takeIf { it.isNotEmpty() }?.let { put("payee_name", it) }
        tx.categoryId?.takeIf { it.isNotBlank() }?.let { put("category", it) }
        tx.note?.takeIf { it.isNotBlank() }?.let { put("notes", it) }
    }

    companion object {
        /** Passed as `payeeNameNormalization`, which keeps the payee exactly as it was sent. */
        const val PAYEE_AS_WRITTEN = "original"

        /**
         * Actual keeps amounts as integer cents, and money going out is negative. Income is positive. A transfer leg is
         * an outflow, as in the other destinations, so it is negative too.
         */
        fun OutgoingTransaction.actualAmount(): Long {
            val magnitude = abs(amountMinor)
            return if (type == TxType.INCOME) magnitude else -magnitude
        }

        /** The day in the device's time zone, as an ISO date (yyyy-MM-dd). */
        private fun Long.toActualDate(): String = Instant.ofEpochMilli(this)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
            .toString()
    }
}
