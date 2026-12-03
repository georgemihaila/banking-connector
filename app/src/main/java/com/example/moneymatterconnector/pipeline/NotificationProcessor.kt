package com.example.moneymatterconnector.pipeline

import android.content.Context
import com.example.moneymatterconnector.AppContainer
import com.example.moneymatterconnector.data.CapturedNotification
import com.example.moneymatterconnector.data.MonitoredApp
import com.example.moneymatterconnector.data.NotifStatus
import com.example.moneymatterconnector.data.ParseRule
import com.example.moneymatterconnector.data.ReviewMode
import com.example.moneymatterconnector.data.RuleSource
import com.example.moneymatterconnector.data.TransactionRecord
import com.example.moneymatterconnector.data.TxState
import com.example.moneymatterconnector.data.TxType
import com.example.moneymatterconnector.data.OutboxItem
import com.example.moneymatterconnector.domain.Draft
import com.example.moneymatterconnector.domain.RuleEngine
import com.example.moneymatterconnector.work.SendWork

/**
 * Turns one captured notification into a transaction:
 *  1. known rule (regex) -> draft, or ignore
 *  2. otherwise Claude classifies it, proposes a regex, and the regex is checked locally
 *  3. duplicates (same amount, currency, card within the window) are merged
 *  4. the transaction waits for review or goes to the send queue, depending on settings and rule trust
 */
class NotificationProcessor(private val c: AppContainer, private val context: Context) {

    suspend fun process(notificationId: Long) {
        val db = c.db
        val n = db.notifications().get(notificationId) ?: return
        val app = db.apps().get(n.packageName)
        if (app == null || !app.enabled) {
            setResult(n, NotifStatus.IGNORED, "App not monitored", null, null)
            return
        }

        val fullText = fullText(n)
        for (rule in db.rules().enabledFor(n.packageName)) {
            val groups = RuleEngine.match(rule.pattern, fullText) ?: continue
            db.rules().hit(rule.id)
            if (rule.type == TxType.IGNORE) {
                setResult(n, NotifStatus.IGNORED, "Matched an ignore rule", rule.id, null)
                return
            }
            val draft = RuleEngine.draft(groups, rule.type, c.settings.defaultCurrency)
            if (draft == null) {
                setResult(n, NotifStatus.UNCLASSIFIED, "Rule matched but no amount was found", rule.id, null)
                return
            }
            record(n, app, rule, draft)
            return
        }

        // No rule matched: ask Claude.
        if (!c.settings.hasClaude) {
            setResult(n, NotifStatus.UNCLASSIFIED, "No rule matches and no Claude key is set", null, null)
            return
        }
        val categories = c.settings.categories
        val result = try {
            c.classifier().classify(n.appLabel, n.title, n.text, categories)
        } catch (e: java.io.IOException) {
            throw e // network problem: let WorkManager retry
        } catch (e: Exception) {
            setResult(n, NotifStatus.UNCLASSIFIED, "Claude error: ${e.message?.take(160)}", null, null)
            return
        }

        val categoryId = result.categoryId?.takeIf { id -> categories.any { it.id == id } }

        if (!result.isTransaction) {
            // Remember the pattern so similar notifications are ignored without calling Claude again.
            val ruleId = result.regex?.takeIf { RuleEngine.match(it, fullText) != null }?.let {
                db.rules().insert(
                    ParseRule(
                        packageName = n.packageName,
                        pattern = it,
                        type = TxType.IGNORE,
                        categoryId = null,
                        source = RuleSource.AI,
                        trusted = true,
                        createdAt = System.currentTimeMillis(),
                    )
                )
            }
            setResult(n, NotifStatus.IGNORED, "Claude: not a transaction. ${result.reason.orEmpty()}", ruleId, null)
            return
        }

        val type = when (result.type?.uppercase()) {
            "INCOME" -> TxType.INCOME
            "EXPENSE" -> TxType.EXPENSE
            else -> {
                setResult(n, NotifStatus.UNCLASSIFIED, "Claude did not say expense or income", null, null)
                return
            }
        }
        val amount = result.amount?.let(RuleEngine::parseAmountMinor)
        if (amount == null) {
            setResult(n, NotifStatus.UNCLASSIFIED, "Claude did not return an amount", null, null)
            return
        }

        // The AI regex is only kept if it reproduces the amount on this very notification.
        val regex = result.regex
        val validRegex = regex != null && RuleEngine.validates(regex, fullText, amount)
        val rule = if (validRegex) {
            val id = db.rules().insert(
                ParseRule(
                    packageName = n.packageName,
                    pattern = regex!!,
                    type = type,
                    categoryId = categoryId,
                    source = RuleSource.AI,
                    trusted = false, // becomes trusted when you approve the transaction
                    createdAt = System.currentTimeMillis(),
                )
            )
            db.rules().get(id)
        } else null

        val draft = Draft(
            type = type,
            amountMinor = amount,
            currency = result.currency?.uppercase() ?: c.settings.defaultCurrency,
            merchant = result.merchant,
            cardLast4 = result.cardLast4?.takeLast(4),
        )
        if (rule != null) {
            record(n, app, rule, draft)
        } else {
            // Still useful: the transaction is created for review, just without a stored rule.
            recordWithoutRule(n, app, categoryId, draft)
        }
    }

