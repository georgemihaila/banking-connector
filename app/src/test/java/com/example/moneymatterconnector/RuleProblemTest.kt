package com.example.moneymatterconnector

import com.example.moneymatterconnector.domain.RuleEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The reasons sent back to Claude when its regex cannot be used locally. */
class RuleProblemTest {

    private val text = "Ai plătit 44.00 RON la EXAMPLE SHOP SRL."
    private val good = """Ai plătit (?<amount>\d+[.,]\d{2}) (?<currency>[A-Z]{3}) la (?<merchant>[^.]+)"""

    @Test
    fun workingRegexHasNoProblem() {
        assertNull(RuleEngine.problem(good, text, 4400L))
    }

    @Test
    fun missingRegexIsReported() {
        assertEquals("it did not include a regular expression", RuleEngine.problem(null, text, 4400L))
        assertEquals("it did not include a regular expression", RuleEngine.problem("  ", text, 4400L))
    }

    @Test
    fun invalidRegexIsReported() {
        assertEquals("the regular expression is not valid", RuleEngine.problem("(?<amount>", text, 4400L))
    }

    @Test
    fun nonMatchingRegexIsReported() {
        assertEquals(
            "the regular expression does not match the notification text",
            RuleEngine.problem("Sent you (?<amount>\\d+)", text, 4400L),
        )
    }

    @Test
    fun missingAmountGroupIsReported() {
        val problem = RuleEngine.problem("Ai plătit \\d+[.,]\\d{2} RON", text, 4400L)
        assertEquals("the regular expression has no (?<amount>...) group", problem)
    }

    @Test
    fun wrongAmountIsReported() {
        val problem = RuleEngine.problem(good, text, 9900L)
        assertTrue(problem!!.contains("44.00"))
    }

    @Test
    fun ignoreRulesOnlyNeedAMatch() {
        assertNull(RuleEngine.problem("Ai plătit .*", text, null))
    }
}
