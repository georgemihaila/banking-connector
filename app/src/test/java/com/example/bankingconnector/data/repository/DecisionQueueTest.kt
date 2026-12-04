package com.example.bankingconnector.data.repository

import com.example.bankingconnector.destination.DestinationRegistry

import com.example.bankingconnector.CountingSendScheduler
import com.example.bankingconnector.FakeDestinationSettings
import com.example.bankingconnector.FakeOutboxDao
import com.example.bankingconnector.FakeRuleDao
import com.example.bankingconnector.FakeTransactionDao
import com.example.bankingconnector.NoopNotificationHandler
import com.example.bankingconnector.UnusedNotificationDao
import com.example.bankingconnector.data.TransactionRecord
import com.example.bankingconnector.data.TxState
import com.example.bankingconnector.data.TxType
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class DecisionQueueTest {

    private class Fixture(scope: TestScope) {
        val transactions = FakeTransactionDao()
        val scheduler = CountingSendScheduler()
        val repository = TransactionRepository(
            transactions = transactions,
            notifications = UnusedNotificationDao(),
            rules = FakeRuleDao(),
            outbox = FakeOutboxDao(),
            sendScheduler = scheduler,
            processor = NoopNotificationHandler,
            settings = FakeDestinationSettings(),
            registry = DestinationRegistry(providers = emptyMap(), settings = FakeDestinationSettings()),
        )
        val queue = DecisionQueue(scope, repository)

        suspend fun pendingExpense(amountMinor: Long): TransactionRecord {
            val tx = TransactionRecord(
                notificationId = null, ruleId = null, type = TxType.EXPENSE, amountMinor = amountMinor, currency = "RON",
                merchant = "Shop", cardLast4 = null, occurredAt = 0, categoryId = null, accountId = "bank",
                state = TxState.PENDING_REVIEW, createdAt = 0,
            )
            return transactions.get(transactions.insert(tx))!!
        }

        fun stateOf(id: Long) = transactions.rows[id]!!.state
    }

    @Test
    fun undoInsideWindowKeepsTheTransactionPendingAndVisible() = runTest {
        val fixture = Fixture(this)
        val tx = fixture.pendingExpense(1000)

        fixture.queue.decide(tx, approve = true)
        assertEquals(setOf(tx.id), fixture.queue.hiddenIds.value)

        advanceTimeBy(2_000)
        fixture.queue.undo(tx.id)
        advanceTimeBy(10_000)
        runCurrent()

        assertEquals(emptySet<Long>(), fixture.queue.hiddenIds.value)
        assertEquals(TxState.PENDING_REVIEW, fixture.stateOf(tx.id))
        assertEquals(0, fixture.scheduler.requests)
    }

    @Test
    fun decisionIsCommittedWhenTheWindowEnds() = runTest {
        val fixture = Fixture(this)
        val tx = fixture.pendingExpense(1000)

        fixture.queue.decide(tx, approve = true)
        advanceTimeBy(4_999)
        runCurrent()
        assertEquals(TxState.PENDING_REVIEW, fixture.stateOf(tx.id))

        advanceTimeBy(1)
        runCurrent()
        assertEquals(TxState.QUEUED, fixture.stateOf(tx.id))
        assertEquals(emptySet<Long>(), fixture.queue.hiddenIds.value)
        assertEquals(1, fixture.scheduler.requests)
    }

    @Test
    fun secondDecisionCommitsTheFirstAtOnce() = runTest {
        val fixture = Fixture(this)
        val first = fixture.pendingExpense(1000)
        val second = fixture.pendingExpense(2000)

        fixture.queue.decide(first, approve = false)
        advanceTimeBy(1_000)
        fixture.queue.decide(second, approve = true)
        runCurrent()

        assertEquals(TxState.REJECTED, fixture.stateOf(first.id))
        assertEquals(TxState.PENDING_REVIEW, fixture.stateOf(second.id))
        assertEquals(setOf(second.id), fixture.queue.hiddenIds.value)

        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(TxState.QUEUED, fixture.stateOf(second.id))
    }
}
