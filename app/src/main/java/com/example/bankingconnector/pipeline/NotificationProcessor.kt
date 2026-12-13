package com.example.bankingconnector.pipeline

import android.content.Context
import com.example.bankingconnector.R
import com.example.bankingconnector.data.AppDatabase
import com.example.bankingconnector.data.CapturedNotification
import com.example.bankingconnector.data.MonitoredApp
import com.example.bankingconnector.data.NotifStatus
import com.example.bankingconnector.data.OutboxItem
import com.example.bankingconnector.data.ParseRule
import com.example.bankingconnector.data.ReviewMode
import com.example.bankingconnector.data.Settings
import com.example.bankingconnector.data.TransactionRecord
import com.example.bankingconnector.data.TxState
import com.example.bankingconnector.data.TxType
import com.example.bankingconnector.data.insertRule
import com.example.bankingconnector.destination.DestinationSettings
import com.example.bankingconnector.destination.DestinationText
import com.example.bankingconnector.destination.DestinationType
import com.example.bankingconnector.domain.Draft
import com.example.bankingconnector.domain.RuleEngine
import com.example.bankingconnector.net.Category
import com.example.bankingconnector.net.Classification
import com.example.bankingconnector.data.ClaudePurpose
import com.example.bankingconnector.net.AiClassifierFactory
import com.example.bankingconnector.net.ClaudePrompts
import com.example.bankingconnector.work.SendWork
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/**
 * Turns one captured notification into transactions:
 *  1. known rule (regex) -> draft, or ignore
 *  2. otherwise Claude classifies it, proposes a regex, and the regex is checked locally
 *  3. duplicates (same type, amount, currency, card and account within the window) are merged
 *  4. transfers become two linked transactions: an expense from the source and an income into the destination
 *  5. transactions wait for review or go to the send queue, depending on settings and rule trust
 */
