package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.TerminalUiState
import com.example.ui.components.EmergencyGoodNewsBanner
import com.example.ui.components.TerminalCard
import com.example.ui.theme.BearCrimson
import com.example.ui.theme.BullEmerald
import com.example.ui.theme.ElevatedPanel
import com.example.ui.theme.GlassStroke
import com.example.ui.theme.HoldAmber
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.QuantCyan
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

// ============================================================================
// 16. LIVE TRADING NEWS
// ============================================================================
@Composable
fun LiveNewsScreen(
    state: TerminalUiState,
    onRefreshNews: () -> Unit,
    onDismissEmergency: () -> Unit
) {
    val uriHandler = LocalUriHandler.current
    var timeFilter by remember { mutableStateOf("ALL") } // ALL | TODAY | HISTORICAL | POSITIVE
    var marketFilter by remember { mutableStateOf("ALL") }

    val startOfTodayMillis = remember {
        Calendar.getInstance(TimeZone.getTimeZone("Europe/Warsaw")).apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    val filtered = remember(state.marketNews, timeFilter, marketFilter) {
        state.marketNews.filter { item ->
            val timeOk = when (timeFilter) {
                "TODAY" -> item.publishedEpochMillis >= startOfTodayMillis
                "HISTORICAL" -> item.publishedEpochMillis < startOfTodayMillis
                "POSITIVE" -> item.sentimentHint == "BULLISH" || item.isGoodNewsEmergency
                else -> true
            }
            val marketOk = marketFilter == "ALL" || item.relevantMarket.contains(marketFilter, ignoreCase = true)
            timeOk && marketOk
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(ObsidianBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Live Trading News", style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
                    Text("Verified public RSS feeds • Never fabricated • Publication times shown", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
                IconButton(onClick = onRefreshNews, modifier = Modifier.minimumInteractiveComponentSize().testTag("news_refresh")) {
                    if (state.isLoadingNews) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = QuantCyan)
                    } else {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh Live News", tint = QuantCyan)
                    }
                }
            }
        }

        item {
            EmergencyGoodNewsBanner(
                newsRisk = state.newsRisk,
                dismissed = state.emergencyBannerDismissed,
                onDismiss = onDismissEmergency,
                onOpenNews = {}
            )
        }

        item {
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("ALL" to "All News", "TODAY" to "Today", "HISTORICAL" to "Historical", "POSITIVE" to "Positive Catalysts").forEach { (k, lbl) ->
                    FilterChip(selected = timeFilter == k, onClick = { timeFilter = k }, label = { Text(lbl) })
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("ALL", "Crypto", "Forex", "Gold", "Oil", "Stocks", "Indices", "Macro").forEach { m ->
                    FilterChip(selected = marketFilter == m, onClick = { marketFilter = m }, label = { Text(m) })
                }
            }
        }

        item {
            Text(
                text = "Note: Positive news does not automatically push price up, and negative news does not automatically push price down.",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted
            )
        }

        if (filtered.isEmpty() && !state.isLoadingNews) {
            item {
                TerminalCard {
                    Text("No live news items matched your filter. Tap refresh to pull latest RSS headlines.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                }
            }
        } else {
            items(filtered) { item ->
                val sentColor = when (item.sentimentHint) {
                    "BULLISH" -> BullEmerald
                    "BEARISH" -> BearCrimson
                    else -> TextSecondary
                }
                TerminalCard(
                    borderColor = if (item.isGoodNewsEmergency) BullEmerald else GlassStroke,
                    onClick = { if (item.link.isNotBlank()) uriHandler.openUri(item.link) }
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = if (item.isGoodNewsEmergency) Icons.Default.Campaign else Icons.Default.Newspaper,
                                contentDescription = null,
                                tint = if (item.isGoodNewsEmergency) BullEmerald else QuantCyan,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("${item.source} • ${item.relevantMarket}", style = MaterialTheme.typography.labelSmall, color = QuantCyan, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Surface(color = ElevatedPanel, shape = RoundedCornerShape(6.dp)) {
                            Text(
                                text = "${item.sentimentHint} • ${"%.0f".format(Locale.US, item.relevanceScore * 100)}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = sentColor,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(item.title, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                    item.emergencyReason?.let { er ->
                        Spacer(Modifier.height(4.dp))
                        Text("EMERGENCY CATALYST: $er", style = MaterialTheme.typography.labelSmall, color = BullEmerald, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Verified, contentDescription = "Confirmed source", tint = if (item.isConfirmed) BullEmerald else HoldAmber, modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Published: ${item.published} • ${if (item.isConfirmed) "Confirmed" else "Unverified"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "Open source article", tint = QuantCyan, modifier = Modifier.size(15.dp))
                    }
                    if (item.affectedAssets.isNotEmpty()) {
                        Text("Assets: ${item.affectedAssets.joinToString(", ")}", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    }
                }
            }
        }
    }
}

// ============================================================================
// 17. ECONOMIC CALENDAR
// ============================================================================
@Composable
fun EconomicCalendarScreen(
    state: TerminalUiState,
    onRefreshCalendar: () -> Unit
) {
    var filter by remember { mutableStateOf("UPCOMING") } // ALL | TODAY | UPCOMING | HISTORICAL | HIGH
    val now = System.currentTimeMillis()
    val startOfToday = remember {
        Calendar.getInstance(TimeZone.getTimeZone("Europe/Warsaw")).apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
    val endOfToday = startOfToday + 86_400_000L

    val filtered = remember(state.economicCalendar, filter) {
        state.economicCalendar.filter { ev ->
            when (filter) {
                "TODAY" -> ev.scheduledEpochMillis in startOfToday until endOfToday
                "UPCOMING" -> ev.scheduledEpochMillis >= now - 1_800_000L
                "HISTORICAL" -> ev.scheduledEpochMillis < now
                "HIGH" -> ev.importance == "HIGH"
                else -> true
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(ObsidianBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Economic Calendar", style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
                    Text("Release times in Europe/Warsaw & UTC (never fabricated)", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
                IconButton(onClick = onRefreshCalendar, modifier = Modifier.minimumInteractiveComponentSize().testTag("calendar_refresh")) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh Calendar", tint = QuantCyan)
                }
            }
        }

        item {
            TerminalCard(borderColor = if (state.newsRisk.isRestricted) BearCrimson.copy(alpha = 0.6f) else GlassStroke) {
                Text("PRE/POST-NEWS RISK FILTER STATUS", style = MaterialTheme.typography.labelMedium, color = if (state.newsRisk.isRestricted) BearCrimson else BullEmerald)
                Text(state.newsRisk.reason, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("UPCOMING" to "Upcoming", "TODAY" to "Today", "HISTORICAL" to "Historical", "HIGH" to "High Impact", "ALL" to "All Week").forEach { (k, lbl) ->
                    FilterChip(selected = filter == k, onClick = { filter = k }, label = { Text(lbl) })
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                TerminalCard {
                    Text("No economic events matched this filter (or live ForexFactory feed is temporarily unreachable).", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                }
            }
        } else {
            items(filtered, key = { it.id }) { ev ->
                val impColor = when (ev.importance) {
                    "HIGH" -> BearCrimson
                    "MEDIUM" -> HoldAmber
                    else -> TextSecondary
                }
                TerminalCard(
                    borderColor = if (ev.isGoodNewsCatalyst) BullEmerald else if (ev.importance == "HIGH") BearCrimson.copy(alpha = 0.45f) else GlassStroke
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Event, contentDescription = null, tint = impColor, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("${ev.countryOrCurrency} • ${ev.title}", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        }
                        Surface(color = ElevatedPanel, shape = RoundedCornerShape(6.dp), border = BorderStroke(1.dp, impColor.copy(alpha = 0.5f))) {
                            Text(ev.importance, style = MaterialTheme.typography.labelSmall, color = impColor, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text("Event Release: ${ev.scheduledTimeWarsaw} (${ev.scheduledTimeUtc})", style = MaterialTheme.typography.labelSmall, color = QuantCyan)
                    Spacer(Modifier.height(6.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Prev: ${ev.previous}", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        Text("Forecast: ${ev.forecast}", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                        Text(
                            text = "Actual: ${ev.actual ?: "Pending"}",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (ev.isGoodNewsCatalyst) BullEmerald else if (ev.actual != null) QuantCyan else TextMuted
                        )
                    }
                    if (ev.isGoodNewsCatalyst) {
                        Spacer(Modifier.height(4.dp))
                        Text("POSITIVE MACRO SURPRISE — Expect volatility", style = MaterialTheme.typography.labelSmall, color = BullEmerald, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
