package com.example.moneymatterconnector.destination.firefly

import com.example.moneymatterconnector.destination.DestinationMemo
import com.example.moneymatterconnector.destination.DestinationType
import com.example.moneymatterconnector.destination.FieldKind
import com.example.moneymatterconnector.destination.missingRequiredFields
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FireflyProviderTest {

    private val provider = FireflyProvider()

    private val noMemo = object : DestinationMemo {
        override fun get(key: String): String? = null
        override fun put(key: String, value: String?) = Unit
    }

    @Test
    fun theAddressAndTheTokenAreBothRequired() {
        assertEquals(
            listOf(FireflyProvider.KEY_URL, FireflyProvider.KEY_TOKEN),
            missingRequiredFields(provider.fields, emptyMap()).map { it.key },
        )
        assertTrue(
            missingRequiredFields(
                provider.fields,
                mapOf(FireflyProvider.KEY_URL to "https://firefly.example.com", FireflyProvider.KEY_TOKEN to "t"),
            ).isEmpty(),
        )
    }

    @Test
    fun theTokenIsASecretField() {
        assertEquals(FieldKind.SECRET, provider.fields.single { it.key == FireflyProvider.KEY_TOKEN }.kind)
    }

    @Test
    fun accountsAndCategoriesAreRemoteAndAnAccountIsRequired() {
        assertTrue(provider.capabilities.remoteAccounts)
        assertTrue(provider.capabilities.remoteCategories)
        assertTrue(provider.capabilities.requiresAccount)
        assertFalse(provider.capabilities.supportsLocation)
    }

    @Test
    fun createBuildsADestinationFromTheSavedValues() {
        val destination = provider.create(
            mapOf(
                FireflyProvider.KEY_URL to "https://firefly.example.com",
                FireflyProvider.KEY_TOKEN to " token-value ",
            ),
            noMemo,
        )

        assertEquals(DestinationType.FIREFLY, destination.type)
        assertEquals(provider.capabilities, destination.capabilities)
    }
}
