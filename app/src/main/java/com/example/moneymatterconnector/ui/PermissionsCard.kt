package com.example.moneymatterconnector.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

private val OkGreen = Color(0xFF2E7D32)

/**
 * Lists the permissions the app needs. Each row shows a green tick when it is granted, or a warning
 * with a button to fix it. The status is re-read every time the app comes back to the foreground.
 */
@Composable
fun PermissionsCard(vm: AppViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var refresh by remember { mutableIntStateOf(0) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        refresh++
    }

    val listenerOk = remember(refresh) { vm.listenerEnabled() }
    val notificationsOk = remember(refresh) { NotificationManagerCompat.from(context).areNotificationsEnabled() }
    val batteryOk = remember(refresh) { vm.batteryUnrestricted() }
    val locationOk = remember(refresh) { vm.locationAllowed() }
    val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        refresh++
    }
    val problems = listOf(listenerOk, notificationsOk, batteryOk, locationOk).count { !it }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(
                text = if (problems == 0) "All permissions are set"
                else "$problems permission${if (problems == 1) "" else "s"} need attention",
                style = MaterialTheme.typography.titleMedium,
                color = if (problems == 0) OkGreen else MaterialTheme.colorScheme.error,
            )

            PermissionRow(
                name = "Notification access",
                ok = listenerOk,
                why = "Lets the app read notifications from the apps you choose.",
            ) {
                OutlinedButton(onClick = { context.startActivity(vm.listenerSettingsIntent()) }) {
                    Text("Open access settings")
                }
            }

            PermissionRow(
                name = "Show notifications",
                ok = notificationsOk,
                why = "Lets the app show its background-listening notice.",
            ) {
                OutlinedButton(onClick = { notificationLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS) }) {
                    Text("Allow")
                }
                TextButton(onClick = { context.startActivity(appDetailsIntent(context)) }) {
                    Text("App settings")
                }
            }

            PermissionRow(
                name = "Battery unrestricted",
                ok = batteryOk,
                why = "Stops Android from putting the listener to sleep.",
            ) {
                OutlinedButton(onClick = { context.startActivity(vm.batteryIntent()) }) {
                    Text("Allow unrestricted battery")
                }
            }

            PermissionRow(
                name = "Location, all the time",
                ok = locationOk,
                why = "Tags each transaction with where you were when the notification arrived. " +
                    "In App settings, choose \"Allow all the time\".",
            ) {
                OutlinedButton(onClick = {
                    locationLauncher.launch(android.Manifest.permission.ACCESS_FINE_LOCATION)
                }) {
                    Text("Allow location")
                }
                TextButton(onClick = { context.startActivity(appDetailsIntent(context)) }) {
                    Text("App settings")
                }
            }
        }
    }
}

@Composable
private fun PermissionRow(
    name: String,
    ok: Boolean,
    why: String,
    actions: @Composable () -> Unit,
) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(
            imageVector = if (ok) Icons.Filled.CheckCircle else Icons.Filled.Warning,
            contentDescription = if (ok) "Granted" else "Needs attention",
            tint = if (ok) OkGreen else MaterialTheme.colorScheme.error,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(name, style = MaterialTheme.typography.titleSmall)
            Text(
                text = if (ok) "Granted" else "Not granted. $why",
                style = MaterialTheme.typography.bodySmall,
                color = if (ok) OkGreen else MaterialTheme.colorScheme.error,
            )
            if (!ok) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { actions() }
            }
        }
    }
}

private fun appDetailsIntent(context: Context): Intent =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
