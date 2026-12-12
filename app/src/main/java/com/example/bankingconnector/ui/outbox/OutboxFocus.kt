package com.example.bankingconnector.ui.outbox

/** Where a focused transaction is: the tab that holds it, and the row to scroll to in that tab's list. */
data class OutboxFocus(val tab: Int, val row: Int)

/** Rows before the first transaction in each list: the hint above Queue. Review starts with its transactions. */
private const val REVIEW_FIRST_ROW = 0
private const val QUEUE_FIRST_ROW = 1

/**
 * Finds [transactionId] in the three lists, checking Review, then Queue, then Sent. [sentDays] holds the Sent ids
 * grouped by day, in list order; each day has a header row before its items. [reviewFirstRow] is how many rows come
 * before the first transaction in Review, such as the notifications that need attention. Null when the transaction
 * is in none.
 */
fun outboxFocusFor(
    transactionId: Long,
    reviewIds: List<Long>,
    queueIds: List<Long>,
    sentDays: List<List<Long>>,
    reviewFirstRow: Int = REVIEW_FIRST_ROW,
): OutboxFocus? {
    val review = reviewIds.indexOf(transactionId)
    if (review >= 0) return OutboxFocus(tab = 0, row = reviewFirstRow + review)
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