    private suspend fun record(n: CapturedNotification, app: MonitoredApp, rule: ParseRule, draft: Draft) {
        val categoryId = rule.categoryId
        recordInternal(n, app, rule.id, categoryId, rule.trusted, draft, rule.accountId)
    }

    private suspend fun recordWithoutRule(n: CapturedNotification, app: MonitoredApp, categoryId: String?, draft: Draft) {
        recordInternal(n, app, null, categoryId, trusted = false, draft = draft)
    }

    private suspend fun recordInternal(
        n: CapturedNotification,
        app: MonitoredApp,
        ruleId: Long?,
        categoryId: String?,
        trusted: Boolean,
        draft: Draft,
        accountId: String? = null,
    ) {
        val db = c.db
        val windowMs = c.settings.dedupMinutes * 60_000L
        val duplicate = db.transactions()
            .similar(draft.amountMinor, draft.currency, n.postedAt - windowMs, n.postedAt + windowMs)
            .firstOrNull { other ->
                other.cardLast4 == null || draft.cardLast4 == null || other.cardLast4 == draft.cardLast4
            }
        if (duplicate != null) {
            if (duplicate.merchant == null && draft.merchant != null) {
                db.transactions().setMerchant(duplicate.id, draft.merchant)
            }
            setResult(n, NotifStatus.DUPLICATE, "Same payment as transaction #${duplicate.id}", ruleId, duplicate.id)
            return
        }

        val state = when (c.settings.reviewMode) {
            ReviewMode.ALWAYS_REVIEW -> TxState.PENDING_REVIEW
            ReviewMode.ALWAYS_AUTO -> TxState.QUEUED
            ReviewMode.AUTO_TRUSTED -> if (trusted) TxState.QUEUED else TxState.PENDING_REVIEW
        }
        val txId = db.transactions().insert(
            TransactionRecord(
                notificationId = n.id,
                ruleId = ruleId,
                type = draft.type,
                amountMinor = draft.amountMinor,
                currency = draft.currency,
                merchant = draft.merchant,
                cardLast4 = draft.cardLast4,
                occurredAt = n.postedAt,
                categoryId = categoryId,
                accountId = accountId ?: app.accountId ?: c.settings.defaultAccountId,
                state = state,
                createdAt = System.currentTimeMillis(),
            )
        )
        if (state == TxState.QUEUED) {
            db.outbox().upsert(OutboxItem(transactionId = txId))
            SendWork.enqueue(context)
        }
        val note = if (state == TxState.QUEUED) "Queued for MoneyMatter" else "Waiting for your review"
        setResult(n, NotifStatus.TRANSACTION, note, ruleId, txId)
    }

    private suspend fun setResult(
        n: CapturedNotification,
        status: NotifStatus,
        note: String?,
        ruleId: Long?,
        txId: Long?,
    ) {
        c.db.notifications().setResult(n.id, status, note, ruleId, txId)
    }

    private fun fullText(n: CapturedNotification): String =
        listOf(n.title, n.text).filter { it.isNotBlank() }.joinToString(" | ")
}
