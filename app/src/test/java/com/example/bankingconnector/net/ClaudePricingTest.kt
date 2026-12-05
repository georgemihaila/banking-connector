package com.example.bankingconnector.net

import com.example.bankingconnector.data.ModelUsageTotal
import com.example.bankingconnector.ui.settings.toUsagePeriod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClaudePricingTest {

    private val prices = mapOf("m" to ModelPrice(inputPerMillion = 2.0, outputPerMillion = 10.0))

    @Test
    fun costIsPerMillionTokensForEachDirection() {
        // 500,000 input tokens at $2/MTok is $1; 100,000 output tokens at $10/MTok is $1.
        assertEquals(2.0, ClaudePricing.cost("m", 500_000, 100_000, prices)!!, 1e-9)
    }

    @Test
    fun unknownModelHasNoCost() {
        assertNull(ClaudePricing.cost("other", 1_000, 1_000, prices))
    }

    @Test
    fun builtInTablePricesEveryListedModel() {
        ClaudeModels.ALL.forEach { model ->
            assertTrue("$model should have a price", ClaudePricing.PRICES.containsKey(model))
        }
    }

    @Test
    fun periodTotalNeedsEveryModelPriced() {
        // claude-sonnet-5-5 is $2 per million input tokens in the built-in table.
        val priced = listOf(ModelUsageTotal("claude-sonnet-5-5", calls = 1, inputTokens = 1_000_000, outputTokens = 0))
        val mixed = priced + ModelUsageTotal("unlisted-model", calls = 1, inputTokens = 1, outputTokens = 1)

        assertEquals(2.0, priced.toUsagePeriod().totalUsd ?: error("priced period should total"), 1e-9)
        assertNull(mixed.toUsagePeriod().totalUsd)
    }
}
