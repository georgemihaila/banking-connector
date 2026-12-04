package com.example.bankingconnector

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Rule
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Outbox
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.navigation.NavBackStackEntry
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.fragment.app.FragmentActivity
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
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.toRoute
import com.example.bankingconnector.backup.restartApp
import com.example.bankingconnector.capture.KeepAliveService
import com.example.bankingconnector.pipeline.OutcomeNotifier
import com.example.bankingconnector.ui.backup.BackupScreen
import com.example.bankingconnector.ui.navigation.BackupRoute
import com.example.bankingconnector.ui.MainViewModel
import com.example.bankingconnector.ui.navigation.OpenTarget
import com.example.bankingconnector.ui.apps.AppsScreen
import com.example.bankingconnector.ui.components.LocalSnackbarHostState
import com.example.bankingconnector.ui.destinations.DestinationSettingsScreen
import com.example.bankingconnector.ui.destinations.DestinationsScreen
import com.example.bankingconnector.ui.home.HomeScreen
import com.example.bankingconnector.ui.outbox.OutboxScreen
import com.example.bankingconnector.ui.lock.AppLockGate
import com.example.bankingconnector.ui.lock.AppLockSettingsScreen
import com.example.bankingconnector.ui.navigation.AppLockSettingsRoute
import com.example.bankingconnector.ui.navigation.AppsRoute
import com.example.bankingconnector.ui.navigation.DestinationSettingsRoute
import com.example.bankingconnector.ui.navigation.DestinationsRoute
import com.example.bankingconnector.ui.navigation.HomeRoute
import com.example.bankingconnector.ui.navigation.OutboxRoute
import com.example.bankingconnector.ui.navigation.RuleEditorRoute
import com.example.bankingconnector.ui.navigation.RulesRoute
import com.example.bankingconnector.ui.navigation.SettingsClaudeRoute
import com.example.bankingconnector.ui.navigation.SettingsRoute
import com.example.bankingconnector.ui.navigation.SetupRestoreRoute
import com.example.bankingconnector.ui.navigation.SetupRoute
import com.example.bankingconnector.ui.navigation.SimulateRoute
import com.example.bankingconnector.ui.setup.SetupViewModel
import com.example.bankingconnector.ui.setup.SetupWizardScreen
import com.example.bankingconnector.ui.rules.RuleEditorScreen
import com.example.bankingconnector.ui.rules.RulesScreen
import com.example.bankingconnector.ui.settings.ClaudeSettingsScreen
import com.example.bankingconnector.ui.settings.SettingsScreen
import com.example.bankingconnector.ui.settings.SimulateScreen
import com.example.bankingconnector.ui.theme.BankingConnectorTheme
import com.example.bankingconnector.ui.theme.isDarkTheme
import com.example.bankingconnector.data.ThemeMode
import androidx.compose.foundation.isSystemInDarkTheme
import com.example.bankingconnector.work.SendWork
import dagger.hilt.android.AndroidEntryPoint
import kotlin.reflect.KClass

/** A tap on a notification's message, waiting to be opened. A new object for each tap, so repeats are handled. */
class OpenRequest(val notificationId: Long)

@AndroidEntryPoint
class MainActivity : FragmentActivity() {
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    /** Set by a tap on a notification message; the app navigates to it and clears it. */
    private val openRequest = mutableStateOf<OpenRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        // The launch screen is shown until the first frame; it must be installed before the activity's own setup.
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // After a restore the earlier tap was already handled, so it is not taken again.
        if (savedInstanceState == null) openRequest.value = openRequestFrom(intent)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        // Re-starts the keep-alive service each time the app opens, in case Android stopped it.
        KeepAliveService.start(this)
        SendWork.schedulePeriodic(this)
        setContent {
            val main: MainViewModel = hiltViewModel()
            val wallpaperColors by main.wallpaperColors.collectAsStateWithLifecycle()
            val themeMode by main.themeMode.collectAsStateWithLifecycle()
            BankingConnectorTheme(
                darkTheme = isDarkTheme(themeMode, isSystemInDarkTheme()),
                oled = themeMode == ThemeMode.OLED,
                wallpaperColors = wallpaperColors,
            ) {
                AppLockGate {
                    BankingConnectorApp(
                        openRequest = openRequest.value,
                        onOpenHandled = { openRequest.value = null },
                    )
                }
            }
        }
    }

    /** The activity is already running (singleTop) and a notification was tapped. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openRequest.value = openRequestFrom(intent)
    }

    private fun openRequestFrom(intent: Intent?): OpenRequest? {
        if (intent == null || !intent.hasExtra(OutcomeNotifier.EXTRA_NOTIFICATION_ID)) return null
        return OpenRequest(intent.getLongExtra(OutcomeNotifier.EXTRA_NOTIFICATION_ID, -1L))
    }
}

/**
 * Root of the app. Until the first-run setup is finished the setup wizard is the start screen; after that it is the
 * Home tab. The five tabs sit in a bottom bar on phones and in a rail on wide screens. Pages opened from a tab are full
 * screen, so the bar is hidden there.
 */
