package com.example.moneymatterconnector.data.repository

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.moneymatterconnector.capture.LocationFinder
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** The phone's permission checks and the intents that open them, as the setup wizard uses them. */
interface DevicePermissions {
    fun notificationsEnabled(): Boolean
    fun listenerEnabled(): Boolean
    fun batteryUnrestricted(): Boolean
    fun locationAllowed(): Boolean
    fun listenerSettingsIntent(): Intent
    fun batteryIntent(): Intent
}

/** What the phone allows this app to do: notification access, battery and location. */
@Singleton
class DeviceStatus @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : DevicePermissions {
    /** True when the app may post notifications. */
    override fun notificationsEnabled(): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled()

    /** True when the system has granted this app access to notifications. */
    override fun listenerEnabled(): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    override fun listenerSettingsIntent(): Intent = Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")

    override fun batteryUnrestricted(): Boolean =
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

    /** Opens the system prompt that lets the app run without battery restrictions. */
    override fun batteryIntent(): Intent = Intent(
        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
        Uri.parse("package:${context.packageName}"),
    )

    /** True when the app may read the location in the background, which tagging notifications needs. */
    override fun locationAllowed(): Boolean = LocationFinder(context).hasPermission() &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
}
