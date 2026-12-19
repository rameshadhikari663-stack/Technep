package com.example

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.CandlestickChart
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.ListAlt
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.CandlestickChart
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.ListAlt
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ai.configureAppCheck
import com.example.data.firebase.FirestoreSyncRepository
import com.example.ui.TradingViewModel
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOutGoogle
import com.example.ui.navigation.QuantRoutes
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.example.ui.screens.ChartAnalysisScreen
import com.example.ui.screens.EconomicCalendarScreen
import com.example.ui.screens.Fvg15mScannerScreen
import com.example.ui.screens.IctDashboardScreen
import com.example.ui.screens.LiquidityObScannerScreen
import com.example.ui.screens.LiveNewsScreen
import com.example.ui.screens.MarketScannerScreen
import com.example.ui.screens.ModelPerformanceScreen
import com.example.ui.screens.MtfStructureDashboardScreen
import com.example.ui.screens.NoTradeMonitorScreen
import com.example.ui.screens.NotificationsScreen
import com.example.ui.screens.RiskCalculatorScreen
import com.example.ui.screens.SessionDashboardScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SignalCenterScreen
import com.example.ui.screens.SignalHistoryScreen
import com.example.ui.screens.TerminalHubScreen
import com.example.ui.screens.TradingDashboardScreen
import com.example.ui.screens.WatchlistScreen
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.QuantCyan
import com.example.ui.theme.QuantCyanMuted
import com.example.ui.theme.QuantPulseTheme
import com.example.ui.theme.TerminalSurface
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary

private data class NavTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        setContent {
            QuantPulseTheme {
                AppContent()
            }
        }
    }
}

@Composable
private fun AppContent() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val firestoreSync = remember(context) { FirestoreSyncRepository(context) }

    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        val uid = user.uid
        key(uid) {
            val app = context.applicationContext as Application
            val tradingViewModel: TradingViewModel = viewModel(
                key = uid,
                factory = TradingViewModel.factory(app, uid, firestoreSync)
            )
            QuantPulseApp(
                viewModel = tradingViewModel,
                userEmail = user.email,
                userDisplayName = user.displayName,
                onSignOut = {
                    signOutGoogle(
                        credentialManager = credentialManager,
                        scope = scope,
                        onSignOutComplete = { currentUser = null }
                    )
                }
            )
        }
    }
}

