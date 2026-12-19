package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.CandlestickChart
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ai.AiAnalysisState
import com.example.data.local.SignalRecordEntity
import com.example.data.model.AssetSpec
import com.example.data.model.ChartOverlayConfig
import com.example.data.model.ChartSizePreset
import com.example.data.model.DEFAULT_ASSET_UNIVERSE
import com.example.data.model.MarketQuote
import com.example.data.model.MarketType
import com.example.data.model.SignalAction
import com.example.data.model.Timeframe
import com.example.ui.TerminalUiState
import com.example.ui.components.CandlestickChartCanvas
import com.example.ui.components.DataQualityBadge
import com.example.ui.components.EmergencyGoodNewsBanner
import com.example.ui.components.NoTradingZoneBanner
import com.example.ui.components.OscillatorSubChartCanvas
import com.example.ui.components.SignalBadge
import com.example.ui.components.SignalOnlyDisclaimerBanner
import com.example.ui.components.StatusDot
import com.example.ui.components.TerminalCard
import com.example.ui.components.TradingNewsCard
import com.example.ui.components.TradingSessionsCard
import com.example.ui.components.formatDualTime
import com.example.ui.components.formatPrice
import com.example.ui.components.formatUtcTime
import com.example.ui.navigation.QuantRoutes
import com.example.ui.theme.BearCrimson
import com.example.ui.theme.BullEmerald
import com.example.ui.theme.ElevatedPanel
import com.example.ui.theme.GlassStroke
import com.example.ui.theme.HoldAmber
import com.example.ui.theme.IndigoAccent
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.QuantCyan
import com.example.ui.theme.TerminalSurface
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale

// ============================================================================
// 1. PROFESSIONAL TRADING DASHBOARD
// ============================================================================
@Composable
fun TradingDashboardScreen(
    state: TerminalUiState,
    unreadAlertsCount: Int,
    onRefresh: () -> Unit,
    onSelectAsset: (AssetSpec) -> Unit,
    onDismissEmergency: () -> Unit,
    onNavigate: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "QuantPulse Terminal",
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusDot(if (state.isBackendReachable) BullEmerald else QuantCyan)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (state.isBackendReachable) "FastAPI Hybrid Engine Online" else "ICT/SMC + Live Public Feeds",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("dashboard_refresh_button")
                ) {
                    if (state.isRefreshingMarket) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = QuantCyan)
                    } else {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh markets", tint = QuantCyan)
                    }
                }
            }
        }

        item { SignalOnlyDisclaimerBanner() }

        item {
            EmergencyGoodNewsBanner(
                newsRisk = state.newsRisk,
                dismissed = state.emergencyBannerDismissed,
                onDismiss = onDismissEmergency,
                onOpenNews = { onNavigate(QuantRoutes.LIVE_NEWS) }
            )
        }

        // Active Asset Hero Signal Card
        item {
            val sig = state.activeSignal
            val quote = state.activeQuote
            TerminalCard(
                borderColor = when (sig?.action) {
                    SignalAction.BUY -> BullEmerald.copy(alpha = 0.55f)
                    SignalAction.SELL -> BearCrimson.copy(alpha = 0.55f)
                    else -> GlassStroke
                }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "${state.selectedAsset.displayName} • ${state.selectedTimeframe.label}",
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary
                        )
                        Text(
                            text = "${state.selectedAsset.marketType.label} • ${state.selectedAsset.exchangeSource}",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    SignalBadge(sig?.action ?: SignalAction.HOLD)
                }

                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column {
                        Text("REFERENCE PRICE", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                        Text(
                            text = formatPrice(quote?.lastPrice ?: sig?.entryReferencePrice, state.selectedAsset.decimals),
                            style = MaterialTheme.typography.displaySmall,
                            color = TextPrimary
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        val chg = quote?.changePct24h
                        Text(
                            text = if (chg != null) "${if (chg >= 0) "+" else ""}${"%.2f".format(Locale.US, chg)}%" else "—",
                            style = MaterialTheme.typography.labelLarge,
                            color = if ((chg ?: 0.0) >= 0) BullEmerald else BearCrimson
                        )
                        Text(
                            text = "Regime: ${sig?.regime ?: quote?.regime ?: "EVALUATING"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                }

                if (sig != null) {
                    Spacer(Modifier.height(10.dp))
                    DataQualityBadge(sig.dataQuality)
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        MetricTile("SL Ref", formatPrice(sig.stopLossReference, state.selectedAsset.decimals), BearCrimson)
                        MetricTile("TP Ref", formatPrice(sig.takeProfitReference, state.selectedAsset.decimals), BullEmerald)
                        MetricTile("R:R", "1:${"%.2f".format(Locale.US, sig.riskRewardRatio)}", QuantCyan)
                        MetricTile("Cal. Conf", "${"%.1f".format(Locale.US, sig.calibratedConfidence * 100)}%", TextPrimary)
                    }
                    Spacer(Modifier.height(10.dp))
                    val tri = quote?.indicatorSnapshot?.trianglePattern
                    val fourHrS = state.fourHourSr.supports.firstOrNull()
                    val fourHrR = state.fourHourSr.resistances.firstOrNull()
                    Text(
                        text = "4H S/R: ${formatPrice(fourHrS, state.selectedAsset.decimals)} / ${formatPrice(fourHrR, state.selectedAsset.decimals)}" +
                            (tri?.let { " • ${it.patternType.replace("_", " ")} (${it.breakoutDirection})" } ?: ""),
                        style = MaterialTheme.typography.labelSmall,
                        color = QuantCyan
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = sig.rationale,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onNavigate(QuantRoutes.SIGNAL_CENTER) },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("open_signal_center_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = QuantCyan, contentColor = ObsidianBg)
                    ) {
                        Icon(Icons.Default.Analytics, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Full Signal", fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                        onClick = { onNavigate(QuantRoutes.CHART_ANALYSIS) },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("open_chart_button"),
                        border = BorderStroke(1.dp, GlassStroke)
                    ) {
                        Icon(Icons.Default.CandlestickChart, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Chart", color = TextPrimary)
                    }
                }
            }
        }

        // 3 Trading Sessions (Asian / London / US) + No-Trading Zone Alert
        item {
            TradingSessionsCard(
                sessions = state.sessions,
                decimals = state.selectedAsset.decimals
            )
        }

        state.activeQuote?.indicatorSnapshot?.noTradingZone?.let { ntz ->
            item {
                NoTradingZoneBanner(
                    status = ntz,
                    decimals = state.selectedAsset.decimals
                )
            }
        }

        // ICT & Macro Quick Access Row
        item {
            Text("ICT / SMC & MACRO INTELLIGENCE", style = MaterialTheme.typography.labelMedium, color = QuantCyan)
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuickModuleTile("ICT Desk", Icons.Default.AutoAwesome, QuantCyan, Modifier.weight(1f), "quick_ict") {
                    onNavigate(QuantRoutes.ICT_DASHBOARD)
                }
                QuickModuleTile("15m FVG", Icons.Default.CandlestickChart, BullEmerald, Modifier.weight(1f), "quick_15m_fvg") {
                    onNavigate(QuantRoutes.FVG_15M_SCANNER)
                }
                QuickModuleTile("Sessions", Icons.Default.Schedule, HoldAmber, Modifier.weight(1f), "quick_sessions") {
                    onNavigate(QuantRoutes.SESSION_DASHBOARD)
                }
                QuickModuleTile("Calendar", Icons.Default.Event, IndigoAccent, Modifier.weight(1f), "quick_calendar") {
                    onNavigate(QuantRoutes.ECONOMIC_CALENDAR)
                }
            }
        }

        // Quick Action Modules Row
        item {
            Text("QUANT WORKSPACE", style = MaterialTheme.typography.labelMedium, color = TextMuted)
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuickModuleTile("Scanner", Icons.Default.Radar, QuantCyan, Modifier.weight(1f), "quick_scanner") {
                    onNavigate(QuantRoutes.MARKET_SCANNER)
                }
                QuickModuleTile("Risk Calc", Icons.Default.Calculate, BullEmerald, Modifier.weight(1f), "quick_risk") {
                    onNavigate(QuantRoutes.RISK_CALCULATOR)
                }
                QuickModuleTile("Live News", Icons.Default.Newspaper, HoldAmber, Modifier.weight(1f), "quick_news") {
                    onNavigate(QuantRoutes.LIVE_NEWS)
                }
                QuickModuleTile(
                    if (unreadAlertsCount > 0) "Alerts ($unreadAlertsCount)" else "History",
                    Icons.Default.History,
                    TextPrimary,
                    Modifier.weight(1f),
                    "quick_history"
                ) {
                    onNavigate(if (unreadAlertsCount > 0) QuantRoutes.NOTIFICATIONS else QuantRoutes.SIGNAL_HISTORY)
                }
            }
        }

        // Live Trading News
        item {
            TradingNewsCard(
                assetName = state.selectedAsset.displayName,
                news = state.marketNews,
                isLoading = state.isLoadingNews
            )
        }

        // Multi-Market Snapshot Cards
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("MULTI-MARKET PULSE", style = MaterialTheme.typography.labelMedium, color = TextMuted)
                Text(
                    text = "See Watchlist",
                    style = MaterialTheme.typography.labelMedium,
                    color = QuantCyan,
                    modifier = Modifier
                        .clickable { onNavigate(QuantRoutes.WATCHLIST) }
                        .padding(6.dp)
                )
            }
        }

        items(state.watchlistQuotes.take(6), key = { it.asset.symbol }) { quote ->
            MarketQuoteRowCard(
                quote = quote,
                isSelected = quote.asset.symbol == state.selectedAsset.symbol,
                onClick = {
                    onSelectAsset(quote.asset)
                    onNavigate(QuantRoutes.SIGNAL_CENTER)
                }
            )
        }
    }
}

