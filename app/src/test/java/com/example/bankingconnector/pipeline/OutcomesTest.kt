package com.example.bankingconnector.pipeline

import com.example.bankingconnector.data.CapturedNotification
import com.example.bankingconnector.data.NotifStatus
import com.example.bankingconnector.data.TransactionRecord
import com.example.bankingconnector.data.TxState
import com.example.bankingconnector.data.TxType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OutcomesTest {

    private fun notification(status: NotifStatus, note: String? = null, transactionId: Long? = null) =
        CapturedNotification(
            id = 1, packageName = "bank", appLabel = "Bank", title = "Payment", text = "Paid",
            postedAt = 0, status = status, note = note, transactionId = transactionId,
        )

    private fun transaction(
        state: TxState = TxState.QUEUED,
        type: TxType = TxType.EXPENSE,
        merchant: String? = "Lidl",
        pairId: Long? = null,
    ) = TransactionRecord(
        id = 7, notificationId = 1, ruleId = null, type = type, amountMinor = 1250, currency = "RON",
        merchant = merchant, cardLast4 = null, occurredAt = 0, categoryId = null, accountId = "acc",
        state = state, createdAt = 0, pairId = pairId,
    )

    @Test
    fun queuedTransactionIsReportedAsRecorded() {
        val outcome = Outcomes.forNotification(
            notification(NotifStatus.TRANSACTION, note = "Queued for MoneyMatter", transactionId = 7),
            transaction(state = TxState.QUEUED),
        )
        assertEquals(OutcomeKind.CREATED, outcome.kind)
        assertEquals("Transaction recorded", outcome.title)
        assertTrue(outcome.text.startsWith("Expense of "))
        assertTrue(outcome.text.contains("at Lidl"))
        assertTrue(outcome.text.endsWith("Queued for MoneyMatter"))
    }

    @Test
    fun sentTransactionIsAlsoReportedAsRecorded() {
        val outcome = Outcomes.forNotification(
            notification(NotifStatus.TRANSACTION, note = "Queued for MoneyMatter", transactionId = 7),
            transaction(state = TxState.SENT),
        )
        assertEquals(OutcomeKind.CREATED, outcome.kind)
    }

    @Test
    fun transactionWaitingForReviewIsPendingApproval() {
        val outcome = Outcomes.forNotification(
            notification(NotifStatus.TRANSACTION, note = "Waiting for your review", transactionId = 7),
            transaction(state = TxState.PENDING_REVIEW),
        )
        assertEquals(OutcomeKind.PENDING_APPROVAL, outcome.kind)
        assertEquals("Pending approval", outcome.title)
        assertTrue(outcome.text.contains("Outbox"))
        assertEquals(7L, outcome.approvalId)
    }

    @Test
    fun onlyPendingApprovalOffersApproveAndReject() {
        val created = Outcomes.forNotification(
            notification(NotifStatus.TRANSACTION, note = "Queued for MoneyMatter", transactionId = 7),
            transaction(state = TxState.QUEUED),
        )
        assertEquals(null, created.approvalId)
    }

    @Test
    fun transferLegIsDescribedAsTransfer() {
        val outcome = Outcomes.forNotification(
            notification(NotifStatus.TRANSACTION, note = "Transfer: two linked transactions", transactionId = 7),
            transaction(state = TxState.QUEUED, pairId = 8),
        )
        assertEquals(OutcomeKind.CREATED, outcome.kind)
        assertTrue(outcome.text.startsWith("Transfer of "))
    }

    @Test
    fun ignoredAndDuplicateAreSkipped() {
        val ignored = Outcomes.forNotification(notification(NotifStatus.IGNORED, note = "App not monitored"), null)
        assertEquals(OutcomeKind.SKIPPED, ignored.kind)
        assertEquals("App not monitored", ignored.text)

        val duplicate = Outcomes.forNotification(
            notification(NotifStatus.DUPLICATE, note = "Same payment as transaction #3"), null,
        )
        assertEquals(OutcomeKind.SKIPPED, duplicate.kind)
        assertEquals("Duplicate, not recorded", duplicate.title)
    }

    @Test
    fun unclassifiedIsAFailureWithItsReason() {
        val outcome = Outcomes.forNotification(
            notification(NotifStatus.UNCLASSIFIED, note = "Claude error: boom"), null,
        )
        assertEquals(OutcomeKind.FAILED, outcome.kind)
        assertEquals("Claude error: boom", outcome.text)
    }

    @Test
    fun unclassifiedWithoutReasonStillSaysSomething() {
        val outcome = Outcomes.forNotification(notification(NotifStatus.UNCLASSIFIED), null)
        assertEquals(OutcomeKind.FAILED, outcome.kind)
        assertTrue(outcome.text.isNotBlank())
    }

    @Test
    fun unprocessedOrMissingNotificationsAreFailures() {
        assertEquals(OutcomeKind.FAILED, Outcomes.forNotification(notification(NotifStatus.NEW), null).kind)
        assertEquals(OutcomeKind.FAILED, Outcomes.forNotification(null, null).kind)
    }

    @Test
    fun transactionMissingFromTheDatabaseIsAFailure() {
        val outcome = Outcomes.forNotification(notification(NotifStatus.TRANSACTION, transactionId = 7), null)
        assertEquals(OutcomeKind.FAILED, outcome.kind)
    }

    @Test
    fun onlyAFailedNotificationWithoutTransactionCanBeRetried() {
        assertTrue(Outcomes.canRetry(notification(NotifStatus.UNCLASSIFIED, note = "Claude error")))
        assertFalse(Outcomes.canRetry(notification(NotifStatus.UNCLASSIFIED, transactionId = 7)))
        assertFalse(Outcomes.canRetry(notification(NotifStatus.TRANSACTION, transactionId = 7)))
        assertFalse(Outcomes.canRetry(notification(NotifStatus.IGNORED)))
        assertFalse(Outcomes.canRetry(notification(NotifStatus.NEW)))
    }

    @Test
    fun failedSendSaysItWillRetry() {
        val outcome = Outcomes.sendFailed(transaction(), "Not sent to MoneyMatter", "The server could not be reached.")
        assertEquals(OutcomeKind.FAILED, outcome.kind)
        assertEquals("Not sent to MoneyMatter", outcome.title)
        assertTrue(outcome.text.endsWith("Will retry."))
    }
}
