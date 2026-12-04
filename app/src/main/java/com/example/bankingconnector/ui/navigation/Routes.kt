package com.example.bankingconnector.ui.navigation

import kotlinx.serialization.Serializable

// Type-safe routes for Navigation Compose. The five tab routes sit in the bottom bar (or rail);
// the rest are full pages opened from a tab.

/** Home, optionally with the notification [notificationId] opened in its detail sheet. */
@Serializable data class HomeRoute(val notificationId: Long? = null)

/** Outbox, optionally focused on one transaction: its tab is selected and its row is highlighted. */
@Serializable data class OutboxRoute(val transactionId: Long? = null)

@Serializable data object AppsRoute
@Serializable data object RulesRoute
@Serializable data object SettingsRoute

/** Add flow when [ruleId] is null; otherwise edits that rule. */
@Serializable data class RuleEditorRoute(val ruleId: Long? = null)

/** The list of destinations, with the active one chosen. */
@Serializable data object DestinationsRoute

/**
 * One destination's settings. [type] is the name of a [com.example.bankingconnector.destination.DestinationType].
 * [fromSetup] is true when the wizard opened it: Save then returns to the wizard, which moves on to its next step.
 */
@Serializable data class DestinationSettingsRoute(val type: String, val fromSetup: Boolean = false)

@Serializable data object SettingsClaudeRoute

/** The app lock: mode, PIN and grace period. */
@Serializable data object AppLockSettingsRoute
@Serializable data object SimulateRoute

/** Backup and restore, from Settings. */
@Serializable data object BackupRoute

/** The first-run setup wizard. [rerun] is true when it is opened again from Settings, so it returns there when done. */
@Serializable data class SetupRoute(val rerun: Boolean = false)

/** Restore from a backup, offered on the wizard's first step. */
@Serializable data object SetupRestoreRoute

/** Where a tap on a notification takes the user. */
sealed interface OpenTarget {
    /** The transaction, on the Outbox tab that holds it. */
    data class Outbox(val transactionId: Long) : OpenTarget

    /** The captured notification, on Home. Used when its transaction is gone or was rejected. */
    data class Home(val notificationId: Long) : OpenTarget
}
