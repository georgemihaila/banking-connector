package com.example.moneymatterconnector.data.repository

import android.content.Context
import android.content.pm.PackageManager
import com.example.moneymatterconnector.data.MonitoredApp
import com.example.moneymatterconnector.data.MonitoredAppDao
import com.example.moneymatterconnector.data.saveApp
import com.example.moneymatterconnector.destination.DestinationSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** An app installed on the phone that can be monitored. */
data class InstalledApp(val packageName: String, val label: String)

/** The apps the setup wizard picks from: the monitored apps, and the installed ones to choose among. */
interface MonitoredAppSource {
    val monitored: Flow<List<MonitoredApp>>
    suspend fun installedApps(): List<InstalledApp>
    suspend fun setEnabled(app: InstalledApp, enabled: Boolean)
}

/** The apps you monitor, and which MoneyMatter account each one posts to. */
@Singleton
class AppRepository @Inject constructor(
    private val apps: MonitoredAppDao,
    private val settings: DestinationSettings,
    @param:ApplicationContext private val context: Context,
) : MonitoredAppSource {
    /** The monitored apps, with their accounts for the active destination. Follows switches between destinations. */
    override val monitored: Flow<List<MonitoredApp>> = settings.activeDestinationChanges.flatMapLatest { apps.all(it) }

    /** Holds the installed-app list for the life of the process; see [installedApps]. */
    private val installed = InstalledAppsCache { queryInstalledApps() }

    /**
     * Apps with a launcher icon, sorted by name. The phone's package list is read only on the first call in this
     * process; later calls return the same list. Call it from a user action, such as opening the app list.
     */
    override suspend fun installedApps(): List<InstalledApp> = installed.get()

    /** The installed list if it was already loaded in this process, else null. Never reads the phone. */
    fun cachedInstalledApps(): List<InstalledApp>? = installed.peek()

    private suspend fun queryInstalledApps(): List<InstalledApp> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        pm.getInstalledApplications(0)
            .filter { pm.getLaunchIntentForPackage(it.packageName) != null }
            .map { InstalledApp(it.packageName, pm.getApplicationLabel(it).toString()) }
            .sortedBy { it.label.lowercase() }
    }

    /** The installed app's name, or null when the app is not installed. */
    fun installedLabelOrNull(packageName: String): String? = try {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
    } catch (e: PackageManager.NameNotFoundException) {
        null
    }

    /** The installed app's name, or a plain fallback when the app is gone. */
    fun installedLabel(packageName: String): String = installedLabelOrNull(packageName) ?: UNINSTALLED_LABEL

    /** The monitored name, else the installed name, else the fallback. */
    suspend fun appLabel(packageName: String): String =
        apps.get(packageName, settings.activeDestination)?.label ?: installedLabel(packageName)

    override suspend fun setEnabled(app: InstalledApp, enabled: Boolean) = upsert(app) { copy(enabled = enabled) }

    /** Sets the account for one app in the active destination. Null means "use the default account in Settings". */
    suspend fun setAccount(app: InstalledApp, accountId: String?) = upsert(app) { copy(accountId = accountId) }

    private suspend fun upsert(app: InstalledApp, change: MonitoredApp.() -> MonitoredApp) {
        val destination = settings.activeDestination
        val current = apps.get(app.packageName, destination)?.copy(label = app.label)
            ?: MonitoredApp(app.packageName, app.label, enabled = true)
        apps.saveApp(current.change(), destination)
    }

    companion object {
        const val UNINSTALLED_LABEL = "Uninstalled app"
    }
}

/**
 * Keeps the result of one slow load for as long as this object lives. A caller that arrives while the load is
 * running waits for it instead of starting another.
 */
internal class InstalledAppsCache<T : Any>(private val load: suspend () -> T) {
    private val mutex = Mutex()

    @Volatile
    private var value: T? = null

    /** The loaded value, or null if [get] has not finished. Never starts a load. */
    fun peek(): T? = value

    /** The loaded value, loading it first when needed. */
    suspend fun get(): T = value ?: mutex.withLock { value ?: load().also { value = it } }
}
