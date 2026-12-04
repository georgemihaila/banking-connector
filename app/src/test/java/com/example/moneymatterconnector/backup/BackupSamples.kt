package com.example.moneymatterconnector.backup

import com.example.moneymatterconnector.net.Account
import com.example.moneymatterconnector.net.Category

/** A document with every kind of value the backup carries, including non-ASCII text, quotes and nulls. */
fun sampleDocument(includeHistory: Boolean = true): BackupDocument = BackupDocument(
    createdAt = 1_700_000_000_000L,
    contents = BackupContents(
        monitoredApps = listOf(
            AppDto(packageName = "com.bank.app", label = "Banca ü", enabled = true),
            AppDto(packageName = "com.other.app", label = "Other", enabled = false),
        ),
        appTargets = listOf(
            AppTargetDto(packageName = "com.bank.app", destination = "YNAB", accountId = "acc-1"),
            AppTargetDto(packageName = "com.bank.app", destination = "MONEYMATTER", accountId = null),
        ),
        rules = listOf(
            RuleDto(
                id = 7,
                packageName = "com.bank.app",
                pattern = "(?<amount>\\d+,\\d{2}) RON \"quoted\"",
                type = "EXPENSE",
                source = "AI",
                trusted = true,
                enabled = true,
                hitCount = 3,
                createdAt = 1_699_000_000_000L,
            ),
        ),
        ruleTargets = listOf(
            RuleTargetDto(ruleId = 7, destination = "YNAB", accountId = "acc-1", categoryId = "cat-food", transferAccountId = null),
        ),
        settings = SettingsDto(
            activeDestination = "YNAB",
            installId = "install-abc",
            claudeKey = "test-claude-key",
            claudeModel = "claude-sonnet-5-5",
            claudeSystemPrompt = "Line one\nLine \"two\"",
            defaultCurrency = "RON",
            reviewMode = "AUTO_TRUSTED",
            dedupMinutes = 5,
            destinations = mapOf(
                "YNAB" to DestinationDto(
                    config = mapOf("token" to "test-ynab-token", "budget" to "b-1"),
                    accounts = listOf(Account(id = "acc-1", name = "Cont curent")),
                    categories = listOf(Category(id = "cat-food", name = "Mâncare", parentId = null)),
                    defaultAccountId = "acc-1",
                    memo = mapOf("tag" to "t-9"),
                ),
            ),
        ),
        history = if (includeHistory) {
            HistoryDto(
                notifications = listOf(
                    NotificationDto(
                        id = 3,
                        packageName = "com.bank.app",
                        appLabel = "Banca",
                        title = "Plată",
                        text = "12,50 RON",
                        postedAt = 1_700_000_001_000L,
                        status = "TRANSACTION",
                        note = null,
                        ruleId = 7,
                        transactionId = 11,
                        latitude = 44.43,
                        longitude = 26.1,
                    ),
                ),
                transactions = listOf(
                    TransactionDto(
                        id = 11,
                        notificationId = 3,
                        ruleId = 7,
                        type = "EXPENSE",
                        amountMinor = 1250,
                        currency = "RON",
                        merchant = "Market",
                        cardLast4 = "1234",
                        occurredAt = 1_700_000_001_000L,
                        categoryId = "cat-food",
                        accountId = "acc-1",
                        state = "SENT",
                        createdAt = 1_700_000_001_500L,
                        sentAt = 1_700_000_002_000L,
                        pairId = null,
                        destination = "YNAB",
                        remoteId = "remote-77",
                    ),
                ),
                outbox = listOf(OutboxDto(transactionId = 12, attempts = 2, lastError = "HTTP 503", nextAttemptAt = 1_700_000_900_000L)),
            )
        } else {
            null
        },
    ),
)
