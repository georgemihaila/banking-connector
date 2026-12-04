package com.example.bankingconnector.destination.lunchmoney

import com.example.bankingconnector.data.TxType
import com.example.bankingconnector.destination.Catalog
import com.example.bankingconnector.destination.Destination
import com.example.bankingconnector.destination.DestinationType
import com.example.bankingconnector.destination.OutgoingTransaction
import com.example.bankingconnector.net.Account
import com.example.bankingconnector.net.Category
import com.example.bankingconnector.net.LenientJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.ZoneId

/**
 * A Lunch Money account, reached with an access token. Each transaction is inserted one at a time into the chosen
 * manual account, or Plaid account when the id says so. The external id is the idempotency key: Lunch Money reports a
 * repeat in `skipped_duplicates`, so a retry is not a second copy. See docs/destinations/lunchmoney.md.
 */
class LunchMoneyDestination(
    private val api: LunchMoneyApi,
) : Destination {

    override val type: DestinationType = DestinationType.LUNCH_MONEY

    override val capabilities = LunchMoneyProvider.CAPABILITIES

    /** Reads the manual accounts, the Plaid accounts that accept inserts, and the categories. */
    override suspend fun connect(): Catalog = withContext(Dispatchers.IO) {
        val manual = objectsOf(api.get("manual_accounts"), "manual_accounts")
            .filter { it.text("status") != STATUS_CLOSED }
            .mapNotNull { account ->
                val id = account.text("id") ?: return@mapNotNull null
                Account("$MANUAL_PREFIX$id", account.displayName() ?: id)
            }
        // A Plaid account takes inserts only when its "allow transaction modifications" setting is on.
        val plaid = objectsOf(api.get("plaid_accounts"), "plaid_accounts")
            .filter { it.bool("allow_transaction_modifications") && it.text("status") == STATUS_ACTIVE }
            .mapNotNull { account ->
                val id = account.text("id") ?: return@mapNotNull null
                Account("$PLAID_PREFIX$id", account.displayName() ?: id)
            }
        // The default response nests each category under its group. The group itself cannot take a transaction.
        val categories = categoriesOf(objectsOf(api.get("categories"), "categories"), parentId = null)
        Catalog(manual + plaid, categories)
    }

    /** Reads the signed-in user, which proves the token. */
    override suspend fun ping() {
        withContext(Dispatchers.IO) { api.get("me") }
    }

    override suspend fun deleteRemote(remoteId: String) {
        withContext(Dispatchers.IO) { api.delete("transactions/$remoteId") }
    }

    override suspend fun send(tx: OutgoingTransaction): String? = withContext(Dispatchers.IO) {
        val accountId = requireNotNull(tx.accountId) { "No account is chosen for this transaction" }
        val body = buildJsonObject {
            put("transactions", buildJsonArray { add(transactionOf(tx, accountId)) })
        }
        val root = LenientJson.parseToJsonElement(api.post("transactions", body)).jsonObject
        // A repeat of an external id is skipped, and the response gives the transaction that already has it.
        objectsOf(root, "transactions").firstOrNull()?.text("id")
            ?: objectsOf(root, "skipped_duplicates")
                .firstOrNull { it.text("reason") == REASON_DUPLICATE_EXTERNAL_ID }
                ?.text("existing_transaction_id")
    }

    private fun transactionOf(tx: OutgoingTransaction, accountId: String): JsonObject {
        val (accountField, accountNumber) = accountFieldOf(accountId)
        return buildJsonObject {
            put("date", tx.occurredAt.toLunchMoneyDate())
            put("amount", tx.lunchMoneyAmount())
            put("currency", tx.currency.lowercase())
            put(accountField, accountNumber)
            tx.merchant?.trim()?.takeIf { it.isNotEmpty() }?.let { put("payee", it) }
            tx.categoryId?.toIntOrNull()?.let { put("category_id", it) }
            tx.note?.takeIf { it.isNotBlank() }?.let { put("notes", it) }
            put("external_id", tx.externalId)
        }
    }

    companion object {
        /** Prefixes that tell a manual account from a Plaid account, since the two id spaces are separate. */
        const val MANUAL_PREFIX = "manual:"
        const val PLAID_PREFIX = "plaid:"

        private const val STATUS_ACTIVE = "active"
        private const val STATUS_CLOSED = "closed"
        private const val REASON_DUPLICATE_EXTERNAL_ID = "duplicate_external_id"

        /**
         * The amount as a string, with its sign set by the type. Lunch Money uses the bank ledger view: a positive
         * amount is money going out (an expense or a transfer leg), and a negative amount is money coming in. The
         * other destinations in this app use the opposite sign for the same meaning, so this is inverted on purpose.
         */
        fun OutgoingTransaction.lunchMoneyAmount(): String {
            val magnitude = amount.abs().toPlainString()
            return if (type == TxType.INCOME) "-$magnitude" else magnitude
        }

        /** The request field for an account id such as `manual:12` or `plaid:7`, and the numeric id. */
        private fun accountFieldOf(accountId: String): Pair<String, Int> {
            val numeric = when {
                accountId.startsWith(MANUAL_PREFIX) -> "manual_account_id" to accountId.removePrefix(MANUAL_PREFIX)
                accountId.startsWith(PLAID_PREFIX) -> "plaid_account_id" to accountId.removePrefix(PLAID_PREFIX)
                else -> throw IllegalArgumentException("Not a Lunch Money account: $accountId")
            }
            val number = numeric.second.toIntOrNull()
                ?: throw IllegalArgumentException("Not a Lunch Money account: $accountId")
            return numeric.first to number
        }

        /**
         * Flattens the category tree. Groups are skipped (they cannot take a transaction), and their children keep the
         * group as the parent. Archived categories are left out.
         */
        private fun categoriesOf(items: List<JsonObject>, parentId: String?): List<Category> = items.flatMap { item ->
            val id = item.text("id")
            when {
                item.bool("archived") || id == null -> emptyList()
                item.bool("is_group") -> categoriesOf(objectsOf(item, "children"), parentId = id)
                else -> listOf(
                    Category(id = id, name = item.text("name") ?: id, parentId = item.text("group_id") ?: parentId),
                )
            }
        }

        /** The items of a list response. The list sits under [key] in the response object. */
        private fun objectsOf(body: String, key: String): List<JsonObject> =
            objectsOf(LenientJson.parseToJsonElement(body).jsonObject, key)

        private fun objectsOf(parent: JsonObject, key: String): List<JsonObject> =
            (parent[key] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()

        /** The name the user sees: the display name when one is set, else the name. */
        private fun JsonObject.displayName(): String? =
            text("display_name")?.takeIf { it.isNotBlank() } ?: text("name")?.takeIf { it.isNotBlank() }

        /** A string member, or null when it is missing or JSON null. [str] would turn a JSON null into "null". */
        private fun JsonObject.text(key: String): String? =
            (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content

        private fun JsonObject.bool(key: String): Boolean =
            (this[key] as? JsonPrimitive)?.booleanOrNull == true

        /** The day in the device's time zone, as an ISO date (yyyy-MM-dd). */
        private fun Long.toLunchMoneyDate(): String = Instant.ofEpochMilli(this)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
            .toString()
    }
}
