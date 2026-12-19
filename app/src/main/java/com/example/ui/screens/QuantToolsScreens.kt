package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.local.AlertNotificationEntity
import com.example.data.model.AssetSpec
import com.example.data.model.DEFAULT_ASSET_UNIVERSE
import com.example.data.model.SignalAction
import com.example.data.model.UserSettings
import com.example.ui.TerminalUiState
import com.example.ui.components.LineCurveCanvas
import com.example.ui.components.SignalBadge
import com.example.ui.components.TerminalCard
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
// TERMINAL HUB (Navigates cleanly to Screens 5-18)
// ============================================================================
@Composable
fun TerminalHubScreen(
    unreadAlertsCount: Int,
    historyCount: Int,
    isBackendReachable: Boolean,
    onNavigate: (String) -> Unit
) {
    val ictModules = listOf(
        Triple("11. ICT / SMC Dashboard", "Order blocks, FVGs, liquidity, OTE, 4H S/R & AI check", QuantRoutes.ICT_DASHBOARD) to Icons.Default.Assessment,
        Triple("12. Liquidity & OB Scanner", "Inspect OB/Breaker/Mitigation zones & sweeps vs breakouts", QuantRoutes.LIQUIDITY_OB_SCANNER) to Icons.Default.Radar,
        Triple("13. 15-Minute FVG Scanner", "15m FVG + sweep + MSS + HTF alignment & entry/SL/TP", QuantRoutes.FVG_15M_SCANNER) to Icons.Default.Assessment,
        Triple("14. No-Trade Zone Monitor", "Chop, news uncertainty, weak OBs & HOLD protection", QuantRoutes.NO_TRADE_MONITOR) to Icons.Default.Warning,
        Triple("15. Trading Sessions (Warsaw)", "Asian, London & NY Kill Zones, DST countdowns & sweeps", QuantRoutes.SESSION_DASHBOARD) to Icons.Default.CheckCircle,
        Triple("18. Multi-Timeframe Structure", "All 8 timeframes (1w to 1m) BOS/CHoCH/MSS & HTF hierarchy", QuantRoutes.MTF_STRUCTURE) to Icons.Default.Assessment
    )

    val macroModules = listOf(
        Triple("16. Live Trading News", "Verified RSS feeds, good-news emergency alerts & sentiment", QuantRoutes.LIVE_NEWS) to Icons.Default.Notifications,
        Triple("17. Economic Calendar", "CPI, NFP, Fed/ECB rates, forecast vs actual & release risk", QuantRoutes.ECONOMIC_CALENDAR) to Icons.Default.History
    )

    val quantModules = listOf(
        Triple("Market Scanner", "Rank multi-market setups passing quality filters", QuantRoutes.MARKET_SCANNER) to Icons.Default.Radar,
        Triple("Risk Calculator", "ATR stop-loss, position sizing & daily risk guard", QuantRoutes.RISK_CALCULATOR) to Icons.Default.Calculate,
        Triple("Model Performance", "Walk-forward CV, Brier calibration & backtests", QuantRoutes.MODEL_PERFORMANCE) to Icons.Default.Assessment,
        Triple("Signal History", "$historyCount signals archived for audit", QuantRoutes.SIGNAL_HISTORY) to Icons.Default.History,
        Triple("Notifications", if (unreadAlertsCount > 0) "$unreadAlertsCount unread signal, news & risk alerts" else "Signal, emergency news & volatility alert feed", QuantRoutes.NOTIFICATIONS) to Icons.Default.Notifications,
        Triple("Settings", if (isBackendReachable) "FastAPI Backend Connected" else "Configure backend URL, news filters & sessions", QuantRoutes.SETTINGS) to Icons.Default.Settings
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text("Quant Terminal Modules", style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
            Text("ICT/SMC intelligence, live macro news, validation & risk controls", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
        item {
            Text("ICT & SMART MONEY WORKSPACE", style = MaterialTheme.typography.labelMedium, color = QuantCyan)
        }
        items(ictModules) { (meta, icon) ->
            HubModuleCard(meta.first, meta.second, meta.third, icon, onNavigate)
        }
        item {
            Spacer(Modifier.height(4.dp))
            Text("LIVE NEWS & ECONOMIC CALENDAR", style = MaterialTheme.typography.labelMedium, color = BullEmerald)
        }
        items(macroModules) { (meta, icon) ->
            HubModuleCard(meta.first, meta.second, meta.third, icon, onNavigate)
        }
        item {
            Spacer(Modifier.height(4.dp))
            Text("QUANT ENGINE & SYSTEM", style = MaterialTheme.typography.labelMedium, color = TextMuted)
        }
        items(quantModules) { (meta, icon) ->
            HubModuleCard(meta.first, meta.second, meta.third, icon, onNavigate)
        }
    }
}

@Composable
private fun HubModuleCard(
    title: String,
    subtitle: String,
    route: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onNavigate: (String) -> Unit
) {
    TerminalCard(
        modifier = Modifier.testTag("hub_${route}"),
        onClick = { onNavigate(route) }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(ElevatedPanel),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = title, tint = QuantCyan)
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
        }
    }
}

