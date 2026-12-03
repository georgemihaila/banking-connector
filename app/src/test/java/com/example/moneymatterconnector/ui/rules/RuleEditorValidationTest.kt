package com.example.moneymatterconnector.ui.rules

import com.example.moneymatterconnector.data.TxType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The rule page's save rules and sample check. The ViewModel calls these same functions. */
class RuleEditorValidationTest {

    private val expensePattern = "Paid (?<amount>[0-9.]+)"

    @Test
    fun `blank pattern cannot be saved`() {
        assertFalse(canSaveRule("", TxType.EXPENSE, null))
        assertFalse(canSaveRule("   ", TxType.IGNORE, null))
    }

    @Test
    fun `invalid regex cannot be saved`() {
        assertFalse(canSaveRule("(", TxType.IGNORE, null))
    }

    @Test
    fun `money rule needs the amount group`() {
        assertFalse(canSaveRule("Paid (?<merchant>\\w+)", TxType.EXPENSE, null))
        assertTrue(canSaveRule(expensePattern, TxType.EXPENSE, null))
        assertTrue(canSaveRule(expensePattern, TxType.INCOME, null))
    }

    @Test
    fun `ignored rule does not need the amount group`() {
        assertTrue(canSaveRule("one-time code", TxType.IGNORE, null))
    }

    @Test
    fun `transfer rule needs a destination account`() {
        assertFalse(canSaveRule(expensePattern, TxType.TRANSFER, null))
        assertTrue(canSaveRule(expensePattern, TxType.TRANSFER, "savings"))
    }

    @Test
    fun `hasAmountGroup looks for the named group`() {
        assertTrue(hasAmountGroup(expensePattern))
        assertFalse(hasAmountGroup("Paid ([0-9.]+)"))
    }

    @Test
    fun `blank sample reports nothing`() {
        assertNull(checkSample(expensePattern, TxType.EXPENSE, "  "))
    }

    @Test
    fun `invalid pattern is reported before the sample is tried`() {
        assertEquals(SampleCheck.InvalidPattern, checkSample("(", TxType.EXPENSE, "Paid 4"))
    }

    @Test
    fun `sample that does not match is reported`() {
        assertEquals(SampleCheck.NoMatch, checkSample(expensePattern, TxType.EXPENSE, "Refund 4.00"))
    }

    @Test
    fun `match without an amount is reported for money rules`() {
        assertEquals(
            SampleCheck.NoAmount,
            checkSample("Paid (?<merchant>\\w+)", TxType.EXPENSE, "Paid Lidl"),
        )
    }

    @Test
    fun `found amount is returned for money rules`() {
        assertEquals(
            SampleCheck.AmountFound("44.00"),
            checkSample(expensePattern, TxType.EXPENSE, "Paid 44.00"),
        )
    }

    @Test
    fun `match on an ignored rule counts as matching`() {
        assertEquals(
            SampleCheck.MatchesIgnored,
            checkSample("one-time code", TxType.IGNORE, "Your one-time code is 123"),
        )
    }
}
