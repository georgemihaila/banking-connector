package com.example.moneymatterconnector.destination.webhook

import com.example.moneymatterconnector.data.TxType
import com.example.moneymatterconnector.destination.DestinationMemo
import com.example.moneymatterconnector.destination.OutgoingTransaction
import com.example.moneymatterconnector.destination.missingRequiredFields
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebhookProviderTest {

    private val provider = WebhookProvider()

    private val noMemo = object : DestinationMemo {
        override fun get(key: String): String? = null
        override fun put(key: String, value: String?) = Unit
    }

    @Test
    fun onlyTheAddressIsRequired() {
        val missing = missingRequiredFields(provider.fields, mapOf(WebhookProvider.KEY_URL to "https://example.test/hook"))

        assertTrue(missing.isEmpty())
        assertEquals(
            listOf(WebhookProvider.KEY_URL),
            missingRequiredFields(provider.fields, emptyMap()).map { it.key },
        )
    }

    @Test
    fun aBlankSecretSendsNoSignature() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse())
            val destination = provider.create(
                mapOf(
                    WebhookProvider.KEY_URL to server.url("/hook").toString(),
                    WebhookProvider.KEY_SECRET to "  ",
                ),
                noMemo,
            )

            destination.send(
                OutgoingTransaction(
                    id = 1,
                    installId = "install001",
                    type = TxType.EXPENSE,
                    amountMinor = 100,
                    currency = "RON",
                    merchant = null,
                    cardLast4 = null,
                    occurredAt = 0,
                    accountId = null,
                    categoryId = null,
                    note = null,
                    location = null,
                ),
            )

            assertNull(server.takeRequest().getHeader("X-Signature"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun noAccountIsRequired() {
        assertFalse(provider.capabilities.requiresAccount)
    }

    @Test
    fun theTypedListsBecomeTheCatalog() = runTest {
        val destination = provider.create(
            mapOf(
                WebhookProvider.KEY_URL to "https://example.test/hook",
                WebhookProvider.KEY_ACCOUNTS to "Bank\n\nCash\nBank",
                WebhookProvider.KEY_CATEGORIES to "Food",
            ),
            noMemo,
        )

        val catalog = destination.connect()
        assertEquals(listOf("Bank", "Cash"), catalog.accounts.map { it.id })
        assertEquals(listOf("Food"), catalog.categories.map { it.id })
    }
}