// ============================================================================
// 6. MODEL PERFORMANCE & BACKTESTING DASHBOARD
// ============================================================================
@Composable
fun ModelPerformanceScreen(
    state: TerminalUiState,
    onSelectAsset: (AssetSpec) -> Unit,
    onRefreshEvaluation: () -> Unit
) {
    val wf = state.walkForwardMetrics
    val bt = state.backtestReport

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
                    Text("Model Performance & Backtest", style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
                    Text("Out-of-sample walk-forward validation only", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
                Button(
                    onClick = onRefreshEvaluation,
                    modifier = Modifier.height(48.dp).testTag("refresh_model_eval"),
                    colors = ButtonDefaults.buttonColors(containerColor = QuantCyan, contentColor = ObsidianBg)
                ) {
                    Text("Re-Evaluate", fontWeight = FontWeight.Bold)
                }
            }
        }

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

        if (wf != null) {
            item {
                TerminalCard(borderColor = if (wf.modelPassedValidation) BullEmerald.copy(alpha = 0.5f) else HoldAmber.copy(alpha = 0.5f)) {
                    Text("WALK-FORWARD VALIDATION (${wf.symbol} • ${wf.timeframe})", style = MaterialTheme.typography.labelMedium, color = QuantCyan)
                    Spacer(Modifier.height(4.dp))
                    Text(wf.validationMethod, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    Spacer(Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        StatCol("OOS Accuracy", "${"%.1f".format(Locale.US, wf.outOfSampleAccuracy * 100)}%")
                        StatCol("Brier Score", "%.3f".format(Locale.US, wf.brierScore))
                        StatCol("Log Loss", "%.3f".format(Locale.US, wf.logLoss))
                        StatCol("Drift PSI", "%.3f".format(Locale.US, wf.driftPsi))
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Regime: ${wf.regime} • Drift Detected: ${if (wf.isDriftDetected) "YES (Degraded)" else "NO"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (wf.isDriftDetected) BearCrimson else BullEmerald
                    )
                    Text(wf.note, style = MaterialTheme.typography.bodySmall, color = TextMuted)
                }
            }

            item {
                TerminalCard {
                    Text("CALIBRATION RELIABILITY CURVE (OBSERVED VS PREDICTED)", style = MaterialTheme.typography.labelMedium, color = QuantCyan)
                    Spacer(Modifier.height(8.dp))
                    LineCurveCanvas(
                        values = wf.calibrationCurve.map { it.observedFreq },
                        lineColor = BullEmerald,
                        referenceDiagonal = true
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("FEATURE IMPORTANCE (WALK-FORWARD)", style = MaterialTheme.typography.labelMedium, color = QuantCyan)
                    Spacer(Modifier.height(6.dp))
                    wf.featureImportance.forEach { (feat, imp) ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(feat, style = MaterialTheme.typography.labelSmall, color = TextSecondary, modifier = Modifier.width(100.dp))
                            LinearProgressIndicator(
                                progress = { imp.toFloat().coerceIn(0f, 1f) },
                                modifier = Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)),
                                color = IndigoAccent,
                                trackColor = ElevatedPanel
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("${"%.1f".format(Locale.US, imp * 100)}%", style = MaterialTheme.typography.labelSmall, color = TextPrimary)
                        }
                    }
                }
            }
        }

        if (bt != null) {
            item {
                TerminalCard {
                    Text("UNSEEN PERIOD BACKTEST (WITH SPREAD, FEE & SLIPPAGE)", style = MaterialTheme.typography.labelMedium, color = QuantCyan)
                    Spacer(Modifier.height(8.dp))
                    LineCurveCanvas(
                        values = bt.equityCurve.map { it.equity },
                        lineColor = QuantCyan
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        StatCol("Return", "${"%.2f".format(Locale.US, bt.totalReturnPct)}%")
                        StatCol("Win Rate", "${"%.1f".format(Locale.US, bt.winRate * 100)}%")
                        StatCol("Profit Factor", "%.2f".format(Locale.US, bt.profitFactor))
                        StatCol("Max DD", "${"%.2f".format(Locale.US, bt.maxDrawdownPct)}%")
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        StatCol("Trades", "${bt.totalTrades}")
                        StatCol("Sharpe", "%.2f".format(Locale.US, bt.sharpeRatio))
                        StatCol("Sortino", "%.2f".format(Locale.US, bt.sortinoRatio))
                        StatCol("Expectancy", "$${"%.2f".format(Locale.US, bt.expectancyUsd)}")
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(bt.outOfSampleNote, style = MaterialTheme.typography.bodySmall, color = TextMuted)
                }
            }
        }
    }
}

@Composable
private fun StatCol(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = TextMuted)
        Text(value, style = MaterialTheme.typography.labelLarge, color = TextPrimary)
    }
}

