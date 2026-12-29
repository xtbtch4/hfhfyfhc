package com.example

import android.Manifest
import android.app.Activity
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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.MainViewModel
import com.example.ui.screens.ServersScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TunnelScreen
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.WarpAmber
import com.example.ui.theme.WarpAmberContainer
import com.example.ui.theme.WarpGateTheme
import com.example.ui.theme.WarpGold
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

sealed class WarpDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    data object Tunnel : WarpDestination(
        route = "tunnel",
        label = "Туннель",
        selectedIcon = Icons.Rounded.Shield,
        unselectedIcon = Icons.Outlined.Shield
    )

    data object Servers : WarpDestination(
        route = "servers",
        label = "Серверы",
        selectedIcon = Icons.Rounded.Public,
        unselectedIcon = Icons.Outlined.Public
    )

    data object Settings : WarpDestination(
        route = "settings",
        label = "Настройки",
        selectedIcon = Icons.Rounded.Tune,
        unselectedIcon = Icons.Outlined.Tune
    )

    companion object {
        val all = listOf(Tunnel, Servers, Settings)
    }
}

class MainActivity : ComponentActivity() {

    private val tileToggleTrigger = MutableStateFlow(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (intent?.action == ACTION_TOGGLE_FROM_TILE) {
            tileToggleTrigger.value += 1
        }
        setContent {
            WarpGateTheme(darkTheme = true) {
                val triggerCount by tileToggleTrigger.collectAsStateWithLifecycle()
                WarpGateApp(tileToggleTrigger = triggerCount)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == ACTION_TOGGLE_FROM_TILE) {
            tileToggleTrigger.value += 1
        }
    }

    companion object {
        const val ACTION_TOGGLE_FROM_TILE = "com.example.warpgate.ACTION_TOGGLE_FROM_TILE"
    }
}

@Composable
fun WarpGateApp(
    viewModel: MainViewModel = viewModel(),
    tileToggleTrigger: Int = 0
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val vpnBookState by viewModel.vpnBookState.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.onVpnConsentGranted()
        } else {
            viewModel.onVpnConsentDenied()
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        // Notification permission is optional; tunnel operates normally regardless
    }

    val triggerConnection: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        viewModel.onToggleConnection {
            val prepareIntent = VpnService.prepare(context)
            if (prepareIntent != null) {
                vpnPermissionLauncher.launch(prepareIntent)
            } else {
                viewModel.onVpnConsentGranted()
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(tileToggleTrigger) {
        if (tileToggleTrigger > 0) {
            val prepareIntent = VpnService.prepare(context)
            if (prepareIntent != null) {
                vpnPermissionLauncher.launch(prepareIntent)
            } else {
                triggerConnection()
            }
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    val navigateTo: (WarpDestination) -> Unit = { dest ->
        navController.navigate(dest.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = ObsidianBg,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useNavigationRail) {
                    NavigationBar(
                        containerColor = ObsidianSurface,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        WarpDestination.all.forEach { dest ->
                            val selected = currentDestination?.hierarchy?.any { it.route == dest.route } == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTo(dest) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = WarpGold,
                                    selectedTextColor = WarpGold,
                                    indicatorColor = WarpAmberContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier.testTag("nav_${dest.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavigationRail) {
                    NavigationRail(
                        containerColor = ObsidianSurface,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        WarpDestination.all.forEach { dest ->
                            val selected = currentDestination?.hierarchy?.any { it.route == dest.route } == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTo(dest) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = WarpGold,
                                    selectedTextColor = WarpGold,
                                    indicatorColor = WarpAmberContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier.testTag("nav_${dest.route}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    NavHost(
                        navController = navController,
                        startDestination = WarpDestination.Tunnel.route
                    ) {
                        composable(WarpDestination.Tunnel.route) {
                            TunnelScreen(
                                uiState = uiState,
                                onToggleConnection = triggerConnection,
                                onOpenServers = { navigateTo(WarpDestination.Servers) },
                                onSelectTunnelMode = viewModel::selectTunnelMode,
                                onRefreshTrace = viewModel::refreshTrace,
                                onOpenSettings = { navigateTo(WarpDestination.Settings) }
                            )
                        }

                        composable(WarpDestination.Servers.route) {
                            ServersScreen(
                                uiState = uiState,
                                vpnBookState = vpnBookState,
                                onSelectServer = { id ->
                                    viewModel.selectServer(id)
                                    navigateTo(WarpDestination.Tunnel)
                                },
                                onSelectAuto = {
                                    viewModel.selectAutoServer()
                                    navigateTo(WarpDestination.Tunnel)
                                },
                                onToggleFavorite = viewModel::toggleFavorite,
                                onSearchQueryChange = viewModel::setSearchQuery,
                                onRegionFilterChange = viewModel::setRegionFilter,
                                onScanAll = viewModel::scanAllServers,
                                onRefreshVpnBook = viewModel::refreshVpnBookCatalog,
                                onSelectVpnBookPort = viewModel::selectVpnBookPort,
                                onToggleAutoRefreshVpnBook = viewModel::toggleAutoRefreshVpnBook,
                                onImportVpnBookConf = viewModel::importVpnBookConf,
                                onAddCustomManual = viewModel::addCustomServerManual,
                                onImportCustomConf = { conf, country, city, flag, code ->
                                    viewModel.importCustomServerFromConf(conf, country, city, flag, code)
                                },
                                onDeleteCustomServer = viewModel::deleteCustomServer,
                                onShowMessage = { msg ->
                                    coroutineScope.launch {
                                        snackbarHostState.showSnackbar(msg)
                                    }
                                }
                            )
                        }

                        composable(WarpDestination.Settings.route) {
                            SettingsScreen(
                                uiState = uiState,
                                onSelectPort = viewModel::selectPort,
                                onSelectDnsMode = viewModel::selectDnsMode,
                                onUpdateCustomDnsIp = viewModel::updateCustomDnsIp,
                                onUpdateMtu = viewModel::updateMtu,
                                onToggleBypassLan = viewModel::toggleBypassLan,
                                onToggleDpiBypass = viewModel::toggleDpiBypass,
                                onReprovisionKeys = viewModel::reprovisionWarpKeys,
                                onApplyWarpPlusKey = viewModel::applyWarpPlusKey,
                                onRefreshTrace = viewModel::refreshTrace,
                                onBuildExportConfig = viewModel::buildConfigExportText,
                                onShowMessage = { msg ->
                                    coroutineScope.launch {
                                        snackbarHostState.showSnackbar(msg)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
