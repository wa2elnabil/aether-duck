package com.aetherproxy.app.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.aetherproxy.app.ui.components.ScreenBackground
import com.aetherproxy.app.ui.home.HomeScreen
import com.aetherproxy.app.ui.profiles.ProfilesScreen
import com.aetherproxy.app.ui.settings.PerAppScreen
import com.aetherproxy.app.ui.settings.SettingsScreen
import com.aetherproxy.app.ui.diagnose.DiagnoseScreen

private data class Destination(
    val route: String,
    val label: String,
    val icon: ImageVector
)

private val destinations = listOf(
    Destination("home", "Home", Icons.Rounded.Home),
    Destination("profiles", "Profiles", Icons.Rounded.Dns),
    Destination("settings", "Settings", Icons.Rounded.Settings)
)

@Composable
fun AetherRoot(viewModel: AppViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val refreshingIds by viewModel.refreshingIds.collectAsStateWithLifecycle()
    val subscriptionPreview by viewModel.subscriptionPreview.collectAsStateWithLifecycle()
    val testingIds by viewModel.testingIds.collectAsStateWithLifecycle()
    val smartProgress by viewModel.smartProgress.collectAsStateWithLifecycle()
    val findingProgress by viewModel.findingProgress.collectAsStateWithLifecycle()
    val clipboardLink by viewModel.clipboardLink.collectAsStateWithLifecycle()
    val pendingImport by viewModel.pendingImport.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    pendingImport?.let { request ->
        com.aetherproxy.app.ui.components.ImportConfirmDialog(
            request = request,
            onConfirm = viewModel::confirmPendingImport,
            onDismiss = viewModel::dismissPendingImport
        )
    }
    val goTab: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            snackbarHostState.showSnackbar(
                message = event.message,
                withDismissAction = true
            )
        }
    }

    ScreenBackground {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (currentRoute in destinations.map { it.route }) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        tonalElevation = 5.dp
                    ) {
                        destinations.forEach { destination ->
                            val selected = currentRoute == destination.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { if (!selected) goTab(destination.route) },
                                icon = {
                                    Icon(destination.icon, contentDescription = destination.label)
                                },
                                label = { Text(destination.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = "home",
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                composable("home") {
                    HomeScreen(
                        state = state,
                        isBusy = isBusy,
                        onDisconnect = viewModel::disconnect,
                        smartProgress = smartProgress,
                        refreshingIds = refreshingIds,
                        onSmartConnect = viewModel::smartConnect,
                        onClearPinned = viewModel::clearPinned,
                        onCountryChange = viewModel::setHomeCountry,
                        findingProgress = findingProgress,
                        onAddSubscription = viewModel::importSubscription,
                        onEditSubscription = viewModel::editSubscription,
                        clipboardLink = clipboardLink,
                        onImportClipboard = viewModel::importClipboard,
                        onDismissClipboard = viewModel::dismissClipboard,
                        onRefreshSubscription = viewModel::prepareSubscriptionRefresh,
                        onRefreshAllSubscriptions = viewModel::refreshAllSubscriptions,
                        subscriptionPreview = subscriptionPreview,
                        onApplySubscriptionPreview = viewModel::applySubscriptionPreview,
                        onDismissSubscriptionPreview = viewModel::dismissSubscriptionPreview,
                        onDeleteSubscription = viewModel::deleteSubscription,
                        onImportLink = { goTab("profiles") }
                    )
                }
                composable("profiles") {
                    ProfilesScreen(
                        profiles = state.profiles,
                        subscriptions = state.subscriptions,
                        selectedProfileId = state.selectedProfile?.id,
                        testingIds = testingIds,
                        onSelect = viewModel::chooseProfile,
                        onTestTcp = viewModel::testTcpOne,
                        onTestHttp = viewModel::testHttpOne,
                        onTestAll = viewModel::testAllProfiles,
                        onTestSubscription = viewModel::testSubscription,
                        onCancelTests = viewModel::cancelTests,
                        onDelete = viewModel::deleteProfile,
                        onMove = viewModel::moveProfile,
                        onImportLink = viewModel::importManualLink,
                        onRemoveProfiles = viewModel::removeProfiles,
                        onRetestTcp = viewModel::retestTcp,
                        onRetestLatency = viewModel::retestLatency,
                        filterCountry = state.settings.profileFilterCountry,
                        filterProtocol = state.settings.profileFilterProtocol,
                        onFilterChange = viewModel::setProfileFilter,
                        sortModeName = state.settings.profileSortMode,
                        onSortModeChange = { viewModel.updateSettings(state.settings.copy(profileSortMode = it)) },
                        onSaveTweaks = viewModel::saveConnectionTweaks,
                        onRedetectCountries = viewModel::redetectCountries
                    )
                }
                composable("settings") {
                    SettingsScreen(
                        settings = state.settings,
                        onUpdate = viewModel::updateSettings,
                        onManageApps = { navController.navigate("perapp") },
                        onReset = viewModel::resetSettings,
                        onExportBackup = viewModel::exportBackup,
                        onImportBackup = viewModel::importBackup,
                        onOpenLogs = { navController.navigate("logs") },
                        onOpenDiagnose = { navController.navigate("diagnose") },
                        onIntentMode = viewModel::setIntentMode
                    )
                }
                composable("logs") {
                    com.aetherproxy.app.ui.logs.LogScreen(
                        coreLogLevel = state.settings.xrayLogLevel,
                        onCoreLogLevelChange = {
                            viewModel.updateSettings(state.settings.copy(xrayLogLevel = it))
                        },
                        onBack = { navController.navigateUp() }
                    )
                }
                composable("diagnose") {
                    val report by viewModel.diagnoseReport.collectAsStateWithLifecycle()
                    val running by viewModel.diagnoseRunning.collectAsStateWithLifecycle()
                    DiagnoseScreen(
                        report = report,
                        running = running,
                        onRun = viewModel::runDiagnose,
                        onBack = { navController.navigateUp() }
                    )
                }
                composable("perapp") {
                    PerAppScreen(
                        settings = state.settings,
                        onToggle = viewModel::togglePerAppPackage,
                        onClear = { viewModel.setPerAppPackages(emptyList()) },
                        onBack = { navController.navigateUp() }
                    )
                }
            }
        }
    }
}
