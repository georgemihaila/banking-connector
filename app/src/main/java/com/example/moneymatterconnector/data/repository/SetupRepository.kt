package com.example.moneymatterconnector.data.repository

import com.example.moneymatterconnector.data.MonitoredAppDao
import com.example.moneymatterconnector.data.RuleDao
import com.example.moneymatterconnector.data.Settings
import com.example.moneymatterconnector.destination.DestinationRegistry
import com.example.moneymatterconnector.destination.DestinationType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/** The setup wizard's own saved values: whether it is finished, and the Claude key it can set. */
interface SetupStore {
    /** Null until the setup has been decided on this install. */
    var setupCompleted: Boolean?
    var claudeKey: String
}

/** Looks for data an earlier version of the app saved, which means the install was already in use. */
interface SetupProbe {
    /** True when a destination is set up, or an app or a rule is saved. */
    suspend fun hasSetUpData(): Boolean
}

/** [SetupStore] on the app's encrypted settings. */
@Singleton
class SettingsSetupStore @Inject constructor(private val settings: Settings) : SetupStore {
    override var setupCompleted: Boolean?
        get() = settings.setupCompleted
        set(value) {
            settings.setupCompleted = value
        }

    override var claudeKey: String
        get() = settings.claudeKey
        set(value) {
            settings.claudeKey = value
        }
}

/** [SetupProbe] on the destinations, the monitored apps and the rules in the database. */
class RoomSetupProbe @Inject constructor(
    private val registry: DestinationRegistry,
    private val apps: MonitoredAppDao,
    private val rules: RuleDao,
) : SetupProbe {
    override suspend fun hasSetUpData(): Boolean = DestinationType.entries.any { type ->
        registry.isConfigured(type) ||
            apps.all(type).first().isNotEmpty() ||
            rules.all(type).first().isNotEmpty()
    }
}

/**
 * Whether the first-run setup is finished. The first answer on an install is decided once and saved: an install that
 * already holds data from an earlier version counts as finished, so an upgrade never sees the wizard. A fresh install
 * is not finished until the wizard completes, and a wizard cut short is not mistaken for old data on the next start.
 */
@Singleton
class SetupRepository @Inject constructor(
    private val store: SetupStore,
    private val probe: SetupProbe,
) {
    private val lock = Mutex()

    /** True when the wizard should not show on launch. Decides and saves the answer the first time it is asked. */
    suspend fun isCompleted(): Boolean = lock.withLock {
        store.setupCompleted ?: run {
            val existingInstall = probe.hasSetUpData()
            store.setupCompleted = existingInstall
            existingInstall
        }
    }

    /** Marks the wizard finished. Called when the user opens the app from the last step, or after a restore. */
    fun markCompleted() {
        store.setupCompleted = true
    }

    val claudeKeySet: Boolean get() = store.claudeKey.isNotBlank()

    /** Saves the Claude key the wizard was given. Blank clears it. */
    fun saveClaudeKey(key: String) {
        store.claudeKey = key.trim()
    }
}
