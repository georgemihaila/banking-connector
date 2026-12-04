package com.example.moneymatterconnector.destination

import com.example.moneymatterconnector.destination.moneymatter.MoneyMatterProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyMigrationTest {

    private val legacy = mapOf(
        "server" to "http://192.168.1.5:8080",
        "email" to "user@example.com",
        "password" to "not-a-real-password",
        "accounts" to """[{"id":"bank","name":"Bank"}]""",
        "categories" to """[{"id":"food","name":"Food"}]""",
        "default_account" to "bank",
        "auto_import_tag_id" to "tag-1",
    )

    /** Applies the planned writes to a copy of [before], the way the settings do. */
    private fun apply(before: Map<String, String>, changes: Map<String, String?>): Map<String, String> {
        val after = before.toMutableMap()
        changes.forEach { (key, value) -> if (value == null) after.remove(key) else after[key] = value }
        return after
    }

    @Test
    fun legacyValuesMoveIntoTheMoneyMatterKeys() {
        val changes = LegacyMigration.plan(legacy)
        val after = apply(legacy, changes)

        val config = DestinationJson.decodeMap(after[DestinationKeys.config(DestinationType.MONEYMATTER)])
        assertEquals("http://192.168.1.5:8080", config[MoneyMatterProvider.KEY_URL])
        assertEquals("user@example.com", config[MoneyMatterProvider.KEY_EMAIL])
        assertEquals("not-a-real-password", config[MoneyMatterProvider.KEY_PASSWORD])
        assertEquals(legacy["accounts"], after[DestinationKeys.accounts(DestinationType.MONEYMATTER)])
        assertEquals(legacy["categories"], after[DestinationKeys.categories(DestinationType.MONEYMATTER)])
        assertEquals("bank", after[DestinationKeys.defaultAccount(DestinationType.MONEYMATTER)])
        val memo = DestinationJson.decodeMap(after[DestinationKeys.memo(DestinationType.MONEYMATTER)])
        assertEquals("tag-1", memo["auto_import_tag_id"])
        assertEquals("MONEYMATTER", after[DestinationKeys.ACTIVE])
    }

    @Test
    fun legacyKeysAreRemovedAfterTheMove() {
        val after = apply(legacy, LegacyMigration.plan(legacy))

        LegacyMigration.LEGACY_KEYS.forEach { assertNull(it, after[it]) }
    }

    @Test
    fun runningTheMoveAgainChangesNothing() {
        val once = apply(legacy, LegacyMigration.plan(legacy))

        assertTrue(LegacyMigration.plan(once).isEmpty())
    }

    @Test
    fun nothingToMoveMeansNoWrites() {
        assertTrue(LegacyMigration.plan(emptyMap()).isEmpty())
    }

    @Test
    fun onlyTheServerFieldsMakeAConfig() {
        val changes = LegacyMigration.plan(mapOf("email" to "user@example.com"))

        val config = DestinationJson.decodeMap(changes[DestinationKeys.config(DestinationType.MONEYMATTER)])
        assertEquals(mapOf("email" to "user@example.com"), config)
    }
}
