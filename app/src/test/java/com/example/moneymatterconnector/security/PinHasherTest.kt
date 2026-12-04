package com.example.moneymatterconnector.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PinHasherTest {

    @Test
    fun pinsAreFourToEightDigits() {
        assertFalse(PinHasher.isValidPin("123"))
        assertTrue(PinHasher.isValidPin("1234"))
        assertTrue(PinHasher.isValidPin("12345678"))
        assertFalse(PinHasher.isValidPin("123456789"))
        assertFalse(PinHasher.isValidPin(""))
        assertFalse(PinHasher.isValidPin("12a4"))
        assertFalse(PinHasher.isValidPin("12 4"))
        assertFalse(PinHasher.isValidPin("-234"))
    }

    @Test
    fun rightPinMatchesItsRecordAndWrongPinDoesNot() {
        val record = PinHasher.newRecord("4821")
        assertTrue(PinHasher.matches("4821", record))
        assertFalse(PinHasher.matches("4822", record))
        assertFalse(PinHasher.matches("482", record))
        assertFalse(PinHasher.matches("", record))
    }

    @Test
    fun recordDoesNotContainThePin() {
        val record = PinHasher.newRecord("4821")
        assertFalse(record.split(":").contains("4821"))
    }

    @Test
    fun samePinGetsADifferentSaltEachTime() {
        val first = PinHasher.newRecord("1234")
        val second = PinHasher.newRecord("1234")
        assertNotEquals(first, second)
        assertTrue(PinHasher.matches("1234", first))
        assertTrue(PinHasher.matches("1234", second))
    }

    @Test
    fun recordNamesItsIterationCount() {
        assertEquals(PinHasher.ITERATIONS.toString(), PinHasher.newRecord("1234").substringBefore(":"))
    }

    @Test
    fun malformedRecordsNeverMatch() {
        assertFalse(PinHasher.matches("1234", ""))
        assertFalse(PinHasher.matches("1234", "garbage"))
        assertFalse(PinHasher.matches("1234", "0:AAAA:AAAA"))
        assertFalse(PinHasher.matches("1234", "120000:!!not-base64!!:AAAA"))
        assertFalse(PinHasher.matches("1234", "120000:AAAA"))
    }
}
