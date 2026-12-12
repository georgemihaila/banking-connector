package com.example.bankingconnector.ui.outbox

import com.example.bankingconnector.data.TransactionRecord
import com.example.bankingconnector.data.TxState
import com.example.bankingconnector.data.TxType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SentTotalsTest {

    private fun tx(
        id: Long,
        type: TxType = TxType.EXPENSE,
        amountMinor: Long,
        currency: String = "RON",
    ) = TransactionRecord(
        id = id, notificationId = null, ruleId = null, type = type, amountMinor = amountMinor, currency = currency,
        merchant = null, cardLast4 = null, occurredAt = 0, categoryId = null, accountId = "acc",
        state = TxState.SENT, createdAt = 0, pairId = null,
    )

    @Test
    fun sumsExpensesOfTheDay() {
        val day = listOf(tx(1, amountMinor = 1250), tx(2, amountMinor = 4850))
        assertEquals(mapOf("RON" to 6100L), sentTotalsByCurrency(day))
    }

    @Test
    fun incomeIsNotCountedAsSent() {
        val day = listOf(tx(1, amountMinor = 1250), tx(2, type = TxType.INCOME, amountMinor = 99_900))
        assertEquals(mapOf("RON" to 1250L), sentTotalsByCurrency(day))
    }

    @Test
    fun totalsAreKeptPerCurrency() {
        val day = listOf(tx(1, amountMinor = 1000), tx(2, amountMinor = 300, currency = "EUR"), tx(3, amountMinor = 500))
        assertEquals(mapOf("RON" to 1500L, "EUR" to 300L), sentTotalsByCurrency(day))
    }

    @Test
    fun dayWithOnlyIncomeHasNoTotal() {
        assertEquals(emptyMap<String, Long>(), sentTotalsByCurrency(listOf(tx(1, type = TxType.INCOME, amountMinor = 500))))
        assertNull(sentTotalLabel(listOf(tx(1, type = TxType.INCOME, amountMinor = 500))))
    }
}