// ============================================================================
// 7. RISK MANAGEMENT CALCULATOR
// ============================================================================
@Composable
fun RiskCalculatorScreen(
    state: TerminalUiState,
    settings: UserSettings,
    onCalculate: (Double, Double, Double, Double, Double, Double, Double, Double, Double, Double, SignalAction) -> Unit
) {
    val defaultEntry = state.activeQuote?.lastPrice ?: state.activeSignal?.entryReferencePrice ?: 100.0
    val defaultAtr = state.activeQuote?.indicatorSnapshot?.atr14 ?: (defaultEntry * 0.01)

    var balanceStr by remember(settings.accountBalance) { mutableStateOf(settings.accountBalance.toString()) }
    var riskPctStr by remember(settings.riskPerTradePct) { mutableStateOf(settings.riskPerTradePct.toString()) }
    var dailyRiskStr by remember { mutableStateOf("0.5") }
    var currentDdStr by remember { mutableStateOf("1.5") }
    var entryStr by remember(defaultEntry) { mutableStateOf("%.4f".format(Locale.US, defaultEntry)) }
    var atrStr by remember(defaultAtr) { mutableStateOf("%.4f".format(Locale.US, defaultAtr)) }
    var atrMultStr by remember { mutableStateOf("1.5") }
    var rrStr by remember(settings.minRiskRewardRatio) { mutableStateOf(settings.minRiskRewardRatio.toString()) }
    var direction by remember { mutableStateOf(SignalAction.BUY) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Risk & Position Size Calculator", style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
            Text("ATR-calibrated stop-loss, R:R, and drawdown guardrails", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }

        item {
            TerminalCard {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = direction == SignalAction.BUY, onClick = { direction = SignalAction.BUY }, label = { Text("LONG (BUY)") })
                    FilterChip(selected = direction == SignalAction.SELL, onClick = { direction = SignalAction.SELL }, label = { Text("SHORT (SELL)") })
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RiskField("Account ($)", balanceStr, { balanceStr = it }, Modifier.weight(1f))
                    RiskField("Risk / Trade %", riskPctStr, { riskPctStr = it }, Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RiskField("Entry Price", entryStr, { entryStr = it }, Modifier.weight(1f))
                    RiskField("ATR(14)", atrStr, { atrStr = it }, Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RiskField("ATR Mult", atrMultStr, { atrMultStr = it }, Modifier.weight(1f))
                    RiskField("Target R:R", rrStr, { rrStr = it }, Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RiskField("Used Daily Risk %", dailyRiskStr, { dailyRiskStr = it }, Modifier.weight(1f))
                    RiskField("Current DD %", currentDdStr, { currentDdStr = it }, Modifier.weight(1f))
                }
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        onCalculate(
                            balanceStr.toDoubleOrNull() ?: 10000.0,
                            riskPctStr.toDoubleOrNull() ?: 1.0,
                            settings.maxDailyRiskPct,
                            dailyRiskStr.toDoubleOrNull() ?: 0.0,
                            currentDdStr.toDoubleOrNull() ?: 0.0,
                            settings.maxDrawdownPct,
                            entryStr.toDoubleOrNull() ?: defaultEntry,
                            atrStr.toDoubleOrNull() ?: defaultAtr,
                            atrMultStr.toDoubleOrNull() ?: 1.5,
                            rrStr.toDoubleOrNull() ?: 2.0,
                            direction
                        )
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("calculate_risk_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = QuantCyan, contentColor = ObsidianBg)
                ) {
                    Text("Compute Position Plan", fontWeight = FontWeight.Bold)
                }
            }
        }

        state.riskResult?.let { res ->
            item {
                TerminalCard(borderColor = QuantCyan.copy(alpha = 0.5f)) {
                    Text("POSITION SIZING OUTPUT", style = MaterialTheme.typography.labelMedium, color = QuantCyan)
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        StatCol("Risk ($)", "$${"%.2f".format(Locale.US, res.riskAmountUsd)}")
                        StatCol("Units", "%.4f".format(Locale.US, res.recommendedPositionUnits))
                        StatCol("Notional", "$${"%.2f".format(Locale.US, res.positionNotionalUsd)}")
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        StatCol("ATR Stop-Loss", formatPrice(res.stopLossPrice, state.selectedAsset.decimals))
                        StatCol("Take-Profit", formatPrice(res.takeProfitPrice, state.selectedAsset.decimals))
                        StatCol("Daily Left", "${"%.2f".format(Locale.US, res.remainingDailyRiskPct)}%")
                    }
                    Spacer(Modifier.height(10.dp))
                    res.warnings.forEach { w ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                            Icon(Icons.Default.Warning, contentDescription = null, tint = HoldAmber, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(w, style = MaterialTheme.typography.bodySmall, color = HoldAmber)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RiskField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = QuantCyan,
            unfocusedBorderColor = GlassStroke,
            focusedTextColor = TextPrimary,
            unfocusedTextColor = TextPrimary
        ),
        modifier = modifier
    )
}

// ============================================================================
// 8. MARKET SCANNER
// ============================================================================
@Composable
fun MarketScannerScreen(
    state: TerminalUiState,
    onSelectAsset: (AssetSpec) -> Unit,
    onOpenSignalCenter: () -> Unit,
    onRefresh: () -> Unit
) {
    val ranked = remember(state.watchlistQuotes) {
        state.watchlistQuotes.sortedWith(
            compareByDescending<com.example.data.model.MarketQuote> { it.latestSignal != SignalAction.HOLD }
                .thenByDescending { it.calibratedConfidence }
                .thenByDescending { it.adx14 ?: 0.0 }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("Multi-Market Scanner", style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
                    Text("Ranked by trend ADX, regime health & directional bias", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
                OutlinedButton(onClick = onRefresh, modifier = Modifier.height(48.dp).testTag("scanner_refresh")) {
                    Text("Scan", color = QuantCyan)
                }
            }
        }

        items(ranked, key = { it.asset.symbol }) { q ->
            TerminalCard(
                onClick = {
                    onSelectAsset(q.asset)
                    onOpenSignalCenter()
                }
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${q.asset.displayName} (${q.asset.marketType.label})", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text(
                            text = "Regime: ${q.regime} • Breakout: ${q.indicatorSnapshot?.breakoutStatus ?: "—"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        Text(
                            text = "RSI ${q.rsi14?.let { "%.1f".format(Locale.US, it) } ?: "—"} • ADX ${q.adx14?.let { "%.1f".format(Locale.US, it) } ?: "—"} • Conf ${"%.0f".format(Locale.US, q.calibratedConfidence * 100)}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = QuantCyan
                        )
                    }
                    SignalBadge(q.latestSignal)
                }
            }
        }
    }
}

// ============================================================================
// 9. NOTIFICATIONS
// ============================================================================
@Composable
fun NotificationsScreen(
    alerts: List<AlertNotificationEntity>,
    onMarkRead: (String) -> Unit,
    onMarkAllRead: () -> Unit,
    onClearAll: () -> Unit
) {
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .padding(16.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Signal & Risk Alerts", style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onMarkAllRead, modifier = Modifier.height(48.dp)) { Text("Read All", color = QuantCyan) }
                OutlinedButton(onClick = onClearAll, modifier = Modifier.height(48.dp)) { Text("Clear", color = BearCrimson) }
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("enable_push_alerts_button")
            ) {
                Icon(Icons.Default.Notifications, contentDescription = null, tint = QuantCyan)
                Spacer(Modifier.width(8.dp))
                Text("Enable Android System Alert Notifications", color = TextPrimary)
            }
        }

        Spacer(Modifier.height(10.dp))

        if (alerts.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No active alerts or risk warnings yet.", color = TextMuted)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(alerts, key = { it.alertId }) { alert ->
                    val color = when (alert.severity) {
                        "EMERGENCY" -> BullEmerald
                        "WARNING" -> HoldAmber
                        else -> QuantCyan
                    }
                    val iconVec = when (alert.severity) {
                        "EMERGENCY" -> Icons.Default.Campaign
                        "WARNING" -> Icons.Default.Warning
                        else -> Icons.Default.CheckCircle
                    }
                    TerminalCard(
                        borderColor = if (!alert.isRead || alert.severity == "EMERGENCY") color.copy(alpha = 0.7f) else GlassStroke,
                        onClick = { onMarkRead(alert.alertId) }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = iconVec,
                                contentDescription = alert.severity,
                                tint = color,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(alert.title, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(alert.message, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        Spacer(Modifier.height(4.dp))
                        Text(formatUtcTime(alert.createdAtMillis), style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    }
                }
            }
        }
    }
}

// ============================================================================
// 10. SETTINGS
// ============================================================================
@Composable
fun SettingsScreen(
    settings: UserSettings,
    isBackendReachable: Boolean,
    statusBanner: String?,
    userEmail: String? = null,
    userDisplayName: String? = null,
    isCloudSyncActive: Boolean = false,
    onSignOut: () -> Unit = {},
    onUpdateSettings: ((UserSettings) -> UserSettings) -> Unit,
    onTestBackend: (String) -> Unit
) {
    var backendUrlInput by remember(settings.backendUrl) { mutableStateOf(settings.backendUrl) }
    var minRrInput by remember(settings.minRiskRewardRatio) { mutableStateOf(settings.minRiskRewardRatio.toString()) }
    var maxDailyRiskInput by remember(settings.maxDailyRiskPct) { mutableStateOf(settings.maxDailyRiskPct.toString()) }
    var maxDdInput by remember(settings.maxDrawdownPct) { mutableStateOf(settings.maxDrawdownPct.toString()) }
    var preNewsInput by remember(settings.preNewsRestrictionMinutes) { mutableStateOf(settings.preNewsRestrictionMinutes.toString()) }
    var postNewsInput by remember(settings.postNewsRestrictionMinutes) { mutableStateOf(settings.postNewsRestrictionMinutes.toString()) }
    var asianStartInput by remember(settings.asianStartUtcHour) { mutableStateOf(settings.asianStartUtcHour.toString()) }
    var asianEndInput by remember(settings.asianEndUtcHour) { mutableStateOf(settings.asianEndUtcHour.toString()) }
    var londonStartInput by remember(settings.londonStartUtcHour) { mutableStateOf(settings.londonStartUtcHour.toString()) }
    var londonEndInput by remember(settings.londonEndUtcHour) { mutableStateOf(settings.londonEndUtcHour.toString()) }
    var nyStartInput by remember(settings.nyStartUtcHour) { mutableStateOf(settings.nyStartUtcHour.toString()) }
    var nyEndInput by remember(settings.nyEndUtcHour) { mutableStateOf(settings.nyEndUtcHour.toString()) }
    var pivotLengthInput by remember(settings.pivotLength) { mutableStateOf(settings.pivotLength.toString()) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Terminal Settings", style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
            Text("Configure account sync, FastAPI engine, quality gates, news restrictions & session windows", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }

        item {
            TerminalCard(borderColor = if (isCloudSyncActive) BullEmerald.copy(alpha = 0.5f) else GlassStroke) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.CloudSync, contentDescription = null, tint = QuantCyan, modifier = Modifier.size(18.dp))
                    Text("ACCOUNT & FIREBASE CLOUD SYNC", style = MaterialTheme.typography.labelMedium, color = QuantCyan)
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(
                        imageVector = Icons.Default.AccountCircle,
                        contentDescription = "Google Account",
                        tint = QuantCyan,
                        modifier = Modifier.size(36.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = userDisplayName?.takeIf { it.isNotBlank() } ?: "Google Trader",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary
                        )
                        Text(
                            text = userEmail?.takeIf { it.isNotBlank() } ?: "Authenticated via Google Sign-In",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        Text(
                            text = if (isCloudSyncActive) "Cloud Firestore Sync: Active" else "Cloud Firestore Sync: Connecting…",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isCloudSyncActive) BullEmerald else HoldAmber
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onSignOut,
                    border = BorderStroke(1.dp, BearCrimson.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("sign_out_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, tint = BearCrimson, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Sign Out", color = BearCrimson, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        item {
            TerminalCard {
                Text("PYTHON FASTAPI BACKEND", style = MaterialTheme.typography.labelMedium, color = QuantCyan)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = backendUrlInput,
                    onValueChange = { backendUrlInput = it },
                    label = { Text("Backend Base URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("backend_url_input")
                )
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Prefer Python ML/DL Backend", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                    Switch(
                        checked = settings.preferPythonBackend,
                        onCheckedChange = { checked -> onUpdateSettings { it.copy(preferPythonBackend = checked) } }
                    )
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        onUpdateSettings { it.copy(backendUrl = backendUrlInput.trim()) }
                        onTestBackend(backendUrlInput.trim())
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("test_backend_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = QuantCyan, contentColor = ObsidianBg)
                ) {
                    Text("Save & Test Connection", fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = statusBanner ?: if (isBackendReachable) "Status: Connected" else "Status: Direct Public Feeds Active",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isBackendReachable) BullEmerald else TextSecondary
                )
            }
        }

        item {
            TerminalCard {
                Text("SIGNAL QUALITY, NEWS FILTER & RISK THRESHOLDS", style = MaterialTheme.typography.labelMedium, color = QuantCyan)
                Spacer(Modifier.height(8.dp))
                RiskField("Min Risk/Reward Ratio", minRrInput, { minRrInput = it }, Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RiskField("Max Daily Risk %", maxDailyRiskInput, { maxDailyRiskInput = it }, Modifier.weight(1f))
                    RiskField("Max Drawdown %", maxDdInput, { maxDdInput = it }, Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RiskField("Pre-News Block (min)", preNewsInput, { preNewsInput = it }, Modifier.weight(1f))
                    RiskField("Post-News Block (min)", postNewsInput, { postNewsInput = it }, Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                RiskField("Price Action Pivot Length (min 2)", pivotLengthInput, { pivotLengthInput = it }, Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Require Higher-Timeframe Alignment", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                    Switch(
                        checked = settings.requireMtfConfirmation,
                        onCheckedChange = { checked -> onUpdateSettings { it.copy(requireMtfConfirmation = checked) } }
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Enable Signal & News Alerts", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                    Switch(
                        checked = settings.notificationsEnabled,
                        onCheckedChange = { checked -> onUpdateSettings { it.copy(notificationsEnabled = checked) } }
                    )
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        onUpdateSettings {
                            it.copy(
                                minRiskRewardRatio = (minRrInput.toDoubleOrNull() ?: 1.5).coerceIn(1.0, 10.0),
                                maxDailyRiskPct = (maxDailyRiskInput.toDoubleOrNull() ?: 3.0).coerceIn(0.5, 15.0),
                                maxDrawdownPct = (maxDdInput.toDoubleOrNull() ?: 10.0).coerceIn(1.0, 50.0),
                                preNewsRestrictionMinutes = (preNewsInput.toIntOrNull() ?: 30).coerceIn(0, 180),
                                postNewsRestrictionMinutes = (postNewsInput.toIntOrNull() ?: 20).coerceIn(0, 180),
                                pivotLength = (pivotLengthInput.toIntOrNull() ?: 5).coerceIn(2, 50)
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("save_risk_settings_button")
                ) {
                    Text("Save Thresholds & News Filter")
                }
            }
        }

        item {
            TerminalCard {
                Text("CONFIGURABLE SESSION UTC WINDOWS (DISPLAYED IN WARSAW DST)", style = MaterialTheme.typography.labelMedium, color = QuantCyan)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RiskField("Asian Start UTC", asianStartInput, { asianStartInput = it }, Modifier.weight(1f))
                    RiskField("Asian End UTC", asianEndInput, { asianEndInput = it }, Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RiskField("London Start UTC", londonStartInput, { londonStartInput = it }, Modifier.weight(1f))
                    RiskField("London End UTC", londonEndInput, { londonEndInput = it }, Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RiskField("NY Start UTC", nyStartInput, { nyStartInput = it }, Modifier.weight(1f))
                    RiskField("NY End UTC", nyEndInput, { nyEndInput = it }, Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        onUpdateSettings {
                            it.copy(
                                asianStartUtcHour = (asianStartInput.toIntOrNull() ?: 0).coerceIn(0, 23),
                                asianEndUtcHour = (asianEndInput.toIntOrNull() ?: 9).coerceIn(0, 23),
                                londonStartUtcHour = (londonStartInput.toIntOrNull() ?: 7).coerceIn(0, 23),
                                londonEndUtcHour = (londonEndInput.toIntOrNull() ?: 16).coerceIn(0, 23),
                                nyStartUtcHour = (nyStartInput.toIntOrNull() ?: 13).coerceIn(0, 23),
                                nyEndUtcHour = (nyEndInput.toIntOrNull() ?: 22).coerceIn(0, 23)
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("save_session_windows_button")
                ) {
                    Text("Save Session Windows", color = QuantCyan)
                }
            }
        }
    }
}
