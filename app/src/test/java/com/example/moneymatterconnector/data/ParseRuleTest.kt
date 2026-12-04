package com.example.moneymatterconnector.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ParseRuleTest {

    @Test
    fun ruleWrittenFromANotificationStartsAtOneHit() {
        val rule = ParseRule.fromNotification("com.bank", "Paid (?<amount>\\d+)", TxType.EXPENSE, "food", trusted = false)

        assertEquals(1, rule.hitCount)
        assertEquals(RuleSource.AI, rule.source)
        assertEquals("food", rule.categoryId)
        assertFalse(rule.trusted)
    }

    @Test
    fun ruleSavedFromAnExampleStartsAtZeroHits() {
        val rule = ParseRule.ai("com.bank", "Paid (?<amount>\\d+)", TxType.EXPENSE, null, trusted = true)

        assertEquals(0, rule.hitCount)
    }
}
