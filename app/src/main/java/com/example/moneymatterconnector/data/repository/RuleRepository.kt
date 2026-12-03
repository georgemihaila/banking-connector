package com.example.moneymatterconnector.data.repository

import com.example.moneymatterconnector.data.ParseRule
import com.example.moneymatterconnector.data.RuleDao
import com.example.moneymatterconnector.pipeline.RuleDrafter
import com.example.moneymatterconnector.pipeline.RulePreview
import com.example.moneymatterconnector.pipeline.RuleRequest
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/** Parse rules: listing, editing, and creating them from an example with Claude. */
@Singleton
class RuleRepository @Inject constructor(
    private val rules: RuleDao,
    private val drafter: RuleDrafter,
) {
    val all: Flow<List<ParseRule>> = rules.all()

    suspend fun update(rule: ParseRule) = rules.update(rule)

    suspend fun setEnabled(rule: ParseRule, enabled: Boolean) = rules.setEnabled(rule.id, enabled)

    suspend fun delete(rule: ParseRule) = rules.delete(rule.id)

    /** Switches several rules on or off at once. */
    suspend fun setEnabledIn(ids: Collection<Long>, enabled: Boolean) {
        if (ids.isNotEmpty()) rules.setEnabledIn(ids.toList(), enabled)
    }

    /** Deletes several rules at once. */
    suspend fun deleteIn(ids: Collection<Long>) {
        if (ids.isNotEmpty()) rules.deleteIn(ids.toList())
    }

    /** Asks Claude for a rule. Creates nothing. */
    suspend fun suggest(request: RuleRequest): RulePreview = drafter.suggest(request)

    /** Saves a rule you reviewed. Nothing is processed and no transaction is created. */
    suspend fun save(preview: RulePreview): Long = drafter.save(preview)
}
