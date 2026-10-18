package com.example.alpr.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.*
import com.example.alpr.featurehistory.ui.HistoryScreen
import com.example.alpr.featurehistory.ui.HistoryViewModel
import com.example.alpr.featurescanner.ui.ScannerOverlayReticle
import com.example.alpr.featurescanner.ui.ScannerTelemetryHud
import com.example.alpr.featurescanner.ui.ScannerViewModel
import com.example.alpr.featuresettings.ui.SettingsScreen
import com.example.alpr.featuresettings.ui.SettingsViewModel

sealed class Screen(val route: String, val title: String, val iconLabel: String) {
    object Scanner : Screen("scanner", "Scanner", "📷")
    object History : Screen("history", "History", "📋")
    object Settings : Screen("settings", "Settings", "⚙️")
}

@Composable
fun AppNavigation(
    scannerViewModel: ScannerViewModel,
    historyViewModel: HistoryViewModel,
    settingsViewModel: SettingsViewModel,
    onShareCsv: (String) -> Unit
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    val screens = listOf(Screen.Scanner, Screen.History, Screen.Settings)

    Scaffold(
        bottomBar = {
            NavigationBar(
                containerColor = Color(0xFF141414),
                contentColor = Color.White
            ) {
                screens.forEach { screen ->
                    val isSelected = currentRoute == screen.route
                    NavigationBarItem(
                        selected = isSelected,
                        onClick = {
                            if (currentRoute != screen.route) {
                                navController.navigate(screen.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        },
                        icon = { Text(text = screen.iconLabel) },
                        label = { Text(text = screen.title) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Color(0xFF00E676),
                            selectedTextColor = Color(0xFF00E676),
                            unselectedIconColor = Color.Gray,
                            unselectedTextColor = Color.Gray,
                            indicatorColor = Color(0xFF263238)
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Screen.Scanner.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(Screen.Scanner.route) {
                // Viewfinder and overlay HUD
                ScannerTelemetryHud(
                    fps = 30,
                    latencyMs = 18L,
                    scannerState = com.example.alpr.featurescanner.thermal.ScannerState.IDLE_WATCH,
                    activeRegionCode = "FR"
                )
            }
            composable(Screen.History.route) {
                HistoryScreen(
                    viewModel = historyViewModel,
                    onExportCsv = onShareCsv
                )
            }
            composable(Screen.Settings.route) {
                SettingsScreen(
                    viewModel = settingsViewModel
                )
            }
        }
    }
}
