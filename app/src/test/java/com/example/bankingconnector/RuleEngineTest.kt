package com.example.bankingconnector

import com.example.bankingconnector.data.TxType
import com.example.bankingconnector.domain.Draft
import com.example.bankingconnector.domain.RuleEngine
import com.example.bankingconnector.net.extractJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleEngineTest {

    private val text = "Ai plătit 44.00 RON la EXAMPLE SHOP SRL."
    private val good = """Ai plătit (?<amount>\d+[.,]\d{2}) (?<currency>[A-Z]{3}) la (?<merchant>[^.]+)"""

    private val btPay = """Ai plătit (?<amount>\d+[.,]\d{2}) (?<currency>[A-Z]{3}) la (?<merchant>[^.]+)"""
    private val btPayFx = """la (?<merchant>.+?) cu cardul \*(?<card>\d{4}) in valoare de (?<amount>\d+[.,]\d{2}) (?<currency>[A-Z]{3})"""
    private val wallet = """(?<currency>[A-Z]{3})\s?(?<amount>\d+(?:[.,]\d{2})?) with .*?••(?<card>\d{4})"""
    private val revolut = """Sent you (?<currency>[A-Z]{3})(?<amount>\d+(?:[.,]\d{2})?)"""

    /** The draft that [pattern] gives for [text], in RON unless the notification names a currency. */
    private fun draft(pattern: String, text: String, type: TxType = TxType.EXPENSE): Draft =
        RuleEngine.draft(RuleEngine.match(pattern, text)!!, type, "RON")!!

    @Test
    fun bankPaymentExtractsMerchantAndAmount() {
        val draft = draft(btPay, "Ai plătit 44.00 RON la EXAMPLE SHOP SRL BUCURESTI.")
        assertEquals(4400L, draft.amountMinor)
        assertEquals("RON", draft.currency)
        assertEquals("EXAMPLE SHOP SRL BUCURESTI", draft.merchant)
    }

    @Test
    fun foreignCurrencyPaymentExtractsCardAndCurrency() {
        val text = "Pentru tranzactia efectuata la SAMPLE* STREAMING SUB cu cardul *1234 in valoare de 21.78 EUR(Euro)"
        val draft = draft(btPayFx, text)
        assertEquals(2178L, draft.amountMinor)
        assertEquals("EUR", draft.currency)
        assertEquals("1234", draft.cardLast4)
        assertEquals("SAMPLE* STREAMING SUB", draft.merchant)
    }

    @Test
    fun walletNotificationWithoutSpaceAfterCurrency() {
        val draft = draft(wallet, "RON640.16 with Example Card ••1234")
        assertEquals(64016L, draft.amountMinor)
        assertEquals("1234", draft.cardLast4)
        assertNull(draft.merchant)
    }

    @Test
    fun incomeNotificationFromRevolut() {
        val draft = draft(revolut, "Sent you RON120. Tap to say thank you", TxType.INCOME)
        assertEquals(TxType.INCOME, draft.type)
        assertEquals(12000L, draft.amountMinor)
    }

    @Test
    fun nonMatchingTextReturnsNull() {
        assertNull(RuleEngine.match(btPay, "Your one-time code is 123456"))
    }

    @Test
    fun invalidPatternNeverMatches() {
        assertNull(RuleEngine.match("(unclosed", "anything"))
    }

    @Test
    fun aiRuleIsValidOnlyIfAmountIsReproduced() {
        assertTrue(RuleEngine.validates(btPay, text, 4400L))
        assertTrue(!RuleEngine.validates(btPay, text, 4500L))
    }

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
        assertTrue(RuleEngine.problem(good, text, 9900L)!!.contains("44.00"))
    }

    @Test
    fun ignoreRulesOnlyNeedAMatch() {
        assertNull(RuleEngine.problem("Ai plătit .*", text, null))
    }

    /** The shape of a card notification in a foreign currency, with the card digits and names made up. */
    private val foreignCard =
        "Tranz SAMPLE. Suma 7.31 USD. Card nr. ***0000, SAMPLE NAME. 02.11.26 09:15. " +
            "Suma disponibila: 12345.67 RON. Comerciant: EXAMPLE MERCHANT, XX,+10000000000,"

    @Test
    fun currencyNextToAmountReadsTheCodeBesideThatAmount() {
        assertEquals("USD", RuleEngine.currencyNextToAmount(foreignCard, "7.31"))
        // The balance is in RON, but only the code beside the transaction amount is used.
        assertEquals("RON", RuleEngine.currencyNextToAmount(foreignCard, "12345.67"))
    }

    @Test
    fun currencyNextToAmountIgnoresWordsThatAreNotCurrencies() {
        assertNull(RuleEngine.currencyNextToAmount("Paid 5.00 TRA here", "5.00"))
    }

    @Test
    fun currencyNextToAmountNeedsTheWholeAmount() {
        // 17.31 must not count as 7.31.
        assertNull(RuleEngine.currencyNextToAmount("Paid 17.31 RON here", "7.31"))
    }

    @Test
    fun draftReadsTheCurrencyBesideTheAmountWhenTheRuleHasNoCurrencyGroup() {
        val groups = RuleEngine.match("""Suma (?<amount>\d+\.\d{2})""", foreignCard)!!
        val draft = RuleEngine.draft(groups, TxType.EXPENSE, "RON", text = foreignCard)!!
        assertEquals(731L, draft.amountMinor)
        assertEquals("USD", draft.currency)
    }

    @Test
    fun draftFallsBackToTheDefaultCurrencyWithoutText() {
        val groups = RuleEngine.match("""Suma (?<amount>\d+\.\d{2})""", foreignCard)!!
        assertEquals("RON", RuleEngine.draft(groups, TxType.EXPENSE, "RON")!!.currency)
    }

    @Test
    fun notificationTextSkipsBlankParts() {
        assertEquals("Title | Body", RuleEngine.notificationText("Title", "Body"))
        assertEquals("Body", RuleEngine.notificationText(" ", "Body"))
        assertEquals("Title\nBody", RuleEngine.notificationText("Title", "Body", separator = "\n"))
    }

    @Test
    fun jsonExtractionIgnoresBracesInsideStrings() {
        val reply = """Here you go: {"isTransaction": true, "regex": "card \\d{4}"} thanks {x}"""
        assertEquals("""{"isTransaction": true, "regex": "card \\d{4}"}""", extractJsonObject(reply))
    }

    @Test
    fun jsonExtractionReturnsNullWithoutObject() {
        assertNull(extractJsonObject("I cannot help with that."))
        assertNull(extractJsonObject("{ truncated"))
    }

    @Test
    fun amountParsingHandlesSeparators() {
        assertEquals(123456L, RuleEngine.parseAmountMinor("1.234,56"))
        assertEquals(123456L, RuleEngine.parseAmountMinor("1,234.56"))
        assertEquals(24815L, RuleEngine.parseAmountMinor("248.15"))
        assertEquals(12000L, RuleEngine.parseAmountMinor("120"))
        assertEquals(123400L, RuleEngine.parseAmountMinor("1.234"))
        assertNull(RuleEngine.parseAmountMinor("abc"))
    }
}
