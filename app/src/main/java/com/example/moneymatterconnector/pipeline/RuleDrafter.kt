package com.example.moneymatterconnector.pipeline

import com.example.moneymatterconnector.AppContainer
import com.example.moneymatterconnector.data.ParseRule
import com.example.moneymatterconnector.data.RuleSource
import com.example.moneymatterconnector.data.TxType
import com.example.moneymatterconnector.domain.RuleEngine
import java.math.BigDecimal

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

/**
 * Builds a rule from an example notification using Claude. It never creates a transaction, never
 * queues anything and never sends anything. Saving only stores the rule.
 */
class RuleDrafter(private val c: AppContainer) {

    suspend fun suggest(
        packageName: String,
        appLabel: String,
        title: String,
        example: String,
        categoryId: String?,
        accountId: String?,
        instructions: String,
        transferAccountId: String?,
    ): RulePreview {
        fun failed(message: String) =
            RulePreview(packageName, null, TxType.IGNORE, categoryId, accountId, "", false, message)

        if (!c.settings.hasClaude) return failed("Add an Anthropic key in Settings first.")
        val categories = c.settings.categories
        val result = try {
            c.classifier().classify(appLabel, title, example, categories, instructions)
        } catch (e: Exception) {
            return failed("Claude error: ${e.message?.take(200)}")
        }

        val fullText = listOf(title, example).filter { it.isNotBlank() }.joinToString(" | ")
        val amount = result.amount?.let(RuleEngine::parseAmountMinor)
        val type = when {
            !result.isTransaction -> TxType.IGNORE
            result.type?.uppercase() == "INCOME" -> TxType.INCOME
            result.type?.uppercase() == "TRANSFER" -> TxType.TRANSFER
            else -> TxType.EXPENSE
        }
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
            amount?.let { append(" of ${formatMinor(it)} ${result.currency ?: c.settings.defaultCurrency}") }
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
        return c.db.rules().insert(
            ParseRule(
                packageName = p.packageName,
                pattern = pattern,
                type = p.type,
                categoryId = p.categoryId,
                source = RuleSource.AI,
                trusted = true,
                accountId = p.accountId,
                transferAccountId = p.transferAccountId,
                createdAt = System.currentTimeMillis(),
            )
        )
    }

    private fun formatMinor(minor: Long): String =
        BigDecimal(minor).movePointLeft(2).setScale(2).toPlainString()
}
