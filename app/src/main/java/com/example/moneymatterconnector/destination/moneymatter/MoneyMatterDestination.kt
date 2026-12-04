package com.example.moneymatterconnector.destination.moneymatter

import com.example.moneymatterconnector.destination.Capabilities
import com.example.moneymatterconnector.destination.Catalog
import com.example.moneymatterconnector.destination.Destination
import com.example.moneymatterconnector.destination.DestinationMemo
import com.example.moneymatterconnector.destination.DestinationType
import com.example.moneymatterconnector.destination.OutgoingTransaction

/**
 * A MoneyMatter (budget-tracker) server, reached with email and password. The "Auto-imported" tag is looked up
 * once and remembered in [memo], which is cleared when the settings are saved.
 */
class MoneyMatterDestination(
    private val baseUrl: String,
    private val email: String,
    private val password: String,
    private val memo: DestinationMemo,
) : Destination {

    override val type: DestinationType = DestinationType.MONEYMATTER

    override val capabilities = Capabilities(
        remoteAccounts = true,
        remoteCategories = true,
        requiresAccount = true,
        supportsLocation = true,
    )

    /** Signs in, then reads the accounts and categories. */
    override suspend fun connect(): Catalog {
        val client = client()
        client.signIn()
        return Catalog(client.accounts(), client.categories())
    }

    /** Reads the accounts, which proves both the address and the login. */
    override suspend fun ping() {
        client().accounts()
    }

    override suspend fun send(tx: OutgoingTransaction): String? {
        val accountId = requireNotNull(tx.accountId) { "No account is chosen for this transaction" }
        val client = client()
        val tagId = memo.get(TAG_MEMO) ?: client.ensureAutoImportTag().also { memo.put(TAG_MEMO, it) }
        return client.createTransaction(tx, accountId, tagId)
    }

    private fun client() = MoneyMatterClient(baseUrl, email, password)

    companion object {
        /** Memo key for the id of the "Auto-imported" tag on the server. */
        const val TAG_MEMO = "auto_import_tag_id"
    }
}
