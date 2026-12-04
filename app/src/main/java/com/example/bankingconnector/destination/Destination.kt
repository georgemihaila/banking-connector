package com.example.bankingconnector.destination

import com.example.bankingconnector.data.TxType
import com.example.bankingconnector.net.Account
import com.example.bankingconnector.net.Category
import java.math.BigDecimal
import java.security.SecureRandom

/** What a destination can do, so the app shows and asks only for what applies to it. */
data class Capabilities(
    /** The accounts and categories come from the service itself. False means the user types them in. */
    val remoteAccounts: Boolean,
    val remoteCategories: Boolean,
    /** A transaction cannot be sent without an account. */
    val requiresAccount: Boolean,
    /** The destination can store where the phone was. */
    val supportsLocation: Boolean,
    /** The service can delete a transaction that was sent to it. See [Destination.deleteRemote]. */
    val supportsRemoteDelete: Boolean = false,
)

/** The accounts and categories a destination offers. Ids are the ids the service uses, or the names for local lists. */
data class Catalog(val accounts: List<Account> = emptyList(), val categories: List<Category> = emptyList()) {
    companion object {
        val EMPTY = Catalog()
    }
}

data class GeoPoint(val latitude: Double, val longitude: Double)

/** Makes the random id of one app install: 10 lowercase letters or digits. See [OutgoingTransaction.externalId]. */
fun newInstallId(random: SecureRandom = SecureRandom()): String {
    val alphabet = "abcdefghijklmnopqrstuvwxyz0123456789"
    return String(CharArray(10) { alphabet[random.nextInt(alphabet.length)] })
}

/**
 * One transaction ready to send. [externalId] is stable for the transaction, so a retry after a timeout
 * can be recognised by the destination (YNAB import id, Firefly external id, and so on) and not duplicated.
 */
data class OutgoingTransaction(
    val id: Long,
    /** The random id of this install. Keeps ids unique across reinstalls, when the local row ids start again. */
    val installId: String,
    val type: TxType,
    val amountMinor: Long,
    val currency: String,
    val merchant: String?,
    val cardLast4: String?,
    val occurredAt: Long,
    val accountId: String?,
    val categoryId: String?,
    /** The original notification text, when there is one. Each destination truncates it to its own limit. */
    val note: String?,
    val location: GeoPoint?,
) {
    /**
     * `mmc-<installId>-<id>`: at most 34 characters (a row id is a positive Long of at most 19 digits), within the
     * 36 that YNAB allows for an import id. A retry of the same row in the same install gives the same key.
     */
    val externalId: String get() = "mmc-$installId-$id"

    /** The amount in major units, with two decimals (the currency assumption the app has always made). */
    val amount: BigDecimal get() = BigDecimal(amountMinor).movePointLeft(2)
}

/**
 * A configured destination, ready to use. [send] returns the id the service gave the transaction, or null
 * when the service did not return one. It throws [com.example.bankingconnector.net.HttpStatusException]
 * when the service refused, and an IOException when it could not be reached.
 */
interface Destination {
    val type: DestinationType
    val capabilities: Capabilities

    /** Checks the credentials and returns the accounts and categories. Empty when the service has none. */
    suspend fun connect(): Catalog

    /** A cheap check for the Home status. Defaults to [connect]. */
    suspend fun ping() {
        connect()
    }

    suspend fun send(tx: OutgoingTransaction): String?

    /** Deletes the transaction the service stored under [remoteId]. Only destinations with [Capabilities.supportsRemoteDelete] have it. */
    suspend fun deleteRemote(remoteId: String) {
        throw UnsupportedOperationException("This destination cannot delete transactions")
    }
}
