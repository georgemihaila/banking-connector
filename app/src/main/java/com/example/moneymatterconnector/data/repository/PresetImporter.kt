package com.example.moneymatterconnector.data.repository

import com.example.moneymatterconnector.data.ParseRule
import com.example.moneymatterconnector.data.RuleDao
import com.example.moneymatterconnector.data.RuleSource
import com.example.moneymatterconnector.data.insertRule
import com.example.moneymatterconnector.destination.DestinationSettings
import com.example.moneymatterconnector.domain.presets.BankPreset
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/** What an import did: rules added, and rules skipped because the app already had a rule with the same pattern. */
data class PresetImportResult(val added: Int, val skipped: Int)

/**
 * Adds a preset's rules to the app. Each rule is saved as a user rule, trusted, with no account or category, so the
 * user sets those afterwards. Running the import again adds nothing: a pattern the app already has is skipped.
 * The rules get their picks for the active destination.
 */
@Singleton
class PresetImporter @Inject constructor(
    private val rules: RuleDao,
    private val settings: DestinationSettings,
) {
    // Two imports at once could both see a pattern as missing. The lock keeps the check and the insert together.
    private val lock = Mutex()

    suspend fun importPreset(preset: BankPreset): PresetImportResult = lock.withLock {
        val destination = settings.activeDestination
        val known = rules.patternsFor(preset.packageName).toMutableSet()
        var added = 0
        var skipped = 0
        for (rule in preset.rules) {
            // add() is false when the pattern is already known, either from the app or earlier in this preset.
            if (!known.add(rule.pattern)) {
                skipped++
                continue
            }
            rules.insertRule(
                ParseRule(
                    packageName = preset.packageName,
                    pattern = rule.pattern,
                    type = rule.type,
                    categoryId = null,
                    source = RuleSource.USER,
                    trusted = true,
                    hitCount = 0,
                    createdAt = System.currentTimeMillis(),
                ),
                destination,
            )
            added++
        }
        PresetImportResult(added = added, skipped = skipped)
    }
}
