package com.example.moneymatterconnector.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import com.example.moneymatterconnector.R
import com.example.moneymatterconnector.ui.components.rememberResumeKey
import com.example.moneymatterconnector.ui.theme.extendedColors

private class PermissionState(
    val listener: Boolean,
    val notifications: Boolean,
    val battery: Boolean,
    val location: Boolean,
)

private class PermissionIssue(
    val title: String,
    val why: String,
    val actions: @Composable () -> Unit,
)

/**
 * Warns about permissions the app still needs. Shows nothing when all are granted. The status is re-read
 * every time the app comes back to the foreground.
 */
@Composable
fun PermissionsCard(vm: AppViewModel) {
    val context = LocalContext.current
    val resume = rememberResumeKey()
    var refresh by remember { mutableIntStateOf(0) }

    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        refresh++
    }
    val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        refresh++
    }

    val state = remember(resume, refresh) {
        PermissionState(
            listener = vm.listenerEnabled(),
            notifications = NotificationManagerCompat.from(context).areNotificationsEnabled(),
            battery = vm.batteryUnrestricted(),
            location = vm.locationAllowed(),
        )
    }

    val issues = buildList {
        if (!state.listener) {
            add(
                PermissionIssue(
                    title = stringResource(R.string.perm_listener_title),
                    why = stringResource(R.string.perm_listener_why),
                    actions = {
                        OutlinedButton(onClick = { context.startActivity(vm.listenerSettingsIntent()) }) {
                            Text(stringResource(R.string.action_open_access_settings))
                        }
                    },
                )
            )
        }
        if (!state.notifications) {
            add(
                PermissionIssue(
                    title = stringResource(R.string.perm_notifications_title),
                    why = stringResource(R.string.perm_notifications_why),
                    actions = {
                        OutlinedButton(onClick = { notificationLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS) }) {
                            Text(stringResource(R.string.action_allow))
                        }
                        TextButton(onClick = { context.startActivity(appDetailsIntent(context)) }) {
                            Text(stringResource(R.string.action_app_settings))
                        }
                    },
                )
            )
        }
        if (!state.battery) {
            add(
                PermissionIssue(
                    title = stringResource(R.string.perm_battery_title),
                    why = stringResource(R.string.perm_battery_why),
                    actions = {
                        OutlinedButton(onClick = { context.startActivity(vm.batteryIntent()) }) {
                            Text(stringResource(R.string.action_allow_battery))
                        }
                    },
                )
            )
        }
        if (!state.location) {
            add(
                PermissionIssue(
                    title = stringResource(R.string.perm_location_title),
                    why = stringResource(R.string.perm_location_why),
                    actions = {
                        OutlinedButton(onClick = {
                            locationLauncher.launch(android.Manifest.permission.ACCESS_FINE_LOCATION)
                        }) {
                            Text(stringResource(R.string.action_allow_location))
                        }
                        TextButton(onClick = { context.startActivity(appDetailsIntent(context)) }) {
                            Text(stringResource(R.string.action_app_settings))
                        }
                    },
                )
            )
        }
    }

    // The wrapper animates its height, so the card collapses smoothly once everything is granted.
    Column(Modifier.fillMaxWidth().animateContentSize()) {
        if (issues.isNotEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = extendedColors.warningContainer,
                    contentColor = extendedColors.onWarningContainer,
                ),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Warning, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            pluralStringResource(R.plurals.perm_need_attention, issues.size, issues.size),
                            style = MaterialTheme.typography.titleSmall,
                        )
                    }
                    issues.forEach { issue ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(issue.title, style = MaterialTheme.typography.titleSmall)
                            Text(issue.why, style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { issue.actions() }
                        }
                    }
                }
            }
        }
    }
}



private fun appDetailsIntent(context: android.content.Context): android.content.Intent =
    android.content.Intent(
        android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        android.net.Uri.fromParts("package", context.packageName, null),
    )
