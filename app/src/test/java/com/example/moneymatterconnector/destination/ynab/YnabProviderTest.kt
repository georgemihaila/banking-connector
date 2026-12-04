package com.example.moneymatterconnector.destination.ynab

import com.example.moneymatterconnector.destination.DestinationMemo
import com.example.moneymatterconnector.destination.DestinationType
import com.example.moneymatterconnector.destination.FieldKind
import com.example.moneymatterconnector.destination.missingRequiredFields
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YnabProviderTest {

    private val provider = YnabProvider()

    private val noMemo = object : DestinationMemo {
        override fun get(key: String): String? = null
        override fun put(key: String, value: String?) = Unit
    }

    @Test
    fun theTokenAndTheBudgetAreBothRequired() {
        assertEquals(
            listOf(YnabProvider.KEY_TOKEN, YnabProvider.KEY_BUDGET),
            missingRequiredFields(provider.fields, emptyMap()).map { it.key },
        )
        assertTrue(
            missingRequiredFields(
                provider.fields,
                mapOf(YnabProvider.KEY_TOKEN to "t", YnabProvider.KEY_BUDGET to "plan-1"),
            ).isEmpty(),
        )
    }

    @Test
    fun theTokenIsASecretAndTheBudgetIsAChoiceFromTheService() {
        assertEquals(FieldKind.SECRET, provider.fields.single { it.key == YnabProvider.KEY_TOKEN }.kind)
        assertEquals(FieldKind.REMOTE_CHOICE, provider.fields.single { it.key == YnabProvider.KEY_BUDGET }.kind)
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
            mapOf(YnabProvider.KEY_TOKEN to " token-value ", YnabProvider.KEY_BUDGET to "plan-1"),
            noMemo,
        )

        assertEquals(DestinationType.YNAB, destination.type)
        assertEquals(provider.capabilities, destination.capabilities)
    }

    @Test
    fun budgetOptionsAreNotLoadedWithoutATokenOrForAnotherField() = runBlocking {
        // No request is made in either case, so these run without a server.
        assertTrue(provider.options(YnabProvider.KEY_BUDGET, emptyMap()).isEmpty())
        assertTrue(provider.options(YnabProvider.KEY_TOKEN, mapOf(YnabProvider.KEY_TOKEN to "t")).isEmpty())
    }
}
