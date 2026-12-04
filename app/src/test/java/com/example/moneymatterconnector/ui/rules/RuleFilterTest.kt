package com.example.moneymatterconnector.ui.rules

import com.example.moneymatterconnector.data.ParseRule
import com.example.moneymatterconnector.data.RuleSource
import com.example.moneymatterconnector.data.TxType
import org.junit.Assert.assertEquals
import org.junit.Test

class RuleFilterTest {

    private val labels = mapOf("com.bank" to "Bank", "com.shop" to "Shop")
    private val state = RulesUiState(
        rules = emptyList(),
        appLabels = labels,
        categoryNames = mapOf("food" to "Groceries"),
        accountNames = mapOf("savings" to "Savings account", "bank" to "Current"),
    )
    private val typeLabels = mapOf(
        TxType.EXPENSE to "Expense",
        TxType.INCOME to "Income",
        TxType.TRANSFER to "Transfer",
        TxType.IGNORE to "Ignore",
    )

    private fun rule(id: Long, pkg: String, pattern: String, type: TxType = TxType.EXPENSE, categoryId: String? = null, accountId: String? = null, transferAccountId: String? = null) =
        ParseRule(
            id = id,
            packageName = pkg,
            pattern = pattern,
            type = type,
            categoryId = categoryId,
            source = RuleSource.AI,
            trusted = true,
            createdAt = 0,
            accountId = accountId,
            transferAccountId = transferAccountId,
        )

    private val rules = listOf(
        rule(1, "com.shop", "SHOP (?<amount>\\d+)", categoryId = "food"),
        rule(2, "com.bank", "Transfer to (?<merchant>\\w+)", type = TxType.TRANSFER, transferAccountId = "savings"),
        rule(3, "com.bank", "Card paid (?<amount>\\d+)", accountId = "bank"),
        rule(4, "com.unknown", "Ping", type = TxType.IGNORE),
    )

    @Test
    fun groupsRulesByAppSortedByLabelAndKeepsRuleOrder() {
        val groups = groupRulesByApp(rules, labels)

        assertEquals(listOf("Bank", "com.unknown", "Shop"), groups.map { it.label })
        assertEquals(listOf(2L, 3L), groups[0].rules.map { it.id })
        assertEquals(listOf(4L), groups[1].rules.map { it.id })
        assertEquals(listOf(1L), groups[2].rules.map { it.id })
    }

    @Test
    fun appWithoutALabelIsGroupedUnderItsPackageName() {
        val group = groupRulesByApp(rules, labels).single { it.packageName == "com.unknown" }

        assertEquals("com.unknown", group.label)
    }

    @Test
    fun blankQueryKeepsEveryRule() {
        assertEquals(rules, filterRules(rules, "   ", state, typeLabels))
    }

    @Test
    fun matchesPatternCaseInsensitively() {
        assertEquals(listOf(1L), filterRules(rules, "shop", state, typeLabels).map { it.id })
    }

    @Test
    fun matchesAppLabelAndPackageName() {
        assertEquals(listOf(2L, 3L), filterRules(rules, "BANK", state, typeLabels).map { it.id })
        assertEquals(listOf(4L), filterRules(rules, "com.unknown", state, typeLabels).map { it.id })
    }

    @Test
    fun matchesCategoryAccountAndTransferDestinationNames() {
        assertEquals(listOf(1L), filterRules(rules, "groceries", state, typeLabels).map { it.id })
        assertEquals(listOf(3L), filterRules(rules, "current", state, typeLabels).map { it.id })
        assertEquals(listOf(2L), filterRules(rules, "savings", state, typeLabels).map { it.id })
    }

    @Test
    fun matchesTypeLabel() {
        assertEquals(listOf(2L), filterRules(rules, "transfer", state, typeLabels).map { it.id })
    }

    @Test
    fun everyWordMustMatch() {
        assertEquals(listOf(3L), filterRules(rules, "bank paid", state, typeLabels).map { it.id })
        assertEquals(emptyList<Long>(), filterRules(rules, "bank groceries", state, typeLabels).map { it.id })
    }

    @Test
    fun queryWithNoMatchGivesNoRules() {
        assertEquals(emptyList<Long>(), filterRules(rules, "nothing like this", state, typeLabels).map { it.id })
    }
}
