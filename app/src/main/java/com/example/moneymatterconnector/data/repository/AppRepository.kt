package com.example.moneymatterconnector.data.repository

import android.content.Context
import android.content.pm.PackageManager
import com.example.moneymatterconnector.data.MonitoredApp
import com.example.moneymatterconnector.data.MonitoredAppDao
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** An app installed on the phone that can be monitored. */
data class InstalledApp(val packageName: String, val label: String)

/** The apps you monitor, and which MoneyMatter account each one posts to. */
@Singleton
class AppRepository @Inject constructor(
    private val apps: MonitoredAppDao,
    @param:ApplicationContext private val context: Context,
) {
    val monitored: Flow<List<MonitoredApp>> = apps.all()

    /** Apps with a launcher icon, sorted by name. */
    suspend fun installedApps(): List<InstalledApp> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        pm.getInstalledApplications(0)
            .filter { pm.getLaunchIntentForPackage(it.packageName) != null }
            .map { InstalledApp(it.packageName, pm.getApplicationLabel(it).toString()) }
            .sortedBy { it.label.lowercase() }
    }

    /** The installed app's name, or a plain fallback when the app is gone. */
    fun installedLabel(packageName: String): String = try {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
    } catch (e: PackageManager.NameNotFoundException) {
        UNINSTALLED_LABEL
    }

    /** The monitored name, else the installed name, else the fallback. */
    suspend fun appLabel(packageName: String): String =
        apps.get(packageName)?.label ?: installedLabel(packageName)

    suspend fun setEnabled(app: InstalledApp, enabled: Boolean) = upsert(app) { copy(enabled = enabled) }

    /** Sets the MoneyMatter account for one app. Null means "use the default account in Settings". */
    suspend fun setAccount(app: InstalledApp, accountId: String?) = upsert(app) { copy(accountId = accountId) }

    private suspend fun upsert(app: InstalledApp, change: MonitoredApp.() -> MonitoredApp) {
        val current = apps.get(app.packageName)?.copy(label = app.label)
            ?: MonitoredApp(app.packageName, app.label, enabled = true)
        apps.upsert(current.change())
    }

    companion object {
        const val UNINSTALLED_LABEL = "Uninstalled app"
    }
}
