package com.example.moneymatterconnector.ui.outbox

/** Where a focused transaction is: the tab that holds it, and the row to scroll to in that tab's list. */
data class OutboxFocus(val tab: Int, val row: Int)

/** Rows before the first transaction in each list: the explanation at the top of Review, and the hint above Queue. */
private const val REVIEW_FIRST_ROW = 1
private const val QUEUE_FIRST_ROW = 1

/**
 * Finds [transactionId] in the three lists, checking Review, then Queue, then Sent. [sentDays] holds the Sent ids
 * grouped by day, in list order; each day has a header row before its items. Null when the transaction is in none.
 */
fun outboxFocusFor(
    transactionId: Long,
    reviewIds: List<Long>,
    queueIds: List<Long>,
    sentDays: List<List<Long>>,
): OutboxFocus? {
    val review = reviewIds.indexOf(transactionId)
    if (review >= 0) return OutboxFocus(tab = 0, row = REVIEW_FIRST_ROW + review)
    val queue = queueIds.indexOf(transactionId)
    if (queue >= 0) return OutboxFocus(tab = 1, row = QUEUE_FIRST_ROW + queue)
    var row = 0
    for (day in sentDays) {
        val position = day.indexOf(transactionId)
        if (position >= 0) return OutboxFocus(tab = 2, row = row + 1 + position)
        row += 1 + day.size
    }
    return null
}
