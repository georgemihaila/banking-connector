package com.example.moneymatterconnector.domain.presets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Checks every registered preset, then exercises the same checks on a test-only preset. The registry starts empty,
 * so the second half is what proves the checks catch real mistakes.
 */
class BankPresetsTest {

    @Test
    fun everyRegisteredPresetPassesTheChecks() {
        val problems = BankPresets.all.flatMap { preset -> PresetChecks.problems(preset) }
        assertEquals("problems in registered presets", emptyList<String>(), problems)
    }

    @Test
    fun registeredPackageNamesAreUnique() {
        assertEquals(emptyList<String>(), PresetChecks.duplicatePackages(BankPresets.all))
    }

    @Test
    fun forPackageFindsNothingInAnEmptyRegistry() {
        assertNull(BankPresets.forPackage(FakeBankPreset.packageName, presets = emptyList()))
    }

    @Test
    fun fakePresetPassesEveryCheck() {
        assertEquals(emptyList<String>(), PresetChecks.problems(FakeBankPreset))
    }

    @Test
    fun forPackageFindsThePresetForItsApp() {
        val found = BankPresets.forPackage("com.example.fakebank", presets = listOf(FakeBankPreset))
        assertSame(FakeBankPreset, found)
        assertNull(BankPresets.forPackage("com.example.other", presets = listOf(FakeBankPreset)))
    }

    @Test
    fun brokenPatternIsReported() {
        val preset = withRule(FakeBankPreset, 0) { it.copy(pattern = "Paid (?<amount>\\d+") }
        assertReports(preset, "does not compile")
    }

    @Test
    fun patternWithoutAmountGroupIsReported() {
        val preset = withRule(FakeBankPreset, 0) {
            it.copy(pattern = """Paid (\d+[.,]\d{2}) (?<currency>[A-Z]{3}) at (?<merchant>[^.]+)""")
        }
        assertReports(preset, "no (?<amount>...) group")
    }

    @Test
    fun sampleThatDoesNotMatchIsReported() {
        val preset = withRule(FakeBankPreset, 1) {
            it.copy(samples = listOf(PresetSample("Something else entirely", "1.00")))
        }
        assertReports(preset, "does not match the sample text")
    }

    @Test
    fun wrongAmountIsReported() {
        val preset = withRule(FakeBankPreset, 1) {
            it.copy(samples = listOf(PresetSample("Received 1,250.00 EUR", "1,250.01", "EUR")))
        }
        assertReports(preset, "amount read 125000 minor units, expected 125001")
    }

    @Test
    fun wrongCurrencyAndMerchantAreReported() {
        val preset = withRule(FakeBankPreset, 0) {
            it.copy(samples = listOf(PresetSample("Paid 44.00 RON at EXAMPLE SHOP.", "44.00", "EUR", "OTHER SHOP")))
        }
        val problems = PresetChecks.problems(preset)
        assertTrue(problems.any { it.contains("currency read RON, expected EUR") })
        assertTrue(problems.any { it.contains("merchant read EXAMPLE SHOP, expected OTHER SHOP") })
    }

    @Test
    fun unsetCurrencyAndMerchantAreNotChecked() {
        val preset = withRule(FakeBankPreset, 0) {
            it.copy(samples = listOf(PresetSample("Paid 44.00 RON at EXAMPLE SHOP.", "44.00")))
        }
        assertEquals(emptyList<String>(), PresetChecks.problems(preset))
    }

    @Test
    fun duplicatePatternInOnePresetIsReported() {
        val first = FakeBankPreset.rules[0]
        val preset = FakeBankPreset.copy(rules = listOf(first, first.copy(description = "Again")))
        assertReports(preset, "the same pattern appears twice")
    }

    @Test
    fun ruleWithoutSamplesIsReported() {
        val preset = withRule(FakeBankPreset, 0) { it.copy(samples = emptyList()) }
        assertReports(preset, "no samples")
    }

    @Test
    fun presetWithoutRulesIsReported() {
        assertReports(FakeBankPreset.copy(rules = emptyList()), "no rules")
    }

    @Test
    fun samePackageInTwoPresetsIsReported() {
        val other = FakeBankPreset.copy(displayName = "Another entry")
        assertEquals(
            listOf("more than one preset for package com.example.fakebank"),
            PresetChecks.duplicatePackages(listOf(FakeBankPreset, other)),
        )
    }

    private fun withRule(preset: BankPreset, index: Int, change: (PresetRule) -> PresetRule): BankPreset {
        val rules = preset.rules.toMutableList()
        rules[index] = change(rules[index])
        return preset.copy(rules = rules)
    }

    private fun assertReports(preset: BankPreset, fragment: String) {
        val problems = PresetChecks.problems(preset)
        assertTrue("expected a problem containing \"$fragment\", got $problems", problems.any { it.contains(fragment) })
    }
}
