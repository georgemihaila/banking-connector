package com.example.moneymatterconnector.data.repository

import com.example.moneymatterconnector.FakeDestinationSettings
import com.example.moneymatterconnector.FakeRuleDao
import com.example.moneymatterconnector.data.ParseRule
import com.example.moneymatterconnector.data.RuleSource
import com.example.moneymatterconnector.data.TxType
import com.example.moneymatterconnector.data.insertRule
import com.example.moneymatterconnector.destination.DestinationType
import com.example.moneymatterconnector.domain.presets.BankPreset
import com.example.moneymatterconnector.domain.presets.FakeBankPreset
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PresetImporterTest {
    private lateinit var rules: FakeRuleDao
    private lateinit var settings: FakeDestinationSettings
    private lateinit var importer: PresetImporter

    @Before
    fun setUp() {
        rules = FakeRuleDao()
        settings = FakeDestinationSettings()
        importer = PresetImporter(rules, settings)
    }

    @Test
    fun addsEveryRuleAsATrustedUserRuleWithNoAccountOrCategory() = runTest {
        val result = importer.importPreset(FakeBankPreset)

        assertEquals(PresetImportResult(added = 2, skipped = 0), result)
        val added = rules.records.keys.map { rules.get(it, DestinationType.MONEYMATTER)!! }
        assertEquals(listOf(FakeBankPreset.rules[0].pattern, FakeBankPreset.rules[1].pattern), added.map { it.pattern })
        assertEquals(listOf(TxType.EXPENSE, TxType.INCOME), added.map { it.type })
        for (rule in added) {
            assertEquals(FakeBankPreset.packageName, rule.packageName)
            assertEquals(RuleSource.USER, rule.source)
            assertTrue(rule.trusted)
            assertTrue(rule.enabled)
            assertEquals(0, rule.hitCount)
            assertNull(rule.accountId)
            assertNull(rule.categoryId)
            assertNull(rule.transferAccountId)
        }
    }

    @Test
    fun importingTwiceAddsNothingTheSecondTime() = runTest {
        importer.importPreset(FakeBankPreset)

        val second = importer.importPreset(FakeBankPreset)

        assertEquals(PresetImportResult(added = 0, skipped = 2), second)
        assertEquals(2, rules.records.size)
    }

    @Test
    fun skipsAPatternTheAppAlreadyHasAndAddsTheRest() = runTest {
        // An earlier rule, written by hand, with the same pattern as the first preset rule.
        rules.insertRule(
            ParseRule.ai(FakeBankPreset.packageName, FakeBankPreset.rules[0].pattern, TxType.EXPENSE, null, trusted = false),
            DestinationType.MONEYMATTER,
        )

        val result = importer.importPreset(FakeBankPreset)

        assertEquals(PresetImportResult(added = 1, skipped = 1), result)
        assertEquals(2, rules.records.size)
        val existing = rules.records.values.first()
        assertEquals(RuleSource.AI, existing.source)
        assertFalse(existing.trusted)
    }

    @Test
    fun aDisabledRuleWithTheSamePatternStillCountsAsExisting() = runTest {
        rules.insertRule(
            ParseRule.ai(FakeBankPreset.packageName, FakeBankPreset.rules[1].pattern, TxType.INCOME, null, trusted = true)
                .copy(enabled = false),
            DestinationType.MONEYMATTER,
        )

        val result = importer.importPreset(FakeBankPreset)

        assertEquals(PresetImportResult(added = 1, skipped = 1), result)
        assertFalse(rules.records.values.first().enabled)
    }

    @Test
    fun samePatternInAnotherAppDoesNotCount() = runTest {
        rules.insertRule(
            ParseRule.ai("com.example.otherbank", FakeBankPreset.rules[0].pattern, TxType.EXPENSE, null, trusted = true),
            DestinationType.MONEYMATTER,
        )

        val result = importer.importPreset(FakeBankPreset)

        assertEquals(PresetImportResult(added = 2, skipped = 0), result)
    }

    @Test
    fun repeatedPatternInsideOnePresetIsAddedOnce() = runTest {
        val first = FakeBankPreset.rules[0]
        val preset = BankPreset(
            packageName = "com.example.fakebank",
            displayName = "Fake Bank",
            rules = listOf(first, first.copy(description = "Same again")),
        )

        val result = importer.importPreset(preset)

        assertEquals(PresetImportResult(added = 1, skipped = 1), result)
        assertEquals(1, rules.records.size)
    }

    @Test
    fun picksGoToTheActiveDestinationOnly() = runTest {
        settings.activeDestination = DestinationType.YNAB

        importer.importPreset(FakeBankPreset)

        val id = rules.records.keys.first()
        assertTrue(rules.targets.containsKey(id to DestinationType.YNAB))
        assertFalse(rules.targets.containsKey(id to DestinationType.MONEYMATTER))
    }
}