@Composable
private fun MetricTile(label: String, value: String, valueColor: androidx.compose.ui.graphics.Color) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = TextMuted)
        Text(value, style = MaterialTheme.typography.labelLarge, color = valueColor)
    }
}

@Composable
private fun QuickModuleTile(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: androidx.compose.ui.graphics.Color,
    modifier: Modifier,
    tag: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .height(74.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag(tag),
        color = TerminalSurface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, GlassStroke)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(8.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
            Spacer(Modifier.height(6.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = TextPrimary, maxLines = 1)
        }
    }
}

@Composable
fun MarketQuoteRowCard(
    quote: MarketQuote,
    isSelected: Boolean,
    onClick: () -> Unit,
    trailingAction: (@Composable () -> Unit)? = null
) {
    TerminalCard(
        borderColor = if (isSelected) QuantCyan.copy(alpha = 0.7f) else GlassStroke,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(quote.asset.displayName, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = quote.asset.marketType.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = QuantCyan,
                        modifier = Modifier
                            .background(ElevatedPanel, RoundedCornerShape(4.dp))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "RSI ${quote.rsi14?.let { "%.1f".format(Locale.US, it) } ?: "—"} • ADX ${quote.adx14?.let { "%.1f".format(Locale.US, it) } ?: "—"} • ${quote.dataQuality.status}",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = formatPrice(quote.lastPrice, quote.asset.decimals),
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary
                )
                val chg = quote.changePct24h
                Text(
                    text = if (chg != null) "${if (chg >= 0) "+" else ""}${"%.2f".format(Locale.US, chg)}%" else "Offline",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (chg == null) TextMuted else if (chg >= 0) BullEmerald else BearCrimson
                )
            }
            Spacer(Modifier.width(8.dp))
            SignalBadge(quote.latestSignal)
            if (trailingAction != null) {
                trailingAction()
            }
        }
    }
}

