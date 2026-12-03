package com.example.moneymatterconnector.ui

import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.core.app.NotificationManagerCompat
import com.example.moneymatterconnector.MoneyMatterApp
import com.example.moneymatterconnector.data.MonitoredApp
import com.example.moneymatterconnector.data.OutboxItem
import com.example.moneymatterconnector.data.ParseRule
import com.example.moneymatterconnector.data.TransactionRecord
import com.example.moneymatterconnector.data.TxState
import com.example.moneymatterconnector.pipeline.RuleDrafter
import com.example.moneymatterconnector.pipeline.RulePreview
import com.example.moneymatterconnector.work.SendWork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class InstalledApp(val packageName: String, val label: String)

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as MoneyMatterApp).container
    private val db = container.db
    val settings = container.settings

    val recent = db.notifications().recent()
    val pending = db.transactions().byState(TxState.PENDING_REVIEW)
    val queued = db.transactions().byState(TxState.QUEUED)
    val queueCount = db.outbox().count()
    val outbox = db.outbox().all()
    val apps = db.apps().all()
    val rules = db.rules().all()

    fun listenerEnabled(): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(getApplication()).contains(getApplication<Application>().packageName)

    fun listenerSettingsIntent(): Intent = Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")

    fun batteryUnrestricted(): Boolean {
        val app = getApplication<Application>()
        return app.getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(app.packageName)
    }

    /** Opens the system prompt that lets the app run without battery restrictions. */
    fun batteryIntent(): Intent = Intent(
        android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
        android.net.Uri.parse("package:${getApplication<Application>().packageName}"),
    )

    /** Approving a transaction sends it and marks its rule as trusted, so similar ones send without review. */
    /** Approving a transfer leg approves its other leg too. Only items still waiting for review are sent. */
    fun approve(tx: TransactionRecord) = viewModelScope.launch {
        tx.ruleId?.let { db.rules().trust(it) }
        for (leg in legsOf(tx)) {
            if (leg.state != TxState.PENDING_REVIEW) continue
            db.transactions().setState(leg.id, TxState.QUEUED, null)
            db.outbox().upsert(OutboxItem(transactionId = leg.id))
        }
        SendWork.enqueue(getApplication())
    }

    fun reject(tx: TransactionRecord) = viewModelScope.launch {
        for (leg in legsOf(tx)) {
            if (leg.state != TxState.PENDING_REVIEW) continue
            db.transactions().setState(leg.id, TxState.REJECTED, null)
            db.outbox().delete(leg.id)
        }
    }

    private suspend fun legsOf(tx: TransactionRecord): List<TransactionRecord> =
        listOfNotNull(tx, tx.pairId?.let { db.transactions().get(it) })

    fun retryQueue() = viewModelScope.launch {
        db.outbox().makeAllDue()
        SendWork.enqueue(getApplication())
    }

    fun setAppEnabled(app: InstalledApp, enabled: Boolean) = viewModelScope.launch {
        val existing = db.apps().get(app.packageName)
        db.apps().upsert(
            MonitoredApp(app.packageName, app.label, enabled, existing?.accountId)
        )
    }

    /** Sets the MoneyMatter account for one app. Null means "use the default account in Settings". */
    fun setAppAccount(app: InstalledApp, accountId: String?) = viewModelScope.launch {
        val existing = db.apps().get(app.packageName)
        db.apps().upsert(
            MonitoredApp(app.packageName, app.label, existing?.enabled ?: true, accountId)
        )
    }

    private val drafter = RuleDrafter(container)

    /** Asks Claude for a rule from an example. Creates nothing; the result is shown for review. */
    suspend fun suggestRule(
        packageName: String,
        appLabel: String,
        title: String,
        example: String,
        categoryId: String?,
        accountId: String?,
        instructions: String,
        transferAccountId: String?,
    ): RulePreview = drafter.suggest(
        packageName, appLabel, title, example, categoryId, accountId, instructions, transferAccountId,
    )

    /** Saves a rule you reviewed. Nothing is processed and no transaction is created. */
    suspend fun saveRule(preview: RulePreview): Long = drafter.save(preview)

    /** Saves changes made in the rule editor. */
    fun updateRule(rule: ParseRule) = viewModelScope.launch {
        db.rules().update(rule)
    }

    /** App name for a package: the monitored name, else the installed app's name, else a plain fallback. */
    fun installedLabel(packageName: String): String = try {
        val pm = getApplication<Application>().packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
    } catch (e: PackageManager.NameNotFoundException) {
        "Uninstalled app"
    }

    fun setRuleEnabled(rule: ParseRule, enabled: Boolean) = viewModelScope.launch {
        db.rules().setEnabled(rule.id, enabled)
    }

    fun deleteRule(rule: ParseRule) = viewModelScope.launch {
        db.rules().delete(rule.id)
    }

    /** Signs in, then refreshes the cached accounts and categories. Returns a message for the UI. */
    suspend fun testConnection(): String = withContext(Dispatchers.IO) {
        if (!settings.hasServer) return@withContext "Fill in the server, email and password first"
        try {
            val client = container.moneyMatter()
            client.signIn()
            val accounts = client.accounts()
            val categories = client.categories()
            settings.accounts = accounts
            settings.categories = categories
            "Connected. ${accounts.size} accounts, ${categories.size} categories"
        } catch (e: Exception) {
            "Failed: ${e.message}"
        }
    }

    suspend fun installedApps(): List<InstalledApp> = withContext(Dispatchers.IO) {
        val pm = getApplication<Application>().packageManager
        pm.getInstalledApplications(0)
            .filter { pm.getLaunchIntentForPackage(it.packageName) != null }
            .map { InstalledApp(it.packageName, pm.getApplicationLabel(it).toString()) }
            .sortedBy { it.label.lowercase() }
    }
}
