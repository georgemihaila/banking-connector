package com.example.moneymatterconnector.destination

import com.example.moneymatterconnector.destination.moneymatter.MoneyMatterDestination

/**
 * Moves the MoneyMatter settings saved before destinations existed (the server, login, cached lists, default
 * account and tag) into the MoneyMatter destination's keys. Pure Kotlin, so it can be tested without Android.
 */
object LegacyMigration {
    /** Set once the move has run, so it never runs twice. */
    const val MARKER_KEY = "destinations_migrated"

    private const val LEGACY_SERVER = "server"
    private const val LEGACY_EMAIL = "email"
    private const val LEGACY_PASSWORD = "password"
    private const val LEGACY_ACCOUNTS = "accounts"
    private const val LEGACY_CATEGORIES = "categories"
    private const val LEGACY_DEFAULT_ACCOUNT = "default_account"
    private const val LEGACY_AUTO_TAG = "auto_import_tag_id"

    /** Every legacy key that the move reads and then removes. */
    val LEGACY_KEYS = listOf(
        LEGACY_SERVER, LEGACY_EMAIL, LEGACY_PASSWORD, LEGACY_ACCOUNTS,
        LEGACY_CATEGORIES, LEGACY_DEFAULT_ACCOUNT, LEGACY_AUTO_TAG,
    )

    /**
     * The writes that move [legacy] (the legacy values, keyed by legacy key) into the new keys. A null value
     * means remove the key. Returns nothing when there was nothing to move.
     */
    fun plan(legacy: Map<String, String>): Map<String, String?> {
        if (legacy.keys.none { it in LEGACY_KEYS }) return emptyMap()
        val type = DestinationType.MONEYMATTER
        val changes = linkedMapOf<String, String?>()

        val config = linkedMapOf<String, String>()
        legacy[LEGACY_SERVER]?.let { config["url"] = it }
        legacy[LEGACY_EMAIL]?.let { config["email"] = it }
        legacy[LEGACY_PASSWORD]?.let { config["password"] = it }
        if (config.isNotEmpty()) changes[DestinationKeys.config(type)] = DestinationJson.encodeMap(config)

        legacy[LEGACY_ACCOUNTS]?.let { changes[DestinationKeys.accounts(type)] = it }
        legacy[LEGACY_CATEGORIES]?.let { changes[DestinationKeys.categories(type)] = it }
        legacy[LEGACY_DEFAULT_ACCOUNT]?.let { changes[DestinationKeys.defaultAccount(type)] = it }
        legacy[LEGACY_AUTO_TAG]?.let {
            changes[DestinationKeys.memo(type)] = DestinationJson.encodeMap(mapOf(MoneyMatterDestination.TAG_MEMO to it))
        }

        changes[DestinationKeys.ACTIVE] = type.name
        LEGACY_KEYS.forEach { changes[it] = null }
        return changes
    }
}
