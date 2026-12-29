package com.dsh.modrepo

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.dsh.modrepo.ui.ApkExportInstallScreen
import com.dsh.modrepo.ui.AppFreezeScreen
import com.dsh.modrepo.ui.AppOpsScreen
import com.dsh.modrepo.ui.AuditLogScreen
import com.dsh.modrepo.ui.ComponentControlScreen
import com.dsh.modrepo.ui.DeviceSpoofScreen
import com.dsh.modrepo.ui.DexOptScreen
import com.dsh.modrepo.ui.DiagnosticsScreen
import com.dsh.modrepo.ui.HomeScreen
import com.dsh.modrepo.ui.LogcatScreen
import com.dsh.modrepo.ui.ModulesScreen
import com.dsh.modrepo.ui.OmnixViewModel
import com.dsh.modrepo.ui.PartitionsPayloadScreen
import com.dsh.modrepo.ui.RebootRescueScreen
import com.dsh.modrepo.ui.SafeCleanerScreen
import com.dsh.modrepo.ui.SettingsScreen
import com.dsh.modrepo.ui.SystemlessHostsScreen
import com.dsh.modrepo.ui.ToolboxScreen
import com.dsh.modrepo.ui.WifiPasswordsScreen
import com.dsh.omnix.core.designsystem.OmnixAdaptiveScaffold
import com.dsh.omnix.core.designsystem.OmnixNavDestination
import com.dsh.omnix.core.designsystem.OmnixTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val initialRoute = intent?.getStringExtra("open_route")
        setContent {
            OmnixRootApp(initialDeepLink = initialRoute)
        }
    }
}

@Composable
private fun OmnixRootApp(initialDeepLink: String?) {
    val vm: OmnixViewModel = viewModel()
    val appearance by vm.appearance.collectAsState()
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        vm.snackbar.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(initialDeepLink) {
        if (!initialDeepLink.isNullOrBlank()) {
            navController.navigate(initialDeepLink)
        }
    }

    val destinations = remember {
        listOf(
            OmnixNavDestination("home", "概览", Icons.Outlined.Home, Icons.Filled.Home),
            OmnixNavDestination("modules", "模块", Icons.Outlined.Extension, Icons.Filled.Extension),
            OmnixNavDestination("toolbox", "工具", Icons.Outlined.Build, Icons.Filled.Build),
            OmnixNavDestination("settings", "设置", Icons.Outlined.Settings, Icons.Filled.Settings)
        )
    }
    val topRoutes = remember { destinations.map { it.route }.toSet() }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: "home"

    OmnixTheme(config = appearance) {
        OmnixAdaptiveScaffold(
            destinations = destinations,
            currentRoute = currentRoute,
            onSelectRoute = { route ->
                if (route != currentRoute) {
                    navController.navigate(route) {
                        popUpTo("home") { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                }
            },
            snackbarHostState = snackbarHostState,
            showNavigation = currentRoute in topRoutes
        ) { contentPadding ->
            NavHost(navController = navController, startDestination = "home") {
                composable("home") {
                    HomeScreen(vm = vm, contentPadding = contentPadding, onNavigate = { navController.navigate(it) })
                }
                composable("modules") {
                    ModulesScreen(vm = vm, contentPadding = contentPadding)
                }
                composable("toolbox") {
                    ToolboxScreen(contentPadding = contentPadding, onNavigate = { navController.navigate(it) })
                }
                composable("settings") {
                    SettingsScreen(vm = vm, contentPadding = contentPadding, onNavigate = { navController.navigate(it) })
                }

                // Essential Catalog
                composable("tool/catalog") { com.dsh.modrepo.ui.EssentialCatalogScreen(vm) { navController.popBackStack() } }

                // 3 Full-strength Yellow-zone Tools
                composable("tool/hosts") { SystemlessHostsScreen(vm) { navController.popBackStack() } }
                composable("tool/components") { ComponentControlScreen(vm) { navController.popBackStack() } }
                composable("tool/spoof") { DeviceSpoofScreen(vm) { navController.popBackStack() } }

                // Core System & App Tools
                composable("tool/freeze") { AppFreezeScreen(vm) { navController.popBackStack() } }
                composable("tool/apk") { ApkExportInstallScreen(vm) { navController.popBackStack() } }
                composable("tool/appops") { AppOpsScreen(vm) { navController.popBackStack() } }
                composable("tool/partitions") { PartitionsPayloadScreen(vm) { navController.popBackStack() } }
                composable("tool/reboot") { RebootRescueScreen(vm) { navController.popBackStack() } }
                composable("tool/bootscripts") { com.dsh.modrepo.ui.BootScriptsScreen(vm) { navController.popBackStack() } }
                composable("tool/dexopt") { DexOptScreen(vm) { navController.popBackStack() } }
                composable("tool/diagnostics") { DiagnosticsScreen(vm) { navController.popBackStack() } }
                composable("tool/logcat") { LogcatScreen(vm) { navController.popBackStack() } }
                composable("tool/wifi") { WifiPasswordsScreen(vm) { navController.popBackStack() } }
                composable("tool/cleaner") { SafeCleanerScreen(vm) { navController.popBackStack() } }
                composable("tool/audit") { AuditLogScreen(vm) { navController.popBackStack() } }
            }
        }
    }
}
