package com.example.bankingconnector.ui.outbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OutboxFocusTest {
    private val review = listOf(10L, 11L)
    private val queue = listOf(20L, 21L, 22L)
    // Two days of sent items: the first day holds 30 and 31, the second 40.
    private val sentDays = listOf(listOf(30L, 31L), listOf(40L))

    @Test
    fun reviewItemFocusesReviewTabAtItsRow() {
        assertEquals(OutboxFocus(tab = 0, row = 1), outboxFocusFor(11L, review, queue, sentDays))
    }

    @Test
    fun reviewItemCountsRowsListedAboveItsTransactions() {
        // Two notifications that need attention come first in To review, so the first transaction is on row 2.
        assertEquals(OutboxFocus(tab = 0, row = 2), outboxFocusFor(10L, review, queue, sentDays, reviewFirstRow = 2))
        assertEquals(OutboxFocus(tab = 0, row = 3), outboxFocusFor(11L, review, queue, sentDays, reviewFirstRow = 2))
    }

    @Test
    fun queueItemFocusesQueueTabAfterHintRow() {
        assertEquals(OutboxFocus(tab = 1, row = 3), outboxFocusFor(22L, review, queue, sentDays))
    }

    @Test
    fun sentItemCountsDayHeadersBeforeIt() {
        // Row 0 is the first header, rows 1 and 2 are its items, row 3 is the second header, row 4 is item 40.
        assertEquals(OutboxFocus(tab = 2, row = 2), outboxFocusFor(31L, review, queue, sentDays))
        assertEquals(OutboxFocus(tab = 2, row = 4), outboxFocusFor(40L, review, queue, sentDays))
    }

    @Test
    fun reviewWinsOverQueueAndSentWhenIdsRepeat() {
        assertEquals(OutboxFocus(tab = 0, row = 0), outboxFocusFor(10L, listOf(10L), listOf(10L), listOf(listOf(10L))))
    }

    @Test
    fun unknownTransactionHasNoFocus() {
        assertNull(outboxFocusFor(99L, review, queue, sentDays))
    }
}
