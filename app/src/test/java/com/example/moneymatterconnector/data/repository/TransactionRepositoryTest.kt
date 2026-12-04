package com.example.moneymatterconnector.data.repository

import com.example.moneymatterconnector.CountingSendScheduler
import com.example.moneymatterconnector.FakeDestinationSettings
import com.example.moneymatterconnector.FakeOutboxDao
import com.example.moneymatterconnector.FakeRuleDao
import com.example.moneymatterconnector.FakeTransactionDao
import com.example.moneymatterconnector.NoopNotificationHandler
import com.example.moneymatterconnector.UnusedNotificationDao
import com.example.moneymatterconnector.data.ParseRule
import com.example.moneymatterconnector.data.RuleSource
import com.example.moneymatterconnector.data.insertRule
import com.example.moneymatterconnector.destination.DestinationType
import com.example.moneymatterconnector.data.TransactionRecord
import com.example.moneymatterconnector.data.TxState
import com.example.moneymatterconnector.data.TxType
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TransactionRepositoryTest {

    /** The fakes behind one repository, and the helpers the tests need. */
    class Fixture {
        val transactions = FakeTransactionDao()
        val rules = FakeRuleDao()
        val outbox = FakeOutboxDao()
        val scheduler = CountingSendScheduler()
        val repository = TransactionRepository(
            transactions = transactions,
            notifications = UnusedNotificationDao(),
            rules = rules,
            outbox = outbox,
            sendScheduler = scheduler,
            processor = NoopNotificationHandler,
            settings = FakeDestinationSettings(),
        )

        /** A pending expense and the income it pairs with, like the two legs of a transfer. */
        suspend fun transferPair(ruleId: Long?): Pair<TransactionRecord, TransactionRecord> {
            val out = TransactionRecord(
                notificationId = 1, ruleId = ruleId, type = TxType.EXPENSE, amountMinor = 5000, currency = "RON",
                merchant = null, cardLast4 = null, occurredAt = 1_000, categoryId = null, accountId = "savings",
                state = TxState.PENDING_REVIEW, createdAt = 1_000,
            )
            val outId = transactions.insert(out)
            val inId = transactions.insert(out.copy(type = TxType.INCOME, accountId = "bank", ruleId = null))
            transactions.setPair(outId, inId)
            transactions.setPair(inId, outId)
            return transactions.get(outId)!! to transactions.get(inId)!!
        }
    }

    @Test
    fun approvingOneLegOfTransferQueuesBothLegsAndTrustsRule() = runTest {
        val fixture = Fixture()
        fixture.rules.insertRule(
            ParseRule(
                packageName = "bank", pattern = "x", type = TxType.TRANSFER, categoryId = null,
                source = RuleSource.AI, trusted = false, createdAt = 0,
            ),
            DestinationType.MONEYMATTER,
        )
        val (out, inc) = fixture.transferPair(ruleId = 1L)

        fixture.repository.approve(out)

        assertEquals(TxState.QUEUED, fixture.transactions.get(out.id)!!.state)
        assertEquals(TxState.QUEUED, fixture.transactions.get(inc.id)!!.state)
        assertEquals(setOf(out.id, inc.id), fixture.outbox.items.keys)
        assertTrue(1L in fixture.rules.trusted)
        assertEquals(1, fixture.scheduler.requests)
    }

    @Test
    fun legThatIsAlreadySentIsNotQueuedAgain() = runTest {
        val fixture = Fixture()
        val (out, inc) = fixture.transferPair(ruleId = null)
        fixture.transactions.setState(inc.id, TxState.SENT, sentAt = 2_000)

        fixture.repository.approve(out)

        assertEquals(TxState.QUEUED, fixture.transactions.get(out.id)!!.state)
        assertEquals(TxState.SENT, fixture.transactions.get(inc.id)!!.state)
        assertEquals(setOf(out.id), fixture.outbox.items.keys)
    }

    @Test
    fun rejectingATransferRejectsBothPendingLegs() = runTest {
        val fixture = Fixture()
        val (out, inc) = fixture.transferPair(ruleId = null)

        fixture.repository.reject(out)

        assertEquals(TxState.REJECTED, fixture.transactions.get(out.id)!!.state)
        assertEquals(TxState.REJECTED, fixture.transactions.get(inc.id)!!.state)
        assertTrue(fixture.outbox.items.isEmpty())
        assertEquals(0, fixture.scheduler.requests)
    }

    @Test
    fun setCategoryWithAlsoRuleUpdatesTheRule() = runTest {
        val fixture = Fixture()
        fixture.rules.insertRule(
            ParseRule(
                packageName = "bank", pattern = "x", type = TxType.EXPENSE, categoryId = null,
                source = RuleSource.AI, trusted = true, createdAt = 0,
            ),
            DestinationType.MONEYMATTER,
        )
        val (out, _) = fixture.transferPair(ruleId = 1L)

        fixture.repository.setCategory(out, "food", alsoRule = true)

        assertEquals("food", fixture.transactions.get(out.id)!!.categoryId)
        assertEquals("food", fixture.rules.get(1L, DestinationType.MONEYMATTER)!!.categoryId)
    }
}
