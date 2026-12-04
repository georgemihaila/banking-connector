package com.example.moneymatterconnector.destination.actual

import com.example.moneymatterconnector.destination.DestinationMemo
import com.example.moneymatterconnector.destination.DestinationType
import com.example.moneymatterconnector.destination.FieldKind
import com.example.moneymatterconnector.destination.missingRequiredFields
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ActualProviderTest {

    private val provider = ActualProvider()

    private val noMemo = object : DestinationMemo {
        override fun get(key: String): String? = null
        override fun put(key: String, value: String?) = Unit
    }

    private val filled = mapOf(
        ActualProvider.KEY_URL to "http://192.168.1.20:5007",
        ActualProvider.KEY_API_KEY to "key-value",
        ActualProvider.KEY_BUDGET_ID to "5b1f0c2e-1111-2222-3333-444455556666",
    )

    @Test
    fun theAddressKeyAndBudgetAreRequiredButTheEncryptionPasswordIsNot() {
        assertEquals(
            listOf(ActualProvider.KEY_URL, ActualProvider.KEY_API_KEY, ActualProvider.KEY_BUDGET_ID),
            missingRequiredFields(provider.fields, emptyMap()).map { it.key },
        )
        assertTrue(missingRequiredFields(provider.fields, filled).isEmpty())
    }

    @Test
    fun theFieldKindsMatchWhatEachValueIs() {
        fun kindOf(key: String) = provider.fields.single { it.key == key }.kind

        assertEquals(FieldKind.URL, kindOf(ActualProvider.KEY_URL))
        assertEquals(FieldKind.SECRET, kindOf(ActualProvider.KEY_API_KEY))
        assertEquals(FieldKind.TEXT, kindOf(ActualProvider.KEY_BUDGET_ID))
        assertEquals(FieldKind.SECRET, kindOf(ActualProvider.KEY_ENCRYPTION_PASSWORD))
        assertFalse(provider.fields.single { it.key == ActualProvider.KEY_ENCRYPTION_PASSWORD }.required)
    }

    @Test
    fun accountsAndCategoriesAreRemoteAndAnAccountIsRequired() {
        assertTrue(provider.capabilities.remoteAccounts)
        assertTrue(provider.capabilities.remoteCategories)
        assertTrue(provider.capabilities.requiresAccount)
        assertFalse(provider.capabilities.supportsLocation)
    }

    @Test
    fun createBuildsAnActualDestination() {
        val destination = provider.create(filled, noMemo)

        assertEquals(DestinationType.ACTUAL, destination.type)
        assertEquals(provider.capabilities, destination.capabilities)
    }

    @Test
    fun aTrailingSlashOnTheAddressIsIgnored() {
        assertEquals(
            ActualApi.parseWrapperUrl("http://192.168.1.20:5007"),
            ActualApi.parseWrapperUrl(" http://192.168.1.20:5007/ "),
        )
    }

    @Test
    fun anAddressWithoutAnHttpSchemeIsRefusedWithAMessageThatSaysWhatToFix() {
        try {
            provider.create(filled + (ActualProvider.KEY_URL to "192.168.1.20:5007"), noMemo)
            fail("Expected an address without a scheme to be refused")
        } catch (error: IllegalArgumentException) {
            assertTrue(error.message!!.contains("http://"))
        }
    }
}
