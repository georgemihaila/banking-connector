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

/*
 * Converts between the Room rows and the backup document. A name that is not a known enum value throws
 * BackupException (DAMAGED), so a bad file is found before anything is replaced.
 */

fun MonitoredAppRecord.toDto() = AppDto(packageName = packageName, label = label, enabled = enabled)

fun AppDto.toRecord() = MonitoredAppRecord(packageName = packageName, label = label, enabled = enabled)

fun AppTarget.toDto() = AppTargetDto(packageName = packageName, destination = destination.name, accountId = accountId)

fun AppTargetDto.toRow() = AppTarget(
    packageName = packageName,
    destination = destinationOf(destination),
    accountId = accountId,
)

fun ParseRuleRecord.toDto() = RuleDto(
    id = id,
    packageName = packageName,
    pattern = pattern,
    type = type.name,
    source = source.name,
    trusted = trusted,
    enabled = enabled,
    hitCount = hitCount,
    createdAt = createdAt,
)

fun RuleDto.toRow() = ParseRuleRecord(
    id = id,
    packageName = packageName,
    pattern = pattern,
    type = enumOf<TxType>(type),
    source = enumOf<RuleSource>(source),
    trusted = trusted,
    enabled = enabled,
    hitCount = hitCount,
    createdAt = createdAt,
)

fun RuleTarget.toDto() = RuleTargetDto(
    ruleId = ruleId,
    destination = destination.name,
    accountId = accountId,
    categoryId = categoryId,
    transferAccountId = transferAccountId,
)

fun RuleTargetDto.toRow() = RuleTarget(
    ruleId = ruleId,
    destination = destinationOf(destination),
    accountId = accountId,
    categoryId = categoryId,
    transferAccountId = transferAccountId,
)

fun CapturedNotification.toDto() = NotificationDto(
    id = id,
    packageName = packageName,
    appLabel = appLabel,
    title = title,
    text = text,
    postedAt = postedAt,
    status = status.name,
    note = note,
    ruleId = ruleId,
    transactionId = transactionId,
    latitude = latitude,
    longitude = longitude,
)

fun NotificationDto.toRow() = CapturedNotification(
    id = id,
    packageName = packageName,
    appLabel = appLabel,
    title = title,
    text = text,
    postedAt = postedAt,
    status = enumOf<NotifStatus>(status),
    note = note,
    ruleId = ruleId,
    transactionId = transactionId,
    latitude = latitude,
    longitude = longitude,
)

fun TransactionRecord.toDto() = TransactionDto(
    id = id,
    notificationId = notificationId,
    ruleId = ruleId,
    type = type.name,
    amountMinor = amountMinor,
    currency = currency,
    merchant = merchant,
    cardLast4 = cardLast4,
    occurredAt = occurredAt,
    categoryId = categoryId,
    accountId = accountId,
    state = state.name,
    createdAt = createdAt,
    sentAt = sentAt,
    pairId = pairId,
    destination = destination.name,
    remoteId = remoteId,
)

fun TransactionDto.toRow() = TransactionRecord(
    id = id,
    notificationId = notificationId,
    ruleId = ruleId,
    type = enumOf<TxType>(type),
    amountMinor = amountMinor,
    currency = currency,
    merchant = merchant,
    cardLast4 = cardLast4,
    occurredAt = occurredAt,
    categoryId = categoryId,
    accountId = accountId,
    state = enumOf<TxState>(state),
    createdAt = createdAt,
    sentAt = sentAt,
    pairId = pairId,
    destination = destinationOf(destination),
    remoteId = remoteId,
)

fun OutboxItem.toDto() = OutboxDto(transactionId = transactionId, attempts = attempts, lastError = lastError, nextAttemptAt = nextAttemptAt)

fun OutboxDto.toRow() = OutboxItem(transactionId = transactionId, attempts = attempts, lastError = lastError, nextAttemptAt = nextAttemptAt)

/** The destination with this name. An unknown name means the file came from a build this one does not know. */
fun destinationOf(name: String): DestinationType = enumOf(name)

private inline fun <reified E : Enum<E>> enumOf(name: String): E =
    enumValues<E>().firstOrNull { it.name == name }
        ?: throw BackupException(BackupException.Reason.DAMAGED)
