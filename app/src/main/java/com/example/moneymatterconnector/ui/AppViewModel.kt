package com.example.moneymatterconnector.ui

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.moneymatterconnector.data.MonitoredApp
import com.example.moneymatterconnector.data.ParseRule
import com.example.moneymatterconnector.data.ReviewMode
import com.example.moneymatterconnector.data.TransactionRecord
import com.example.moneymatterconnector.data.repository.AppRepository
import com.example.moneymatterconnector.data.repository.CatalogRepository
import com.example.moneymatterconnector.data.repository.DecisionQueue
import com.example.moneymatterconnector.data.repository.DeviceStatus
import com.example.moneymatterconnector.data.repository.InstalledApp
import com.example.moneymatterconnector.data.repository.RuleRepository
import com.example.moneymatterconnector.data.repository.SettingsRepository
import com.example.moneymatterconnector.data.repository.SettingsSnapshot
import com.example.moneymatterconnector.data.repository.SimulationResult
import com.example.moneymatterconnector.data.repository.TransactionRepository
import com.example.moneymatterconnector.pipeline.RulePreview
import com.example.moneymatterconnector.pipeline.RuleRequest
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Temporary facade over the repositories, shared by every screen. Removed once each screen has its own ViewModel. */
@HiltViewModel
class AppViewModel @Inject constructor(
    application: Application,
    private val transactionRepo: TransactionRepository,
    private val ruleRepo: RuleRepository,
    private val appRepo: AppRepository,
    private val catalogRepo: CatalogRepository,
    private val settingsRepo: SettingsRepository,
    private val decisionQueue: DecisionQueue,
    private val device: DeviceStatus,
) : AndroidViewModel(application) {

    val settings: StateFlow<SettingsSnapshot> = settingsRepo.state

    val recent = transactionRepo.recentNotifications
    val pending = transactionRepo.pending
    val queueCount = transactionRepo.queueCount
    val sent = transactionRepo.sent
    val transactions = transactionRepo.all
    val outbox = transactionRepo.outboxItems
    val apps = appRepo.monitored
    val rules = ruleRepo.all
    val hiddenIds = decisionQueue.hiddenIds

    fun listenerEnabled(): Boolean = device.listenerEnabled()
    fun listenerSettingsIntent(): Intent = device.listenerSettingsIntent()
    fun batteryUnrestricted(): Boolean = device.batteryUnrestricted()
    fun batteryIntent(): Intent = device.batteryIntent()
    fun locationAllowed(): Boolean = device.locationAllowed()

    fun decideWithUndo(tx: TransactionRecord, approve: Boolean) = decisionQueue.decide(tx, approve)
    fun undoDecision(txId: Long) = decisionQueue.undo(txId)

    fun approve(tx: TransactionRecord) = viewModelScope.launch { transactionRepo.approve(tx) }
    fun reject(tx: TransactionRecord) = viewModelScope.launch { transactionRepo.reject(tx) }
    fun retryQueue() = viewModelScope.launch { transactionRepo.retryQueue() }

    fun setTransactionCategory(tx: TransactionRecord, categoryId: String?, alsoRule: Boolean) =
        viewModelScope.launch { transactionRepo.setCategory(tx, categoryId, alsoRule) }

    suspend fun simulate(app: MonitoredApp, title: String, text: String): SimulationResult =
        transactionRepo.simulate(app, title, text)

    fun setAppEnabled(app: InstalledApp, enabled: Boolean) = viewModelScope.launch { appRepo.setEnabled(app, enabled) }
    fun setAppAccount(app: InstalledApp, accountId: String?) = viewModelScope.launch { appRepo.setAccount(app, accountId) }
    fun installedLabel(packageName: String): String = appRepo.installedLabel(packageName)
    suspend fun installedApps(): List<InstalledApp> = appRepo.installedApps()

    suspend fun suggestRule(
        packageName: String,
        appLabel: String,
        title: String,
        example: String,
        categoryId: String?,
        accountId: String?,
        instructions: String,
        transferAccountId: String?,
    ): RulePreview = ruleRepo.suggest(
        RuleRequest(packageName, appLabel, title, example, categoryId, accountId, instructions, transferAccountId),
    )

    suspend fun saveRule(preview: RulePreview): Long = ruleRepo.save(preview)
    fun updateRule(rule: ParseRule) = viewModelScope.launch { ruleRepo.update(rule) }
    fun setRuleEnabled(rule: ParseRule, enabled: Boolean) = viewModelScope.launch { ruleRepo.setEnabled(rule, enabled) }
    fun deleteRule(rule: ParseRule) = viewModelScope.launch { ruleRepo.delete(rule) }

    suspend fun testConnection(): String = catalogRepo.testConnection()

    fun saveServer(url: String, email: String, password: String) = settingsRepo.saveServer(url, email, password)
    fun saveClaude(key: String, model: String) = settingsRepo.saveClaude(key, model)
    fun setDefaultAccount(accountId: String?) = settingsRepo.setDefaultAccount(accountId)
    fun setReviewMode(mode: ReviewMode) = settingsRepo.setReviewMode(mode)
    fun setDefaultCurrency(currency: String) = settingsRepo.setDefaultCurrency(currency)
    fun setDedupMinutes(minutes: Int) = settingsRepo.setDedupMinutes(minutes)
}
