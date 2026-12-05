package com.example.bankingconnector.backup

import com.example.bankingconnector.net.Account
import com.example.bankingconnector.net.Category
import kotlinx.serialization.Serializable

/*
 * The backup document. These classes are the file format, so they are separate from the Room entities: a later
 * version can change its tables without changing what an old file means. Enums are stored by name, times in
 * milliseconds since 1970, and a null field means "not set".
 */

/** The whole document, before encryption. An encrypted file holds this same JSON inside its ciphertext. */
@Serializable
data class BackupDocument(
    val format: String = BackupFormat.NAME,
    val version: Int = BackupFormat.VERSION,
    val encrypted: Boolean = false,
    val createdAt: Long,
    val contents: BackupContents,
)

/** What the document carries. [history] is null when the backup was made without history. */
@Serializable
data class BackupContents(
    val monitoredApps: List<AppDto> = emptyList(),
    val appTargets: List<AppTargetDto> = emptyList(),
    val rules: List<RuleDto> = emptyList(),
    val ruleTargets: List<RuleTargetDto> = emptyList(),
    val settings: SettingsDto = SettingsDto(),
    val history: HistoryDto? = null,
)

@Serializable
data class AppDto(val packageName: String, val label: String, val enabled: Boolean)

/** The account one app posts to, for one destination. [destination] is a DestinationType name. */
@Serializable
data class AppTargetDto(val packageName: String, val destination: String, val accountId: String? = null)

@Serializable
data class RuleDto(
    val id: Long,
    val packageName: String,
    val pattern: String,
    /** A TxType name. */
    val type: String,
    /** A RuleSource name. */
    val source: String,
    val trusted: Boolean,
    val enabled: Boolean,
    val hitCount: Int,
    val createdAt: Long,
)

/** One rule's picks for one destination. */
@Serializable
data class RuleTargetDto(
    val ruleId: Long,
    val destination: String,
    val accountId: String? = null,
    val categoryId: String? = null,
    val transferAccountId: String? = null,
)

/**
 * The saved options. A null value means "never set", and restoring it removes the saved value so the default applies.
 * Times of the last capture or connection are status, not settings, so they are not here.
 */
@Serializable
data class SettingsDto(
    val activeDestination: String? = null,
    /** The random id of the install that made the sends. Kept, so re-sent transactions keep the same external ids. */
    val installId: String? = null,
    val claudeKey: String? = null,
    val claudeModel: String? = null,
    val claudeSystemPrompt: String? = null,
    val claudeRegexPrompt: String? = null,
    /** An AiProvider name. Null in backups made before the provider choice. */
    val aiProvider: String? = null,
    val openAiKey: String? = null,
    val openAiModel: String? = null,
    val customUrl: String? = null,
    val customKey: String? = null,
    val customModel: String? = null,
    val defaultCurrency: String? = null,
    /** A ReviewMode name. */
    val reviewMode: String? = null,
    val dedupMinutes: Int? = null,
    /** Keyed by DestinationType name. Only destinations with something saved are listed. */
    val destinations: Map<String, DestinationDto> = emptyMap(),
)

/** Everything saved for one destination: its form values, cached catalog, default account and memo. */
@Serializable
data class DestinationDto(
    val config: Map<String, String> = emptyMap(),
    val accounts: List<Account> = emptyList(),
    val categories: List<Category> = emptyList(),
    val defaultAccountId: String? = null,
    val memo: Map<String, String> = emptyMap(),
)

/** The transactions, the send queue and the captured notifications. */
@Serializable
data class HistoryDto(
    val notifications: List<NotificationDto> = emptyList(),
    val transactions: List<TransactionDto> = emptyList(),
    val outbox: List<OutboxDto> = emptyList(),
)

@Serializable
data class NotificationDto(
    val id: Long,
    val packageName: String,
    val appLabel: String,
    val title: String,
    val text: String,
    val postedAt: Long,
    /** A NotifStatus name. */
    val status: String,
    val note: String? = null,
    val ruleId: Long? = null,
    val transactionId: Long? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
)

@Serializable
data class TransactionDto(
    val id: Long,
    val notificationId: Long? = null,
    val ruleId: Long? = null,
    /** A TxType name. */
    val type: String,
    val amountMinor: Long,
    val currency: String,
    val merchant: String? = null,
    val cardLast4: String? = null,
    val occurredAt: Long,
    val categoryId: String? = null,
    val accountId: String? = null,
    /** A TxState name. */
    val state: String,
    val createdAt: Long,
    val sentAt: Long? = null,
    val pairId: Long? = null,
    /** A DestinationType name. */
    val destination: String,
    val remoteId: String? = null,
)

@Serializable
data class OutboxDto(
    val transactionId: Long,
    val attempts: Int = 0,
    val lastError: String? = null,
    val nextAttemptAt: Long = 0,
)
