package com.example.moneymatterconnector.destination

import com.example.moneymatterconnector.net.Account
import com.example.moneymatterconnector.net.Category
import com.example.moneymatterconnector.net.LenientJson
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

/**
 * What the destination layer needs from storage. [com.example.moneymatterconnector.data.Settings] implements it
 * with encrypted preferences; tests use an in-memory copy.
 */
interface DestinationSettings {
    /** The destination transactions are sent to now. */
    var activeDestination: DestinationType

    /**
     * The random id of this install, made on the first call and kept after that. It is part of every external id.
     * See [OutgoingTransaction.externalId].
     */
    fun installId(): String

    /** Emits the active destination now, and again after each change. */
    val activeDestinationChanges: Flow<DestinationType>

    /** The saved form values of one destination. Empty when it was never set up. */
    fun config(type: DestinationType): Map<String, String>

    /** Saves the form values. Facts remembered by the destination are forgotten, since they belonged to the old values. */
    fun saveConfig(type: DestinationType, values: Map<String, String>)

    /**
     * Deletes the saved form values and the facts remembered for the destination. The catalog and the default
     * account are kept, so the picks come back when the values are entered again.
     */
    fun clearConfig(type: DestinationType)

    /** The catalog from the last successful connection. */
    fun catalog(type: DestinationType): Catalog
    fun saveCatalog(type: DestinationType, catalog: Catalog)

    fun defaultAccountId(type: DestinationType): String?
    fun setDefaultAccountId(type: DestinationType, accountId: String?)

    fun memoValue(type: DestinationType, key: String): String?
    fun setMemoValue(type: DestinationType, key: String, value: String?)
}

/** Storage keys for one destination's values. Each key starts with `dest.<type>.`. */
object DestinationKeys {
    const val ACTIVE = "active_destination"

    fun config(type: DestinationType) = "dest.${type.name}.config"
    fun accounts(type: DestinationType) = "dest.${type.name}.accounts"
    fun categories(type: DestinationType) = "dest.${type.name}.categories"
    fun defaultAccount(type: DestinationType) = "dest.${type.name}.default_account"
    fun memo(type: DestinationType) = "dest.${type.name}.memo"
}

/** JSON for the string maps and lists kept in storage. */
object DestinationJson {
    private val map = MapSerializer(String.serializer(), String.serializer())
    private val accounts = ListSerializer(Account.serializer())
    private val categories = ListSerializer(Category.serializer())

    fun encodeMap(values: Map<String, String>): String = LenientJson.encodeToString(map, values)
    fun decodeMap(raw: String?): Map<String, String> =
        raw?.let { runCatching { LenientJson.decodeFromString(map, it) }.getOrNull() }.orEmpty()

    fun encodeAccounts(list: List<Account>): String = LenientJson.encodeToString(accounts, list)
    fun decodeAccounts(raw: String?): List<Account> =
        raw?.let { runCatching { LenientJson.decodeFromString(accounts, it) }.getOrNull() }.orEmpty()

    fun encodeCategories(list: List<Category>): String = LenientJson.encodeToString(categories, list)
    fun decodeCategories(raw: String?): List<Category> =
        raw?.let { runCatching { LenientJson.decodeFromString(categories, it) }.getOrNull() }.orEmpty()
}
