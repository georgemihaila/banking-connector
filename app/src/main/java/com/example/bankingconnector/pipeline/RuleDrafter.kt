package com.example.bankingconnector.pipeline

import com.example.bankingconnector.data.AppDatabase
import com.example.bankingconnector.data.ParseRule
import com.example.bankingconnector.data.insertRule
import com.example.bankingconnector.destination.DestinationSettings
import com.example.bankingconnector.data.Settings
import com.example.bankingconnector.data.TxType
import com.example.bankingconnector.domain.RuleEngine
import com.example.bankingconnector.data.ClaudePurpose
import com.example.bankingconnector.net.ClaudeClassifierFactory
import com.example.bankingconnector.net.ClaudePrompts
import java.math.BigDecimal
import javax.inject.Inject

/** A rule proposed by Claude from an example notification. Shown to you before anything is saved. */
data class RulePreview(
    val packageName: String,
    val pattern: String?,
    val type: TxType,
    val categoryId: String?,
    val accountId: String?,
    val summary: String,
    val matchesExample: Boolean,
    val error: String? = null,
    /** Destination account for TRANSFER rules. */
    val transferAccountId: String? = null,
)

/** What the rule editor asks Claude to turn into a rule. */
data class RuleRequest(
    val packageName: String,
    val appLabel: String,
    val title: String,
    val example: String,
    val categoryId: String?,
    val accountId: String?,
    val instructions: String,
    val transferAccountId: String?,
)

/**
 * Builds a rule from an example notification using Claude. It never creates a transaction, never
 * queues anything and never sends anything. Saving only stores the rule.
 */
class RuleDrafter @Inject constructor(
    private val db: AppDatabase,
    private val settings: Settings,
    private val destinations: DestinationSettings,
    private val classifierFactory: ClaudeClassifierFactory,
) {

    suspend fun suggest(request: RuleRequest): RulePreview {
        val (packageName, appLabel, title, example, categoryId, accountId, instructions, transferAccountId) = request
        fun failed(message: String) =
            RulePreview(packageName, null, TxType.IGNORE, categoryId, accountId, "", false, message)

        if (!settings.hasClaude) return failed("Add an Anthropic key in Settings first.")
        val categories = destinations.catalog(destinations.activeDestination).categories
        // With a category chosen, the regex must name the merchant, so Claude is told to do that for this rule.
        val hints = listOf(instructions, if (categoryId != null) ClaudePrompts.MERCHANT_IN_REGEX else "")
            .filter { it.isNotBlank() }
            .joinToString(" ")
        val result = try {
            classifierFactory.create().classify(
                appLabel, title, example, categories, purpose = ClaudePurpose.DRAFT, hints = hints,
            )
        } catch (e: Exception) {
            return failed("Claude error: ${e.message?.take(200)}")
        }

        val fullText = RuleEngine.notificationText(title, example)
        val amount = result.amount?.let(RuleEngine::parseAmountMinor)
        val type = if (!result.isTransaction) TxType.IGNORE else result.txType() ?: TxType.EXPENSE
        val pattern = result.regex
        val matches = pattern != null &&
            RuleEngine.match(pattern, fullText) != null &&
            (!result.isTransaction || (amount != null && RuleEngine.validates(pattern, fullText, amount)))

        // A category you picked always wins over the one Claude suggests.
        val chosenCategory = categoryId ?: result.categoryId?.takeIf { id -> categories.any { it.id == id } }

        val summary = if (!result.isTransaction) {
            "Not a transaction. ${result.reason.orEmpty()}".trim()
        } else buildString {
            append(if (type == TxType.INCOME) "Income" else "Expense")
            amount?.let { append(" of ${formatMinor(it)} ${result.currency ?: settings.defaultCurrency}") }
            result.merchant?.let { append(" at $it") }
            result.cardLast4?.let { append(" (card ••$it)") }
        }

        return RulePreview(
            packageName = packageName,
            pattern = pattern,
            type = type,
            categoryId = chosenCategory,
            accountId = accountId,
            transferAccountId = transferAccountId,
            summary = summary,
            matchesExample = matches,
            error = if (matches) null
            else "The regex Claude wrote does not match this example. Add instructions and try again.",
        )
    }

    /** Stores a reviewed rule. Trusted, because you approved it here. */
    suspend fun save(p: RulePreview): Long {
        val pattern = requireNotNull(p.pattern) { "There is no regex to save" }
        require(p.matchesExample) { "The rule does not match its example" }
        require(p.type != TxType.TRANSFER || p.transferAccountId != null) { "A transfer needs a destination account" }
        return db.rules().insertRule(
            ParseRule.ai(
                packageName = p.packageName,
                pattern = pattern,
                type = p.type,
                categoryId = p.categoryId,
                trusted = true,
                accountId = p.accountId,
                transferAccountId = p.transferAccountId,
            ),
            destinations.activeDestination,
        )
    }

    private fun formatMinor(minor: Long): String =
        BigDecimal(minor).movePointLeft(2).setScale(2).toPlainString()
}
