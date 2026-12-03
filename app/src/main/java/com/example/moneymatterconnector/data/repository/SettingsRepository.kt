package com.example.moneymatterconnector.data.repository

import com.example.moneymatterconnector.data.ReviewMode
import com.example.moneymatterconnector.data.Settings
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

/** A copy of every setting at one moment. Screens observe these instead of reading preferences directly. */
data class SettingsSnapshot(
    val serverUrl: String,
    val email: String,
    val password: String,
    val claudeKey: String,
    val claudeModel: String,
    val claudeSystemPrompt: String,
    val claudeRegexPrompt: String,
    val defaultCurrency: String,
    val defaultAccountId: String?,
    val reviewMode: ReviewMode,
    val dedupMinutes: Int,
    val lastConnectedAt: Long,
    val autoImportTagId: String?,
    val categories: List<Category>,
    val accounts: List<Account>,
) {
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
     * The time of the last captured notification. The capture service saves it for every notification
     * on the phone, so it gets its own flow instead of forcing a re-read of the whole [state].
     */
    val lastCapturedAt: StateFlow<Long> = settings.lastCapturedChanges
        .map { settings.lastCapturedAt }
        .flowOn(Dispatchers.IO)
        .stateIn(scope, SharingStarted.Eagerly, settings.lastCapturedAt)

    /** Saves the server address and sign-in. The tag on the old server no longer applies, so it is forgotten. */
    fun saveServer(url: String, email: String, password: String) {
        settings.serverUrl = url
        settings.email = email
        settings.password = password
        settings.autoImportTagId = null // the tag belongs to a server; look it up again on the next send
    }

    fun saveClaude(key: String, model: String, systemPrompt: String, regexPrompt: String) {
        settings.claudeKey = key
        settings.claudeModel = model
        settings.claudeSystemPrompt = systemPrompt
        settings.claudeRegexPrompt = regexPrompt
    }

    fun setDefaultAccount(accountId: String?) {
        settings.defaultAccountId = accountId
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

    private fun read() = SettingsSnapshot(
        serverUrl = settings.serverUrl,
        email = settings.email,
        password = settings.password,
        claudeKey = settings.claudeKey,
        claudeModel = settings.claudeModel,
        claudeSystemPrompt = settings.claudeSystemPrompt,
        claudeRegexPrompt = settings.claudeRegexPrompt,
        defaultCurrency = settings.defaultCurrency,
        defaultAccountId = settings.defaultAccountId,
        reviewMode = settings.reviewMode,
        dedupMinutes = settings.dedupMinutes,
        lastConnectedAt = settings.lastConnectedAt,
        autoImportTagId = settings.autoImportTagId,
        categories = settings.categories,
        accounts = settings.accounts,
    )
}