@Composable
fun QuantPulseApp(
    viewModel: TradingViewModel,
    userEmail: String? = null,
    userDisplayName: String? = null,
    onSignOut: () -> Unit = {}
) {
    val navController = rememberNavController()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val signalHistory by viewModel.signalHistory.collectAsStateWithLifecycle()
    val watchlistSymbols by viewModel.watchlistSymbols.collectAsStateWithLifecycle()
    val alerts by viewModel.alerts.collectAsStateWithLifecycle()

    val unreadCount = alerts.count { !it.isRead }

    val tabs = listOf(
        NavTab(QuantRoutes.DASHBOARD, "Dashboard", Icons.Filled.Dashboard, Icons.Outlined.Dashboard),
        NavTab(QuantRoutes.WATCHLIST, "Watchlist", Icons.Filled.ListAlt, Icons.Outlined.ListAlt),
        NavTab(QuantRoutes.SIGNAL_CENTER, "Signals", Icons.Filled.Analytics, Icons.Outlined.Analytics),
        NavTab(QuantRoutes.CHART_ANALYSIS, "Charts", Icons.Filled.CandlestickChart, Icons.Outlined.CandlestickChart),
        NavTab(QuantRoutes.TERMINAL_HUB, "Terminal", Icons.Filled.GridView, Icons.Outlined.GridView)
    )

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = navBackStackEntry?.destination

    fun navigateTop(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 640.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = ObsidianBg,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = TerminalSurface,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        tabs.forEach { tab ->
                            val selected = currentDest?.hierarchy?.any { it.route == tab.route } == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTop(tab.route) },
                                modifier = Modifier.testTag("nav_${tab.route}"),
                                icon = {
                                    val icon = if (selected) tab.selectedIcon else tab.unselectedIcon
                                    if (tab.route == QuantRoutes.TERMINAL_HUB && unreadCount > 0) {
                                        BadgedBox(badge = { Badge { Text("$unreadCount") } }) {
                                            Icon(icon, contentDescription = tab.label)
                                        }
                                    } else {
                                        Icon(icon, contentDescription = tab.label)
                                    }
                                },
                                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = QuantCyan,
                                    selectedTextColor = QuantCyan,
                                    indicatorColor = QuantCyanMuted,
                                    unselectedIconColor = TextMuted,
                                    unselectedTextColor = TextMuted
                                )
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
                if (useRail) {
                    NavigationRail(containerColor = TerminalSurface) {
                        tabs.forEach { tab ->
                            val selected = currentDest?.hierarchy?.any { it.route == tab.route } == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTop(tab.route) },
                                icon = {
                                    Icon(
                                        if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = QuantCyan,
                                    selectedTextColor = TextPrimary,
                                    indicatorColor = QuantCyanMuted,
                                    unselectedIconColor = TextMuted,
                                    unselectedTextColor = TextMuted
                                )
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = QuantRoutes.DASHBOARD,
                    modifier = Modifier.fillMaxSize()
                ) {
                    composable(QuantRoutes.DASHBOARD) {
                        TradingDashboardScreen(
                            state = uiState,
                            unreadAlertsCount = unreadCount,
                            onRefresh = viewModel::refreshAll,
                            onSelectAsset = viewModel::selectAsset,
                            onDismissEmergency = viewModel::dismissEmergencyBanner,
                            onNavigate = { route ->
                                if (tabs.any { it.route == route }) navigateTop(route)
                                else navController.navigate(route)
                            }
                        )
                    }
                    composable(QuantRoutes.WATCHLIST) {
                        WatchlistScreen(
                            state = uiState,
                            watchlistSymbols = watchlistSymbols,
                            onFilterMarket = viewModel::setMarketFilter,
                            onToggleBookmark = viewModel::toggleWatchlist,
                            onSelectAsset = viewModel::selectAsset,
                            onOpenChart = { navigateTop(QuantRoutes.CHART_ANALYSIS) },
                            onRefresh = viewModel::refreshAll
                        )
                    }
                    composable(QuantRoutes.SIGNAL_CENTER) {
                        SignalCenterScreen(
                            state = uiState,
                            onSelectAsset = viewModel::selectAsset,
                            onSelectTimeframe = viewModel::selectTimeframe,
                            onRegenerateSignal = viewModel::refreshSelectedAssetAnalysis,
                            onRunAiValidation = viewModel::runAiValidation,
                            onOpenRiskCalculator = { navController.navigate(QuantRoutes.RISK_CALCULATOR) }
                        )
                    }
                    composable(QuantRoutes.CHART_ANALYSIS) {
                        ChartAnalysisScreen(
                            state = uiState,
                            pivotLength = settings.pivotLength,
                            onSelectAsset = viewModel::selectAsset,
                            onSelectTimeframe = viewModel::selectTimeframe,
                            onSelectChartSize = viewModel::setChartSizePreset,
                            onSelectPivotLength = viewModel::setPivotLength,
                            onUpdateOverlays = viewModel::updateChartOverlays
                        )
                    }
                    composable(QuantRoutes.TERMINAL_HUB) {
                        TerminalHubScreen(
                            unreadAlertsCount = unreadCount,
                            historyCount = signalHistory.size,
                            isBackendReachable = uiState.isBackendReachable,
                            onNavigate = { navController.navigate(it) }
                        )
                    }
                    composable(QuantRoutes.SIGNAL_HISTORY) {
                        SignalHistoryScreen(
                            records = signalHistory,
                            onUpdateOutcome = viewModel::updateSignalOutcome,
                            onClearHistory = viewModel::clearSignalHistory
                        )
                    }
                    composable(QuantRoutes.MODEL_PERFORMANCE) {
                        ModelPerformanceScreen(
                            state = uiState,
                            onSelectAsset = viewModel::selectAsset,
                            onRefreshEvaluation = viewModel::refreshSelectedAssetAnalysis
                        )
                    }
                    composable(QuantRoutes.RISK_CALCULATOR) {
                        RiskCalculatorScreen(
                            state = uiState,
                            settings = settings,
                            onCalculate = viewModel::calculateCustomRisk
                        )
                    }
                    composable(QuantRoutes.MARKET_SCANNER) {
                        MarketScannerScreen(
                            state = uiState,
                            onSelectAsset = viewModel::selectAsset,
                            onOpenSignalCenter = { navigateTop(QuantRoutes.SIGNAL_CENTER) },
                            onRefresh = viewModel::refreshAll
                        )
                    }
                    composable(QuantRoutes.NOTIFICATIONS) {
                        NotificationsScreen(
                            alerts = alerts,
                            onMarkRead = viewModel::markAlertRead,
                            onMarkAllRead = viewModel::markAllAlertsRead,
                            onClearAll = viewModel::clearAlerts
                        )
                    }
                    composable(QuantRoutes.SETTINGS) {
                        SettingsScreen(
                            settings = settings,
                            isBackendReachable = uiState.isBackendReachable,
                            statusBanner = uiState.statusBanner,
                            userEmail = userEmail,
                            userDisplayName = userDisplayName,
                            isCloudSyncActive = uiState.isCloudSyncActive,
                            onSignOut = onSignOut,
                            onUpdateSettings = viewModel::updateSettings,
                            onTestBackend = viewModel::testBackendConnection
                        )
                    }
                    composable(QuantRoutes.ICT_DASHBOARD) {
                        IctDashboardScreen(
                            state = uiState,
                            onSelectAsset = viewModel::selectAsset,
                            onSelectTimeframe = viewModel::selectTimeframe,
                            onRefresh = viewModel::refreshSelectedAssetAnalysis,
                            onRunAiValidation = viewModel::runAiValidation,
                            onNavigate = { navController.navigate(it) }
                        )
                    }
                    composable(QuantRoutes.LIQUIDITY_OB_SCANNER) {
                        LiquidityObScannerScreen(
                            state = uiState,
                            onRefresh = viewModel::refreshSelectedAssetAnalysis
                        )
                    }
                    composable(QuantRoutes.FVG_15M_SCANNER) {
                        Fvg15mScannerScreen(
                            state = uiState,
                            onRefresh = viewModel::refreshSelectedAssetAnalysis,
                            onOpenChart = { navigateTop(QuantRoutes.CHART_ANALYSIS) }
                        )
                    }
                    composable(QuantRoutes.NO_TRADE_MONITOR) {
                        NoTradeMonitorScreen(
                            state = uiState,
                            onRefresh = viewModel::refreshSelectedAssetAnalysis,
                            onNavigate = { navController.navigate(it) }
                        )
                    }
                    composable(QuantRoutes.SESSION_DASHBOARD) {
                        SessionDashboardScreen(
                            state = uiState,
                            onOpenSettings = { navController.navigate(QuantRoutes.SETTINGS) }
                        )
                    }
                    composable(QuantRoutes.LIVE_NEWS) {
                        LiveNewsScreen(
                            state = uiState,
                            onRefreshNews = viewModel::refreshNewsAndCalendar,
                            onDismissEmergency = viewModel::dismissEmergencyBanner
                        )
                    }
                    composable(QuantRoutes.ECONOMIC_CALENDAR) {
                        EconomicCalendarScreen(
                            state = uiState,
                            onRefreshCalendar = viewModel::refreshNewsAndCalendar
                        )
                    }
                    composable(QuantRoutes.MTF_STRUCTURE) {
                        MtfStructureDashboardScreen(
                            state = uiState,
                            onSelectTimeframe = { tf ->
                                viewModel.selectTimeframe(tf)
                                navigateTop(QuantRoutes.CHART_ANALYSIS)
                            },
                            onRefresh = viewModel::refreshSelectedAssetAnalysis
                        )
                    }
                }
            }
        }
    }
}
