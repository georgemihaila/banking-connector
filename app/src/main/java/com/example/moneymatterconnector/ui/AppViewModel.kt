package com.example.moneymatterconnector.ui

import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.moneymatterconnector.capture.LocationFinder
import com.example.moneymatterconnector.data.AppDatabase
import com.example.moneymatterconnector.data.CapturedNotification
import com.example.moneymatterconnector.data.MonitoredApp
import com.example.moneymatterconnector.data.NotifStatus
import com.example.moneymatterconnector.data.OutboxItem
import com.example.moneymatterconnector.data.ParseRule
import com.example.moneymatterconnector.data.Settings
import com.example.moneymatterconnector.data.TransactionRecord
import com.example.moneymatterconnector.data.TxState
import com.example.moneymatterconnector.net.MoneyMatterClientFactory
import com.example.moneymatterconnector.pipeline.NotificationProcessor
import com.example.moneymatterconnector.pipeline.RuleDrafter
import com.example.moneymatterconnector.pipeline.RulePreview
import com.example.moneymatterconnector.work.SendWork
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class InstalledApp(val packageName: String, val label: String)

/** A swipe decision that is not final yet. It is committed when its timer ends, or at once if another decision replaces it. */
private class PendingDecision(val tx: TransactionRecord, val approve: Boolean, val job: Job)

/** What a simulated notification did. [status] is null when the run failed before a result was stored. */
data class SimulationResult(
    val status: NotifStatus?,
    val note: String?,
    val transaction: TransactionRecord?,
)

@HiltViewModel
class AppViewModel @Inject constructor(
    application: Application,
    private val db: AppDatabase,
    val settings: Settings,
    private val processor: NotificationProcessor,
    private val drafter: RuleDrafter,
    private val moneyMatterFactory: MoneyMatterClientFactory,
) : AndroidViewModel(application) {

    val recent = db.notifications().recent()
    val pending = db.transactions().byState(TxState.PENDING_REVIEW)
    val queueCount = db.outbox().count()
    val sent = db.transactions().sent()
    val transactions = db.transactions().all()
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

    /** True when the app may read the location in the background, which tagging notifications needs. */
    fun locationAllowed(): Boolean = LocationFinder(getApplication()).hasPermission() &&
        ContextCompat.checkSelfPermission(getApplication(), android.Manifest.permission.ACCESS_BACKGROUND_LOCATION) ==
        PackageManager.PERMISSION_GRANTED

    /** Opens the system prompt that lets the app run without battery restrictions. */
    fun batteryIntent(): Intent = Intent(
        android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
        android.net.Uri.parse("package:${getApplication<Application>().packageName}"),
    )

    private val undecided = LinkedHashMap<Long, PendingDecision>()
    private val _hiddenIds = MutableStateFlow<Set<Long>>(emptySet())

    /** Transactions with a swipe decision still inside its undo window. The inbox hides them meanwhile. */
    val hiddenIds: StateFlow<Set<Long>> = _hiddenIds.asStateFlow()

    /**
     * Approves or rejects after the undo window. Until then the transaction is only hidden, so [undoDecision]
     * can bring it back. Making a second decision commits the first one straight away.
     */
    fun decideWithUndo(tx: TransactionRecord, approve: Boolean) {
        undecided.keys.toList().forEach { commitDecision(it) }
        val job = viewModelScope.launch {
            delay(UNDO_WINDOW_MS)
            commitDecision(tx.id)
        }
        undecided[tx.id] = PendingDecision(tx, approve, job)
        _hiddenIds.value = _hiddenIds.value + legIds(tx)
    }

    /** Cancels a swipe decision that has not been committed yet. */
    fun undoDecision(txId: Long) {
        val decision = undecided.remove(txId) ?: return
        decision.job.cancel()
        _hiddenIds.value = _hiddenIds.value - legIds(decision.tx)
    }

    private fun commitDecision(txId: Long) {
        val decision = undecided.remove(txId) ?: return
        decision.job.cancel()
        _hiddenIds.value = _hiddenIds.value - legIds(decision.tx)
        if (decision.approve) approve(decision.tx) else reject(decision.tx)
    }

    private fun legIds(tx: TransactionRecord): Set<Long> = setOfNotNull(tx.id, tx.pairId)

    /**
     * Approving a transaction sends it and marks its rule as trusted, so similar ones send without review.
     * Approving a transfer leg approves its other leg too. Only items still waiting for review are sent.
     */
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

    /** Changes a transaction's category. With [alsoRule], the rule that produced it gets the same category. */
    fun setTransactionCategory(tx: TransactionRecord, categoryId: String?, alsoRule: Boolean) = viewModelScope.launch {
        db.transactions().setCategory(tx.id, categoryId)
        if (alsoRule) {
            tx.ruleId?.let { ruleId ->
                db.rules().get(ruleId)?.let { db.rules().update(it.copy(categoryId = categoryId)) }
            }
        }
    }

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
            val client = moneyMatterFactory.create()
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

    /**
     * Runs a typed notification through the same steps as a captured one: rules or Claude, duplicate check,
     * review or send queue. Creates real notification and transaction records, so use it deliberately.
     */
    suspend fun simulate(app: MonitoredApp, title: String, text: String): SimulationResult = withContext(Dispatchers.IO) {
        val id = db.notifications().insert(
            CapturedNotification(
                packageName = app.packageName,
                appLabel = app.label,
                title = title,
                text = text,
                postedAt = System.currentTimeMillis(),
            )
        )
        try {
            processor.process(id)
        } catch (e: Exception) {
            return@withContext SimulationResult(null, "Failed: ${e.message ?: e.javaClass.simpleName}", null)
        }
        val n = db.notifications().get(id)
        val tx = n?.transactionId?.let { db.transactions().get(it) }
        SimulationResult(n?.status, n?.note, tx)
    }

    suspend fun installedApps(): List<InstalledApp> = withContext(Dispatchers.IO) {
        val pm = getApplication<Application>().packageManager
        pm.getInstalledApplications(0)
            .filter { pm.getLaunchIntentForPackage(it.packageName) != null }
            .map { InstalledApp(it.packageName, pm.getApplicationLabel(it).toString()) }
            .sortedBy { it.label.lowercase() }
    }

    private companion object {
        /** How long a swipe can be undone before it is sent or rejected for real. */
        const val UNDO_WINDOW_MS = 5_000L
    }
}