// ============================================================================
// 2. LIVE MARKET WATCHLIST
// ============================================================================
@Composable
fun WatchlistScreen(
    state: TerminalUiState,
    watchlistSymbols: Set<String>,
    onFilterMarket: (MarketType?) -> Unit,
    onToggleBookmark: (String) -> Unit,
    onSelectAsset: (AssetSpec) -> Unit,
    onOpenChart: () -> Unit,
    onRefresh: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var trackedOnly by remember { mutableStateOf(false) }

    val filtered = remember(state.watchlistQuotes, state.selectedMarketFilter, searchQuery, trackedOnly, watchlistSymbols) {
        state.watchlistQuotes.filter { q ->
            val matchMarket = state.selectedMarketFilter == null || q.asset.marketType == state.selectedMarketFilter
            val matchQuery = searchQuery.isBlank() ||
                q.asset.displayName.contains(searchQuery, ignoreCase = true) ||
                q.asset.symbol.contains(searchQuery, ignoreCase = true)
            val matchTracked = !trackedOnly || watchlistSymbols.contains(q.asset.symbol)
            matchMarket && matchQuery && matchTracked
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Live Market Watchlist", style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
            IconButton(onClick = onRefresh, modifier = Modifier.minimumInteractiveComponentSize().testTag("watchlist_refresh")) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh Watchlist", tint = QuantCyan)
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search Forex, Crypto, Stocks, Metals, Indices...", color = TextMuted) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondary) },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = QuantCyan,
                unfocusedBorderColor = GlassStroke,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
                focusedContainerColor = TerminalSurface,
                unfocusedContainerColor = TerminalSurface
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp)
                .testTag("watchlist_search_input")
        )

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                FilterChip(
                    selected = trackedOnly,
                    onClick = { trackedOnly = !trackedOnly },
                    label = { Text("Starred") },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = QuantCyan.copy(alpha = 0.2f))
                )
            }
            item {
                FilterChip(
                    selected = state.selectedMarketFilter == null,
                    onClick = { onFilterMarket(null) },
                    label = { Text("All Markets") }
                )
            }
            items(MarketType.entries) { m ->
                FilterChip(
                    selected = state.selectedMarketFilter == m,
                    onClick = { onFilterMarket(m) },
                    label = { Text(m.label) }
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        if (filtered.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No matching market instruments found.", color = TextMuted)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(filtered, key = { it.asset.symbol }) { quote ->
                    val isBookmarked = watchlistSymbols.contains(quote.asset.symbol)
                    MarketQuoteRowCard(
                        quote = quote,
                        isSelected = quote.asset.symbol == state.selectedAsset.symbol,
                        onClick = {
                            onSelectAsset(quote.asset)
                            onOpenChart()
                        },
                        trailingAction = {
                            IconButton(
                                onClick = { onToggleBookmark(quote.asset.symbol) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = if (isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                    contentDescription = "Toggle watchlist bookmark",
                                    tint = if (isBookmarked) QuantCyan else TextMuted
                                )
                            }
                        }
                    )
                }
            }
        }
    }
}

