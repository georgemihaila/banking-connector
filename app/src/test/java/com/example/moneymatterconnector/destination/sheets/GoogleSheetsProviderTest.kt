package com.example.moneymatterconnector.destination.sheets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleSheetsProviderTest {

    @Test
    fun theTypedListsBecomeTheCatalogWithoutDuplicates() {
        val catalog = GoogleSheetsProvider.catalogOf(
            mapOf(
                GoogleSheetsProvider.KEY_ACCOUNTS to "Bank\n Bank \nCash\n\n",
                GoogleSheetsProvider.KEY_CATEGORIES to "Food\nFood",
            ),
        )

        assertEquals(listOf("Bank", "Cash"), catalog.accounts.map { it.id })
        assertEquals(listOf("Bank", "Cash"), catalog.accounts.map { it.name })
        assertEquals(listOf("Food"), catalog.categories.map { it.id })
    }

    @Test
    fun missingListsGiveAnEmptyCatalog() {
        val catalog = GoogleSheetsProvider.catalogOf(emptyMap())

        assertEquals(emptyList<String>(), catalog.accounts.map { it.id })
        assertEquals(emptyList<String>(), catalog.categories.map { it.id })
    }

    @Test
    fun theSheetsDestinationNeedsNoAccountAndWritesLocation() {
        assertFalse(GoogleSheetsProvider.CAPABILITIES.requiresAccount)
        assertFalse(GoogleSheetsProvider.CAPABILITIES.remoteAccounts)
        assertTrue(GoogleSheetsProvider.CAPABILITIES.supportsLocation)
    }

    @Test
    fun theSignInScopeIsDriveFileOnly() {
        assertEquals("https://www.googleapis.com/auth/drive.file", SheetsSignIn.DRIVE_FILE)
    }
}
