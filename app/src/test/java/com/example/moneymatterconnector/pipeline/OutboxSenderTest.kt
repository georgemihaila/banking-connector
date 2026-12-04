package com.example.moneymatterconnector.pipeline

import com.example.moneymatterconnector.FakeDestinationSettings
import com.example.moneymatterconnector.FakeOutboxDao
import com.example.moneymatterconnector.FakeTransactionDao
import com.example.moneymatterconnector.UnusedNotificationDao
import com.example.moneymatterconnector.R
import com.example.moneymatterconnector.data.OutboxItem
import com.example.moneymatterconnector.data.TransactionRecord
import com.example.moneymatterconnector.data.TxState
import com.example.moneymatterconnector.data.TxType
import com.example.moneymatterconnector.destination.Capabilities
import com.example.moneymatterconnector.destination.Catalog
import com.example.moneymatterconnector.destination.ConfigField
import com.example.moneymatterconnector.destination.Destination
import com.example.moneymatterconnector.destination.DestinationMemo
import com.example.moneymatterconnector.destination.DestinationProvider
import com.example.moneymatterconnector.destination.DestinationRegistry
import com.example.moneymatterconnector.destination.DestinationText
import com.example.moneymatterconnector.destination.DestinationType
import com.example.moneymatterconnector.destination.FieldKind
import com.example.moneymatterconnector.destination.OutgoingTransaction
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class OutboxSenderTest {

    /** Remembers what it was asked to send, and can be told to fail or to need an account. */
    private class RecordingDestination(
        override val type: DestinationType,
        private val requiresAccount: Boolean,
        private val fail: Boolean = false,
    ) : Destination {
        val sent = mutableListOf<OutgoingTransaction>()
        override val capabilities = Capabilities(remoteAccounts = true, remoteCategories = true, requiresAccount = requiresAccount, supportsLocation = false)
        override suspend fun connect(): Catalog = Catalog.EMPTY
        override suspend fun send(tx: OutgoingTransaction): String? {
            if (fail) throw IOException("unreachable")
            sent += tx
            return "remote-${tx.id}"
        }
    }

    private class RecordingProvider(
        override val type: DestinationType,
        private val destination: Destination,
    ) : DestinationProvider {
        override val capabilities = destination.capabilities
        override val fields = listOf(ConfigField("token", R.string.destination_name_ynab, FieldKind.SECRET))
        override fun create(values: Map<String, String>, memo: DestinationMemo): Destination = destination
    }

    /** Records the failure notices instead of posting them. */
    private class FakeNotices : SendFailureNotices {
        val shown = mutableListOf<Pair<Long, String>>()
        val cleared = mutableListOf<Long>()
        override fun showSendFailed(tx: TransactionRecord, destinationName: String, reason: String) {
            shown += tx.id to "$destinationName: $reason"
        }
        override fun clearSendFailed(txId: Long) {
            cleared += txId
        }
    }

    private class Fixture(
        val ynab: RecordingDestination = RecordingDestination(DestinationType.YNAB, requiresAccount = true),
        val moneyMatter: RecordingDestination = RecordingDestination(DestinationType.MONEYMATTER, requiresAccount = true),
        configuredYnab: Boolean = true,
    ) {
        val transactions = FakeTransactionDao()
        val outbox = FakeOutboxDao()
        val settings = FakeDestinationSettings()
        val notices = FakeNotices()
        private val text = object : DestinationText {
            override fun nameOf(type: DestinationType): String = type.name.lowercase()
            override fun format(id: Int, vararg args: Any): String = if (id == R.string.outbox_no_account) {
                "No account is chosen for ${args[0]}."
            } else {
                "${args[0]} is not set up. Set it up again to send this."
            }
        }
        val registry = DestinationRegistry(
            providers = mapOf(
                DestinationType.YNAB to RecordingProvider(DestinationType.YNAB, ynab),
                DestinationType.MONEYMATTER to RecordingProvider(DestinationType.MONEYMATTER, moneyMatter),
            ),
            settings = settings,
        )
        val sender = OutboxSender(
            outbox = outbox,
            transactions = transactions,
            notifications = UnusedNotificationDao(),
            registry = registry,
            settings = settings,
            text = text,
            notices = notices,
        )

        init {
            settings.saveConfig(DestinationType.MONEYMATTER, mapOf("token" to "t"))
            if (configuredYnab) settings.saveConfig(DestinationType.YNAB, mapOf("token" to "t"))
        }

        /** A queued expense for [destination], waiting in the outbox. */
        suspend fun queued(destination: DestinationType, accountId: String? = "bank"): TransactionRecord {
            val id = transactions.insert(
                TransactionRecord(
                    notificationId = null, ruleId = null, type = TxType.EXPENSE, amountMinor = 1250, currency = "RON",
                    merchant = "Shop", cardLast4 = null, occurredAt = 1_000, categoryId = "food", accountId = accountId,
                    state = TxState.QUEUED, createdAt = 1_000, destination = destination,
                )
            )
            outbox.upsert(OutboxItem(transactionId = id))
            return transactions.get(id)!!
        }
    }

    @Test
    fun eachTransactionGoesToTheDestinationItWasQueuedFor() = runTest {
        val f = Fixture()
        // The active destination is MoneyMatter, but a YNAB transaction still goes to YNAB.
        val forYnab = f.queued(DestinationType.YNAB)
        val forMoneyMatter = f.queued(DestinationType.MONEYMATTER)

        val sent = f.sender.sendDue()

        assertEquals(2, sent)
        assertEquals(listOf(forYnab.id), f.ynab.sent.map { it.id })
        assertEquals(listOf(forMoneyMatter.id), f.moneyMatter.sent.map { it.id })
        assertEquals(TxState.SENT, f.transactions.get(forYnab.id)!!.state)
        assertEquals("remote-${forYnab.id}", f.transactions.get(forYnab.id)!!.remoteId)
        assertTrue(f.outbox.items.isEmpty())
    }

    @Test
    fun sentTransactionCarriesItsPicksAndIdempotencyKey() = runTest {
        val f = Fixture()
        val tx = f.queued(DestinationType.YNAB)

        f.sender.sendDue()

        val out = f.ynab.sent.single()
        assertEquals("bank", out.accountId)
        assertEquals("food", out.categoryId)
        assertEquals("mmc-install001-${tx.id}", out.externalId)
    }

    @Test
    fun destinationThatIsNotSetUpKeepsTheItemQueuedWithAReason() = runTest {
        val f = Fixture(configuredYnab = false)
        val tx = f.queued(DestinationType.YNAB)

        val sent = f.sender.sendDue()

        assertEquals(0, sent)
        assertEquals(TxState.QUEUED, f.transactions.get(tx.id)!!.state)
        val item = f.outbox.items.getValue(tx.id)
        assertEquals(1, item.attempts)
        assertEquals("ynab is not set up. Set it up again to send this.", item.lastError)
        assertEquals(1, f.notices.shown.size)
    }

    @Test
    fun destinationThatNeedsAnAccountRejectsATransactionWithoutOne() = runTest {
        val f = Fixture()
        val tx = f.queued(DestinationType.YNAB, accountId = null)

        f.sender.sendDue()

        assertTrue(f.ynab.sent.isEmpty())
        assertEquals(TxState.QUEUED, f.transactions.get(tx.id)!!.state)
        assertEquals("No account is chosen for ynab.", f.outbox.items.getValue(tx.id).lastError)
    }

    @Test
    fun failedSendIsAnnouncedOnceAndStaysQueued() = runTest {
        val f = Fixture(ynab = RecordingDestination(DestinationType.YNAB, requiresAccount = true, fail = true))
        val tx = f.queued(DestinationType.YNAB)

        f.sender.sendDue()

        assertEquals(TxState.QUEUED, f.transactions.get(tx.id)!!.state)
        assertEquals(1, f.outbox.items.getValue(tx.id).attempts)
        assertEquals(listOf(tx.id), f.notices.shown.map { it.first })
        assertEquals("ynab: unreachable", f.notices.shown.single().second)
    }

    @Test
    fun transactionWithoutItsOutboxItemIsNotSent() = runTest {
        val f = Fixture()
        val tx = f.queued(DestinationType.YNAB)
        f.transactions.setState(tx.id, TxState.REJECTED, null)

        f.sender.sendDue()

        assertTrue(f.ynab.sent.isEmpty())
        assertTrue(f.outbox.items.isEmpty())
    }
}
