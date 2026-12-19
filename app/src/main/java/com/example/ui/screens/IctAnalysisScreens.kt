package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.unit.dp
import com.example.ai.AiAnalysisState
import com.example.data.model.AssetSpec
import com.example.data.model.DEFAULT_ASSET_UNIVERSE
import com.example.data.model.SignalAction
import com.example.data.model.Timeframe
import com.example.domain.quant.IctSmcEngine
import com.example.ui.TerminalUiState
import com.example.ui.components.NoTradingZoneBanner
import com.example.ui.components.SignalBadge
import com.example.ui.components.TerminalCard
import com.example.ui.components.formatDualTime
import com.example.ui.components.formatPrice
import com.example.ui.navigation.QuantRoutes
import com.example.ui.theme.BearCrimson
import com.example.ui.theme.BullEmerald
import com.example.ui.theme.ElevatedPanel
import com.example.ui.theme.GlassStroke
import com.example.ui.theme.HoldAmber
import com.example.ui.theme.IndigoAccent
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.QuantCyan
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale

// ============================================================================
// 11. ICT / SMC ANALYSIS DASHBOARD
// ============================================================================
@Composable
fun IctDashboardScreen(
    state: TerminalUiState,
    onSelectAsset: (AssetSpec) -> Unit,
    onSelectTimeframe: (Timeframe) -> Unit,
    onRefresh: () -> Unit,
    onRunAiValidation: () -> Unit,
    onNavigate: (String) -> Unit
) {
    val snap = state.activeQuote?.indicatorSnapshot
    val sig = state.activeSignal
    val dec = state.selectedAsset.decimals

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(ObsidianBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("ICT / SMC Analysis Desk", style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
                    Text("${state.selectedAsset.displayName} • ${state.selectedTimeframe.label} Institutional Price Action", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
                IconButton(onClick = onRefresh, modifier = Modifier.minimumInteractiveComponentSize().testTag("ict_dash_refresh")) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh ICT Analysis", tint = QuantCyan)
                }
            }
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(DEFAULT_ASSET_UNIVERSE, key = { it.symbol }) { asset ->
                    FilterChip(selected = asset.symbol == state.selectedAsset.symbol, onClick = { onSelectAsset(asset) }, label = { Text(asset.displayName) })
                }
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Timeframe.entries.forEach { tf ->
                    FilterChip(selected = tf == state.selectedTimeframe, onClick = { onSelectTimeframe(tf) }, label = { Text(tf.label) })
                }
            }
        }

        if (snap != null) {
            item {
                NoTradingZoneBanner(status = snap.noTradingZone, decimals = dec)
            }

            // Summary Counts & Signal Status
            item {
                TerminalCard(borderColor = QuantCyan.copy(alpha = 0.45f)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text("SMC CONFLUENCE SNAPSHOT", style = MaterialTheme.typography.labelMedium, color = QuantCyan)
                            Text("HTF Bias: ${sig?.trendDirection ?: "EVALUATING"}", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        }
                        SignalBadge(sig?.action ?: SignalAction.HOLD)
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        IctStat("Valid OBs", "${snap.orderBlocks.count { it.isValid }}/${snap.orderBlocks.size}", BullEmerald)
                        IctStat("Open FVGs", "${snap.fairValueGapZones.count { !it.filled }}", QuantCyan)
                        IctStat("Sweeps", "${snap.liquidityZones.count { it.swept }}", HoldAmber)
                        IctStat("Structures", "${snap.structureEvents.size}", IndigoAccent)
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onNavigate(QuantRoutes.LIQUIDITY_OB_SCANNER) }, modifier = Modifier.weight(1f).height(48.dp)) {
                            Text("OB & Liq", style = MaterialTheme.typography.labelSmall, color = QuantCyan)
                        }
                        OutlinedButton(onClick = { onNavigate(QuantRoutes.FVG_15M_SCANNER) }, modifier = Modifier.weight(1f).height(48.dp)) {
                            Text("15m FVG", style = MaterialTheme.typography.labelSmall, color = BullEmerald)
                        }
                        OutlinedButton(onClick = { onNavigate(QuantRoutes.MTF_STRUCTURE) }, modifier = Modifier.weight(1f).height(48.dp)) {
                            Text("8-TF Matrix", style = MaterialTheme.typography.labelSmall, color = TextPrimary)
                        }
                    }
                }
            }

            // Premium & Discount + Fibonacci + OTE
            snap.premiumDiscount?.let { pd ->
                item {
                    TerminalCard {
                        Text("PREMIUM, DISCOUNT & OPTIMAL TRADE ENTRY (OTE)", style = MaterialTheme.typography.labelMedium, color = QuantCyan)
                        Spacer(Modifier.height(6.dp))
                        val zoneColor = when (pd.currentZone) {
                            "DISCOUNT" -> BullEmerald
                            "PREMIUM" -> BearCrimson
                            else -> HoldAmber
                        }
                        Text(
                            text = "Current Zone: ${pd.currentZone} (${"%.1f".format(Locale.US, pd.currentPositionPct)}% of Dealing Range)",
                            style = MaterialTheme.typography.titleSmall,
                            color = zoneColor
                        )
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { (pd.currentPositionPct / 100.0).toFloat().coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                            color = zoneColor,
                            trackColor = ElevatedPanel
                        )
                        Spacer(Modifier.height(8.dp))
                        Text("Range High: ${formatPrice(pd.dealingRangeHigh, dec)} • Equilibrium (50%): ${formatPrice(pd.equilibrium, dec)} • Range Low: ${formatPrice(pd.dealingRangeLow, dec)}", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        Text("OTE Zone (0.618–0.786): ${formatPrice(pd.oteLow, dec)} – ${formatPrice(pd.oteHigh, dec)}", style = MaterialTheme.typography.labelMedium, color = HoldAmber)
                        Text("Supporting evidence only — never used as a standalone trigger.", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    }
                }
            }

            // 4H Support & Resistance + Triangle Pattern
            item {
                TerminalCard {
                    Text("4-HOUR (4H) S/R LEVELS & TRIANGLE GEOMETRY", style = MaterialTheme.typography.labelMedium, color = QuantCyan)
                    Spacer(Modifier.height(6.dp))
                    Text("4H Supports: ${state.fourHourSr.supports.joinToString { formatPrice(it, dec) }.ifBlank { "Collecting swings" }}", style = MaterialTheme.typography.bodySmall, color = BullEmerald)
                    Text("4H Resistances: ${state.fourHourSr.resistances.joinToString { formatPrice(it, dec) }.ifBlank { "Collecting swings" }}", style = MaterialTheme.typography.bodySmall, color = BearCrimson)
                    snap.trianglePattern?.let { tri ->
                        Spacer(Modifier.height(6.dp))
                        Text("Triangle: ${tri.patternType.replace("_", " ")} • ${tri.breakoutDirection} (${"%.0f".format(Locale.US, tri.confidence * 100)}%)", style = MaterialTheme.typography.labelMedium, color = QuantCyan)
                        Text("Apex Ref: ${formatPrice(tri.apexPrice, dec)}", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    }
                }
            }
        }

        // Gemini AI ICT Status
        item {
            TerminalCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = "Gemini AI", tint = QuantCyan, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("AI VALIDATION STATUS", style = MaterialTheme.typography.labelMedium, color = QuantCyan)
                    }
                    OutlinedButton(onClick = onRunAiValidation, modifier = Modifier.height(48.dp)) {
                        Text("Validate", color = QuantCyan)
                    }
                }
                Spacer(Modifier.height(6.dp))
                when (val ai = state.aiAnalysisState) {
                    is AiAnalysisState.Success -> Text("${ai.validation.recommendedAction}: ${ai.validation.summaryReason}", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                    is AiAnalysisState.Loading -> CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = QuantCyan)
                    is AiAnalysisState.Error -> Text(ai.message, style = MaterialTheme.typography.bodySmall, color = HoldAmber)
                    is AiAnalysisState.Idle -> Text("Waiting for active signal analysis.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                }
                Spacer(Modifier.height(6.dp))
                Text("Disclaimer: Order Blocks, FVGs, and Liquidity Sweeps are price-action interpretations, not verified institutional orders.", style = MaterialTheme.typography.labelSmall, color = TextMuted)
            }
        }
    }
}

