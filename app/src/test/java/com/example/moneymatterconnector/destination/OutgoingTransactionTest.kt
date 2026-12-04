package com.example.moneymatterconnector.destination

import com.example.moneymatterconnector.data.TxType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OutgoingTransactionTest {

    private fun tx(id: Long, installId: String = "install001") = OutgoingTransaction(
        id = id,
        installId = installId,
        type = TxType.EXPENSE,
        amountMinor = 1250,
        currency = "RON",
        merchant = null,
        cardLast4 = null,
        occurredAt = 0,
        accountId = null,
        categoryId = null,
        note = null,
        location = null,
    )

    @Test
    fun externalIdStaysWithinYnabsLimitOfThirtySixCharacters() {
        // A row id is a positive Long, so the longest one has 19 digits.
        val longest = tx(Long.MAX_VALUE, installId = newInstallId())

        assertTrue(longest.externalId.length <= 36)
    }

    @Test
    fun externalIdIsStableAcrossCalls() {
        val first = tx(42)

        assertEquals("mmc-install001-42", first.externalId)
        assertEquals(first.externalId, first.externalId)
        // A retry builds a new OutgoingTransaction for the same row, and gets the same key.
        assertEquals(first.externalId, tx(42).externalId)
    }

    @Test
    fun twoInstallsGiveDifferentIdsForTheSameRowId() {
        // After a reinstall the row ids start again, so the same row id must not match the old install's id.
        assertNotEquals(tx(1, installId = "install001").externalId, tx(1, installId = "install002").externalId)
        assertNotEquals(tx(1, installId = newInstallId()).externalId, tx(1, installId = newInstallId()).externalId)
    }

    @Test
    fun newInstallIdIsTenLowercaseLettersOrDigits() {
        assertTrue(Regex("[a-z0-9]{10}").matches(newInstallId()))
    }
}
