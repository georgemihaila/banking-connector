package com.example.moneymatterconnector.data.repository

import com.example.moneymatterconnector.data.ReviewMode
import com.example.moneymatterconnector.data.Settings
import com.example.moneymatterconnector.destination.Catalog
import com.example.moneymatterconnector.destination.DestinationType
import com.example.moneymatterconnector.destination.moneymatter.MoneyMatterProvider
import com.example.moneymatterconnector.di.ApplicationScope
import com.example.moneymatterconnector.net.Account
import com.example.moneymatterconnector.net.Category
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import javax.inject.Singleton

/**
 * A copy of every setting at one moment. Screens observe these instead of reading preferences directly.
 * [activeCatalog] and [defaultAccountId] belong to the active destination.
 */
data class SettingsSnapshot(
    /** The MoneyMatter server form. Still shown on its own page until the destinations screens replace it. */
    val serverUrl: String,
    val email: String,
    val password: String,
    val claudeKey: String,
    val claudeModel: String,
    val claudeSystemPrompt: String,
    val claudeRegexPrompt: String,
    val defaultCurrency: String,
    val activeDestination: DestinationType,
    val defaultAccountId: String?,
    val reviewMode: ReviewMode,
    val dedupMinutes: Int,
    val lastConnectedAt: Long,
    val activeCatalog: Catalog,
) {
    val accounts: List<Account> get() = activeCatalog.accounts
    val categories: List<Category> get() = activeCatalog.categories
    val hasClaude: Boolean get() = claudeKey.isNotBlank()
    val hasServer: Boolean get() = serverUrl.isNotBlank() && email.isNotBlank() && password.isNotBlank()
}

/** Settings as a state flow, updated whenever any setting changes, plus the setters the screens use. */
@Singleton
class SettingsRepository @Inject constructor(
    private val settings: Settings,
    @ApplicationScope scope: CoroutineScope,
) {
    /** Re-read on a background thread after each change. The read decrypts every setting, so it stays off the main thread. */
    val state: StateFlow<SettingsSnapshot> = settings.changes
        .map { read() }
        .flowOn(Dispatchers.IO)
        .stateIn(scope, SharingStarted.Eagerly, read())

    /**
     * The time of the last captured notification. It is saved once per capture, but it still gets its own
     * flow so that a capture does not force a re-read of the whole [state].
     */
    val lastCapturedAt: StateFlow<Long> = settings.lastCapturedChanges
        .map { settings.lastCapturedAt }
        .flowOn(Dispatchers.IO)
        .stateIn(scope, SharingStarted.Eagerly, settings.lastCapturedAt)

    /** The destination transactions go to now. Emits again after each switch. */
    val activeDestination: StateFlow<DestinationType> = settings.activeDestinationChanges
        .flowOn(Dispatchers.IO)
        .stateIn(scope, SharingStarted.Eagerly, settings.activeDestination)

    /**
     * Saves the MoneyMatter server address and sign-in. The tag on the old server no longer applies, so the
     * destination forgets it (see [Settings.saveConfig]).
     */
    fun saveServer(url: String, email: String, password: String) {
        settings.saveConfig(
            DestinationType.MONEYMATTER,
            mapOf(
                MoneyMatterProvider.KEY_URL to url.trim().trimEnd('/'),
                MoneyMatterProvider.KEY_EMAIL to email.trim(),
                MoneyMatterProvider.KEY_PASSWORD to password,
            ),
        )
    }

    fun saveClaude(key: String, model: String, systemPrompt: String, regexPrompt: String) {
        settings.claudeKey = key
        settings.claudeModel = model
        settings.claudeSystemPrompt = systemPrompt
        settings.claudeRegexPrompt = regexPrompt
    }

    fun setDefaultAccount(accountId: String?) {
        settings.setDefaultAccountId(settings.activeDestination, accountId)
    }

    fun setReviewMode(mode: ReviewMode) {
        settings.reviewMode = mode
    }

    fun setDefaultCurrency(currency: String) {
        settings.defaultCurrency = currency
    }

    fun setDedupMinutes(minutes: Int) {
        settings.dedupMinutes = minutes
    }

    private fun read(): SettingsSnapshot {
        val active = settings.activeDestination
        val server = settings.config(DestinationType.MONEYMATTER)
        return SettingsSnapshot(
            serverUrl = server[MoneyMatterProvider.KEY_URL].orEmpty(),
            email = server[MoneyMatterProvider.KEY_EMAIL].orEmpty(),
            password = server[MoneyMatterProvider.KEY_PASSWORD].orEmpty(),
            claudeKey = settings.claudeKey,
            claudeModel = settings.claudeModel,
            claudeSystemPrompt = settings.claudeSystemPrompt,
            claudeRegexPrompt = settings.claudeRegexPrompt,
            defaultCurrency = settings.defaultCurrency,
            activeDestination = active,
            defaultAccountId = settings.defaultAccountId(active),
            reviewMode = settings.reviewMode,
            dedupMinutes = settings.dedupMinutes,
            lastConnectedAt = settings.lastConnectedAt,
            activeCatalog = settings.catalog(active),
        )
    }
}