@Composable
private fun IctStat(label: String, value: String, color: androidx.compose.ui.graphics.Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleMedium, color = color, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = TextMuted)
    }
}

// ============================================================================
// 12. LIQUIDITY AND ORDER BLOCK SCANNER
// ============================================================================
@Composable
fun LiquidityObScannerScreen(
    state: TerminalUiState,
    onRefresh: () -> Unit
) {
    var filter by remember { mutableStateOf("ALL") }
    val snap = state.activeQuote?.indicatorSnapshot
    val dec = state.selectedAsset.decimals

    val obs = remember(snap, filter) {
        val list = snap?.orderBlocks.orEmpty().reversed()
        when (filter) {
            "VALID" -> list.filter { it.isValid }
            "STRONG" -> list.filter { it.strength == "STRONG" }
            "BREAKERS" -> list.filter { it.blockType != "ORDER_BLOCK" }
            else -> list
        }
    }
    val liqs = remember(snap, filter) {
        val list = snap?.liquidityZones.orEmpty()
        if (filter == "SWEPT") list.filter { it.swept } else list
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(ObsidianBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Liquidity & Order Block Scanner", style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
                    Text("${state.selectedAsset.displayName} (${state.selectedTimeframe.label}) • Price-action zones & sweeps", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
                IconButton(onClick = onRefresh, modifier = Modifier.minimumInteractiveComponentSize().testTag("liq_ob_refresh")) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh Zones", tint = QuantCyan)
                }
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("ALL" to "All Zones", "VALID" to "Valid OBs", "STRONG" to "Strong Only", "BREAKERS" to "Breaker/Mitigation", "SWEPT" to "Swept Liq").forEach { (k, lbl) ->
                    FilterChip(selected = filter == k, onClick = { filter = k }, label = { Text(lbl) })
                }
            }
        }

        item { Text("ORDER BLOCKS, BREAKERS & MITIGATION BLOCKS (${obs.size})", style = MaterialTheme.typography.labelMedium, color = QuantCyan) }
        if (obs.isEmpty()) {
            item { Text("No matching Order Blocks on current lookback.", style = MaterialTheme.typography.bodySmall, color = TextMuted) }
        } else {
            items(obs) { ob ->
                val accent = if (ob.direction == "BULLISH") BullEmerald else BearCrimson
                TerminalCard(borderColor = if (ob.isValid) accent.copy(alpha = 0.5f) else GlassStroke) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("${ob.direction} ${ob.blockType.replace("_", " ")} (${ob.timeframe})", style = MaterialTheme.typography.titleSmall, color = accent)
                        Surface(color = ElevatedPanel, shape = RoundedCornerShape(6.dp)) {
                            Text(
                                text = "${ob.strength} • ${if (ob.isValid) "VALID" else "INVALID"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (ob.isValid) BullEmerald else BearCrimson,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text("Zone: ${formatPrice(ob.low, dec)} – ${formatPrice(ob.high, dec)}", style = MaterialTheme.typography.labelMedium, color = TextPrimary)
                    Text("Formed: ${formatDualTime(ob.timestampEpochSec * 1000L)}", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    Text(
                        text = "Mitigated: ${if (ob.mitigated) "Yes" else "No"} • Retests: ${ob.retestCount} • FVG Confluence: ${if (ob.hasFvgConfluence) "YES" else "No"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (ob.hasFvgConfluence) QuantCyan else TextSecondary
                    )
                    ob.invalidationReason?.let { Text("Invalidation: $it", style = MaterialTheme.typography.labelSmall, color = BearCrimson) }
                    if (ob.evidence.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        ob.evidence.forEach { ev -> Text("• $ev", style = MaterialTheme.typography.bodySmall, color = TextSecondary) }
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(4.dp))
            Text("LIQUIDITY POOLS, SWEEPS & BREAKOUTS (${liqs.size})", style = MaterialTheme.typography.labelMedium, color = QuantCyan)
        }
        items(liqs) { liq ->
            val statusLabel = when {
                liq.swept -> "LIQUIDITY SWEEP"
                liq.isConfirmedBreakout -> "CONFIRMED BREAKOUT"
                else -> "RESTING LIQUIDITY"
            }
            val badgeColor = when {
                liq.swept -> HoldAmber
                liq.isConfirmedBreakout -> BullEmerald
                else -> QuantCyan
            }
            TerminalCard(borderColor = badgeColor.copy(alpha = 0.45f)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("${liq.side} (${liq.category})", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                    Text(statusLabel, style = MaterialTheme.typography.labelSmall, color = badgeColor, fontWeight = FontWeight.Bold)
                }
                Text("Level: ${formatPrice(liq.price, dec)}", style = MaterialTheme.typography.labelMedium, color = badgeColor)
                liq.timestampEpochSec?.let { ts ->
                    Text("Timestamp: ${formatDualTime(ts * 1000L)}", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                }
                liq.sweepEvidence?.let { Text("Evidence: $it", style = MaterialTheme.typography.bodySmall, color = TextSecondary) }
            }
        }
    }
}

// ============================================================================
// 13. 15-MINUTE FVG SCANNER
// ============================================================================
@Composable
fun Fvg15mScannerScreen(
    state: TerminalUiState,
    onRefresh: () -> Unit,
    onOpenChart: () -> Unit
) {
    val setup = state.fvg15mSetup
    val dec = state.selectedAsset.decimals

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(ObsidianBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("15-Minute FVG Scanner", style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
                    Text("${state.selectedAsset.displayName} • Dedicated 15m Imbalance, Sweep & MSS Workflow", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
                IconButton(onClick = onRefresh, modifier = Modifier.minimumInteractiveComponentSize().testTag("fvg15m_refresh")) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh 15m FVG", tint = QuantCyan)
                }
            }
        }

        if (setup == null) {
            item {
                TerminalCard { Text("Evaluating 15-minute candles and HTF alignment...", style = MaterialTheme.typography.bodyMedium, color = TextMuted) }
            }
        } else {
            item {
                TerminalCard(borderColor = if (setup.activeSetupZone != null && setup.htfAligned) BullEmerald.copy(alpha = 0.55f) else GlassStroke) {
                    Text("6-STEP 15M FVG INSTITUTIONAL SETUP CHECK", style = MaterialTheme.typography.labelMedium, color = QuantCyan)
                    Spacer(Modifier.height(8.dp))
                    FvgStepRow("1. 15m FVGs Detected", "${setup.fvg15mZones.size} FVGs/IFVGs scanned", setup.fvg15mZones.isNotEmpty())
                    FvgStepRow("2. Preceding Liquidity Sweep", setup.precedingLiquiditySweep ?: "No qualifying sweep before FVG", setup.precedingLiquiditySweep != null)
                    FvgStepRow("3. Structure Shift After FVG", setup.subsequentStructureShift ?: "No BOS/CHoCH/MSS confirmed after FVG", setup.subsequentStructureShift != null)
                    FvgStepRow("4. Price Return to FVG Zone", if (setup.priceReturnedToFvg) "Price retraced into FVG/CE band" else "Waiting for retracement into FVG", setup.priceReturnedToFvg)
                    FvgStepRow("5. HTF Direction Alignment", "HTF Bias: ${setup.htfBias} (${if (setup.htfAligned) "Aligned" else "Unaligned"})", setup.htfAligned)
                    FvgStepRow("6. Entry / SL / TP Levels", "Entry ${formatPrice(setup.entryRef, dec)} • SL ${formatPrice(setup.stopLossRef, dec)} • TP ${formatPrice(setup.takeProfitRef, dec)}", setup.entryRef != null)
                    Spacer(Modifier.height(8.dp))
                    Text(setup.summary, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = onOpenChart,
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("fvg15m_open_chart"),
                        colors = ButtonDefaults.buttonColors(containerColor = QuantCyan, contentColor = ObsidianBg)
                    ) {
                        Text("Inspect FVG & 4H S/R on Chart", fontWeight = FontWeight.Bold)
                    }
                }
            }

            item { Text("15-MINUTE FVGs, INVERSE FVGs & BPRs (${setup.fvg15mZones.size})", style = MaterialTheme.typography.labelMedium, color = QuantCyan) }
            items(setup.fvg15mZones.reversed()) { fvg ->
                val accent = if (fvg.isInverse) HoldAmber else if (fvg.direction == "BULLISH") BullEmerald else BearCrimson
                TerminalCard(borderColor = accent.copy(alpha = 0.45f)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${fvg.direction} ${if (fvg.isInverse) "IFVG" else "15m FVG"}${if (fvg.isBalancedPriceRange) " • BPR" else ""}", style = MaterialTheme.typography.titleSmall, color = accent)
                        Text("${fvg.fillStatus} (${"%.0f".format(Locale.US, fvg.fillPercent)}%)", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    }
                    Text("Band: ${formatPrice(fvg.low, dec)} – ${formatPrice(fvg.high, dec)} • CE (50%): ${formatPrice(fvg.consequentEncroachment, dec)}", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                    Text("Formed: ${formatDualTime(fvg.timestampEpochSec * 1000L)}", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                }
            }
        }
    }
}

@Composable
private fun FvgStepRow(title: String, detail: String, passed: Boolean) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
        Icon(
            imageVector = if (passed) Icons.Default.CheckCircle else Icons.Default.Close,
            contentDescription = if (passed) "Passed" else "Pending",
            tint = if (passed) BullEmerald else HoldAmber,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = TextPrimary)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
    }
}

// ============================================================================
// 14. NO-TRADE ZONE MONITOR
// ============================================================================
@Composable
fun NoTradeMonitorScreen(
    state: TerminalUiState,
    onRefresh: () -> Unit,
    onNavigate: (String) -> Unit
) {
    val ntz = state.activeQuote?.indicatorSnapshot?.noTradingZone
    val dec = state.selectedAsset.decimals

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(ObsidianBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("No-Trade Zone Monitor", style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
                    Text("${state.selectedAsset.displayName} • Prioritizes HOLD over low-probability setups", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
                IconButton(onClick = onRefresh, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh Monitor", tint = QuantCyan)
                }
            }
        }

        if (ntz != null) {
            item { NoTradingZoneBanner(status = ntz, decimals = dec) }
            item {
                TerminalCard {
                    Text("CLASSIFICATION: ${ntz.classification.label}", style = MaterialTheme.typography.labelMedium, color = QuantCyan)
                    Spacer(Modifier.height(6.dp))
                    if (ntz.zoneLow != null && ntz.zoneHigh != null) {
                        Text("Shaded Chart Zone: ${formatPrice(ntz.zoneLow, dec)} – ${formatPrice(ntz.zoneHigh, dec)}", style = MaterialTheme.typography.bodyMedium, color = HoldAmber)
                    }
                    Text("News Risk Blocked: ${if (ntz.newsRiskBlocked) "YES — Pre/Post News Restriction Active" else "No active news lock"}", style = MaterialTheme.typography.bodySmall, color = if (ntz.newsRiskBlocked) BearCrimson else BullEmerald)
                    Spacer(Modifier.height(8.dp))
                    Text("DETECTED RISK CONDITIONS", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    if (ntz.detectedConditions.isEmpty()) {
                        Text("No adverse chop, compression, or trap flags detected.", style = MaterialTheme.typography.bodySmall, color = BullEmerald)
                    } else {
                        ntz.detectedConditions.forEach { r ->
                            Row(modifier = Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Warning, contentDescription = null, tint = HoldAmber, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(r, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                            }
                        }
                    }
                }
            }
        }

        item {
            TerminalCard {
                Text("LIVE NEWS RISK FILTER", style = MaterialTheme.typography.labelMedium, color = QuantCyan)
                Spacer(Modifier.height(4.dp))
                Text(state.newsRisk.reason, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onNavigate(QuantRoutes.ECONOMIC_CALENDAR) }, modifier = Modifier.weight(1f).height(48.dp)) {
                        Text("Calendar", color = QuantCyan)
                    }
                    OutlinedButton(onClick = { onNavigate(QuantRoutes.SETTINGS) }, modifier = Modifier.weight(1f).height(48.dp)) {
                        Text("News Limits", color = TextPrimary)
                    }
                }
            }
        }
    }
}

// ============================================================================
// 15. ASIAN, LONDON AND NEW YORK SESSION DASHBOARD (EUROPE/WARSAW DST)
// ============================================================================
@Composable
fun SessionDashboardScreen(
    state: TerminalUiState,
    onOpenSettings: () -> Unit
) {
    val dec = state.selectedAsset.decimals
    val nowMillis = System.currentTimeMillis()
    val sessions = state.sessions

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(ObsidianBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Trading Sessions (Warsaw)", style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
                    Text("Now: ${IctSmcEngine.formatWarsawDateTime(nowMillis)} • Internal timestamps UTC • DST Auto", style = MaterialTheme.typography.bodySmall, color = QuantCyan)
                }
                IconButton(onClick = onOpenSettings, modifier = Modifier.minimumInteractiveComponentSize().testTag("session_settings_button")) {
                    Icon(Icons.Default.Settings, contentDescription = "Configure Sessions", tint = QuantCyan)
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(ElevatedPanel).border(1.dp, GlassStroke, RoundedCornerShape(10.dp)).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Shield, contentDescription = null, tint = HoldAmber, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Session timing provides liquidity & kill-zone context only; it never guarantees a trading opportunity.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
        }

        items(sessions) { s ->
            val accent = if (s.inKillZone) QuantCyan else if (s.isOpen) BullEmerald else TextMuted
            TerminalCard(borderColor = if (s.isOpen) accent.copy(alpha = 0.6f) else GlassStroke) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(s.name, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text(s.subLabel, style = MaterialTheme.typography.labelSmall, color = QuantCyan)
                    }
                    Surface(color = ElevatedPanel, shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, accent)) {
                        Text(
                            text = if (s.inKillZone) "KILL ZONE" else if (s.isOpen) "OPEN" else "CLOSED",
                            style = MaterialTheme.typography.labelSmall,
                            color = accent,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Schedule, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Warsaw: ${s.windowWarsaw} (${s.windowUtc})", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                }
                if (s.countdownText.isNotBlank()) {
                    Text(s.countdownText, style = MaterialTheme.typography.labelMedium, color = QuantCyan)
                }
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("High: ${formatPrice(s.sessionHigh, dec)}", style = MaterialTheme.typography.labelMedium, color = BullEmerald)
                    Text("Low: ${formatPrice(s.sessionLow, dec)}", style = MaterialTheme.typography.labelMedium, color = BearCrimson)
                    Text("Range: ${s.liquidityRangePct?.let { "%.2f%%".format(Locale.US, it) } ?: "—"}", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = listOfNotNull(
                        if (s.isConsolidating) "Consolidating Range" else null,
                        if (s.sweptPriorSessionHigh) "Swept Prior Session High" else null,
                        if (s.sweptPriorSessionLow) "Swept Prior Session Low" else null,
                        if (s.breakoutDetected) "Breakout Detected" else null,
                        if (s.reversalOpportunity) "Reversal Setup Watch" else null,
                        if (s.sessionFvgDetected) "Displacement/FVG Active" else null,
                        s.overlapNote
                    ).joinToString(" • ").ifBlank { s.advisoryNote },
                    style = MaterialTheme.typography.bodySmall,
                    color = HoldAmber
                )
            }
        }
    }
}

// ============================================================================
// 18. MULTI-TIMEFRAME MARKET STRUCTURE DASHBOARD (ALL 8 TIMEFRAMES)
// ============================================================================
@Composable
fun MtfStructureDashboardScreen(
    state: TerminalUiState,
    onSelectTimeframe: (Timeframe) -> Unit,
    onRefresh: () -> Unit
) {
    val sig = state.activeSignal
    val snap = state.activeQuote?.indicatorSnapshot
    val dec = state.selectedAsset.decimals
    val mtf = state.mtfAll8Trends.ifEmpty { sig?.multiTimeframeAlignment.orEmpty() }

    val groups = listOf(
        "1. WEEKLY & DAILY — OVERALL DIRECTION & MAJOR LIQUIDITY" to listOf("1w", "1d"),
        "2. 4H & 1H — INSTITUTIONAL STRUCTURE, MAJOR OBs & 4H S/R" to listOf("4h", "1h"),
        "3. 30M & 15M — FVGs, LIQUIDITY SWEEPS & TRADE SETUPS" to listOf("30m", "15m"),
        "4. 5M & 1M — ENTRY CONFIRMATION & PRICE REFINEMENT" to listOf("5m", "1m")
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(ObsidianBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("8-Timeframe Structure Desk", style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
                    Text("${state.selectedAsset.displayName} • HTF priority (LTF cannot override HTF)", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
                IconButton(onClick = onRefresh, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh MTF Structure", tint = QuantCyan)
                }
            }
        }

        groups.forEach { (title, tfs) ->
            item {
                TerminalCard {
                    Text(title, style = MaterialTheme.typography.labelMedium, color = QuantCyan)
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        tfs.forEach { code ->
                            val dir = mtf[code] ?: "NEUTRAL"
                            val c = when (dir) {
                                "BULLISH" -> BullEmerald
                                "BEARISH" -> BearCrimson
                                else -> TextMuted
                            }
                            val tfObj = Timeframe.entries.firstOrNull { it.code == code }
                            OutlinedButton(
                                onClick = { if (tfObj != null) onSelectTimeframe(tfObj) },
                                modifier = Modifier.weight(1f).height(52.dp),
                                border = BorderStroke(1.dp, c.copy(alpha = 0.55f))
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(code.uppercase(), style = MaterialTheme.typography.labelMedium, color = TextPrimary)
                                    Text(dir, style = MaterialTheme.typography.labelSmall, color = c)
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            val events = snap?.structureEvents.orEmpty().reversed()
            Text("MARKET STRUCTURE EVENTS — BOS / CHoCH / MSS / SWINGS (${events.size})", style = MaterialTheme.typography.labelMedium, color = QuantCyan)
        }
        items(snap?.structureEvents.orEmpty().reversed().take(25)) { ev ->
            val c = if (ev.direction == "BULLISH") BullEmerald else BearCrimson
            TerminalCard(borderColor = c.copy(alpha = 0.4f)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${ev.type} • ${ev.direction}", style = MaterialTheme.typography.titleSmall, color = c)
                    Text(formatPrice(ev.price, dec), style = MaterialTheme.typography.labelMedium, color = TextPrimary)
                }
                Text(ev.description, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                Text(formatDualTime(ev.timestampEpochSec * 1000L), style = MaterialTheme.typography.labelSmall, color = TextMuted)
            }
        }
    }
}
