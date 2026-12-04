package com.example.moneymatterconnector.destination

import com.example.moneymatterconnector.R
import org.junit.Assert.assertEquals
import org.junit.Test

class ConfigValuesTest {

    private val fields = listOf(
        ConfigField("url", R.string.destination_name_ynab, FieldKind.URL),
        ConfigField("name", R.string.destination_name_ynab, FieldKind.TEXT),
        ConfigField("secret", R.string.destination_name_ynab, FieldKind.SECRET),
        ConfigField("accounts", R.string.destination_name_ynab, FieldKind.LOCAL_LIST, required = false),
    )

    @Test
    fun localListKeepsEachNameOnceAndDropsBlanks() {
        assertEquals("Bank\nCash", LocalList.encode(listOf(" Bank ", "", "Bank", "Cash", "   ")))
    }

    @Test
    fun localListReadsBackTheNamesItWrote() {
        assertEquals(listOf("Bank", "Cash"), LocalList.decode("Bank\n\n Cash \n"))
        assertEquals(emptyList<String>(), LocalList.decode(null))
        assertEquals(listOf("Food, groceries"), LocalList.decode(LocalList.encode(listOf("Food, groceries"))))
    }

    @Test
    fun urlsLoseSpacesAndTrailingSlashButSecretsAreKeptAsTyped() {
        val normalized = normalizeConfigValues(
            fields,
            mapOf("url" to " http://example.test:8080/ ", "name" to " Me ", "secret" to " pw "),
        )
        assertEquals("http://example.test:8080", normalized["url"])
        assertEquals("Me", normalized["name"])
        assertEquals(" pw ", normalized["secret"])
    }

    @Test
    fun onlyRequiredFieldsWithoutAValueAreMissing() {
        val missing = missingRequiredFields(fields, mapOf("url" to "http://example.test", "name" to "  "))
        assertEquals(listOf("name", "secret"), missing.map { it.key })
    }
}