class NotificationProcessor @Inject constructor(
    private val db: AppDatabase,
    private val settings: Settings,
    private val destinations: DestinationSettings,
    private val text: DestinationText,
    private val classifierFactory: AiClassifierFactory,
    @param:ApplicationContext private val context: Context,
) : NotificationHandler {

    override suspend fun process(notificationId: Long) {
        val n = db.notifications().get(notificationId) ?: return
        // Every step of this notification uses the destination that is active now.
        val target = destinations.activeDestination
        val app = db.apps().get(n.packageName, target)
        if (app == null || !app.enabled) {
            setResult(n, NotifStatus.IGNORED, "App not monitored", null, null)
            return
        }

        val fullText = RuleEngine.notificationText(n.title, n.text)
        for (rule in db.rules().enabledFor(n.packageName, target)) {
            // An ignore rule Claude proposed only applies once you approve it in the Outbox.
            if (rule.type == TxType.IGNORE && !rule.trusted) continue
            val groups = RuleEngine.match(rule.pattern, fullText) ?: continue
            db.rules().hit(rule.id)
            if (rule.type == TxType.IGNORE) {
                setResult(n, NotifStatus.IGNORED, "Matched an ignore rule", rule.id, null)
                return
            }
            val draft = RuleEngine.draft(groups, rule.type, settings.defaultCurrency, text = fullText)
            if (draft == null) {
                setResult(n, NotifStatus.UNCLASSIFIED, "Rule matched but no amount was found", rule.id, null)
                return
            }
            record(n, app, rule, rule.categoryId, draft, target)
            return
        }

        // No rule matched: ask Claude.
        if (!settings.hasAi) {
            setResult(n, NotifStatus.UNCLASSIFIED, "No rule matches and no Claude key is set", null, null)
            return
        }
        val categories = destinations.catalog(target).categories
        var result = askClaude(n, categories, hints = ClaudePrompts.MERCHANT_IN_REGEX) ?: return
        var problem = regexProblem(result, fullText)
        if (problem != null) {
            // The regex Claude gave cannot be used locally. Ask once more and say why, so that the next
            // notification of this kind can be read without Claude.
            result = askClaude(
                n,
                categories,
                hints = listOf(
                    ClaudePrompts.MERCHANT_IN_REGEX,
                    "Your previous answer was rejected because $problem. Give a corrected regular expression " +
                        "that matches this notification and captures its amount.",
                ).joinToString(" "),
            ) ?: return
            problem = regexProblem(result, fullText)
        }

        val categoryId = result.categoryId?.takeIf { id -> categories.any { it.id == id } }

        if (!result.isTransaction) {
            // Claude proposes a pattern so similar notifications are ignored without calling Claude again. The rule
            // waits untrusted: it applies only once you approve it in the Outbox.
            val ruleId = result.regex?.takeIf { problem == null }?.let {
                db.rules().insertRule(
                    ParseRule.fromNotification(n.packageName, it, TxType.IGNORE, categoryId = null, trusted = false),
                    target,
                )
            }
            if (ruleId != null) {
                setResult(
                    n, NotifStatus.UNCLASSIFIED,
                    "Claude suggests ignoring this: ${result.reason.orEmpty()} Approve the ignore rule in the Outbox.",
                    ruleId, null,
                )
            } else {
                setResult(n, NotifStatus.IGNORED, "Claude: not a transaction. ${result.reason.orEmpty()}", null, null)
            }
            return
        }

        val type = result.txType() ?: run {
            setResult(n, NotifStatus.UNCLASSIFIED, "Claude did not say expense, income or transfer", null, null)
            return
        }
        val amount = result.amount?.let(RuleEngine::parseAmountMinor)
        if (amount == null) {
            setResult(n, NotifStatus.UNCLASSIFIED, "Claude did not return an amount", null, null)
            return
        }

        // The AI regex is only kept if it reproduces the amount on this very notification.
        val regex = result.regex
        val rule = if (regex != null && problem == null) {
            // Untrusted until you approve the transaction. It starts at one hit for this notification, so
            // record() below must not hit it again.
            val id = db.rules().insertRule(
                ParseRule.fromNotification(n.packageName, regex, type, categoryId, trusted = false),
                target,
            )
            db.rules().get(id, target)
        } else null

        val draft = Draft(
            type = type,
            amountMinor = amount,
            // The code beside the amount in the notification comes first: it is what the bank actually printed.
            currency = RuleEngine.currencyNextToAmount(fullText, result.amount)
                ?: result.currency?.uppercase()
                ?: settings.defaultCurrency,
            merchant = result.merchant,
            cardLast4 = result.cardLast4?.takeLast(4),
        )
        // Without a rule the transaction is still created for review, just not linked to a stored rule.
        record(n, app, rule, categoryId, draft, target)
    }

    /** Asks Claude. Returns null after recording the failure when Claude could not answer. */
    private suspend fun askClaude(n: CapturedNotification, categories: List<Category>, hints: String): Classification? =
        try {
            try {
                classify(n, categories, hints)
            } catch (e: NoSuchElementException) {
                // Claude's reply had no text to read. Ask once more, saying the answer must be plain text.
                classify(n, categories, hints + " Answer with the JSON object as plain text in your reply.")
            }
        } catch (e: java.io.IOException) {
            throw e // network problem: let WorkManager retry
        } catch (e: Exception) {
            setResult(n, NotifStatus.UNCLASSIFIED, "Claude error: ${e.message?.take(160)}", null, null)
            null
        }

    private suspend fun classify(n: CapturedNotification, categories: List<Category>, hints: String): Classification =
        classifierFactory.create().classify(
            n.appLabel, n.title, n.text, categories, purpose = ClaudePurpose.CLASSIFY, hints = hints,
        )

    /** Why Claude's answer cannot become a local rule, or null when its regex works on this notification. */
    private fun regexProblem(result: Classification, fullText: String): String? {
        if (!result.isTransaction) return RuleEngine.problem(result.regex, fullText, null)
        val amount = result.amount?.let(RuleEngine::parseAmountMinor)
            ?: return "it did not give a readable amount"
        return RuleEngine.problem(result.regex, fullText, amount)
    }

    /**
     * Stores the transaction(s) for one notification. [rule] is the rule that read it, or null when Claude
     * read it without a stored rule. Trust, account and transfer destination come from the rule.
     */
    private suspend fun record(
        n: CapturedNotification,
        app: MonitoredApp,
        rule: ParseRule?,
        categoryId: String?,
        draft: Draft,
        target: DestinationType,
    ) {
        val source = rule?.accountId ?: app.accountId ?: destinations.defaultAccountId(target)
        val windowMs = settings.dedupMinutes * 60_000L
        val state = stateFor(rule?.trusted ?: false)

        if (draft.type == TxType.TRANSFER) {
            val destination = rule?.transferAccountId
            if (destination == null) {
                setResult(n, NotifStatus.UNCLASSIFIED, "This is a transfer. Set its destination account in Rules.", rule?.id, null)
                return
            }
            recordTransfer(n, rule?.id, categoryId, state, draft, source, destination, windowMs, target)
            return
        }

        val duplicate = findDuplicate(n, draft.type, draft, source, windowMs, target)
        if (duplicate != null) {
            if (duplicate.merchant == null && draft.merchant != null) {
                db.transactions().setMerchant(duplicate.id, draft.merchant)
            }
            setResult(n, NotifStatus.DUPLICATE, "Same payment as transaction #${duplicate.id}", rule?.id, duplicate.id)
            return
        }

        val txId = insertTx(n, draft.type, source, draft, categoryId, rule?.id, state, target)
        setResult(n, NotifStatus.TRANSACTION, noteFor(state, target), rule?.id, txId)
    }

    /**
     * A transfer becomes an expense from the source account and an income into the destination account.
     * If the other side was already recorded (an income in the destination account), only the expense is
     * added and the two are linked. If this side was already recorded, nothing new is created.
     */
    private suspend fun recordTransfer(
        n: CapturedNotification,
        ruleId: Long?,
        categoryId: String?,
        state: TxState,
        draft: Draft,
        source: String?,
        destination: String,
        windowMs: Long,
        target: DestinationType,
    ) {
        val alreadyOut = findDuplicate(n, TxType.EXPENSE, draft, source, windowMs, target)
        if (alreadyOut != null) {
            setResult(n, NotifStatus.DUPLICATE, "Same transfer as transaction #${alreadyOut.id}", ruleId, alreadyOut.id)
            return
        }

        val incoming = similar(n, draft, windowMs, target)
            .firstOrNull { it.type == TxType.INCOME && it.accountId == destination && it.pairId == null }

        val outId = insertTx(n, TxType.EXPENSE, source, draft, categoryId, ruleId, state, target)
        if (incoming != null) {
            link(outId, incoming.id)
            setResult(n, NotifStatus.TRANSACTION, "Transfer paired with income #${incoming.id}", ruleId, outId)
            return
        }
        val inId = insertTx(n, TxType.INCOME, destination, draft, null, ruleId, state, target)
        link(outId, inId)
        setResult(n, NotifStatus.TRANSACTION, "Transfer: two linked transactions", ruleId, outId)
    }

    private suspend fun findDuplicate(
        n: CapturedNotification,
        type: TxType,
        draft: Draft,
        account: String?,
        windowMs: Long,
        target: DestinationType,
    ): TransactionRecord? = similar(n, draft, windowMs, target)
        .firstOrNull { other ->
            other.type == type &&
                (other.accountId == null || account == null || other.accountId == account) &&
                (other.cardLast4 == null || draft.cardLast4 == null || other.cardLast4 == draft.cardLast4)
        }

    /**
     * Non-rejected transactions for [target] with the same amount and currency close in time to this notification.
     * Duplicates are only looked for within one destination.
     */
    private suspend fun similar(
        n: CapturedNotification,
        draft: Draft,
        windowMs: Long,
        target: DestinationType,
    ): List<TransactionRecord> = db.transactions().similar(
        draft.amountMinor, draft.currency, n.postedAt - windowMs, n.postedAt + windowMs, target,
    )

    private suspend fun insertTx(
        n: CapturedNotification,
        type: TxType,
        accountId: String?,
        draft: Draft,
        categoryId: String?,
        ruleId: Long?,
        state: TxState,
        target: DestinationType,
    ): Long {
        val txId = db.transactions().insert(
            TransactionRecord(
                notificationId = n.id,
                ruleId = ruleId,
                type = type,
                amountMinor = draft.amountMinor,
                currency = draft.currency,
                merchant = draft.merchant,
                cardLast4 = draft.cardLast4,
                occurredAt = n.postedAt,
                categoryId = categoryId,
                accountId = accountId,
                state = state,
                createdAt = System.currentTimeMillis(),
                destination = target,
            )
        )
        if (state == TxState.QUEUED) {
            db.outbox().upsert(OutboxItem(transactionId = txId))
            SendWork.enqueue(context)
        }
        return txId
    }

    private suspend fun link(a: Long, b: Long) {
        db.transactions().setPair(a, b)
        db.transactions().setPair(b, a)
    }

    private fun stateFor(trusted: Boolean): TxState = when (settings.reviewMode) {
        ReviewMode.ALWAYS_REVIEW -> TxState.PENDING_REVIEW
        ReviewMode.ALWAYS_AUTO -> TxState.QUEUED
        ReviewMode.AUTO_TRUSTED -> if (trusted) TxState.QUEUED else TxState.PENDING_REVIEW
    }

    private fun noteFor(state: TxState, target: DestinationType): String =
        if (state == TxState.QUEUED) text.format(R.string.notif_queued_for, text.nameOf(target))
        else text.format(R.string.notif_waiting_for_review)

    private suspend fun setResult(
        n: CapturedNotification,
        status: NotifStatus,
        note: String?,
        ruleId: Long?,
        txId: Long?,
    ) {
        db.notifications().setResult(n.id, status, note, ruleId, txId)
    }

}
