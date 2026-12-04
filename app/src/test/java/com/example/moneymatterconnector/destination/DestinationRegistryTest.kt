package com.example.moneymatterconnector.destination

import com.example.moneymatterconnector.FakeDestinationSettings
import com.example.moneymatterconnector.destination.moneymatter.MoneyMatterDestination
import com.example.moneymatterconnector.destination.moneymatter.MoneyMatterProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class DestinationRegistryTest {

    private val settings = FakeDestinationSettings()
    private val registry = DestinationRegistry(
        providers = mapOf(DestinationType.MONEYMATTER to MoneyMatterProvider()),
        settings = settings,
    )

    private val complete = mapOf(
        MoneyMatterProvider.KEY_URL to "http://example.test:8080",
        MoneyMatterProvider.KEY_EMAIL to "user@example.com",
        MoneyMatterProvider.KEY_PASSWORD to "not-a-real-password",
    )

    @Test
    fun aDestinationWithAMissingRequiredFieldIsNotConfigured() {
        settings.saveConfig(DestinationType.MONEYMATTER, complete - MoneyMatterProvider.KEY_EMAIL)

        assertFalse(registry.isConfigured(DestinationType.MONEYMATTER))
        assertNull(registry.forType(DestinationType.MONEYMATTER))
    }

    @Test
    fun aDestinationWithEveryRequiredFieldIsBuiltFromItsSettings() {
        settings.saveConfig(DestinationType.MONEYMATTER, complete)

        assertTrue(registry.isConfigured(DestinationType.MONEYMATTER))
        val destination = registry.forType(DestinationType.MONEYMATTER)
        assertTrue(destination is MoneyMatterDestination)
        assertEquals(DestinationType.MONEYMATTER, destination!!.type)
    }

    @Test
    fun typesWithoutAProviderAreNeverConfigured() {
        assertFalse(registry.isConfigured(DestinationType.YNAB))
        assertNull(registry.forType(DestinationType.YNAB))
    }

    @Test
    fun theActiveDestinationIsTheOneSelectedInSettings() {
        settings.saveConfig(DestinationType.MONEYMATTER, complete)
        settings.activeDestination = DestinationType.MONEYMATTER

        assertEquals(DestinationType.MONEYMATTER, registry.activeType)
        assertTrue(registry.active() is MoneyMatterDestination)
    }

    @Test
    fun outgoingTransactionUsesAStableIdempotencyKeyAndTwoDecimalAmount() {
        val tx = OutgoingTransaction(
            id = 42, installId = "install001", type = com.example.moneymatterconnector.data.TxType.EXPENSE, amountMinor = 1250, currency = "RON",
            merchant = null, cardLast4 = null, occurredAt = 0, accountId = null, categoryId = null, note = null, location = null,
        )

        assertEquals("mmc-install001-42", tx.externalId)
        assertEquals(0, BigDecimal("12.50").compareTo(tx.amount))
    }
}
