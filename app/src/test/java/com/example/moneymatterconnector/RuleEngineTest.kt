package com.example.moneymatterconnector

import com.example.moneymatterconnector.data.TxType
import com.example.moneymatterconnector.domain.RuleEngine
import com.example.moneymatterconnector.net.extractJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleEngineTest {

    private val btPay = """Ai plătit (?<amount>\d+[.,]\d{2}) (?<currency>[A-Z]{3}) la (?<merchant>[^.]+)"""
    private val btPayFx = """la (?<merchant>.+?) cu cardul \*(?<card>\d{4}) in valoare de (?<amount>\d+[.,]\d{2}) (?<currency>[A-Z]{3})"""
    private val wallet = """(?<currency>[A-Z]{3})\s?(?<amount>\d+(?:[.,]\d{2})?) with .*?••(?<card>\d{4})"""
    private val revolut = """Sent you (?<currency>[A-Z]{3})(?<amount>\d+(?:[.,]\d{2})?)"""

    @Test
    fun bankPaymentExtractsMerchantAndAmount() {
        val text = "Ai plătit 44.00 RON la EXAMPLE SHOP SRL BUCURESTI."
        val groups = RuleEngine.match(btPay, text)!!
        val draft = RuleEngine.draft(groups, TxType.EXPENSE, "RON")!!
        assertEquals(4400L, draft.amountMinor)
        assertEquals("RON", draft.currency)
        assertEquals("EXAMPLE SHOP SRL BUCURESTI", draft.merchant)
    }

    @Test
    fun foreignCurrencyPaymentExtractsCardAndCurrency() {
        val text = "Pentru tranzactia efectuata la SAMPLE* STREAMING SUB cu cardul *1234 in valoare de 21.78 EUR(Euro)"
        val draft = RuleEngine.draft(RuleEngine.match(btPayFx, text)!!, TxType.EXPENSE, "RON")!!
        assertEquals(2178L, draft.amountMinor)
        assertEquals("EUR", draft.currency)
        assertEquals("1234", draft.cardLast4)
        assertEquals("SAMPLE* STREAMING SUB", draft.merchant)
    }

    @Test
    fun walletNotificationWithoutSpaceAfterCurrency() {
        val draft = RuleEngine.draft(RuleEngine.match(wallet, "RON640.16 with Example Card ••1234")!!, TxType.EXPENSE, "RON")!!
        assertEquals(64016L, draft.amountMinor)
        assertEquals("1234", draft.cardLast4)
        assertNull(draft.merchant)
    }

    @Test
    fun incomeNotificationFromRevolut() {
        val draft = RuleEngine.draft(RuleEngine.match(revolut, "Sent you RON120. Tap to say thank you")!!, TxType.INCOME, "RON")!!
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
        val text = "Ai plătit 44.00 RON la EXAMPLE SHOP SRL BUCURESTI."
        assertTrue(RuleEngine.validates(btPay, text, 4400L))
        assertTrue(!RuleEngine.validates(btPay, text, 4500L))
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
