package com.example.moneymatterconnector

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.example.moneymatterconnector.capture.KeepAliveService
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.automirrored.filled.Rule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview
import com.example.moneymatterconnector.ui.AppViewModel
import com.example.moneymatterconnector.ui.AppsScreen
import com.example.moneymatterconnector.ui.HomeScreen
import com.example.moneymatterconnector.ui.InboxScreen
import com.example.moneymatterconnector.ui.RulesScreen
import com.example.moneymatterconnector.ui.SettingsScreen
import com.example.moneymatterconnector.ui.theme.MoneymatterConnectorTheme
import com.example.moneymatterconnector.work.SendWork

class MainActivity : ComponentActivity() {
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        // Re-starts the keep-alive service each time the app opens, in case Android stopped it.
        KeepAliveService.start(this)
        SendWork.schedulePeriodic(this)
        setContent {
            MoneymatterConnectorTheme {
                MoneymatterConnectorApp()
            }
        }
    }
}

@Composable
fun MoneymatterConnectorApp() {
    var current by rememberSaveable { mutableStateOf(AppDestinations.HOME) }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        bottomBar = {
            NavigationBar {
                AppDestinations.entries.forEach {
                    NavigationBarItem(
                        selected = it == current,
                        onClick = { current = it },
                        icon = { Icon(it.icon, contentDescription = it.label) },
                        label = { Text(it.label) },
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding)) {
            when (current) {
                AppDestinations.HOME -> HomeScreen()
                AppDestinations.INBOX -> InboxScreen()
                AppDestinations.APPS -> AppsScreen()
                AppDestinations.RULES -> RulesScreen()
                AppDestinations.SETTINGS -> SettingsScreen()
            }
        }
    }
}

enum class AppDestinations(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Filled.Home),
    INBOX("Inbox", Icons.Filled.Inbox),
    APPS("Apps", Icons.Filled.Apps),
    RULES("Rules", Icons.AutoMirrored.Filled.Rule),
    SETTINGS("Settings", Icons.Filled.Settings),
}

@Preview(showBackground = true)
@Composable
fun AppPreview() {
    MoneymatterConnectorTheme {
        Text("MoneyMatter Connector")
    }
}
