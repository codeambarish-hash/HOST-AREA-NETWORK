package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.DataUsage
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PinDrop
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Troubleshoot
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PinDrop
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Troubleshoot
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.local.CaptureMode
import com.example.data.local.SignalPlace
import com.example.data.local.ThemeMode
import com.example.ui.components.FeedbackType
import com.example.ui.components.HanGlobalFeedbackHost
import com.example.ui.components.HomeScreenWidgetsSheet
import com.example.ui.components.PlaceDetailBottomSheet
import com.example.ui.components.SaveCurrentMeasurementBottomSheet
import com.example.ui.components.SaveOrEditPlaceBottomSheet
import com.example.ui.components.WifiClassificationBottomSheet
import com.example.ui.components.WifiClassificationTarget
import com.example.ui.screens.DataUsageScreen
import com.example.ui.screens.DiagnosticsScreen
import com.example.ui.screens.FloorPlanHeatmapScreen
import com.example.ui.screens.HealthAssistantScreen
import com.example.ui.screens.IntelligenceScreen
import com.example.ui.screens.LocationIntelligenceScreen
import com.example.ui.screens.MobileSignalScreen
import com.example.ui.screens.OptimizationScreen
import com.example.ui.screens.OptimizeNetworkConfirmationDialog
import com.example.ui.screens.OverviewScreen
import com.example.ui.screens.ProductionReadinessScreen
import com.example.ui.screens.SavedWifiNetworksScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SignalPlacesScreen
import com.example.ui.screens.SmartAlertsScreen
import com.example.ui.screens.TestHistoryScreen
import com.example.ui.screens.WifiAnalyzerScreen
import com.example.ui.screens.WifiSecurityScreen
import com.example.ui.theme.HanTheme
import com.example.ui.theme.HanThemeExtras
import com.example.ui.viewmodel.HanViewModel
import com.example.widget.HanWidgetIntents
import kotlinx.coroutines.flow.MutableStateFlow

object HanRoutes {
    const val DASHBOARD = "dashboard"
    const val PLACES = "places"
    const val HISTORY = "history"
    const val DIAGNOSTICS = "diagnostics"
    const val SETTINGS = "settings"
    const val WIFI = "wifi"
    const val MOBILE = "mobile"
    const val INTELLIGENCE = "intelligence"
    const val FLOOR_PLAN = "floor_plan"
    const val LOCATION_INTELLIGENCE = "location_intelligence"
    const val OPTIMIZATION = "optimization"
    const val SMART_ALERTS = "smart_alerts"
    const val DATA_USAGE = "data_usage"
    const val HEALTH_ASSISTANT = "health_assistant"
    const val PRODUCTION_READINESS = "production_readiness"
    const val WIFI_SECURITY = "wifi_security"
    const val SAVED_WIFI_NETWORKS = "saved_wifi_networks"
}

