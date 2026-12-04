package com.example.moneymatterconnector.destination.notion

import com.example.moneymatterconnector.destination.DestinationMemo
import com.example.moneymatterconnector.destination.DestinationType
import com.example.moneymatterconnector.destination.FieldKind
import com.example.moneymatterconnector.destination.missingRequiredFields
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotionProviderTest {

    private val provider = NotionProvider()

    private val noMemo = object : DestinationMemo {
        override fun get(key: String): String? = null
        override fun put(key: String, value: String?) = Unit
    }

    private val complete = mapOf(
        NotionProvider.KEY_TOKEN to "ntn_test",
        NotionProvider.KEY_DATABASE to "ds-1",
        NotionProvider.KEY_TITLE to "title",
        NotionProvider.KEY_AMOUNT to "amt1",
        NotionProvider.KEY_DATE to "dt01",
        NotionProvider.KEY_REFERENCE to "ref1",
    )

    @Test
    fun theTokenDatabaseAndFourRolesAreRequiredAndTheAccountAndCategoryAreNot() {
        assertEquals(
            listOf(
                NotionProvider.KEY_TOKEN,
                NotionProvider.KEY_DATABASE,
                NotionProvider.KEY_TITLE,
                NotionProvider.KEY_AMOUNT,
                NotionProvider.KEY_DATE,
                NotionProvider.KEY_REFERENCE,
            ),
            missingRequiredFields(provider.fields, emptyMap()).map { it.key },
        )
        assertTrue(missingRequiredFields(provider.fields, complete).isEmpty())
    }

    @Test
    fun theTokenIsASecretAndTheMappingsAreChoicesFromTheService() {
        assertEquals(FieldKind.SECRET, provider.fields.single { it.key == NotionProvider.KEY_TOKEN }.kind)
        assertEquals(FieldKind.REMOTE_CHOICE, provider.fields.single { it.key == NotionProvider.KEY_DATABASE }.kind)
        assertEquals(FieldKind.REMOTE_CHOICE, provider.fields.single { it.key == NotionProvider.KEY_REFERENCE }.kind)
        assertEquals(FieldKind.LOCAL_LIST, provider.fields.single { it.key == NotionProvider.KEY_ACCOUNTS }.kind)
        assertEquals(FieldKind.LOCAL_LIST, provider.fields.single { it.key == NotionProvider.KEY_CATEGORIES }.kind)
    }

    @Test
    fun theCapabilitiesAreRemoteListsWithoutARequiredAccount() {
        assertEquals(DestinationType.NOTION, provider.type)
        assertTrue(provider.capabilities.remoteAccounts)
        assertTrue(provider.capabilities.remoteCategories)
        assertFalse(provider.capabilities.requiresAccount)
        assertFalse(provider.capabilities.supportsLocation)
    }

    @Test
    fun createBuildsADestinationOfTheNotionType() {
        val destination = provider.create(complete, noMemo)

        assertEquals(DestinationType.NOTION, destination.type)
        assertEquals(provider.capabilities, destination.capabilities)
    }

    @Test
    fun eachRoleOffersOnlyThePropertyTypesItCanWrite() {
        val schema = listOf(
            NotionProperty("title", "Merchant", "title", emptyList()),
            NotionProperty("amt1", "Amount", "number", emptyList()),
            NotionProperty("cat1", "Category", "select", listOf("Food")),
            NotionProperty("txt1", "Note", "rich_text", emptyList()),
            NotionProperty("dt01", "Date", "date", emptyList()),
        )

        assertEquals(listOf("title"), NotionProvider.propertyChoices(NotionProvider.KEY_TITLE, schema).map { it.id })
        assertEquals(listOf("amt1"), NotionProvider.propertyChoices(NotionProvider.KEY_AMOUNT, schema).map { it.id })
        assertEquals(listOf("dt01"), NotionProvider.propertyChoices(NotionProvider.KEY_DATE, schema).map { it.id })
        assertEquals(listOf("cat1", "txt1"), NotionProvider.propertyChoices(NotionProvider.KEY_CATEGORY, schema).map { it.id })
        assertEquals(listOf("Category", "Note"), NotionProvider.propertyChoices(NotionProvider.KEY_CATEGORY, schema).map { it.label })
        assertTrue(NotionProvider.propertyChoices(NotionProvider.KEY_TOKEN, schema).isEmpty())
    }

    @Test
    fun optionsAreNotLoadedWithoutATokenOrWithoutADatabase() = runBlocking {
        // No request is made in these cases, so they run without a server.
        assertTrue(provider.options(NotionProvider.KEY_DATABASE, emptyMap()).isEmpty())
        assertTrue(provider.options(NotionProvider.KEY_TITLE, mapOf(NotionProvider.KEY_TOKEN to "t")).isEmpty())
    }
}
