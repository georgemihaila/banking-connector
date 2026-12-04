package com.example.moneymatterconnector.destination.csv

import org.junit.Assert.assertEquals
import org.junit.Test

class CsvProviderTest {

    @Test
    fun theTypedListsBecomeTheCatalogWithoutDuplicates() {
        val catalog = CsvProvider.catalogOf(
            mapOf(
                CsvProvider.KEY_ACCOUNTS to "Bank\n Bank \nCash\n\n",
                CsvProvider.KEY_CATEGORIES to "Food\nFood",
            ),
        )

        assertEquals(listOf("Bank", "Cash"), catalog.accounts.map { it.id })
        assertEquals(listOf("Bank", "Cash"), catalog.accounts.map { it.name })
        assertEquals(listOf("Food"), catalog.categories.map { it.id })
    }

    @Test
    fun missingListsGiveAnEmptyCatalog() {
        val catalog = CsvProvider.catalogOf(emptyMap())

        assertEquals(emptyList<String>(), catalog.accounts.map { it.id })
        assertEquals(emptyList<String>(), catalog.categories.map { it.id })
    }
}