private data class NavTab(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

// Spec Section 4: Primary bottom navigation bar tabs: Dashboard, Places, History, Diagnostics, Settings
private val PRIMARY_TABS = listOf(
    NavTab(HanRoutes.DASHBOARD, R.string.nav_overview, Icons.Filled.Dashboard, Icons.Outlined.Dashboard, "nav_dashboard"),
    NavTab(HanRoutes.PLACES, R.string.nav_places, Icons.Filled.PinDrop, Icons.Outlined.PinDrop, "nav_places"),
    NavTab(HanRoutes.HISTORY, R.string.nav_history, Icons.Filled.History, Icons.Outlined.History, "nav_history"),
    NavTab(HanRoutes.DIAGNOSTICS, R.string.nav_diagnostics, Icons.Filled.Troubleshoot, Icons.Outlined.Troubleshoot, "nav_diagnostics"),
    NavTab(HanRoutes.SETTINGS, R.string.nav_settings, Icons.Filled.Settings, Icons.Outlined.Settings, "nav_settings")
)

class MainActivity : ComponentActivity() {

    private val pendingDeepLink = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingDeepLink.value = intent?.getStringExtra(HanWidgetIntents.EXTRA_NAV_DESTINATION)
        enableEdgeToEdge()
        setContent {
            val viewModel: HanViewModel = viewModel()
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val deepLink by pendingDeepLink.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val isDark = when (settings.themeMode) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            LaunchedEffect(isDark) {
                enableEdgeToEdge(
                    statusBarStyle = if (isDark) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (isDark) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                    }
                )
            }

            HanTheme(darkTheme = isDark) {
                HanAppShell(
                    viewModel = viewModel,
                    isDark = isDark,
                    deepLinkDestination = deepLink,
                    onConsumeDeepLink = { pendingDeepLink.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(HanWidgetIntents.EXTRA_NAV_DESTINATION)?.let { dest ->
            pendingDeepLink.value = dest
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HanAppShell(
    viewModel: HanViewModel,
    isDark: Boolean,
    deepLinkDestination: String? = null,
    onConsumeDeepLink: () -> Unit = {}
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: HanRoutes.DASHBOARD

    LaunchedEffect(deepLinkDestination) {
        when (deepLinkDestination) {
            HanWidgetIntents.DEST_DASHBOARD -> {
                navController.navigate(HanRoutes.DASHBOARD) {
                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
                onConsumeDeepLink()
            }
            HanWidgetIntents.DEST_WIFI -> {
                navController.navigate(HanRoutes.WIFI) { launchSingleTop = true }
                onConsumeDeepLink()
            }
            HanWidgetIntents.DEST_HISTORY -> {
                navController.navigate(HanRoutes.HISTORY) {
                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
                onConsumeDeepLink()
            }
            HanWidgetIntents.DEST_ALERTS -> {
                navController.navigate(HanRoutes.SMART_ALERTS) { launchSingleTop = true }
                onConsumeDeepLink()
            }
            HanWidgetIntents.DEST_WIFI_SECURITY -> {
                navController.navigate(HanRoutes.WIFI_SECURITY) { launchSingleTop = true }
                onConsumeDeepLink()
            }
            null -> Unit
            else -> onConsumeDeepLink()
        }
    }

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val snapshot by viewModel.snapshot.collectAsStateWithLifecycle()
    val monitoringState by viewModel.monitoringState.collectAsStateWithLifecycle()
    val phase1State by viewModel.phase1State.collectAsStateWithLifecycle()
    val liveSnapshot by viewModel.liveSnapshot.collectAsStateWithLifecycle()
    val recentLivePoints by viewModel.recentLivePoints.collectAsStateWithLifecycle()
    val signalHistory10Min by viewModel.signalHistoryLast10Minutes.collectAsStateWithLifecycle()
    val speedTestState by viewModel.speedTestState.collectAsStateWithLifecycle()

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.onAppVisibilityChanged(true)
                Lifecycle.Event.ON_RESUME -> viewModel.refreshAllPermissions()
                Lifecycle.Event.ON_STOP -> viewModel.onAppVisibilityChanged(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }
    val allPlaces by viewModel.allPlaces.collectAsStateWithLifecycle()
    val placeAggregates by viewModel.placeAggregates.collectAsStateWithLifecycle()
    val filteredPlaceAggregates by viewModel.filteredPlaceAggregates.collectAsStateWithLifecycle()
    val comparisonReport by viewModel.comparisonReport.collectAsStateWithLifecycle()
    val placeSearchQuery by viewModel.placeSearchQuery.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle()
    val selectedRatingFilter by viewModel.selectedRatingFilter.collectAsStateWithLifecycle()
    val selectedCompareIds by viewModel.selectedCompareIds.collectAsStateWithLifecycle()
    val compareTransportFilter by viewModel.compareTransportFilter.collectAsStateWithLifecycle()
    val compareDateRange by viewModel.compareDateRange.collectAsStateWithLifecycle()
    val allMeasurements by viewModel.allMeasurements.collectAsStateWithLifecycle()
    val roomDiagnostics by viewModel.roomDiagnostics.collectAsStateWithLifecycle()
    val roomSpeedTests by viewModel.roomSpeedTests.collectAsStateWithLifecycle()
    val roomNetworkEvents by viewModel.roomNetworkEvents.collectAsStateWithLifecycle()
    val recentSignalMeasurements by viewModel.recentSignalMeasurements.collectAsStateWithLifecycle()
    val wifiScanState by viewModel.wifiScanState.collectAsStateWithLifecycle()
    val filteredRoomDiagnostics by viewModel.filteredRoomDiagnostics.collectAsStateWithLifecycle()
    val filteredRoomSpeedTests by viewModel.filteredRoomSpeedTests.collectAsStateWithLifecycle()
    val filteredRoomEvents by viewModel.filteredRoomEvents.collectAsStateWithLifecycle()
    val historySearchQuery by viewModel.historySearchQuery.collectAsStateWithLifecycle()
    val historyDateRange by viewModel.historyDateRange.collectAsStateWithLifecycle()
    val customDateStartMillis by viewModel.customDateStartMillis.collectAsStateWithLifecycle()
    val customDateEndMillis by viewModel.customDateEndMillis.collectAsStateWithLifecycle()
    val historyCategoryFilter by viewModel.historyCategoryFilter.collectAsStateWithLifecycle()
    val phase3State by viewModel.phase3State.collectAsStateWithLifecycle()
    val diagnosticSessions by viewModel.diagnosticSessions.collectAsStateWithLifecycle()
    val expandedDiagSessionId by viewModel.expandedDiagnosticSessionId.collectAsStateWithLifecycle()
    val expandedDnsRecords by viewModel.expandedDnsRecords.collectAsStateWithLifecycle()
    val expandedLatencyRecords by viewModel.expandedLatencyRecords.collectAsStateWithLifecycle()
    val intelligenceState by viewModel.intelligenceState.collectAsStateWithLifecycle()
    val phase5State by viewModel.phase5State.collectAsStateWithLifecycle()
    val phase6State by viewModel.phase6State.collectAsStateWithLifecycle()
    val phase7State by viewModel.phase7State.collectAsStateWithLifecycle()
    val phase8State by viewModel.phase8State.collectAsStateWithLifecycle()
    val phase9State by viewModel.phase9State.collectAsStateWithLifecycle()
    val phase10State by viewModel.phase10State.collectAsStateWithLifecycle()
    val overlayState by viewModel.overlayState.collectAsStateWithLifecycle()
    val wifiSecurityState by viewModel.wifiSecurityState.collectAsStateWithLifecycle()
    val recoveryWarning by viewModel.recoveryWarning.collectAsStateWithLifecycle()
    val feedbackMessage by viewModel.feedbackMessage.collectAsStateWithLifecycle()

    var showSaveSheet by remember { mutableStateOf(false) }
    var showSaveCurrentMeasurementSheet by remember { mutableStateOf(false) }
    var showOptimizeConfirmDialog by remember { mutableStateOf(false) }
    var showWidgetsSheet by remember { mutableStateOf(false) }
    var showClassifyCurrentWifiSheet by remember { mutableStateOf(false) }
    var editingPlace by remember { mutableStateOf<SignalPlace?>(null) }
    var inspectedPlaceId by remember { mutableStateOf<String?>(null) }

    val inspectedAggregates = remember(inspectedPlaceId, placeAggregates) {
        inspectedPlaceId?.let { id -> placeAggregates.firstOrNull { it.place.id == id } }
    }

    val isSecondaryRoute = currentRoute in setOf(
        HanRoutes.WIFI,
        HanRoutes.MOBILE,
        HanRoutes.INTELLIGENCE,
        HanRoutes.FLOOR_PLAN,
        HanRoutes.LOCATION_INTELLIGENCE,
        HanRoutes.OPTIMIZATION,
        HanRoutes.SMART_ALERTS,
        HanRoutes.DATA_USAGE,
        HanRoutes.HEALTH_ASSISTANT,
        HanRoutes.PRODUCTION_READINESS,
        HanRoutes.WIFI_SECURITY,
        HanRoutes.SAVED_WIFI_NETWORKS
    )

    fun navigateTopLevel(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun navigateSecondary(route: String) {
        navController.navigate(route) {
            launchSingleTop = true
        }
    }

    val totalRoomCount = roomDiagnostics.size + roomSpeedTests.size + roomNetworkEvents.size

    val topBarTitle = when (currentRoute) {
        HanRoutes.DASHBOARD -> stringResource(R.string.app_name)
        HanRoutes.PLACES -> "My Signal Places"
        HanRoutes.HISTORY -> stringResource(R.string.nav_history)
        HanRoutes.DIAGNOSTICS -> stringResource(R.string.nav_diagnostics)
        HanRoutes.SETTINGS -> stringResource(R.string.nav_settings)
        HanRoutes.WIFI -> "Wi-Fi Analyzer"
        HanRoutes.MOBILE -> "Mobile Signal"
        HanRoutes.INTELLIGENCE -> "Network Intelligence"
        HanRoutes.FLOOR_PLAN -> "Floor Plan Heatmap"
        HanRoutes.LOCATION_INTELLIGENCE -> "Location Intelligence"
        HanRoutes.OPTIMIZATION -> "Network Optimization"
        HanRoutes.SMART_ALERTS -> "Smart Alerts & Widgets"
        HanRoutes.DATA_USAGE -> "Data Usage Analytics"
        HanRoutes.HEALTH_ASSISTANT -> "Health Assistant"
        HanRoutes.PRODUCTION_READINESS -> "Production Readiness"
        HanRoutes.WIFI_SECURITY -> "Wi-Fi Security"
        HanRoutes.SAVED_WIFI_NETWORKS -> "Saved Wi-Fi Networks"
        else -> stringResource(R.string.app_name)
    }

    val topBarSubtitle = when (currentRoute) {
        HanRoutes.DASHBOARD -> "${snapshot.activeTransport} • ${monitoringState.label}"
        HanRoutes.PLACES -> "${allPlaces.size} saved locally"
        HanRoutes.HISTORY -> "$totalRoomCount offline Room record(s)"
        else -> snapshot.primaryNetworkName
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Row(modifier = Modifier.fillMaxSize()) {
            if (useRail) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxHeight()
                ) {
                    Spacer(modifier = Modifier.size(12.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Hub,
                                contentDescription = stringResource(R.string.cd_han_logo),
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.size(14.dp))
                    PRIMARY_TABS.forEach { tab ->
                        val selected = currentRoute == tab.route
                        NavigationRailItem(
                            selected = selected,
                            onClick = { navigateTopLevel(tab.route) },
                            icon = {
                                Icon(
                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                    contentDescription = stringResource(tab.labelRes)
                                )
                            },
                            label = { Text(stringResource(tab.labelRes)) },
                            modifier = Modifier.testTag(tab.testTag)
                        )
                    }
                    NavigationRailItem(
                        selected = currentRoute == HanRoutes.WIFI,
                        onClick = { navigateSecondary(HanRoutes.WIFI) },
                        icon = { Icon(Icons.Filled.Wifi, contentDescription = "Wi-Fi") },
                        label = { Text("Wi-Fi") }
                    )
                    NavigationRailItem(
                        selected = currentRoute == HanRoutes.MOBILE,
                        onClick = { navigateSecondary(HanRoutes.MOBILE) },
                        icon = { Icon(Icons.Filled.SignalCellularAlt, contentDescription = "Mobile") },
                        label = { Text("Mobile") }
                    )
                    NavigationRailItem(
                        selected = currentRoute == HanRoutes.INTELLIGENCE,
                        onClick = { navigateSecondary(HanRoutes.INTELLIGENCE) },
                        icon = { Icon(Icons.Filled.Insights, contentDescription = "Insights") },
                        label = { Text("Insights") }
                    )
                    NavigationRailItem(
                        selected = currentRoute == HanRoutes.FLOOR_PLAN,
                        onClick = { navigateSecondary(HanRoutes.FLOOR_PLAN) },
                        icon = { Icon(Icons.Filled.Layers, contentDescription = "Floor Plan") },
                        label = { Text("Floor Plan") }
                    )
                    NavigationRailItem(
                        selected = currentRoute == HanRoutes.OPTIMIZATION,
                        onClick = { navigateSecondary(HanRoutes.OPTIMIZATION) },
                        icon = { Icon(Icons.Filled.Build, contentDescription = "Optimize") },
                        label = { Text("Optimize") }
                    )
                    NavigationRailItem(
                        selected = currentRoute == HanRoutes.SMART_ALERTS,
                        onClick = { navigateSecondary(HanRoutes.SMART_ALERTS) },
                        icon = { Icon(Icons.Filled.Notifications, contentDescription = "Alerts") },
                        label = { Text("Alerts") }
                    )
                    NavigationRailItem(
                        selected = currentRoute == HanRoutes.DATA_USAGE,
                        onClick = { navigateSecondary(HanRoutes.DATA_USAGE) },
                        icon = { Icon(Icons.Filled.DataUsage, contentDescription = "Usage") },
                        label = { Text("Usage") }
                    )
                    NavigationRailItem(
                        selected = currentRoute == HanRoutes.HEALTH_ASSISTANT,
                        onClick = { navigateSecondary(HanRoutes.HEALTH_ASSISTANT) },
                        icon = { Icon(Icons.Filled.HealthAndSafety, contentDescription = "Health") },
                        label = { Text("Health") }
                    )
                    NavigationRailItem(
                        selected = currentRoute == HanRoutes.PRODUCTION_READINESS,
                        onClick = { navigateSecondary(HanRoutes.PRODUCTION_READINESS) },
                        icon = { Icon(Icons.Filled.VerifiedUser, contentDescription = "Audit") },
                        label = { Text("Audit") }
                    )
                }
                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            Scaffold(
                modifier = Modifier.weight(1f),
                containerColor = MaterialTheme.colorScheme.surface,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                snackbarHost = {
                    HanGlobalFeedbackHost(
                        feedback = feedbackMessage,
                        onDismiss = { viewModel.dismissFeedback(it) }
                    )
                },
                topBar = {
                    Column {
                        TopAppBar(
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                titleContentColor = MaterialTheme.colorScheme.onSurface
                            ),
                            navigationIcon = {
                                if (isSecondaryRoute) {
                                    IconButton(
                                        onClick = { navController.popBackStack() },
                                        modifier = Modifier.testTag("top_bar_back_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                            contentDescription = stringResource(R.string.cd_navigate_back)
                                        )
                                    }
                                } else {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (isDark) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier
                                            .padding(start = 12.dp, end = 4.dp)
                                            .size(36.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Filled.Hub,
                                                contentDescription = stringResource(R.string.cd_han_logo),
                                                tint = if (isDark) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onPrimary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            },
                            title = {
                                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    Text(
                                        text = topBarTitle,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = topBarSubtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (currentRoute == HanRoutes.DASHBOARD && snapshot.isValidated) {
                                            HanThemeExtras.semanticColors.success
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                            },
                            actions = {
                                if (currentRoute == HanRoutes.PLACES) {
                                    Button(
                                        onClick = {
                                            editingPlace = null
                                            showSaveSheet = true
                                        },
                                        shape = CircleShape,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.secondary,
                                            contentColor = MaterialTheme.colorScheme.onSecondary
                                        ),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .padding(end = 4.dp)
                                            .testTag("places_top_save_button")
                                    ) {
                                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Save", style = MaterialTheme.typography.labelMedium)
                                    }
                                } else {
                                    IconButton(
                                        onClick = { viewModel.refreshTelemetryNow(force = true) },
                                        modifier = Modifier.testTag("top_bar_refresh_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Refresh,
                                            contentDescription = stringResource(R.string.cd_refresh_telemetry),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { navigateSecondary(HanRoutes.DATA_USAGE) },
                                    modifier = Modifier.testTag("top_bar_data_usage_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.DataUsage,
                                        contentDescription = "Data Usage",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = { navigateSecondary(HanRoutes.SMART_ALERTS) },
                                    modifier = Modifier.testTag("top_bar_alerts_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Notifications,
                                        contentDescription = "Smart Alerts",
                                        tint = if (phase7State.activeAlerts.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = { viewModel.toggleQuickTheme(isDark) },
                                    modifier = Modifier.testTag("top_bar_theme_toggle")
                                ) {
                                    Icon(
                                        imageVector = if (isDark) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                                        contentDescription = stringResource(R.string.cd_toggle_theme),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                },
                bottomBar = {
                    if (!useRail) {
                        Column {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                tonalElevation = 0.dp
                            ) {
                                PRIMARY_TABS.forEach { tab ->
                                    val selected = currentRoute == tab.route
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { navigateTopLevel(tab.route) },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = stringResource(tab.labelRes)
                                            )
                                        },
                                        label = {
                                            Text(
                                                text = stringResource(tab.labelRes),
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1
                                            )
                                        },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.secondary,
                                            selectedTextColor = MaterialTheme.colorScheme.secondary,
                                            indicatorColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        ),
                                        modifier = Modifier.testTag(tab.testTag)
                                    )
                                }
                            }
                        }
                    }
                }
            ) { innerPadding ->
                NavHost(
                    navController = navController,
                    startDestination = HanRoutes.DASHBOARD,
                    enterTransition = { fadeIn(animationSpec = tween(140)) },
                    exitTransition = { fadeOut(animationSpec = tween(110)) },
                    popEnterTransition = { fadeIn(animationSpec = tween(140)) },
                    popExitTransition = { fadeOut(animationSpec = tween(110)) },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    composable(HanRoutes.DASHBOARD) {
                        val topPlace = placeAggregates.maxByOrNull { it.bestDownloadMbps ?: Double.NEGATIVE_INFINITY }
                            ?.takeIf { it.bestDownloadMbps != null }
                            ?: placeAggregates.maxByOrNull { it.bestWifiRssiDbm ?: Int.MIN_VALUE }
                                ?.takeIf { it.bestWifiRssiDbm != null }

                        OverviewScreen(
                            snapshot = snapshot,
                            liveSnapshot = liveSnapshot,
                            monitoringState = monitoringState,
                            monitoringConfig = settings.monitoringConfig,
                            recentLivePoints = recentLivePoints,
                            signalHistory10Min = signalHistory10Min,
                            speedTestState = speedTestState,
                            recentHistory = allMeasurements,
                            bestPlace = topPlace,
                            speedUnit = settings.speedUnit,
                            showOnboarding = !settings.onboardingDismissed,
                            recoveryWarning = recoveryWarning,
                            onDismissOnboarding = { viewModel.dismissOnboarding() },
                            onDismissRecoveryWarning = { viewModel.dismissRecoveryWarning() },
                            onStartSpeedTest = { viewModel.startSpeedTest() },
                            onCancelSpeedTest = { viewModel.cancelSpeedTest() },
                            onOpenOptimize = { showOptimizeConfirmDialog = true },
                            onStartMonitoring = { viewModel.startLiveMonitoring() },
                            onPauseMonitoring = { viewModel.pauseLiveMonitoring() },
                            onResumeMonitoring = { viewModel.resumeLiveMonitoring() },
                            onStopMonitoring = { viewModel.stopLiveMonitoring() },
                            onRefreshPassiveNow = { viewModel.refreshTelemetryNow(force = true) },
                            onOpenSaveCurrentMeasurement = { showSaveCurrentMeasurementSheet = true },
                            onOpenSaveSheet = {
                                editingPlace = null
                                showSaveSheet = true
                            },
                            onOpenMonitoringSettings = { navigateTopLevel(HanRoutes.SETTINGS) },
                            onOpenDiagnostics = { navigateTopLevel(HanRoutes.DIAGNOSTICS) },
                            onOpenPlaces = { navigateTopLevel(HanRoutes.PLACES) },
                            onOpenHistory = { navigateTopLevel(HanRoutes.HISTORY) },
                            onOpenWifi = { navigateSecondary(HanRoutes.WIFI) },
                            onOpenMobile = { navigateSecondary(HanRoutes.MOBILE) },
                            onOpenIntelligence = { navigateSecondary(HanRoutes.INTELLIGENCE) },
                            onOpenWidgets = { showWidgetsSheet = true },
                            phase1State = phase1State,
                            recentNetworkEvents = roomNetworkEvents,
                            backgroundMonitoringEnabled = settings.backgroundMonitoringEnabled,
                            backgroundIntervalSec = settings.backgroundTrafficIntervalSec,
                            onToggleBackgroundMonitoring = { viewModel.setBackgroundMonitoringEnabled(it) },
                            onNotificationPermissionDenied = {
                                viewModel.showFeedback("Permission required", FeedbackType.WARNING)
                            },
                            overlayState = overlayState,
                            onToggleFloatingOverlay = { viewModel.setFloatingOverlayEnabled(it) },
                            onOpenOverlaySettings = { viewModel.openOverlayPermissionSettings() },
                            onMarkOverlayPending = { viewModel.markOverlayEnablePending() },
                            onOverlaySettingsReturned = { viewModel.onOverlaySettingsReturned() },
                            wifiSecurityAssessment = wifiSecurityState.assessment,
                            onOpenWifiSecurity = { navigateSecondary(HanRoutes.WIFI_SECURITY) },
                            onClassifyCurrentWifi = { showClassifyCurrentWifiSheet = true },
                            onOpenSavedWifiNetworks = { navigateSecondary(HanRoutes.SAVED_WIFI_NETWORKS) }
                        )
                    }
                    composable(HanRoutes.PLACES) {
                        SignalPlacesScreen(
                            places = filteredPlaceAggregates,
                            allPlaces = placeAggregates,
                            comparisonReport = comparisonReport,
                            searchQuery = placeSearchQuery,
                            selectedCategory = selectedCategory,
                            selectedRatingFilter = selectedRatingFilter,
                            selectedCompareIds = selectedCompareIds,
                            compareTransportFilter = compareTransportFilter,
                            compareDateRange = compareDateRange,
                            speedUnit = settings.speedUnit,
                            onSearchChange = { viewModel.updatePlaceSearch(it) },
                            onSelectCategory = { viewModel.selectCategory(it) },
                            onSelectRatingFilter = { viewModel.selectRatingFilter(it) },
                            onToggleCompareId = { viewModel.toggleCompareSelection(it) },
                            onSelectCompareTransport = { viewModel.selectCompareTransport(it) },
                            onSelectCompareDateRange = { viewModel.selectCompareDateRange(it) },
                            onOpenSaveSheet = {
                                editingPlace = null
                                showSaveSheet = true
                            },
                            onInspectPlace = { inspectedPlaceId = it.place.id },
                            onEditPlace = { place ->
                                editingPlace = place
                                showSaveSheet = true
                            },
                            onUpdatePlaceRating = { place, rating ->
                                viewModel.updatePlaceRating(place, rating)
                            },
                            onDeletePlace = { place, deleteMeas -> viewModel.deletePlace(place, deleteMeas) },
                            onRetestPlace = { place, mode -> viewModel.retestPlace(place, mode) },
                            onOpenFloorPlan = { navigateSecondary(HanRoutes.FLOOR_PLAN) },
                            onOpenLocationIntelligence = { navigateSecondary(HanRoutes.LOCATION_INTELLIGENCE) }
                        )
                    }
                    composable(HanRoutes.HISTORY) {
                        TestHistoryScreen(
                            diagnostics = filteredRoomDiagnostics,
                            speedTests = filteredRoomSpeedTests,
                            events = filteredRoomEvents,
                            totalRecordsCount = totalRoomCount,
                            searchQuery = historySearchQuery,
                            dateRange = historyDateRange,
                            customStartMillis = customDateStartMillis,
                            customEndMillis = customDateEndMillis,
                            categoryFilter = historyCategoryFilter,
                            speedUnit = settings.speedUnit,
                            confirmBeforeDelete = settings.confirmBeforeDelete,
                            onSearchChange = { viewModel.updateHistorySearch(it) },
                            onSelectDateRange = { viewModel.selectHistoryDateRange(it) },
                            onSetCustomDateRange = { s, e -> viewModel.setCustomHistoryDateRange(s, e) },
                            onSelectCategory = { viewModel.selectHistoryCategory(it) },
                            onDeleteDiagnostic = { viewModel.deleteRoomDiagnostic(it) },
                            onDeleteSpeedTest = { viewModel.deleteRoomSpeedTest(it) },
                            onDeleteEvent = { viewModel.deleteRoomNetworkEvent(it) },
                            onClearAll = { viewModel.deleteAllRoomHistory() },
                            onBuildJsonExport = { viewModel.buildRoomJsonExport() },
                            onBuildCsvExport = { viewModel.buildRoomCsvExport() },
                            onShowFeedback = { msg, type -> viewModel.showFeedback(msg, type) }
                        )
                    }
                    composable(HanRoutes.DIAGNOSTICS) {
                        DiagnosticsScreen(
                            snapshot = snapshot,
                            phase3State = phase3State,
                            diagnosticSessions = diagnosticSessions,
                            expandedSessionId = expandedDiagSessionId,
                            expandedDnsRecords = expandedDnsRecords,
                            expandedLatencyRecords = expandedLatencyRecords,
                            onConfigChange = { viewModel.updatePhase3Config(it) },
                            onRunFullDiagnostics = { viewModel.runFullPhase3Diagnostics() },
                            onCancelDiagnostics = { viewModel.cancelPhase3Diagnostics() },
                            onRunDnsTest = { viewModel.runPhase3DnsTest() },
                            onCompareDnsResolvers = { viewModel.comparePhase3DnsResolvers() },
                            onRunLatencyTest = { viewModel.runPhase3LatencyTest() },
                            onRunGatewayTest = { viewModel.runPhase3GatewayTest() },
                            onRunHttpsTest = { viewModel.runPhase3HttpsTest() },
                            onToggleExpandSession = { viewModel.toggleExpandDiagnosticSession(it) },
                            onDeleteSession = { viewModel.deleteDiagnosticSession(it) },
                            onClearDiagnosticHistory = { viewModel.clearDiagnosticHistory() },
                            onOpenIntelligence = { navigateSecondary(HanRoutes.INTELLIGENCE) },
                            onOpenOptimization = { navigateSecondary(HanRoutes.OPTIMIZATION) },
                            onOpenHealthAssistant = { navigateSecondary(HanRoutes.HEALTH_ASSISTANT) }
                        )
                    }
                    composable(HanRoutes.SETTINGS) {
                        SettingsScreen(
                            settings = settings,
                            placesCount = allPlaces.size,
                            measurementsCount = allMeasurements.size,
                            onThemeModeChange = { viewModel.setThemeMode(it) },
                            onUpdateMonitoringConfig = { viewModel.updateMonitoringConfig(it) },
                            onAcceptDataUseAndEnableActive = { viewModel.acceptDataUseNoticeAndEnableActiveMonitoring() },
                            onSpeedUnitChange = { viewModel.setSpeedUnit(it) },
                            onShowUnavailableChange = { viewModel.setShowUnavailableMetrics(it) },
                            onConfirmBeforeDeleteChange = { viewModel.setConfirmBeforeDelete(it) },
                            onAllowOptionalGpsChange = { viewModel.setAllowOptionalGpsCapture(it) },
                            onDefaultPingHostSave = { viewModel.setDefaultPingHost(it) },
                            onBuildJsonExport = { viewModel.buildJsonExport() },
                            onBuildCsvExport = { viewModel.buildCsvExport() },
                            onImportJson = { raw, replace -> viewModel.importJsonString(raw, replace) },
                            onDeleteAllPlaces = { viewModel.deleteAllPlaces(it) },
                            onDeleteAllMeasurements = { viewModel.deleteAllMeasurements() },
                            onDeleteAllLocalData = { viewModel.deleteAllLocalData() },
                            onResetSettings = { viewModel.resetSettings() },
                            onShowFeedback = { msg, type -> viewModel.showFeedback(msg, type) },
                            onToggleBackgroundMonitoring = { viewModel.setBackgroundMonitoringEnabled(it) },
                            onForegroundIntervalChange = { viewModel.setForegroundTrafficIntervalSec(it) },
                            onBackgroundIntervalChange = { viewModel.setBackgroundTrafficIntervalSec(it) },
                            onNetworkAlertsChange = { viewModel.setNetworkAlertsEnabled(it) },
                            onNotificationPermissionDenied = {
                                viewModel.showFeedback("Permission required", FeedbackType.WARNING)
                            },
                            onOpenSmartAlerts = { navigateSecondary(HanRoutes.SMART_ALERTS) },
                            onOpenWifiSecurity = { navigateSecondary(HanRoutes.WIFI_SECURITY) },
                            onOpenSavedWifiNetworks = { navigateSecondary(HanRoutes.SAVED_WIFI_NETWORKS) },
                            onOpenDataUsage = { navigateSecondary(HanRoutes.DATA_USAGE) },
                            onOpenHealthAssistant = { navigateSecondary(HanRoutes.HEALTH_ASSISTANT) },
                            onOpenProductionReadiness = { navigateSecondary(HanRoutes.PRODUCTION_READINESS) },
                            overlayState = overlayState,
                            onToggleFloatingOverlay = { viewModel.setFloatingOverlayEnabled(it) },
                            onOpenOverlaySettings = { viewModel.openOverlayPermissionSettings() },
                            onMarkOverlayPending = { viewModel.markOverlayEnablePending() },
                            onOverlaySettingsReturned = { viewModel.onOverlaySettingsReturned() },
                            onStopOverlayMonitoring = { viewModel.stopFloatingOverlayAndMonitoring() }
                        )
                    }
                    composable(HanRoutes.WIFI) {
                        WifiAnalyzerScreen(
                            snapshot = snapshot,
                            signalHistory10Min = signalHistory10Min,
                            showUnavailableMetrics = settings.showUnavailableMetrics,
                            onRefresh = { viewModel.refreshWifiAnalyzer() },
                            onSaveSnapshot = { viewModel.saveUnassignedSnapshot(CaptureMode.WIFI_ONLY) },
                            onRunCompleteTest = {
                                viewModel.startSpeedTest(captureMode = CaptureMode.COMPLETE_TEST)
                            },
                            onShowFeedback = { msg, type -> viewModel.showFeedback(msg, type) },
                            persistedSignalHistory = recentSignalMeasurements,
                            wifiScanState = wifiScanState,
                            onRequestWifiScan = { viewModel.requestNearbyWifiScan() },
                            onLoadCachedWifiScans = { viewModel.loadCachedWifiScans() }
                        )
                    }
                    composable(HanRoutes.MOBILE) {
                        MobileSignalScreen(
                            snapshot = snapshot,
                            signalHistory10Min = signalHistory10Min,
                            showUnavailableMetrics = settings.showUnavailableMetrics,
                            onRefresh = { viewModel.refreshMobileSignal() },
                            onSaveSnapshot = { viewModel.saveUnassignedSnapshot(CaptureMode.CELLULAR_ONLY) },
                            onShowFeedback = { msg, type -> viewModel.showFeedback(msg, type) },
                            persistedSignalHistory = recentSignalMeasurements
                        )
                    }
                    composable(HanRoutes.INTELLIGENCE) {
                        IntelligenceScreen(
                            state = intelligenceState,
                            onRefreshAnalysis = { force -> viewModel.refreshIntelligence(force) },
                            onUpdateSettings = { viewModel.updateIntelligenceSettings(it) },
                            onSelectTrendPeriod = { viewModel.selectIntelligenceTrendPeriod(it) },
                            onSelectTrendMetric = { viewModel.selectIntelligenceTrendMetric(it) },
                            onSelectComparisonMode = { viewModel.selectIntelligenceComparisonMode(it) },
                            onDismissInsight = { viewModel.dismissInsight(it) },
                            onDismissAnomaly = { viewModel.dismissAnomaly(it) },
                            onDismissRecommendation = { viewModel.dismissRecommendation(it) },
                            onClearHistory = { viewModel.clearIntelligenceHistory() }
                        )
                    }
                    composable(HanRoutes.FLOOR_PLAN) {
                        FloorPlanHeatmapScreen(
                            state = phase5State,
                            imageStorage = viewModel.floorPlanImageStorage,
                            onSelectFloorPlan = { viewModel.selectFloorPlan(it) },
                            onCreateFloorPlan = { name, floorName, bId, uri ->
                                viewModel.createFloorPlan(name, floorName, bId, uri)
                            },
                            onRenameFloorPlan = { plan, newName, newFloor, bId ->
                                viewModel.renameFloorPlan(plan, newName, newFloor, bId)
                            },
                            onReplaceFloorPlanImage = { plan, uri ->
                                viewModel.replaceFloorPlanImage(plan, uri)
                            },
                            onDeleteFloorPlan = { viewModel.deleteFloorPlan(it) },
                            onAddMarker = { fpId, locId, label, nx, ny ->
                                viewModel.addFloorPlanMarker(fpId, locId, label, nx, ny)
                            },
                            onMoveMarker = { pt, nx, ny ->
                                viewModel.moveFloorPlanMarker(pt, nx, ny)
                            },
                            onDeleteMarker = { viewModel.deleteFloorPlanMarker(it) },
                            onMeasureAtLocation = { viewModel.measureAtHierarchicalLocation(it) },
                            onSelectMetric = { viewModel.setHeatmapMetric(it) },
                            onSelectTransport = { viewModel.setHeatmapTransport(it) },
                            onToggleInterpolation = { viewModel.setShowEstimatedInterpolation(it) },
                            onOpenHierarchy = { navigateSecondary(HanRoutes.LOCATION_INTELLIGENCE) }
                        )
                    }
                    composable(HanRoutes.LOCATION_INTELLIGENCE) {
                        LocationIntelligenceScreen(
                            state = phase5State,
                            onSaveLocation = { editId, name, parentId, cat, desc, bld, flr, rm, lat, lon ->
                                viewModel.saveHierarchicalLocation(
                                    editId, name, parentId, cat, desc, bld, flr, rm, lat, lon
                                )
                            },
                            onDeleteLocation = { locId, deleteMeas ->
                                viewModel.deleteHierarchicalLocation(locId, deleteMeas)
                            },
                            onMeasureAtLocation = { viewModel.measureAtHierarchicalLocation(it) },
                            onDeleteMeasurementRecord = { viewModel.deleteLocationMeasurementRecord(it) },
                            onOpenFloorPlan = { navigateSecondary(HanRoutes.FLOOR_PLAN) }
                        )
                    }
                    composable(HanRoutes.OPTIMIZATION) {
                        OptimizationScreen(
                            state = phase6State,
                            onRefreshAnalysis = { viewModel.refreshPhase6Optimization() },
                            onStartWorkflowFromRecommendation = { viewModel.startGuidedWorkflowFromRecommendation(it) },
                            onStartGeneralWorkflow = { viewModel.startGeneralGuidedWorkflow() },
                            onResumeSession = { viewModel.resumeOptimizationSession(it) },
                            onExecuteCurrentStep = { viewModel.executeCurrentWorkflowStep() },
                            onSkipCurrentStep = { viewModel.skipCurrentWorkflowStep() },
                            onCancelWorkflow = { viewModel.cancelActiveWorkflow() },
                            onLaunchSafeAction = { viewModel.launchSafeSystemAction(it) },
                            onDismissRecommendation = { viewModel.dismissPhase6Recommendation(it) },
                            onDeleteHistorySession = { viewModel.deleteOptimizationHistorySession(it) },
                            onClearHistory = { viewModel.clearOptimizationHistory() }
                        )
                    }
                    composable(HanRoutes.SMART_ALERTS) {
                        SmartAlertsScreen(
                            uiState = phase7State,
                            onRunAlertCheckNow = { viewModel.runPhase7AlertCheckNow() },
                            onUpdateRules = { viewModel.updatePhase7Rules(it) },
                            onUpdateWidgetPrefs = { viewModel.updatePhase7WidgetPrefs(it) },
                            onResolveAlert = { viewModel.resolvePhase7Alert(it) },
                            onDeleteAlert = { viewModel.deletePhase7Alert(it) },
                            onClearAlertHistory = { viewModel.clearPhase7AlertHistory() },
                            onSelectHistoryCategory = { viewModel.selectPhase7HistoryCategory(it) },
                            onToggleShowOnlyActive = { viewModel.togglePhase7ShowOnlyActive(it) },
                            onRefreshWidgetsNow = { viewModel.refreshWidgetsNow() },
                            onPermissionResult = { viewModel.onNotificationPermissionChanged(it) },
                            onShowFeedback = { msg, type -> viewModel.showFeedback(msg, type) }
                        )
                    }
                    composable(HanRoutes.DATA_USAGE) {
                        LaunchedEffect(Unit) {
                            viewModel.syncPhase8UsageNow()
                        }
                        DataUsageScreen(
                            uiState = phase8State,
                            onSelectPeriod = { viewModel.selectUsagePeriod(it) },
                            onSelectNetworkFilter = { viewModel.selectUsageNetworkFilter(it) },
                            onSelectCustomDateRange = { s, e -> viewModel.selectUsageCustomDateRange(s, e) },
                            onRefreshNow = { viewModel.syncPhase8UsageNow() },
                            onUpdateLimits = { viewModel.updatePhase8Limits(it) },
                            onOpenUsageAccessSettings = { viewModel.openUsageAccessSettings() },
                            onClearUsageHistory = { viewModel.clearPhase8UsageHistory() },
                            onShowFeedback = { msg, type -> viewModel.showFeedback(msg, type) }
                        )
                    }
                    composable(HanRoutes.HEALTH_ASSISTANT) {
                        LaunchedEffect(Unit) {
                            viewModel.refreshPhase9Baseline()
                        }
                        HealthAssistantScreen(
                            snapshot = snapshot,
                            state = phase9State,
                            onRunDiagnosis = { viewModel.runOneTapDiagnosis() },
                            onToggleCompareReport = { viewModel.toggleCompareHealthReport(it) },
                            onDeleteReport = { viewModel.deleteHealthReport(it) },
                            onClearAllReports = { viewModel.clearHealthReports() }
                        )
                    }
                    composable(HanRoutes.PRODUCTION_READINESS) {
                        LaunchedEffect(Unit) {
                            viewModel.refreshPhase10State()
                        }
                        ProductionReadinessScreen(
                            state = phase10State,
                            onUpdateRetention = { viewModel.updateRetentionSettings(it) },
                            onRefreshAll = { viewModel.refreshPhase10State() },
                            onApplyRecommendedBatteryIntervals = { viewModel.applyRecommendedBatteryIntervals() },
                            onRunDbIntegrityCheck = { viewModel.runDbIntegrityCheck() },
                            onCleanupExpiredData = { viewModel.cleanupExpiredData() }
                        )
                    }
                    composable(HanRoutes.WIFI_SECURITY) {
                        WifiSecurityScreen(
                            state = wifiSecurityState,
                            onUpdateSettings = { viewModel.updateWifiSecuritySettings(it) },
                            onClassifyNetwork = { key, name, networkType ->
                                viewModel.setWifiNetworkClassification(key, name, networkType)
                            },
                            onClearHistory = { viewModel.clearWifiSecurityHistory() },
                            onReassessNow = { viewModel.reassessWifiSecurityNow() },
                            onDisconnectAttempted = { viewModel.recordWifiDisconnectAttempt() },
                            onVerifyDisconnectState = { viewModel.verifyWifiDisconnectState() },
                            onPermissionsChanged = { viewModel.refreshAllPermissions() },
                            onOpenSavedNetworks = { navigateSecondary(HanRoutes.SAVED_WIFI_NETWORKS) },
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(HanRoutes.SAVED_WIFI_NETWORKS) {
                        SavedWifiNetworksScreen(
                            state = wifiSecurityState,
                            onClassifyNetwork = { key, name, networkType ->
                                viewModel.setWifiNetworkClassification(key, name, networkType)
                            },
                            onRemoveNetwork = { key -> viewModel.removeSavedWifiNetwork(key) },
                            onOpenSecurityDetails = { navigateSecondary(HanRoutes.WIFI_SECURITY) },
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }

    if (showOptimizeConfirmDialog) {
        OptimizeNetworkConfirmationDialog(
            snapshot = snapshot,
            onContinue = {
                showOptimizeConfirmDialog = false
                viewModel.runNetworkOptimization()
            },
            onDismiss = { showOptimizeConfirmDialog = false }
        )
    }

    if (showWidgetsSheet) {
        HomeScreenWidgetsSheet(
            onDismiss = { showWidgetsSheet = false },
            onShowFeedback = { msg, type -> viewModel.showFeedback(msg, type) }
        )
    }

    if (showClassifyCurrentWifiSheet && wifiSecurityState.assessment.isConnectedToWifi) {
        val current = wifiSecurityState.assessment
        WifiClassificationBottomSheet(
            target = WifiClassificationTarget(
                networkKey = current.networkKey,
                displayName = current.displayName,
                securityLabel = current.securityLabel,
                riskScore = current.riskScore,
                riskLevel = current.riskLevel,
                currentType = current.networkType,
                isCurrentlyConnected = true
            ),
            onConfirm = { newType ->
                viewModel.setWifiNetworkClassification(current.networkKey, current.displayName, newType)
                showClassifyCurrentWifiSheet = false
            },
            onDismiss = { showClassifyCurrentWifiSheet = false }
        )
    }

    if (showSaveSheet) {
        SaveOrEditPlaceBottomSheet(
            snapshot = snapshot,
            editingPlace = editingPlace,
            onDismiss = {
                showSaveSheet = false
                editingPlace = null
            },
            onCreatePlace = { name, building, floor, category, notes, captureMode, lat, lon, locationLabel, signalRating ->
                viewModel.createPlaceAndCapture(
                    name = name,
                    building = building,
                    floor = floor,
                    category = category,
                    notes = notes,
                    captureMode = captureMode,
                    latitude = lat,
                    longitude = lon,
                    locationLabel = locationLabel,
                    signalRating = signalRating
                )
            },
            onEditPlace = { existing, name, building, floor, category, notes, lat, lon, locationLabel, signalRating ->
                viewModel.editPlace(
                    existing = existing,
                    name = name,
                    building = building,
                    floor = floor,
                    category = category,
                    notes = notes,
                    latitude = lat,
                    longitude = lon,
                    locationLabel = locationLabel,
                    signalRating = signalRating
                )
            }
        )
    }

    if (showSaveCurrentMeasurementSheet) {
        SaveCurrentMeasurementBottomSheet(
            liveSnapshot = liveSnapshot,
            existingPlaces = allPlaces,
            speedUnit = settings.speedUnit,
            onDismiss = { showSaveCurrentMeasurementSheet = false },
            onSaveToExistingPlace = { place ->
                viewModel.saveCurrentLiveMeasurement(existingPlace = place)
            },
            onSaveToNewPlace = { name, building, floor, category, notes ->
                viewModel.saveCurrentLiveMeasurement(
                    newPlaceName = name,
                    building = building,
                    floor = floor,
                    category = category,
                    notes = notes
                )
            }
        )
    }

    inspectedAggregates?.let { agg ->
        PlaceDetailBottomSheet(
            aggregates = agg,
            speedUnit = settings.speedUnit,
            onDismiss = { inspectedPlaceId = null },
            onRetest = { place, mode -> viewModel.retestPlace(place, mode) },
            onEdit = { place ->
                inspectedPlaceId = null
                editingPlace = place
                showSaveSheet = true
            },
            onDelete = { place, deleteMeasurements ->
                viewModel.deletePlace(place, deleteMeasurements)
            },
            onBuildPlaceJsonExport = { placeId -> viewModel.buildPlaceJsonExport(placeId) },
            onShowFeedback = { msg, type -> viewModel.showFeedback(msg, type) }
        )
    }
}
