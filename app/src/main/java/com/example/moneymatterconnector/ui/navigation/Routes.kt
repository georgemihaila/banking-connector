package com.example.moneymatterconnector.ui.navigation

import kotlinx.serialization.Serializable

// Type-safe routes for Navigation Compose. The five tab routes sit in the bottom bar (or rail);
// the rest are full pages opened from a tab.

@Serializable data object HomeRoute
@Serializable data object InboxRoute
@Serializable data object AppsRoute
@Serializable data object RulesRoute
@Serializable data object SettingsRoute

/** Add flow when [ruleId] is null; otherwise edits that rule. */
@Serializable data class RuleEditorRoute(val ruleId: Long? = null)

@Serializable data object SettingsServerRoute
@Serializable data object SettingsClaudeRoute
@Serializable data object SimulateRoute
