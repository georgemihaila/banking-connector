package com.example.moneymatterconnector

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Rule
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavOptionsBuilder
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.moneymatterconnector.capture.KeepAliveService
import com.example.moneymatterconnector.ui.AppViewModel
import com.example.moneymatterconnector.ui.apps.AppsScreen
import com.example.moneymatterconnector.ui.components.LocalSnackbarHostState
import com.example.moneymatterconnector.ui.home.HomeScreen
import com.example.moneymatterconnector.ui.inbox.InboxScreen
import com.example.moneymatterconnector.ui.navigation.AppsRoute
import com.example.moneymatterconnector.ui.navigation.HomeRoute
import com.example.moneymatterconnector.ui.navigation.InboxRoute
import com.example.moneymatterconnector.ui.navigation.RuleEditorRoute
import com.example.moneymatterconnector.ui.navigation.RulesRoute
import com.example.moneymatterconnector.ui.navigation.SettingsClaudeRoute
import com.example.moneymatterconnector.ui.navigation.SettingsRoute
import com.example.moneymatterconnector.ui.navigation.SettingsServerRoute
import com.example.moneymatterconnector.ui.navigation.SimulateRoute
import com.example.moneymatterconnector.ui.rules.RuleEditorScreen
import com.example.moneymatterconnector.ui.rules.RulesScreen
import com.example.moneymatterconnector.ui.settings.ClaudeSettingsScreen
import com.example.moneymatterconnector.ui.settings.ServerSettingsScreen
import com.example.moneymatterconnector.ui.settings.SettingsScreen
import com.example.moneymatterconnector.ui.settings.SimulateScreen
import com.example.moneymatterconnector.ui.theme.MoneymatterConnectorTheme
import com.example.moneymatterconnector.work.SendWork
import dagger.hilt.android.AndroidEntryPoint
import kotlin.reflect.KClass

@AndroidEntryPoint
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

/**
 * Root of the app. The five tabs sit in a bottom bar on phones and in a rail on wide screens.
 * Pages opened from a tab are full screen, so the bar is hidden there.
 */
@Composable
fun MoneymatterConnectorApp(vm: AppViewModel = hiltViewModel()) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val destination = entry?.destination
    val currentTab = TopLevelDestination.entries.firstOrNull { tab ->
        destination?.hierarchy?.any { it.route == tab.route.qualifiedName } == true
    }
    val pendingCount by vm.pending.collectAsStateWithLifecycle(initialValue = emptyList())
    // One host for the whole app, so a swipe's Undo snackbar survives moving between tabs.
    val snackbarHost = remember { SnackbarHostState() }

    CompositionLocalProvider(LocalSnackbarHostState provides snackbarHost) {
        NavigationSuiteScaffold(
            navigationSuiteItems = {
                TopLevelDestination.entries.forEach { tab ->
                    item(
                        selected = tab == currentTab,
                        onClick = { nav.openTopLevel(tab) },
                        icon = {
                            if (tab == TopLevelDestination.INBOX && pendingCount.isNotEmpty()) {
                                BadgedBox(badge = { Badge { Text(pendingCount.size.toString()) } }) {
                                    Icon(tab.icon, contentDescription = null)
                                }
                            } else {
                                Icon(tab.icon, contentDescription = null)
                            }
                        },
                        label = { Text(stringResource(tab.labelRes)) },
                    )
                }
            },
            layoutType = if (currentTab == null) {
                NavigationSuiteType.None
            } else {
                NavigationSuiteScaffoldDefaults.calculateFromAdaptiveInfo(currentWindowAdaptiveInfo())
            },
        ) {
            NavHost(navController = nav, startDestination = HomeRoute) {
                composable<HomeRoute> {
                    HomeScreen(onOpenInbox = { nav.openTopLevel(TopLevelDestination.INBOX) })
                }
                composable<InboxRoute> { InboxScreen() }
                composable<AppsRoute> { AppsScreen() }
                composable<RulesRoute> {
                    RulesScreen(
                        onNewRule = { nav.navigate(RuleEditorRoute()) },
                        onEditRule = { id -> nav.navigate(RuleEditorRoute(ruleId = id)) },
                    )
                }
                composable<SettingsRoute> {
                    SettingsScreen(
                        onOpenServer = { nav.navigate(SettingsServerRoute) },
                        onOpenClaude = { nav.navigate(SettingsClaudeRoute) },
                        onOpenSimulate = { nav.navigate(SimulateRoute) },
                    )
                }
                composable<RuleEditorRoute> { backStack ->
                    RuleEditorScreen(
                        ruleId = backStack.toRoute<RuleEditorRoute>().ruleId,
                        onBack = { nav.popBackStack() },
                    )
                }
                composable<SettingsServerRoute> { ServerSettingsScreen(onBack = { nav.popBackStack() }) }
                composable<SettingsClaudeRoute> { ClaudeSettingsScreen(onBack = { nav.popBackStack() }) }
                composable<SimulateRoute> { SimulateScreen(onBack = { nav.popBackStack() }) }
            }
        }
    }
}

/** The five tabs, in bottom-bar order. */
enum class TopLevelDestination(
    val labelRes: Int,
    val icon: ImageVector,
    val route: KClass<*>,
) {
    HOME(R.string.tab_home, Icons.Filled.Home, HomeRoute::class),
    INBOX(R.string.tab_inbox, Icons.Filled.Inbox, InboxRoute::class),
    APPS(R.string.tab_apps, Icons.Filled.Apps, AppsRoute::class),
    RULES(R.string.tab_rules, Icons.AutoMirrored.Filled.Rule, RulesRoute::class),
    SETTINGS(R.string.tab_settings, Icons.Filled.Settings, SettingsRoute::class),
}

/** Switches to a tab, keeping each tab's state, and never stacking the same tab twice. */
private fun NavHostController.openTopLevel(tab: TopLevelDestination) {
    val options: NavOptionsBuilder.() -> Unit = {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
    when (tab) {
        TopLevelDestination.HOME -> navigate(HomeRoute, options)
        TopLevelDestination.INBOX -> navigate(InboxRoute, options)
        TopLevelDestination.APPS -> navigate(AppsRoute, options)
        TopLevelDestination.RULES -> navigate(RulesRoute, options)
        TopLevelDestination.SETTINGS -> navigate(SettingsRoute, options)
    }
}
