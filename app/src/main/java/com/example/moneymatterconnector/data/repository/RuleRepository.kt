package com.example.moneymatterconnector.data.repository

import com.example.moneymatterconnector.data.ParseRule
import com.example.moneymatterconnector.data.RuleDao
import com.example.moneymatterconnector.data.deleteRules
import com.example.moneymatterconnector.data.saveRule
import com.example.moneymatterconnector.destination.DestinationSettings
import com.example.moneymatterconnector.pipeline.RuleDrafter
import com.example.moneymatterconnector.pipeline.RulePreview
import com.example.moneymatterconnector.pipeline.RuleRequest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import javax.inject.Inject
import javax.inject.Singleton

/** Parse rules: listing, editing, and creating them from an example with Claude. */
@Singleton
class RuleRepository @Inject constructor(
    private val rules: RuleDao,
    private val drafter: RuleDrafter,
    private val settings: DestinationSettings,
) {
    /** The rules, with the picks for the active destination. Follows switches between destinations. */
    val all: Flow<List<ParseRule>> = settings.activeDestinationChanges.flatMapLatest { rules.all(it) }

    /** Saves the edited rule and its picks for the active destination. */
    suspend fun update(rule: ParseRule) = rules.saveRule(rule, settings.activeDestination)

    suspend fun setEnabled(rule: ParseRule, enabled: Boolean) = rules.setEnabled(rule.id, enabled)

    suspend fun delete(rule: ParseRule) = rules.deleteRules(listOf(rule.id))

    /** Switches several rules on or off at once. */
    suspend fun setEnabledIn(ids: Collection<Long>, enabled: Boolean) {
        if (ids.isNotEmpty()) rules.setEnabledIn(ids.toList(), enabled)
    }

    /** Deletes several rules at once. */
    suspend fun deleteIn(ids: Collection<Long>) {
        rules.deleteRules(ids.toList())
    }

    /** Asks Claude for a rule. Creates nothing. */
    suspend fun suggest(request: RuleRequest): RulePreview = drafter.suggest(request)

    /** Saves a rule you reviewed. Nothing is processed and no transaction is created. */
    suspend fun save(preview: RulePreview): Long = drafter.save(preview)
}
