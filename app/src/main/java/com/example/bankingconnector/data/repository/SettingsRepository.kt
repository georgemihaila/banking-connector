package com.example.bankingconnector.data.repository

import com.example.bankingconnector.data.ReviewMode
import com.example.bankingconnector.data.ThemeMode
import com.example.bankingconnector.data.Settings
import com.example.bankingconnector.destination.Catalog
import com.example.bankingconnector.destination.DestinationRegistry
import com.example.bankingconnector.destination.DestinationType
import com.example.bankingconnector.di.ApplicationScope
import com.example.bankingconnector.net.Account
import com.example.bankingconnector.net.Category
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * A copy of every setting at one moment. Screens observe these instead of reading preferences directly.
 * [activeCatalog] and [defaultAccountId] belong to the active destination.
 */
data class SettingsSnapshot(
    val claudeKey: String,
    val claudeModel: String,
    val claudeSystemPrompt: String,
    val claudeRegexPrompt: String,
    /** The AI service that answers unmatched notifications, by [com.example.bankingconnector.net.AiProvider] name. */
    val aiProvider: String,
    val openAiKey: String,
    val openAiModel: String,
    val customUrl: String,
    val customKey: String,
    val customModel: String,
    val defaultCurrency: String,
    val activeDestination: DestinationType,
    /** The destinations that have every required field saved. */
    val configured: Set<DestinationType>,
    /** Whether the active destination needs an account for each transaction. False hides the account choices. */
    val activeRequiresAccount: Boolean,
    val defaultAccountId: String?,
    val reviewMode: ReviewMode,
    val dedupMinutes: Int,
    /** Whether the colours come from the wallpaper instead of the app's palette. */
    val wallpaperColors: Boolean,
    val themeMode: ThemeMode,
    val lastConnectedAt: Long,
    val activeCatalog: Catalog,
) {
    val accounts: List<Account> get() = activeCatalog.accounts
    val categories: List<Category> get() = activeCatalog.categories
    val hasAi: Boolean
        get() = when (com.example.bankingconnector.net.AiProvider.fromStored(aiProvider)) {
            com.example.bankingconnector.net.AiProvider.CLAUDE -> claudeKey.isNotBlank()
            com.example.bankingconnector.net.AiProvider.OPENAI -> openAiKey.isNotBlank() && openAiModel.isNotBlank()
            com.example.bankingconnector.net.AiProvider.CUSTOM -> customUrl.isNotBlank() && customModel.isNotBlank()
        }
    val activeConfigured: Boolean get() = activeDestination in configured
}

/** Settings as a state flow, updated whenever any setting changes, plus the setters the screens use. */
@Singleton
class SettingsRepository @Inject constructor(
    private val settings: Settings,
    private val registry: DestinationRegistry,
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

    /** The accounts and categories a destination offered when it was last connected. Read off the main thread. */
    suspend fun catalogFor(type: DestinationType): Catalog = withContext(Dispatchers.IO) { settings.catalog(type) }

    /** Saves the AI page: the chosen provider, each provider's key, model and address, and the two instructions. */
    fun saveAi(
        provider: String,
        claudeKey: String,
        claudeModel: String,
        openAiKey: String,
        openAiModel: String,
        customUrl: String,
        customKey: String,
        customModel: String,
        systemPrompt: String,
        regexPrompt: String,
    ) {
        settings.aiProvider = provider
        settings.claudeKey = claudeKey
        settings.claudeModel = claudeModel
        settings.openAiKey = openAiKey
        settings.openAiModel = openAiModel
        settings.customUrl = customUrl
        settings.customKey = customKey
        settings.customModel = customModel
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

    fun setWallpaperColors(enabled: Boolean) {
        settings.wallpaperColors = enabled
    }

    fun setThemeMode(mode: ThemeMode) {
        settings.themeMode = mode
    }

    private fun read(): SettingsSnapshot {
        val active = settings.activeDestination
        return SettingsSnapshot(
            claudeKey = settings.claudeKey,
            claudeModel = settings.claudeModel,
            claudeSystemPrompt = settings.claudeSystemPrompt,
            claudeRegexPrompt = settings.claudeRegexPrompt,
            aiProvider = settings.aiProvider,
            openAiKey = settings.openAiKey,
            openAiModel = settings.openAiModel,
            customUrl = settings.customUrl,
            customKey = settings.customKey,
            customModel = settings.customModel,
            defaultCurrency = settings.defaultCurrency,
            activeDestination = active,
            configured = DestinationType.entries.filter { registry.isConfigured(it) }.toSet(),
            activeRequiresAccount = registry.provider(active)?.capabilities?.requiresAccount ?: true,
            defaultAccountId = settings.defaultAccountId(active),
            reviewMode = settings.reviewMode,
            dedupMinutes = settings.dedupMinutes,
            wallpaperColors = settings.wallpaperColors,
            themeMode = settings.themeMode,
            lastConnectedAt = settings.lastConnectedAt,
            activeCatalog = settings.catalog(active),
        )
    }
}
