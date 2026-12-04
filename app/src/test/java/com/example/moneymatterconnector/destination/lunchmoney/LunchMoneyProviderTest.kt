package com.example.moneymatterconnector.destination.lunchmoney

import com.example.moneymatterconnector.destination.DestinationMemo
import com.example.moneymatterconnector.destination.DestinationType
import com.example.moneymatterconnector.destination.FieldKind
import com.example.moneymatterconnector.destination.missingRequiredFields
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LunchMoneyProviderTest {

    private val provider = LunchMoneyProvider()

    private val noMemo = object : DestinationMemo {
        override fun get(key: String): String? = null
        override fun put(key: String, value: String?) = Unit
    }

    @Test
    fun theAccessTokenIsTheOnlyFieldAndItIsRequiredSecret() {
        assertEquals(listOf(LunchMoneyProvider.KEY_TOKEN), provider.fields.map { it.key })
        assertEquals(FieldKind.SECRET, provider.fields.single().kind)
        assertEquals(
            listOf(LunchMoneyProvider.KEY_TOKEN),
            missingRequiredFields(provider.fields, emptyMap()).map { it.key },
        )
        assertTrue(missingRequiredFields(provider.fields, mapOf(LunchMoneyProvider.KEY_TOKEN to "t")).isEmpty())
    }

    @Test
    fun accountsAndCategoriesAreRemoteAndAnAccountIsRequired() {
        assertTrue(provider.capabilities.remoteAccounts)
        assertTrue(provider.capabilities.remoteCategories)
        assertTrue(provider.capabilities.requiresAccount)
        assertFalse(provider.capabilities.supportsLocation)
    }

    @Test
    fun createBuildsADestinationForTheLunchMoneyType() {
        val destination = provider.create(mapOf(LunchMoneyProvider.KEY_TOKEN to " token-value "), noMemo)

        assertEquals(DestinationType.LUNCH_MONEY, destination.type)
        assertEquals(provider.capabilities, destination.capabilities)
    }

    @Test
    fun thereAreNoRemoteChoicesToLoad() = runBlocking {
        assertTrue(provider.options(LunchMoneyProvider.KEY_TOKEN, mapOf(LunchMoneyProvider.KEY_TOKEN to "t")).isEmpty())
    }
}
