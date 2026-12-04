package com.example.moneymatterconnector.domain.presets

import com.example.moneymatterconnector.data.TxType
import com.example.moneymatterconnector.domain.RuleEngine

/**
 * The checks every bank preset must pass. [BankPresetsTest] runs them on every registered preset, and on test-only
 * presets so the checks themselves are exercised while the registry is empty.
 */
object PresetChecks {
    /** Only used to read the parsed draft; the preset's own currency is checked when it sets one. */
    private const val DEFAULT_CURRENCY = "XXX"
    private val amountGroup = Regex("""\(\?<amount>""")

    /** Everything wrong with [preset], one message per problem. Empty when the preset passes. */
    fun problems(preset: BankPreset): List<String> {
        val out = mutableListOf<String>()
        val id = preset.packageName
        if (id.isBlank()) out += "preset \"${preset.displayName}\" has no package name"
        if (preset.rules.isEmpty()) out += "$id: no rules"

        val patterns = mutableSetOf<String>()
        preset.rules.forEachIndexed { i, rule ->
            val where = "$id rule ${i + 1}"
            if (!patterns.add(rule.pattern)) out += "$where: the same pattern appears twice in this preset"
            if (rule.samples.isEmpty()) out += "$where: no samples"
            if (RuleEngine.compileOrNull(rule.pattern) == null) {
                out += "$where: the pattern does not compile"
                return@forEachIndexed
            }
            if (!amountGroup.containsMatchIn(rule.pattern)) out += "$where: the pattern has no (?<amount>...) group"
            rule.samples.forEachIndexed { j, sample ->
                out += sampleProblems("$where sample ${j + 1}", rule, sample)
            }
        }
        return out
    }

    /** Package names that more than one preset uses. Empty when every preset has its own app. */
    fun duplicatePackages(presets: List<BankPreset>): List<String> =
        presets.groupBy { it.packageName }
            .filterValues { it.size > 1 }
            .keys
            .map { "more than one preset for package $it" }

    private fun sampleProblems(where: String, rule: PresetRule, sample: PresetSample): List<String> {
        val groups = RuleEngine.match(rule.pattern, sample.text)
            ?: return listOf("$where: the pattern does not match the sample text")
        val draft = RuleEngine.draft(groups, rule.type, DEFAULT_CURRENCY)
            ?: return listOf("$where: the amount group is missing or empty")

        val out = mutableListOf<String>()
        val expectedAmount = RuleEngine.parseAmountMinor(sample.amount)
        when {
            expectedAmount == null -> out += "$where: the expected amount \"${sample.amount}\" is not a number"
            draft.amountMinor != expectedAmount ->
                out += "$where: amount read ${draft.amountMinor} minor units, expected $expectedAmount"
        }
        sample.currency?.let { expected ->
            if (draft.currency != expected) out += "$where: currency read ${draft.currency}, expected $expected"
        }
        sample.merchant?.let { expected ->
            if (draft.merchant != expected) out += "$where: merchant read ${draft.merchant}, expected $expected"
        }
        return out
    }
}
