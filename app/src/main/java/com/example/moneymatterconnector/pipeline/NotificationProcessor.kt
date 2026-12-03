package com.example.moneymatterconnector.pipeline

import android.content.Context
import com.example.moneymatterconnector.AppContainer
import com.example.moneymatterconnector.data.CapturedNotification
import com.example.moneymatterconnector.data.MonitoredApp
import com.example.moneymatterconnector.data.NotifStatus
import com.example.moneymatterconnector.data.OutboxItem
import com.example.moneymatterconnector.data.ParseRule
import com.example.moneymatterconnector.data.ReviewMode
import com.example.moneymatterconnector.data.TransactionRecord
import com.example.moneymatterconnector.data.TxState
import com.example.moneymatterconnector.data.TxType
import com.example.moneymatterconnector.domain.Draft
import com.example.moneymatterconnector.domain.RuleEngine
import com.example.moneymatterconnector.net.Category
import com.example.moneymatterconnector.net.Classification
import com.example.moneymatterconnector.work.SendWork

/**
 * Turns one captured notification into transactions:
 *  1. known rule (regex) -> draft, or ignore
 *  2. otherwise Claude classifies it, proposes a regex, and the regex is checked locally
 *  3. duplicates (same type, amount, currency, card and account within the window) are merged
 *  4. transfers become two linked transactions: an expense from the source and an income into the destination
 *  5. transactions wait for review or go to the send queue, depending on settings and rule trust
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

        val fullText = RuleEngine.notificationText(n.title, n.text)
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
            record(n, app, rule, rule.categoryId, draft)
            return
        }

        // No rule matched: ask Claude.
        if (!c.settings.hasClaude) {
            setResult(n, NotifStatus.UNCLASSIFIED, "No rule matches and no Claude key is set", null, null)
            return
        }
        val categories = c.settings.categories
        var result = askClaude(n, categories, hints = "") ?: return
        var problem = regexProblem(result, fullText)
        if (problem != null) {
            // The regex Claude gave cannot be used locally. Ask once more and say why, so that the next
            // notification of this kind can be read without Claude.
            result = askClaude(
                n,
                categories,
                hints = "Your previous answer was rejected because $problem. Give a corrected regular expression " +
                    "that matches this notification and captures its amount.",
            ) ?: return
            problem = regexProblem(result, fullText)
        }

        val categoryId = result.categoryId?.takeIf { id -> categories.any { it.id == id } }

        if (!result.isTransaction) {
            // Remember the pattern so similar notifications are ignored without calling Claude again.
            val ruleId = result.regex?.takeIf { problem == null }?.let {
                db.rules().insert(
                    ParseRule.ai(n.packageName, it, TxType.IGNORE, categoryId = null, trusted = true)
                )
            }
            setResult(n, NotifStatus.IGNORED, "Claude: not a transaction. ${result.reason.orEmpty()}", ruleId, null)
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
            // Untrusted until you approve the transaction.
            val id = db.rules().insert(ParseRule.ai(n.packageName, regex, type, categoryId, trusted = false))
            db.rules().get(id)
        } else null

        val draft = Draft(
            type = type,
            amountMinor = amount,
            currency = result.currency?.uppercase() ?: c.settings.defaultCurrency,
            merchant = result.merchant,
            cardLast4 = result.cardLast4?.takeLast(4),
        )
        // Without a rule the transaction is still created for review, just not linked to a stored rule.
        record(n, app, rule, categoryId, draft)
    }

    /** Asks Claude. Returns null after recording the failure when Claude could not answer. */
    private suspend fun askClaude(n: CapturedNotification, categories: List<Category>, hints: String): Classification? =
        try {
            c.classifier().classify(n.appLabel, n.title, n.text, categories, hints)
        } catch (e: java.io.IOException) {
            throw e // network problem: let WorkManager retry
        } catch (e: Exception) {
            setResult(n, NotifStatus.UNCLASSIFIED, "Claude error: ${e.message?.take(160)}", null, null)
            null
        }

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
    ) {
        val source = rule?.accountId ?: app.accountId ?: c.settings.defaultAccountId
        val windowMs = c.settings.dedupMinutes * 60_000L
        val state = stateFor(rule?.trusted ?: false)

        if (draft.type == TxType.TRANSFER) {
            val destination = rule?.transferAccountId
            if (destination == null) {
                setResult(n, NotifStatus.UNCLASSIFIED, "This is a transfer. Set its destination account in Rules.", rule?.id, null)
                return
            }
            recordTransfer(n, rule?.id, categoryId, state, draft, source, destination, windowMs)
            return
        }

        val duplicate = findDuplicate(n, draft.type, draft, source, windowMs)
        if (duplicate != null) {
            if (duplicate.merchant == null && draft.merchant != null) {
                c.db.transactions().setMerchant(duplicate.id, draft.merchant)
            }
            setResult(n, NotifStatus.DUPLICATE, "Same payment as transaction #${duplicate.id}", rule?.id, duplicate.id)
            return
        }

        val txId = insertTx(n, draft.type, source, draft, categoryId, rule?.id, state)
        setResult(n, NotifStatus.TRANSACTION, noteFor(state), rule?.id, txId)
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
    ) {
        val db = c.db
        val alreadyOut = findDuplicate(n, TxType.EXPENSE, draft, source, windowMs)
        if (alreadyOut != null) {
            setResult(n, NotifStatus.DUPLICATE, "Same transfer as transaction #${alreadyOut.id}", ruleId, alreadyOut.id)
            return
        }

        val incoming = similar(n, draft, windowMs)
            .firstOrNull { it.type == TxType.INCOME && it.accountId == destination && it.pairId == null }

        val outId = insertTx(n, TxType.EXPENSE, source, draft, categoryId, ruleId, state)
        if (incoming != null) {
            link(outId, incoming.id)
            setResult(n, NotifStatus.TRANSACTION, "Transfer paired with income #${incoming.id}", ruleId, outId)
            return
        }
        val inId = insertTx(n, TxType.INCOME, destination, draft, null, ruleId, state)
        link(outId, inId)
        setResult(n, NotifStatus.TRANSACTION, "Transfer: two linked transactions", ruleId, outId)
    }

    private suspend fun findDuplicate(
        n: CapturedNotification,
        type: TxType,
        draft: Draft,
        account: String?,
        windowMs: Long,
    ): TransactionRecord? = similar(n, draft, windowMs)
        .firstOrNull { other ->
            other.type == type &&
                (other.accountId == null || account == null || other.accountId == account) &&
                (other.cardLast4 == null || draft.cardLast4 == null || other.cardLast4 == draft.cardLast4)
        }

    /** Non-rejected transactions with the same amount and currency close in time to this notification. */
    private suspend fun similar(n: CapturedNotification, draft: Draft, windowMs: Long): List<TransactionRecord> =
        c.db.transactions().similar(draft.amountMinor, draft.currency, n.postedAt - windowMs, n.postedAt + windowMs)

    private suspend fun insertTx(
        n: CapturedNotification,
        type: TxType,
        accountId: String?,
        draft: Draft,
        categoryId: String?,
        ruleId: Long?,
        state: TxState,
    ): Long {
        val db = c.db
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
            )
        )
        if (state == TxState.QUEUED) {
            db.outbox().upsert(OutboxItem(transactionId = txId))
            SendWork.enqueue(context)
        }
        return txId
    }

    private suspend fun link(a: Long, b: Long) {
        c.db.transactions().setPair(a, b)
        c.db.transactions().setPair(b, a)
    }

    private fun stateFor(trusted: Boolean): TxState = when (c.settings.reviewMode) {
        ReviewMode.ALWAYS_REVIEW -> TxState.PENDING_REVIEW
        ReviewMode.ALWAYS_AUTO -> TxState.QUEUED
        ReviewMode.AUTO_TRUSTED -> if (trusted) TxState.QUEUED else TxState.PENDING_REVIEW
    }

    private fun noteFor(state: TxState): String =
        if (state == TxState.QUEUED) "Queued for MoneyMatter" else "Waiting for your review"

    private suspend fun setResult(
        n: CapturedNotification,
        status: NotifStatus,
        note: String?,
        ruleId: Long?,
        txId: Long?,
    ) {
        c.db.notifications().setResult(n.id, status, note, ruleId, txId)
    }

}
