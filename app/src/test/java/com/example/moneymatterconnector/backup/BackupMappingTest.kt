package com.example.moneymatterconnector.backup

import com.example.moneymatterconnector.data.AppTarget
import com.example.moneymatterconnector.data.CapturedNotification
import com.example.moneymatterconnector.data.MonitoredAppRecord
import com.example.moneymatterconnector.data.NotifStatus
import com.example.moneymatterconnector.data.OutboxItem
import com.example.moneymatterconnector.data.ParseRuleRecord
import com.example.moneymatterconnector.data.RuleSource
import com.example.moneymatterconnector.data.RuleTarget
import com.example.moneymatterconnector.data.TransactionRecord
import com.example.moneymatterconnector.data.TxState
import com.example.moneymatterconnector.data.TxType
import com.example.moneymatterconnector.destination.DestinationType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BackupMappingTest {

    @Test
    fun monitoredAppRoundTrips() {
        val row = MonitoredAppRecord(packageName = "com.bank", label = "Bank", enabled = false)
        assertEquals(row, row.toDto().toRecord())
    }

    @Test
    fun appTargetRoundTrips() {
        val row = AppTarget(packageName = "com.bank", destination = DestinationType.GOOGLE_SHEETS, accountId = null)
        assertEquals(row, row.toDto().toRow())
    }

    @Test
    fun ruleRoundTrips() {
        val row = ParseRuleRecord(
            id = 42,
            packageName = "com.bank",
            pattern = "(?<amount>\\d+)",
            type = TxType.TRANSFER,
            source = RuleSource.USER,
            trusted = false,
            enabled = true,
            hitCount = 9,
            createdAt = 123L,
        )
        assertEquals(row, row.toDto().toRow())
    }

    @Test
    fun ruleTargetRoundTrips() {
        val row = RuleTarget(
            ruleId = 42,
            destination = DestinationType.YNAB,
            accountId = "acc",
            categoryId = "cat",
            transferAccountId = "acc-2",
        )
        assertEquals(row, row.toDto().toRow())
    }

    @Test
    fun notificationRoundTrips() {
        val row = CapturedNotification(
            id = 5,
            packageName = "com.bank",
            appLabel = "Bank",
            title = "t",
            text = "x",
            postedAt = 99L,
            status = NotifStatus.DUPLICATE,
            note = "dup",
            ruleId = 1L,
            transactionId = 2L,
            latitude = 1.5,
            longitude = -2.5,
        )
        assertEquals(row, row.toDto().toRow())
    }

    @Test
    fun transactionRoundTrips() {
        val row = TransactionRecord(
            id = 8,
            notificationId = 5,
            ruleId = 42,
            type = TxType.INCOME,
            amountMinor = 1000,
            currency = "EUR",
            merchant = null,
            cardLast4 = null,
            occurredAt = 1L,
            categoryId = null,
            accountId = null,
            state = TxState.QUEUED,
            createdAt = 2L,
            sentAt = null,
            pairId = 9L,
            destination = DestinationType.CSV,
            remoteId = null,
        )
        assertEquals(row, row.toDto().toRow())
    }

    @Test
    fun outboxRoundTrips() {
        val row = OutboxItem(transactionId = 8, attempts = 3, lastError = "boom", nextAttemptAt = 77L)
        assertEquals(row, row.toDto().toRow())
    }

    @Test
    fun unknownNamesAreDamagedNotGuessed() {
        val error = assertThrows(BackupException::class.java) {
            RuleDto(
                id = 1,
                packageName = "p",
                pattern = "x",
                type = "SOMETHING_NEW",
                source = "USER",
                trusted = true,
                enabled = true,
                hitCount = 0,
                createdAt = 0,
            ).toRow()
        }
        assertEquals(BackupException.Reason.DAMAGED, error.reason)

        val destination = assertThrows(BackupException::class.java) { destinationOf("NOT_A_DESTINATION") }
        assertEquals(BackupException.Reason.DAMAGED, destination.reason)
    }
}
