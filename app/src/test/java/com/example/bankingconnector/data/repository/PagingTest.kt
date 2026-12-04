package com.example.bankingconnector.data.repository

import org.junit.Assert.assertEquals
import org.junit.Test

class PagingTest {
    @Test
    fun rowAlreadyLoadedKeepsTheLimit() {
        assertEquals(PAGE_SIZE, limitToReach(rank = 0, current = PAGE_SIZE))
        assertEquals(90, limitToReach(rank = 45, current = 90))
    }

    @Test
    fun rowBeyondTheLoadedPageAddsWholePagesUntilItIsIncluded() {
        // Rank 30 is the 31st row, so two pages (60 rows) are needed to include it.
        assertEquals(60, limitToReach(rank = PAGE_SIZE, current = PAGE_SIZE))
        assertEquals(PAGE_SIZE * 3, limitToReach(rank = PAGE_SIZE * 2 + 5, current = PAGE_SIZE))
    }

    @Test
    fun rowInsideTheFirstPageLoadsThatPage() {
        // A short first load (one row) is grown to a full page when row 29 is asked for.
        assertEquals(1, limitToReach(rank = 0, current = 1))
        assertEquals(PAGE_SIZE, limitToReach(rank = PAGE_SIZE - 1, current = 1))
    }
}
