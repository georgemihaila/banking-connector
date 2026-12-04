package com.example.moneymatterconnector.destination.ynab

import com.example.moneymatterconnector.data.TxType
import com.example.moneymatterconnector.destination.Catalog
import com.example.moneymatterconnector.destination.Destination
import com.example.moneymatterconnector.destination.DestinationType
import com.example.moneymatterconnector.destination.OutgoingTransaction
import com.example.moneymatterconnector.net.Account
import com.example.moneymatterconnector.net.Category
import com.example.moneymatterconnector.net.orThrow
import com.example.moneymatterconnector.net.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

/**
 * A YNAB budget (a "plan" in the API). Amounts are milliunits, negative for money going out. Each transaction
 * carries its external id as the import id, so a retry after a timeout is not imported twice. See
 * docs/destinations/ynab.md.
 */
class YnabDestination(
    private val api: YnabApi,
    private val planId: String,
) : Destination {

    override val type: DestinationType = DestinationType.YNAB

    override val capabilities = YnabProvider.CAPABILITIES

    /** Open accounts and usable categories of the budget. Categories keep their group as the parent. */
    override suspend fun connect(): Catalog = withContext(Dispatchers.IO) {
        val accounts = dataOf(api.get("plans/$planId/accounts")).objects("accounts")
            .filter { !it.bool("closed") && !it.bool("deleted") }
            .mapNotNull { account ->
                val id = account.str("id") ?: return@mapNotNull null
                Account(id, account.str("name") ?: id)
            }
        val categories = dataOf(api.get("plans/$planId/categories")).objects("category_groups")
            // The internal group holds the Ready to Assign and credit card payment categories, which cannot take a
            // transaction, so it is left out with hidden and deleted groups.
            .filter { !it.bool("deleted") && !it.bool("hidden") && !it.bool("internal") }
            .flatMap { group ->
                val groupId = group.str("id")
                group.objects("categories")
                    .filter { !it.bool("deleted") && !it.bool("hidden") }
                    .mapNotNull { category ->
                        val id = category.str("id") ?: return@mapNotNull null
                        Category(id = id, name = category.str("name") ?: id, parentId = groupId)
                    }
            }
        Catalog(accounts, categories)
    }

    /** Lists the budgets, which proves the token. */
    override suspend fun ping() {
        withContext(Dispatchers.IO) { api.get("plans") }
    }

    override suspend fun send(tx: OutgoingTransaction): String? = withContext(Dispatchers.IO) {
        val accountId = requireNotNull(tx.accountId) { "No account is chosen for this transaction" }
        val body = buildJsonObject { put("transaction", transactionOf(tx, accountId)) }
        val response = api.post("plans/$planId/transactions", body)
        // The import id is already used on this account: an earlier attempt stored it. That is not a second copy.
        if (response.code == HTTP_CONFLICT) return@withContext null
        val data = dataOf(response.orThrow("YNAB"))
        if (tx.externalId in data.strings("duplicate_import_ids")) return@withContext null
        data.strings("transaction_ids").firstOrNull()
    }

    private fun transactionOf(tx: OutgoingTransaction, accountId: String): JsonObject = buildJsonObject {
        put("account_id", accountId)
        put("date", tx.occurredAt.toYnabDate())
        put("amount", tx.milliunits())
        tx.merchant?.trim()?.takeIf { it.isNotEmpty() }?.let { put("payee_name", it.take(MAX_PAYEE_NAME)) }
        tx.categoryId?.takeIf { it.isNotBlank() }?.let { put("category_id", it) }
        tx.note?.take(MAX_MEMO)?.takeIf { it.isNotBlank() }?.let { put("memo", it) }
        put("import_id", tx.externalId)
    }

    companion object {
        /** YNAB keeps amounts as integers in thousandths. One cent is ten milliunits. */
        private const val MILLIUNITS_PER_MINOR = 10L

        /** Money going out is negative. Income is positive. A transfer leg is an outflow, as in the other destinations. */
        fun OutgoingTransaction.milliunits(): Long {
            val magnitude = abs(amountMinor) * MILLIUNITS_PER_MINOR
            return if (type == TxType.INCOME) magnitude else -magnitude
        }

        /** The day in the device's time zone, as YNAB's ISO date. */
        private fun Long.toYnabDate(): String = Instant.ofEpochMilli(this)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
            .toString()

        /** YNAB's payee_name limit. */
        const val MAX_PAYEE_NAME = 200

        /** YNAB's memo limit. */
        const val MAX_MEMO = 500

        private const val HTTP_CONFLICT = 409
    }
}