// ============================================================================
// 3. AI SIGNAL CENTER
// ============================================================================
@Composable
fun SignalCenterScreen(
    state: TerminalUiState,
    onSelectAsset: (AssetSpec) -> Unit,
    onSelectTimeframe: (Timeframe) -> Unit,
    onRegenerateSignal: () -> Unit,
    onRunAiValidation: () -> Unit,
    onOpenRiskCalculator: () -> Unit
) {
    val sig = state.activeSignal

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("AI Signal Center", style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
                    Text(sig?.engineOrigin ?: "Multi-Timeframe ICT/SMC Quant Engine", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
                Button(
                    onClick = onRegenerateSignal,
                    enabled = !state.isGeneratingSignal,
                    modifier = Modifier.height(48.dp).testTag("regenerate_signal_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = QuantCyan, contentColor = ObsidianBg)
                ) {
                    if (state.isGeneratingSignal) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = ObsidianBg)
                    } else {
                        Text("Analyze", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Asset Switcher
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(DEFAULT_ASSET_UNIVERSE, key = { it.symbol }) { asset ->
                    FilterChip(
                        selected = asset.symbol == state.selectedAsset.symbol,
                        onClick = { onSelectAsset(asset) },
                        label = { Text(asset.displayName) }
                    )
                }
            }
        }

        // Timeframe Switcher (1m .. 1w)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Timeframe.entries.forEach { tf ->
                    FilterChip(
                        selected = tf == state.selectedTimeframe,
                        onClick = { onSelectTimeframe(tf) },
                        label = { Text(tf.label, style = MaterialTheme.typography.labelMedium) }
                    )
                }
            }
        }

        if (sig != null) {
            item {
                TerminalCard(
                    borderColor = when (sig.action) {
                        SignalAction.BUY -> BullEmerald.copy(alpha = 0.6f)
                        SignalAction.SELL -> BearCrimson.copy(alpha = 0.6f)
                        SignalAction.HOLD -> HoldAmber.copy(alpha = 0.5f)
                    }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${sig.assetName} (${sig.marketType.label})", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                            Text("Generated: ${formatDualTime(sig.signalTimestampMillis)}", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                            Text("Expires:   ${formatUtcTime(sig.signalExpirationMillis)}", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                        }
                        SignalBadge(sig.action)
                    }
                    Spacer(Modifier.height(10.dp))
                    DataQualityBadge(sig.dataQuality)
                    Spacer(Modifier.height(12.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        MetricTile("Entry Ref", formatPrice(sig.entryReferencePrice, state.selectedAsset.decimals), QuantCyan)
                        MetricTile("Stop Loss", formatPrice(sig.stopLossReference, state.selectedAsset.decimals), BearCrimson)
                        MetricTile("Take Profit", formatPrice(sig.takeProfitReference, state.selectedAsset.decimals), BullEmerald)
                        MetricTile("R:R", "1:${"%.2f".format(Locale.US, sig.riskRewardRatio)}", TextPrimary)
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = "Calibrated Confidence: ${"%.1f".format(Locale.US, sig.calibratedConfidence * 100)}%",
                            style = MaterialTheme.typography.labelLarge,
                            color = TextPrimary
                        )
                        Text(
                            text = "Raw Score: ${"%.2f".format(Locale.US, sig.rawEnsembleScore)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { sig.calibratedConfidence.toFloat().coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)),
                        color = when (sig.action) {
                            SignalAction.BUY -> BullEmerald
                            SignalAction.SELL -> BearCrimson
                            SignalAction.HOLD -> HoldAmber
                        },
                        trackColor = ElevatedPanel
                    )
                    Spacer(Modifier.height(10.dp))
                    Text("WHY THIS SIGNAL", style = MaterialTheme.typography.labelSmall, color = QuantCyan)
                    Spacer(Modifier.height(4.dp))
                    Text(sig.rationale, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                }
            }

            // Firebase AI Logic (Gemini) ICT Validator Card
            item {
                TerminalCard(borderColor = QuantCyan.copy(alpha = 0.55f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = "Gemini AI Logic", tint = QuantCyan, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("GEMINI AI ICT VALIDATOR", style = MaterialTheme.typography.labelMedium, color = QuantCyan)
                        }
                        OutlinedButton(
                            onClick = onRunAiValidation,
                            enabled = state.aiAnalysisState !is AiAnalysisState.Loading,
                            modifier = Modifier.height(48.dp).testTag("run_ai_validation_button")
                        ) {
                            Text("Re-Validate", style = MaterialTheme.typography.labelSmall, color = QuantCyan)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    when (val ai = state.aiAnalysisState) {
                        is AiAnalysisState.Idle -> {
                            Text("Tap Re-Validate to run structured Gemini ICT/SMC confirmation.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        }
                        is AiAnalysisState.Loading -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = QuantCyan)
                                Spacer(Modifier.width(10.dp))
                                Text("Evaluating HTF bias, OBs, 15m FVGs, sweeps & news risk...", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            }
                        }
                        is AiAnalysisState.Error -> {
                            Text(ai.message, style = MaterialTheme.typography.bodySmall, color = HoldAmber)
                        }
                        is AiAnalysisState.Success -> {
                            val v = ai.validation
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("${v.modelUsed} • AI Conf ${"%.0f".format(Locale.US, v.aiConfidenceScore * 100)}%", style = MaterialTheme.typography.labelMedium, color = TextPrimary)
                                SignalBadge(v.recommendedAction)
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(v.summaryReason, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                            if (v.confirmedObservations.isNotEmpty()) {
                                Spacer(Modifier.height(6.dp))
                                Text("Confirmed Observations:", style = MaterialTheme.typography.labelSmall, color = BullEmerald)
                                v.confirmedObservations.take(4).forEach { obs ->
                                    Text("• $obs", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                                }
                            }
                            if (v.inferredPatterns.isNotEmpty()) {
                                Spacer(Modifier.height(6.dp))
                                Text("Inferred ICT Interpretations:", style = MaterialTheme.typography.labelSmall, color = QuantCyan)
                                v.inferredPatterns.take(4).forEach { pat ->
                                    Text("• $pat", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                                }
                            }
                            if (v.missingConditions.isNotEmpty()) {
                                Spacer(Modifier.height(6.dp))
                                Text("Missing Conditions:", style = MaterialTheme.typography.labelSmall, color = HoldAmber)
                                v.missingConditions.take(4).forEach { miss ->
                                    Text("• $miss", style = MaterialTheme.typography.bodySmall, color = HoldAmber)
                                }
                            }
                            if (v.noTradeAdvisory.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text("No-Trade Advisory: ${v.noTradeAdvisory}", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            }
                            if (v.newsRiskAssessment.isNotBlank()) {
                                Text("News Risk: ${v.newsRiskAssessment}", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            }
                        }
                    }
                }
            }

            // Section M: Advanced Signal Explanation Checklist
            sig.explanation?.let { exp ->
                item {
                    TerminalCard {
                        Text("SECTION M — SIGNAL EXPLANATION & EVIDENCE", style = MaterialTheme.typography.labelMedium, color = QuantCyan)
                        Spacer(Modifier.height(8.dp))
                        val checks = listOf(
                            Triple("Liquidity Swept", exp.liquiditySwept, exp.liquiditySweepDetail),
                            Triple("Order Block Identified", exp.orderBlockIdentified, exp.orderBlockDetail),
                            Triple("15m FVG Exists", exp.fvg15mExists, exp.fvg15mDetail),
                            Triple("Market Structure (${exp.structureEventOccurred})", exp.structureEventOccurred != "NONE", exp.structureEventOccurred),
                            Triple("Active Session Support", exp.sessionSupportsSetup, exp.sessionDetail),
                            Triple("Higher-Timeframe Alignment", exp.htfAgrees, exp.htfDetail),
                            Triple("News Risk Safe", !exp.newsCreatesRisk, exp.newsRiskDetail)
                        )
                        checks.forEach { (title, ok, detail) ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(title, style = MaterialTheme.typography.labelMedium, color = TextPrimary)
                                    Text(detail, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                                }
                                Spacer(Modifier.width(8.dp))
                                Icon(
                                    imageVector = if (ok) Icons.Default.CheckCircle else Icons.Default.Close,
                                    contentDescription = if (ok) "Confirmed" else "Missing or Risk",
                                    tint = if (ok) BullEmerald else HoldAmber,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        if (exp.missingConditions.isNotEmpty()) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = GlassStroke)
                            Text("MISSING CONDITIONS", style = MaterialTheme.typography.labelSmall, color = HoldAmber)
                            exp.missingConditions.forEach { m ->
                                Text("• $m", style = MaterialTheme.typography.bodySmall, color = HoldAmber)
                            }
                        }
                        HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = GlassStroke)
                        Text(exp.interpretationDisclaimer, style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    }
                }
            }

            // 9-Gate Signal Quality Filter (including No-Trading Zone, News Risk & ICT Setup)
            item {
                NoTradingZoneBanner(
                    status = sig.noTradingZone,
                    decimals = state.selectedAsset.decimals
                )
            }

            item {
                TerminalCard {
                    Text("9-GATE SIGNAL QUALITY FILTER", style = MaterialTheme.typography.labelMedium, color = QuantCyan)
                    Spacer(Modifier.height(8.dp))
                    val gates = listOf(
                        "Multi-Indicator Consensus" to sig.qualityGates.indicatorsAgree,
                        "Higher-Timeframe Trend Alignment (${sig.trendDirection})" to sig.qualityGates.higherTimeframeAligned,
                        "Acceptable Volatility Regime (${sig.regime})" to sig.qualityGates.volatilityAcceptable,
                        "Outside No-Trading Zone" to sig.qualityGates.outsideNoTradingZone,
                        "News Risk Filter Clear" to sig.qualityGates.newsRiskClear,
                        "ICT/SMC Setup Confluence" to sig.qualityGates.ictSetupComplete,
                        "Risk/Reward Threshold Met" to sig.qualityGates.riskRewardMet,
                        "Market Data Freshness" to sig.qualityGates.dataFresh,
                        "Walk-Forward Model Validation" to sig.qualityGates.modelValidated
                    )
                    gates.forEach { (label, passed) ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(label, style = MaterialTheme.typography.bodySmall, color = TextSecondary, modifier = Modifier.weight(1f))
                            Icon(
                                imageVector = if (passed) Icons.Default.CheckCircle else Icons.Default.Close,
                                contentDescription = if (passed) "Passed" else "Failed",
                                tint = if (passed) BullEmerald else BearCrimson,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // Order Blocks, FVG & Liquidity Summary + 3 Sessions
            item {
                TerminalCard {
                    Text("ICT PRICE-ACTION ZONES (ORDER BLOCKS, FVG & LIQUIDITY)", style = MaterialTheme.typography.labelMedium, color = QuantCyan)
                    Spacer(Modifier.height(8.dp))
                    val validObs = sig.orderBlocks.filter { it.isValid }
                    val openFvg = sig.fairValueGaps.filter { !it.filled }
                    Text(
                        text = "Valid OBs/Breakers: ${validObs.size} (${sig.orderBlocks.size} total) • Open FVGs/IFVGs: ${openFvg.size}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary
                    )
                    validObs.takeLast(4).forEach { ob ->
                        val c = if (ob.direction == "BULLISH") BullEmerald else BearCrimson
                        Text(
                            text = "• ${ob.direction} ${ob.blockType.replace("_", " ")} [${ob.strength}]: ${formatPrice(ob.low, state.selectedAsset.decimals)}–${formatPrice(ob.high, state.selectedAsset.decimals)}" +
                                (if (ob.hasFvgConfluence) " +FVG" else ""),
                            style = MaterialTheme.typography.labelSmall,
                            color = c
                        )
                    }
                    openFvg.takeLast(4).forEach { fvg ->
                        Text(
                            text = "• ${fvg.direction} ${if (fvg.isInverse) "IFVG" else "FVG"} (${fvg.fillStatus}): ${formatPrice(fvg.low, state.selectedAsset.decimals)}–${formatPrice(fvg.high, state.selectedAsset.decimals)} | CE ${formatPrice(fvg.consequentEncroachment, state.selectedAsset.decimals)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (fvg.isInverse) HoldAmber else QuantCyan
                        )
                    }
                    sig.liquidityZones.take(6).forEach { liq ->
                        Text(
                            text = "• ${liq.side}: ${formatPrice(liq.price, state.selectedAsset.decimals)} ${if (liq.swept) "(SWEPT)" else if (liq.isConfirmedBreakout) "(BREAKOUT)" else "(Resting)"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (liq.swept) HoldAmber else TextSecondary
                        )
                    }
                }
            }

            item {
                val pa = state.activeQuote?.indicatorSnapshot?.priceActionTrendline
                if (pa != null) {
                    val dec = state.selectedAsset.decimals
                    TerminalCard(borderColor = QuantCyan.copy(alpha = 0.45f)) {
                        Text("PRICE ACTION + TRENDLINE SIGNALS (PIVOT=${pa.pivotLength})", style = MaterialTheme.typography.labelMedium, color = QuantCyan)
                        Spacer(Modifier.height(6.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            MetricTile("Last High (${pa.lastHighLabel ?: "—"})", formatPrice(pa.lastHigh, dec), BearCrimson)
                            MetricTile("Last Low (${pa.lastLowLabel ?: "—"})", formatPrice(pa.lastLow, dec), BullEmerald)
                            MetricTile("Res TL", formatPrice(pa.resistanceTrendline?.projectedCurrentPrice, dec), BearCrimson)
                            MetricTile("Sup TL", formatPrice(pa.supportTrendline?.projectedCurrentPrice, dec), BullEmerald)
                        }
                        Spacer(Modifier.height(6.dp))
                        val statusText = when {
                            pa.latestBuySignal -> "BUY TRIGGER: Bullish Structure Breakout (Close > Last High)"
                            pa.latestSellSignal -> "SELL TRIGGER: Bearish Structure Breakdown (Close < Last Low)"
                            pa.latestBearTrendBreak -> "Resistance Trendline Break (Bullish Cross)"
                            pa.latestBullTrendBreak -> "Support Trendline Break (Bearish Cross)"
                            else -> "Last Signal: ${pa.signalMarkers.lastOrNull()?.let { "${it.action.name} @ ${formatPrice(it.price, dec)}" } ?: "Monitoring swing pivots"}"
                        }
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (pa.latestBuySignal || pa.latestBearTrendBreak) BullEmerald else if (pa.latestSellSignal || pa.latestBullTrendBreak) BearCrimson else TextSecondary
                        )
                    }
                }
            }

            item {
                TradingSessionsCard(
                    sessions = sig.sessions.ifEmpty { state.sessions },
                    decimals = state.selectedAsset.decimals
                )
            }

            // Multi-Timeframe Matrix (all 8 TFs in 2 rows)
            item {
                TerminalCard {
                    Text("MULTI-TIMEFRAME ICT CONFIRMATION (8 TIMEFRAMES)", style = MaterialTheme.typography.labelMedium, color = QuantCyan)
                    Spacer(Modifier.height(8.dp))
                    val entries = sig.multiTimeframeAlignment.entries.toList()
                    entries.chunked(4).forEach { rowItems ->
                        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            rowItems.forEach { (tf, dir) ->
                                val c = when (dir) {
                                    "BULLISH" -> BullEmerald
                                    "BEARISH" -> BearCrimson
                                    else -> TextMuted
                                }
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .background(ElevatedPanel, RoundedCornerShape(8.dp))
                                        .border(1.dp, c.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                                        .padding(6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(tf.uppercase(), style = MaterialTheme.typography.labelSmall, color = TextPrimary)
                                    Text(dir, style = MaterialTheme.typography.labelSmall, color = c)
                                }
                            }
                        }
                    }
                }
            }

            // Hybrid Model Votes + Supporting Indicators
            item {
                TerminalCard {
                    Text("MODEL & FACTOR VOTES (CALIBRATED)", style = MaterialTheme.typography.labelMedium, color = QuantCyan)
                    Spacer(Modifier.height(8.dp))
                    sig.modelVotes.forEach { vote ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(vote.modelName, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                                Text("${vote.category} • Raw: ${"%.2f".format(Locale.US, vote.rawScore)}", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                            }
                            Text(
                                text = "${"%.1f".format(Locale.US, vote.calibratedProbability * 100)}%",
                                style = MaterialTheme.typography.labelLarge,
                                color = TextPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                            SignalBadge(vote.direction)
                        }
                    }
                    if (sig.supportingIndicators.isNotEmpty()) {
                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = GlassStroke)
                        Text("SUPPORTING INDICATORS", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                        Spacer(Modifier.height(4.dp))
                        sig.supportingIndicators.forEach { ind ->
                            Text("• $ind", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onOpenRiskCalculator,
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("signal_to_risk_button"),
                        border = BorderStroke(1.dp, QuantCyan.copy(alpha = 0.6f))
                    ) {
                        Text("Size Position in Risk Calculator", color = QuantCyan)
                    }
                }
            }
        }
    }
}

// ============================================================================
// 4. ADVANCED CHART ANALYSIS
// ============================================================================
@Composable
fun ChartAnalysisScreen(
    state: TerminalUiState,
    pivotLength: Int,
    onSelectAsset: (AssetSpec) -> Unit,
    onSelectTimeframe: (Timeframe) -> Unit,
    onSelectChartSize: (ChartSizePreset) -> Unit,
    onSelectPivotLength: (Int) -> Unit,
    onUpdateOverlays: ((ChartOverlayConfig) -> ChartOverlayConfig) -> Unit
) {
    var visibleBarCount by remember { mutableIntStateOf(64) }
    var subChartMode by remember { mutableStateOf("RSI") }

    val quote = state.activeQuote
    val snap = quote?.indicatorSnapshot
    val ov = state.chartOverlayConfig

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("${state.selectedAsset.displayName} Chart", style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
                    Text("Drag to pan • Tap bar for OHLC • ${visibleBarCount} bars visible", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                }
                SignalBadge(state.activeSignal?.action ?: SignalAction.HOLD)
            }
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(DEFAULT_ASSET_UNIVERSE, key = { it.symbol }) { asset ->
                    FilterChip(
                        selected = asset.symbol == state.selectedAsset.symbol,
                        onClick = { onSelectAsset(asset) },
                        label = { Text(asset.displayName) }
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Timeframe.entries.forEach { tf ->
                    FilterChip(
                        selected = tf == state.selectedTimeframe,
                        onClick = { onSelectTimeframe(tf) },
                        label = { Text(tf.label) }
                    )
                }
            }
        }

        // Chart Size Presets + Bar Zoom Controls
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ChartSizePreset.entries.forEach { preset ->
                        FilterChip(
                            selected = state.chartSizePreset == preset,
                            onClick = { onSelectChartSize(preset) },
                            modifier = Modifier.testTag("chart_size_${preset.name.lowercase()}"),
                            label = { Text("${preset.label} (${preset.heightDp}dp)", style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { visibleBarCount = (visibleBarCount - 16).coerceAtLeast(24) },
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("chart_zoom_in")
                    ) {
                        Icon(Icons.Default.ZoomIn, contentDescription = "Zoom in candles", tint = QuantCyan)
                    }
                    IconButton(
                        onClick = { visibleBarCount = (visibleBarCount + 16).coerceAtMost(140) },
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("chart_zoom_out")
                    ) {
                        Icon(Icons.Default.ZoomOut, contentDescription = "Zoom out candles", tint = QuantCyan)
                    }
                }
            }
        }

        item {
            CandlestickChartCanvas(
                candles = quote?.candles.orEmpty(),
                series = quote?.indicatorSeries,
                snapshot = snap,
                activeSignal = state.activeSignal,
                fourHourSr = state.fourHourSr,
                overlays = ov,
                chartHeightDp = state.chartSizePreset.heightDp,
                visibleBarCount = visibleBarCount,
                decimals = state.selectedAsset.decimals
            )
        }

        // Selectable ICT/SMC & Indicator Overlays (Section L + PA Trendlines + 4H S/R + Triangle)
        item {
            Text("PRICE ACTION + TRENDLINE SIGNALS (PIVOT = $pivotLength)", style = MaterialTheme.typography.labelMedium, color = BullEmerald)
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(selected = ov.showPaStructure, onClick = { onUpdateOverlays { it.copy(showPaStructure = !it.showPaStructure) } }, label = { Text("PA Structure (HH/HL)") })
                FilterChip(selected = ov.showPaTrendlines, onClick = { onUpdateOverlays { it.copy(showPaTrendlines = !it.showPaTrendlines) } }, label = { Text("PA Trendlines") })
                FilterChip(selected = ov.showPaSignals, onClick = { onUpdateOverlays { it.copy(showPaSignals = !it.showPaSignals) } }, label = { Text("PA Buy/Sell") })
                listOf(2, 3, 5, 8, 10, 14).forEach { len ->
                    FilterChip(
                        selected = pivotLength == len,
                        onClick = { onSelectPivotLength(len) },
                        modifier = Modifier.testTag("pivot_len_$len"),
                        label = { Text("Pivot $len", style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("SELECTABLE ICT & INDICATOR OVERLAYS", style = MaterialTheme.typography.labelMedium, color = QuantCyan)
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(selected = ov.show4hSupportResistance, onClick = { onUpdateOverlays { it.copy(show4hSupportResistance = !it.show4hSupportResistance) } }, label = { Text("4H S/R") })
                FilterChip(selected = ov.showTrianglePattern, onClick = { onUpdateOverlays { it.copy(showTrianglePattern = !it.showTrianglePattern) } }, label = { Text("Triangle") })
                FilterChip(selected = ov.showBullishOb, onClick = { onUpdateOverlays { it.copy(showBullishOb = !it.showBullishOb) } }, label = { Text("Bull OB") })
                FilterChip(selected = ov.showBearishOb, onClick = { onUpdateOverlays { it.copy(showBearishOb = !it.showBearishOb) } }, label = { Text("Bear OB") })
                FilterChip(selected = ov.showBreakerBlocks, onClick = { onUpdateOverlays { it.copy(showBreakerBlocks = !it.showBreakerBlocks) } }, label = { Text("Breaker") })
                FilterChip(selected = ov.showBullishFvg, onClick = { onUpdateOverlays { it.copy(showBullishFvg = !it.showBullishFvg) } }, label = { Text("Bull FVG") })
                FilterChip(selected = ov.showBearishFvg, onClick = { onUpdateOverlays { it.copy(showBearishFvg = !it.showBearishFvg) } }, label = { Text("Bear FVG") })
                FilterChip(selected = ov.showInverseFvg, onClick = { onUpdateOverlays { it.copy(showInverseFvg = !it.showInverseFvg) } }, label = { Text("IFVG") })
            }
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(selected = ov.showBsl, onClick = { onUpdateOverlays { it.copy(showBsl = !it.showBsl) } }, label = { Text("BSL") })
                FilterChip(selected = ov.showSsl, onClick = { onUpdateOverlays { it.copy(showSsl = !it.showSsl) } }, label = { Text("SSL") })
                FilterChip(selected = ov.showEqualHighLow, onClick = { onUpdateOverlays { it.copy(showEqualHighLow = !it.showEqualHighLow) } }, label = { Text("EQH/EQL") })
                FilterChip(selected = ov.showLiquiditySweeps, onClick = { onUpdateOverlays { it.copy(showLiquiditySweeps = !it.showLiquiditySweeps) } }, label = { Text("Sweeps") })
                FilterChip(selected = ov.showBosChochMss, onClick = { onUpdateOverlays { it.copy(showBosChochMss = !it.showBosChochMss) } }, label = { Text("BOS/CHoCH/MSS") })
                FilterChip(selected = ov.showPremiumDiscount, onClick = { onUpdateOverlays { it.copy(showPremiumDiscount = !it.showPremiumDiscount) } }, label = { Text("Prem/Disc") })
                FilterChip(selected = ov.showNoTradeZones, onClick = { onUpdateOverlays { it.copy(showNoTradeZones = !it.showNoTradeZones) } }, label = { Text("No-Trade Zone") })
            }
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(selected = ov.showAsianSession, onClick = { onUpdateOverlays { it.copy(showAsianSession = !it.showAsianSession) } }, label = { Text("Asian") })
                FilterChip(selected = ov.showLondonSession, onClick = { onUpdateOverlays { it.copy(showLondonSession = !it.showLondonSession) } }, label = { Text("London") })
                FilterChip(selected = ov.showNySession, onClick = { onUpdateOverlays { it.copy(showNySession = !it.showNySession) } }, label = { Text("New York") })
                FilterChip(selected = ov.showPdhPdl, onClick = { onUpdateOverlays { it.copy(showPdhPdl = !it.showPdhPdl) } }, label = { Text("PDH/PDL") })
                FilterChip(selected = ov.showPwhPwl, onClick = { onUpdateOverlays { it.copy(showPwhPwl = !it.showPwhPwl) } }, label = { Text("PWH/PWL") })
                FilterChip(selected = ov.showEntrySlTp, onClick = { onUpdateOverlays { it.copy(showEntrySlTp = !it.showEntrySlTp) } }, label = { Text("Entry/SL/TP") })
                FilterChip(selected = ov.showEma, onClick = { onUpdateOverlays { it.copy(showEma = !it.showEma) } }, label = { Text("EMAs") })
                FilterChip(selected = ov.showBollinger, onClick = { onUpdateOverlays { it.copy(showBollinger = !it.showBollinger) } }, label = { Text("Bollinger") })
                FilterChip(selected = ov.showVwap, onClick = { onUpdateOverlays { it.copy(showVwap = !it.showVwap) } }, label = { Text("VWAP") })
            }
        }

        // Sub-Chart Oscillator
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("RSI", "MACD", "STOCH").forEach { mode ->
                    FilterChip(
                        selected = subChartMode == mode,
                        onClick = { subChartMode = mode },
                        label = { Text(mode) }
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            OscillatorSubChartCanvas(
                candles = quote?.candles.orEmpty(),
                series = quote?.indicatorSeries,
                mode = subChartMode
            )
        }

        // Price Action + Trendline Signals Telemetry Card
        snap?.priceActionTrendline?.let { pa ->
            item {
                val dec = state.selectedAsset.decimals
                TerminalCard(borderColor = QuantCyan.copy(alpha = 0.5f)) {
                    Text("PRICE ACTION + TRENDLINE SIGNALS (PIVOT LENGTH = ${pa.pivotLength})", style = MaterialTheme.typography.labelMedium, color = QuantCyan)
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        MetricTile("Last High (${pa.lastHighLabel ?: "—"})", formatPrice(pa.lastHigh, dec), BearCrimson)
                        MetricTile("Prev High", formatPrice(pa.prevHigh, dec), TextSecondary)
                        MetricTile("Last Low (${pa.lastLowLabel ?: "—"})", formatPrice(pa.lastLow, dec), BullEmerald)
                        MetricTile("Prev Low", formatPrice(pa.prevLow, dec), TextSecondary)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Resistance Trendline: ${formatPrice(pa.resistanceTrendline?.projectedCurrentPrice, dec)} • Support Trendline: ${formatPrice(pa.supportTrendline?.projectedCurrentPrice, dec)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary
                    )
                    Text(
                        text = buildString {
                            append("Active Bar Triggers: ")
                            val triggers = listOfNotNull(
                                if (pa.latestBuySignal) "BUY (Bullish Structure Breakout)" else null,
                                if (pa.latestSellSignal) "SELL (Bearish Structure Breakdown)" else null,
                                if (pa.latestBearTrendBreak) "Resistance Trendline Break ↑" else null,
                                if (pa.latestBullTrendBreak) "Support Trendline Break ↓" else null
                            )
                            append(triggers.ifEmpty { listOf("No new crossover on latest candle") }.joinToString(" • "))
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (pa.latestBuySignal || pa.latestBearTrendBreak) BullEmerald else if (pa.latestSellSignal || pa.latestBullTrendBreak) BearCrimson else TextSecondary
                    )
                }
            }
        }

        // 4-Hour Support & Resistance + Triangle Pattern Telemetry Card
        item {
            TerminalCard {
                Text("4-HOUR (4H) SUPPORT & RESISTANCE + TRIANGLE PATTERN", style = MaterialTheme.typography.labelMedium, color = QuantCyan)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "4H Supports (${state.fourHourSr.candleCount} 4H bars): " +
                        (state.fourHourSr.supports.takeIf { it.isNotEmpty() }?.joinToString { formatPrice(it, state.selectedAsset.decimals) } ?: "Collecting 4H swings"),
                    style = MaterialTheme.typography.bodySmall,
                    color = BullEmerald
                )
                Text(
                    text = "4H Resistances: " +
                        (state.fourHourSr.resistances.takeIf { it.isNotEmpty() }?.joinToString { formatPrice(it, state.selectedAsset.decimals) } ?: "Collecting 4H swings"),
                    style = MaterialTheme.typography.bodySmall,
                    color = BearCrimson
                )
                Spacer(Modifier.height(6.dp))
                val tri = snap?.trianglePattern
                if (tri != null) {
                    Text(
                        text = "Triangle Detected: ${tri.patternType.replace("_", " ")} • ${tri.breakoutDirection} (Conf ${"%.0f".format(Locale.US, tri.confidence * 100)}%)",
                        style = MaterialTheme.typography.labelMedium,
                        color = QuantCyan
                    )
                    Text(
                        text = "Apex Ref: ${formatPrice(tri.apexPrice, state.selectedAsset.decimals)} • Upper ${formatPrice(tri.upperStartPrice, state.selectedAsset.decimals)}→${formatPrice(tri.upperEndPrice, state.selectedAsset.decimals)} • Lower ${formatPrice(tri.lowerStartPrice, state.selectedAsset.decimals)}→${formatPrice(tri.lowerEndPrice, state.selectedAsset.decimals)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                } else {
                    Text("Triangle Pattern: No converging ascending/descending/symmetrical triangle on recent window.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                }
            }
        }

        if (snap != null) {
            item {
                NoTradingZoneBanner(status = snap.noTradingZone, decimals = state.selectedAsset.decimals)
            }
            item {
                TradingSessionsCard(sessions = snap.sessions, decimals = state.selectedAsset.decimals)
            }
            item {
                TerminalCard {
                    Text("SMC, LIQUIDITY & PRICE ACTION TELEMETRY", style = MaterialTheme.typography.labelMedium, color = QuantCyan)
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        MetricTile("RSI(14)", "%.1f".format(Locale.US, snap.rsi14), TextPrimary)
                        MetricTile("ADX(14)", "%.1f".format(Locale.US, snap.adx14), QuantCyan)
                        MetricTile("ATR(14)", formatPrice(snap.atr14, state.selectedAsset.decimals), HoldAmber)
                        MetricTile("Vol Ratio", "${"%.2f".format(Locale.US, snap.volumeRatio)}x", TextPrimary)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Valid OBs: ${snap.orderBlocks.count { it.isValid }} / ${snap.orderBlocks.size} • Open FVGs: ${snap.fairValueGapZones.count { !it.filled }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = QuantCyan
                    )
                    Text("Breakout Status: ${snap.breakoutStatus}", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    Text(
                        text = "Candlesticks: ${snap.candlestickPatterns.ifEmpty { listOf("No reversal pattern on last bar") }.joinToString(", ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    snap.premiumDiscount?.let { pd ->
                        Text(
                            text = "Dealing Range: ${pd.currentZone} (${"%.1f".format(Locale.US, pd.currentPositionPct)}%) • OTE ${formatPrice(pd.oteLow, state.selectedAsset.decimals)}–${formatPrice(pd.oteHigh, state.selectedAsset.decimals)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = HoldAmber
                        )
                    }
                }
            }
        }
        item {
            TradingNewsCard(
                assetName = state.selectedAsset.displayName,
                news = state.marketNews,
                isLoading = state.isLoadingNews
            )
        }
    }
}

// ============================================================================
// 5. SIGNAL HISTORY
// ============================================================================
@Composable
fun SignalHistoryScreen(
    records: List<SignalRecordEntity>,
    onUpdateOutcome: (String, String) -> Unit,
    onClearHistory: () -> Unit
) {
    var actionFilter by remember { mutableStateOf<String?>(null) }
    val filtered = remember(records, actionFilter) {
        if (actionFilter == null) records else records.filter { it.action == actionFilter }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Signal History Audit Log", style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
                Text("${records.size} recorded signals for post-evaluation", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
            IconButton(
                onClick = onClearHistory,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("clear_history_button")
            ) {
                Icon(Icons.Default.DeleteSweep, contentDescription = "Clear history", tint = BearCrimson)
            }
        }

        Row(modifier = Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(null to "All", "BUY" to "BUY", "SELL" to "SELL", "HOLD" to "HOLD").forEach { (key, label) ->
                FilterChip(selected = actionFilter == key, onClick = { actionFilter = key }, label = { Text(label) })
            }
        }

        if (filtered.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No signals recorded yet.", color = TextMuted)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(filtered, key = { it.signalId }) { rec ->
                    val action = runCatching { SignalAction.valueOf(rec.action) }.getOrDefault(SignalAction.HOLD)
                    TerminalCard {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column {
                                Text("${rec.assetName} • ${rec.timeframe}", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                Text(formatUtcTime(rec.generatedAtMillis), style = MaterialTheme.typography.labelSmall, color = TextMuted)
                            }
                            SignalBadge(action)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Entry ${formatPrice(rec.entryPrice, 4)} | SL ${formatPrice(rec.stopLoss, 4)} | TP ${formatPrice(rec.takeProfit, 4)} | Conf ${"%.1f".format(Locale.US, rec.calibratedConfidence * 100)}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(rec.rationale, style = MaterialTheme.typography.bodySmall, color = TextMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (action != SignalAction.HOLD) {
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("OPEN", "WIN", "LOSS").forEach { status ->
                                    FilterChip(
                                        selected = rec.outcomeStatus == status,
                                        onClick = { onUpdateOutcome(rec.signalId, status) },
                                        label = { Text(status, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