@Composable
fun BankingConnectorApp(
    vm: MainViewModel = hiltViewModel(),
    openRequest: OpenRequest? = null,
    onOpenHandled: () -> Unit = {},
) {
    val setupCompleted by vm.setupCompleted.collectAsStateWithLifecycle()
    // Waits for the first read, so the start screen is chosen once and the tabs do not flash before the wizard.
    val completed = setupCompleted ?: return
    BankingConnectorNavigation(
        vm = vm,
        startAtSetup = !completed,
        openRequest = openRequest,
        onOpenHandled = onOpenHandled,
    )
}

@Composable
private fun BankingConnectorNavigation(
    vm: MainViewModel,
    startAtSetup: Boolean,
    openRequest: OpenRequest?,
    onOpenHandled: () -> Unit,
) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val destination = entry?.destination
    val currentTab = TopLevelDestination.entries.firstOrNull { tab ->
        destination?.hierarchy?.any { it.hasRoute(tab.route) } == true
    }
    val pendingCount by vm.pendingCount.collectAsStateWithLifecycle()
    // One host for the whole app, so a swipe's Undo snackbar survives moving between tabs.
    val snackbarHost = remember { SnackbarHostState() }

    LaunchedEffect(openRequest) {
        val request = openRequest ?: return@LaunchedEffect
        nav.openTarget(vm.targetFor(request.notificationId))
        onOpenHandled()
    }

    CompositionLocalProvider(LocalSnackbarHostState provides snackbarHost) {
        NavigationSuiteScaffold(
            navigationSuiteItems = {
                TopLevelDestination.entries.forEach { tab ->
                    item(
                        selected = tab == currentTab,
                        onClick = { nav.openTopLevel(tab) },
                        icon = {
                            if (tab == TopLevelDestination.OUTBOX && pendingCount > 0) {
                                BadgedBox(badge = { Badge { Text(pendingCount.toString()) } }) {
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
            NavHost(
                navController = nav,
                startDestination = if (startAtSetup) SetupRoute() else HomeRoute(),
                // Sub-pages slide in and out like a shared axis; a back gesture follows the same motion.
                enterTransition = { pageEnter() },
                exitTransition = { pageExit() },
                popEnterTransition = { popPageEnter() },
                popExitTransition = { popPageExit() },
            ) {
                composable<HomeRoute>(
                    enterTransition = { tabEnter() },
                    exitTransition = { tabExit() },
                    popEnterTransition = { tabEnter() },
                    popExitTransition = { tabExit() },
                ) { entry ->
                    HomeScreen(
                        onOpenOutbox = { nav.openTopLevel(TopLevelDestination.OUTBOX) },
                        focusNotificationId = entry.toRoute<HomeRoute>().notificationId,
                    )
                }
                composable<OutboxRoute>(
                    enterTransition = { tabEnter() },
                    exitTransition = { tabExit() },
                    popEnterTransition = { tabEnter() },
                    popExitTransition = { tabExit() },
                ) { entry ->
                    OutboxScreen(focusTransactionId = entry.toRoute<OutboxRoute>().transactionId)
                }
                composable<AppsRoute>(
                    enterTransition = { tabEnter() },
                    exitTransition = { tabExit() },
                    popEnterTransition = { tabEnter() },
                    popExitTransition = { tabExit() },
                ) { AppsScreen() }
                composable<RulesRoute>(
                    enterTransition = { tabEnter() },
                    exitTransition = { tabExit() },
                    popEnterTransition = { tabEnter() },
                    popExitTransition = { tabExit() },
                ) {
                    RulesScreen(
                        onNewRule = { nav.navigate(RuleEditorRoute()) },
                        onEditRule = { id -> nav.navigate(RuleEditorRoute(ruleId = id)) },
                    )
                }
                composable<SettingsRoute>(
                    enterTransition = { tabEnter() },
                    exitTransition = { tabExit() },
                    popEnterTransition = { tabEnter() },
                    popExitTransition = { tabExit() },
                ) {
                    SettingsScreen(
                        onOpenDestinations = { nav.navigate(DestinationsRoute) },
                        onOpenClaude = { nav.navigate(SettingsClaudeRoute) },
                        onOpenSimulate = { nav.navigate(SimulateRoute) },
                        onOpenBackup = { nav.navigate(BackupRoute) },
                        onOpenAppLock = { nav.navigate(AppLockSettingsRoute) },
                        onOpenSetup = { nav.navigate(SetupRoute(rerun = true)) },
                    )
                }
                composable<BackupRoute> {
                    val context = LocalContext.current
                    BackupScreen(
                        onBack = { nav.popBackStack() },
                        onRestored = { restartApp(context) },
                    )
                }
                composable<RuleEditorRoute> {
                    RuleEditorScreen(onBack = { nav.popBackStack() })
                }
                composable<DestinationsRoute> {
                    DestinationsScreen(
                        onBack = { nav.popBackStack() },
                        onOpen = { type -> nav.navigate(DestinationSettingsRoute(type.name)) },
                    )
                }
                composable<DestinationSettingsRoute> { entry ->
                    val fromSetup = entry.toRoute<DestinationSettingsRoute>().fromSetup
                    DestinationSettingsScreen(
                        onBack = { nav.popBackStack() },
                        onSaved = if (fromSetup) {
                            {
                                // The wizard reads this flag when it comes back to the front, and moves on from there.
                                nav.previousBackStackEntry?.savedStateHandle?.set(SetupViewModel.KEY_DESTINATION_SAVED, true)
                                nav.popBackStack()
                            }
                        } else {
                            null
                        },
                    )
                }
                composable<SettingsClaudeRoute> { ClaudeSettingsScreen(onBack = { nav.popBackStack() }) }
                composable<AppLockSettingsRoute> { AppLockSettingsScreen(onBack = { nav.popBackStack() }) }
                composable<SimulateRoute> { SimulateScreen(onBack = { nav.popBackStack() }) }
                composable<SetupRoute> { entry ->
                    val rerun = entry.toRoute<SetupRoute>().rerun
                    SetupWizardScreen(
                        onPickDestination = { type -> nav.navigate(DestinationSettingsRoute(type.name, fromSetup = true)) },
                        onRestore = { nav.navigate(SetupRestoreRoute) },
                        onFinished = {
                            // Opened from Settings, it returns there. On first launch it leaves the wizard for Home.
                            if (rerun) {
                                nav.popBackStack()
                            } else {
                                nav.navigate(HomeRoute()) { popUpTo<SetupRoute> { inclusive = true } }
                            }
                        },
                    )
                }
                composable<SetupRestoreRoute> {
                    val context = LocalContext.current
                    BackupScreen(
                        onBack = { nav.popBackStack() },
                        // A restore counts as setup: the data it brings back is what the wizard would have set up.
                        onRestored = {
                            vm.markSetupCompleted()
                            restartApp(context)
                        },
                        restoreOnly = true,
                    )
                }
            }
        }
    }
}

// Tabs cross-fade, since they are peers. Sub-pages slide from the end edge, the way a shared-axis move does.
private fun AnimatedContentTransitionScope<NavBackStackEntry>.tabEnter(): EnterTransition = fadeIn(tween(220))

private fun AnimatedContentTransitionScope<NavBackStackEntry>.tabExit(): ExitTransition = fadeOut(tween(160))

private fun AnimatedContentTransitionScope<NavBackStackEntry>.pageEnter(): EnterTransition =
    slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(320)) + fadeIn(tween(320))

private fun AnimatedContentTransitionScope<NavBackStackEntry>.pageExit(): ExitTransition =
    slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(320)) + fadeOut(tween(320))

private fun AnimatedContentTransitionScope<NavBackStackEntry>.popPageEnter(): EnterTransition =
    slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(320)) + fadeIn(tween(320))

private fun AnimatedContentTransitionScope<NavBackStackEntry>.popPageExit(): ExitTransition =
    slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(320)) + fadeOut(tween(320))

/** The five tabs, in bottom-bar order. */
enum class TopLevelDestination(
    val labelRes: Int,
    val icon: ImageVector,
    val route: KClass<*>,
) {
    HOME(R.string.tab_home, Icons.Filled.Home, HomeRoute::class),
    OUTBOX(R.string.tab_outbox, Icons.Filled.Outbox, OutboxRoute::class),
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
        TopLevelDestination.HOME -> navigate(HomeRoute(), options)
        TopLevelDestination.OUTBOX -> navigate(OutboxRoute(), options)
        TopLevelDestination.APPS -> navigate(AppsRoute, options)
        TopLevelDestination.RULES -> navigate(RulesRoute, options)
        TopLevelDestination.SETTINGS -> navigate(SettingsRoute, options)
    }
}

/**
 * Opens a notification's target. Goes to the tab with the transaction or notification and does not restore
 * the tab's earlier state, since that state would show the old focus.
 */
private fun NavHostController.openTarget(target: OpenTarget) {
    val options: NavOptionsBuilder.() -> Unit = {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
    }
    when (target) {
        is OpenTarget.Outbox -> navigate(OutboxRoute(transactionId = target.transactionId), options)
        is OpenTarget.Home -> navigate(HomeRoute(notificationId = target.notificationId), options)
    }
}
