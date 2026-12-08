package com.example.alpr.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.alpr.featurehistory.ui.HistoryScreen
import com.example.alpr.featurescanner.photo.PhotoScreen
import com.example.alpr.featurescanner.ui.ScannerScreen
import com.example.alpr.featuresettings.ui.SettingsScreen

private enum class Destination(val route: String, val title: String) {
    Scanner("scanner", "Scanner"),
    Photo("photo", "Photo"),
    History("history", "History"),
    Settings("settings", "Settings")
}

@Composable
fun AppNavigation(onShareCsv: (String) -> Unit) {
    val nav = rememberNavController()
    val current by nav.currentBackStackEntryAsState()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            HorizontalDivider(color = Color(0xFF1E293B), thickness = 1.dp)
            NavigationBar(
                containerColor = Color(0xFF0F141C),
                tonalElevation = 0.dp
            ) {
                Destination.entries.forEach { dest ->
                    val isSelected = current?.destination?.route == dest.route
                    NavigationBarItem(
                        selected = isSelected,
                        onClick = {
                            nav.navigate(dest.route) {
                                popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = {
                            NavTabIcon(
                                destination = dest,
                                tint = if (isSelected) MaterialTheme.colorScheme.primary else Color(0xFF64748B)
                            )
                        },
                        label = {
                            Text(
                                text = dest.title,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = Color(0xFF064E3B).copy(alpha = 0.55f),
                            unselectedIconColor = Color(0xFF64748B),
                            unselectedTextColor = Color(0xFF64748B)
                        )
                    )
                }
            }
        }
    ) { padding ->
        NavHost(nav, startDestination = Destination.Scanner.route, modifier = Modifier.padding(padding)) {
            composable(Destination.Scanner.route) { ScannerScreen(viewModel = hiltViewModel()) }
            composable(Destination.Photo.route) { PhotoScreen(viewModel = hiltViewModel()) }
            composable(Destination.History.route) { HistoryScreen(viewModel = hiltViewModel(), onExportCsv = onShareCsv) }
            composable(Destination.Settings.route) { SettingsScreen(viewModel = hiltViewModel()) }
        }
    }
}

@Composable
private fun NavTabIcon(destination: Destination, tint: Color) {
    Canvas(modifier = Modifier.size(22.dp)) {
        val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
        val w = size.width
        val h = size.height
        when (destination) {
            Destination.Scanner -> {
                // Viewfinder corners + center plate bar
                val len = w * 0.28f
                // TL
                drawLine(tint, Offset(0f, len), Offset(0f, 0f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(0f, 0f), Offset(len, 0f), stroke.width, StrokeCap.Round)
                // TR
                drawLine(tint, Offset(w - len, 0f), Offset(w, 0f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w, 0f), Offset(w, len), stroke.width, StrokeCap.Round)
                // BR
                drawLine(tint, Offset(w, h - len), Offset(w, h), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w, h), Offset(w - len, h), stroke.width, StrokeCap.Round)
                // BL
                drawLine(tint, Offset(len, h), Offset(0f, h), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(0f, h), Offset(0f, h - len), stroke.width, StrokeCap.Round)
                // Center plate rect
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.2f, h * 0.36f),
                    size = Size(w * 0.6f, h * 0.28f),
                    cornerRadius = CornerRadius(2.dp.toPx()),
                    style = stroke
                )
            }
            Destination.Photo -> {
                // Frame with 4 corner keypoints
                val pad = w * 0.14f
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(pad, pad * 1.3f),
                    size = Size(w - 2 * pad, h - 2.6f * pad),
                    cornerRadius = CornerRadius(2.dp.toPx()),
                    style = stroke
                )
                val r = 2.3.dp.toPx()
                drawCircle(tint, r, Offset(pad, pad * 1.3f))
                drawCircle(tint, r, Offset(w - pad, pad * 1.3f))
                drawCircle(tint, r, Offset(w - pad, h - pad * 1.3f))
                drawCircle(tint, r, Offset(pad, h - pad * 1.3f))
            }
            Destination.History -> {
                // Clock / log icon
                drawCircle(tint, radius = w * 0.44f, center = Offset(w / 2f, h / 2f), style = stroke)
                drawLine(tint, Offset(w / 2f, h / 2f), Offset(w / 2f, h * 0.26f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w / 2f, h / 2f), Offset(w * 0.70f, h * 0.58f), stroke.width, StrokeCap.Round)
            }
            Destination.Settings -> {
                // Three horizontal tuning sliders
                val y1 = h * 0.22f
                val y2 = h * 0.50f
                val y3 = h * 0.78f
                drawLine(tint, Offset(w * 0.08f, y1), Offset(w * 0.92f, y1), stroke.width, StrokeCap.Round)
                drawCircle(tint, radius = 2.6.dp.toPx(), center = Offset(w * 0.32f, y1))
                drawLine(tint, Offset(w * 0.08f, y2), Offset(w * 0.92f, y2), stroke.width, StrokeCap.Round)
                drawCircle(tint, radius = 2.6.dp.toPx(), center = Offset(w * 0.68f, y2))
                drawLine(tint, Offset(w * 0.08f, y3), Offset(w * 0.92f, y3), stroke.width, StrokeCap.Round)
                drawCircle(tint, radius = 2.6.dp.toPx(), center = Offset(w * 0.42f, y3))
            }
        }
    }
}
