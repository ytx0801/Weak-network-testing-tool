package com.example

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.WeakNetViewModel
import com.example.ui.screens.ConsoleScreen
import com.example.ui.screens.ProbeScreen
import com.example.ui.screens.ProfilesScreen
import com.example.ui.screens.SettingsHistoryScreen
import com.example.ui.theme.WeakNetLabTheme
import com.example.vpn.WeakNetVpnService

private sealed class WeakNetDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
) {
    data object Console : WeakNetDestination(
        route = "console",
        labelRes = R.string.nav_console,
        selectedIcon = Icons.Rounded.Speed,
        unselectedIcon = Icons.Outlined.Speed,
        testTag = "nav_console",
    )

    data object Profiles : WeakNetDestination(
        route = "profiles",
        labelRes = R.string.nav_profiles,
        selectedIcon = Icons.Rounded.Layers,
        unselectedIcon = Icons.Outlined.Layers,
        testTag = "nav_profiles",
    )

    data object Probe : WeakNetDestination(
        route = "probe",
        labelRes = R.string.nav_probe,
        selectedIcon = Icons.Rounded.Radar,
        unselectedIcon = Icons.Outlined.Radar,
        testTag = "nav_probe",
    )

    data object Settings : WeakNetDestination(
        route = "settings",
        labelRes = R.string.nav_settings,
        selectedIcon = Icons.Rounded.History,
        unselectedIcon = Icons.Outlined.History,
        testTag = "nav_settings",
    )
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            WeakNetLabTheme {
                WeakNetAppRoot()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeakNetAppRoot(
    viewModel: WeakNetViewModel = viewModel(),
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val activeConfig by viewModel.activeConfig.collectAsStateWithLifecycle()
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val isCustomModified by viewModel.isCustomModified.collectAsStateWithLifecycle()
    val probeState by viewModel.probeState.collectAsStateWithLifecycle()
    val probeHistory by viewModel.probeHistory.collectAsStateWithLifecycle()
    val engineSettings by viewModel.engineSettings.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()

    LaunchedEffect(snackbarMessage) {
        snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeSnackbar()
        }
    }

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            startWeakNetVpnService(context)
        } else {
            viewModel.showMessage(context.getString(R.string.vpn_permission_denied))
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ ->
        val prepareIntent = VpnService.prepare(context)
        if (prepareIntent != null) {
            vpnPermissionLauncher.launch(prepareIntent)
        } else {
            startWeakNetVpnService(context)
        }
    }

    fun requestStartVpn() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        val prepareIntent = VpnService.prepare(context)
        if (prepareIntent != null) {
            vpnPermissionLauncher.launch(prepareIntent)
        } else {
            startWeakNetVpnService(context)
        }
    }

    fun toggleVpn() {
        if (telemetry.isRunning) {
            stopWeakNetVpnService(context)
        } else {
            requestStartVpn()
        }
    }

    val destinations = remember {
        listOf(
            WeakNetDestination.Console,
            WeakNetDestination.Profiles,
            WeakNetDestination.Probe,
            WeakNetDestination.Settings,
        )
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: WeakNetDestination.Console.route

    fun navigateTo(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                CenterAlignedTopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                    ),
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        windowInsets = WindowInsets.navigationBars,
                        containerColor = MaterialTheme.colorScheme.surface,
                    ) {
                        destinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            val label = stringResource(dest.labelRes)
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTo(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = label,
                                    )
                                },
                                label = { Text(label) },
                                modifier = Modifier.testTag(dest.testTag),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useRail) {
                    NavigationRail(
                        modifier = Modifier.fillMaxHeight(),
                        containerColor = MaterialTheme.colorScheme.surface,
                    ) {
                        destinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            val label = stringResource(dest.labelRes)
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTo(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = label,
                                    )
                                },
                                label = { Text(label) },
                                modifier = Modifier.testTag(dest.testTag),
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = WeakNetDestination.Console.route,
                    modifier = Modifier.weight(1f),
                ) {
                    composable(WeakNetDestination.Console.route) {
                        ConsoleScreen(
                            config = activeConfig,
                            telemetry = telemetry,
                            profiles = profiles,
                            isCustomModified = isCustomModified,
                            onToggleVpn = ::toggleVpn,
                            onSelectPreset = viewModel::selectPreset,
                            onUpdateCondition = viewModel::updateLiveCondition,
                            onResetParameters = viewModel::resetLiveParameters,
                            onSaveAsPreset = viewModel::saveCurrentAsPreset,
                        )
                    }
                    composable(WeakNetDestination.Profiles.route) {
                        ProfilesScreen(
                            profiles = profiles,
                            activeProfileId = activeConfig.profileId,
                            isVpnRunning = telemetry.isRunning,
                            onApplyProfile = { profile ->
                                viewModel.selectPreset(profile)
                                viewModel.showMessage("已应用场景「${profile.name}」")
                            },
                            onApplyAndStart = { profile ->
                                viewModel.selectPreset(profile)
                                if (!telemetry.isRunning) {
                                    requestStartVpn()
                                } else {
                                    viewModel.showMessage("已热切换至「${profile.name}」")
                                }
                            },
                            onSaveProfile = viewModel::createOrUpdateCustomProfile,
                            onDuplicateProfile = viewModel::duplicateProfileAsCustom,
                            onDeleteProfile = viewModel::deleteCustomProfile,
                        )
                    }
                    composable(WeakNetDestination.Probe.route) {
                        ProbeScreen(
                            probeState = probeState,
                            telemetry = telemetry,
                            onTargetChange = viewModel::updateProbeTarget,
                            onRunPing = viewModel::runPingProbe,
                            onRunHttp = viewModel::runHttpProbe,
                        )
                    }
                    composable(WeakNetDestination.Settings.route) {
                        SettingsHistoryScreen(
                            settings = engineSettings,
                            probeHistory = probeHistory,
                            installedApps = installedApps,
                            onUpdateMtu = viewModel::updateMtu,
                            onUpdateBlockIpv6 = viewModel::updateBlockIpv6,
                            onTogglePackageAllowed = viewModel::togglePackageAllowed,
                            onClearAllowedPackages = viewModel::clearAllowedPackages,
                            onResetSettings = viewModel::resetEngineSettings,
                            onClearHistory = viewModel::clearHistory,
                        )
                    }
                }
            }
        }
    }
}

private fun startWeakNetVpnService(context: Context) {
    val intent = Intent(context, WeakNetVpnService::class.java).apply {
        action = WeakNetVpnService.ACTION_START
    }
    ContextCompat.startForegroundService(context, intent)
}

private fun stopWeakNetVpnService(context: Context) {
    val intent = Intent(context, WeakNetVpnService::class.java).apply {
        action = WeakNetVpnService.ACTION_STOP
    }
    context.startService(intent)
}
