package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Candle
import com.example.data.model.ChartOverlayConfig
import com.example.data.model.DataQualityReport
import com.example.data.model.FourHourSupportResistance
import com.example.data.model.IndicatorSeries
import com.example.data.model.IndicatorSnapshot
import com.example.data.model.NewsItem
import com.example.data.model.NewsRiskAssessment
import com.example.data.model.NoTradeClassification
import com.example.data.model.NoTradingZoneStatus
import com.example.data.model.SignalAction
import com.example.data.model.TradingSessionInfo
import com.example.data.model.TradingSignal
import com.example.domain.quant.IctSmcEngine
import com.example.ui.theme.BearCrimson
import com.example.ui.theme.BearCrimsonMuted
import com.example.ui.theme.BullEmerald
import com.example.ui.theme.BullEmeraldMuted
import com.example.ui.theme.ElevatedPanel
import com.example.ui.theme.GlassStroke
import com.example.ui.theme.HoldAmber
import com.example.ui.theme.HoldAmberMuted
import com.example.ui.theme.IndigoAccent
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.QuantCyan
import com.example.ui.theme.TerminalSurface
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

fun formatPrice(value: Double?, decimals: Int = 2): String {
    if (value == null || value.isNaN() || value <= 0.0) return "—"
    return "%.${decimals}f".format(Locale.US, value)
}

fun formatUtcTime(epochMillis: Long): String {
    val fmt = SimpleDateFormat("MMM dd HH:mm 'UTC'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }
    return fmt.format(Date(epochMillis))
}

fun formatDualTime(epochMillis: Long): String {
    return "${IctSmcEngine.formatWarsawDateTime(epochMillis)} (${formatUtcTime(epochMillis)})"
}

@Composable
fun TerminalCard(
    modifier: Modifier = Modifier,
    borderColor: Color = GlassStroke,
    containerColor: Color = TerminalSurface,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val cardModifier = if (onClick != null) {
        modifier.clickable(onClick = onClick)
    } else modifier
    Card(
        modifier = cardModifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.dp, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), content = content)
    }
}

@Composable
fun SignalBadge(
    action: SignalAction,
    modifier: Modifier = Modifier
) {
    val (bg, fg) = when (action) {
        SignalAction.BUY -> BullEmeraldMuted to BullEmerald
        SignalAction.SELL -> BearCrimsonMuted to BearCrimson
        SignalAction.HOLD -> HoldAmberMuted to HoldAmber
    }
    Surface(
        modifier = modifier,
        color = bg,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, fg.copy(alpha = 0.6f))
    ) {
        Text(
            text = action.name,
            color = fg,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun DataQualityBadge(report: DataQualityReport) {
    val (color, icon) = when (report.status) {
        "HEALTHY" -> BullEmerald to Icons.Default.CheckCircle
        "DEGRADED" -> HoldAmber to Icons.Default.Warning
        else -> BearCrimson to Icons.Default.Warning
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = "Data status ${report.status}",
            tint = color,
            modifier = Modifier.size(13.dp)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = "${report.status} • ${report.sourceFeed}",
            color = color,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun SignalOnlyDisclaimerBanner(modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(
                Brush.horizontalGradient(
                    listOf(ElevatedPanel, TerminalSurface)
                )
            )
            .border(1.dp, QuantCyan.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Icon(
            imageVector = Icons.Default.Shield,
            contentDescription = "Signal generation only notice",
            tint = QuantCyan,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = "SIGNAL GENERATION ONLY — Never auto-executes trades. ICT/SMC zones are price-action interpretations, not verified institutional orders.",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )
    }
}

@Composable
fun EmergencyGoodNewsBanner(
    newsRisk: NewsRiskAssessment,
    dismissed: Boolean,
    onDismiss: () -> Unit,
    onOpenNews: () -> Unit,
    modifier: Modifier = Modifier
) {
    val goodItem = newsRisk.emergencyGoodNewsItem
    val goodCal = newsRisk.emergencyCalendarCatalyst
    if (dismissed || (goodItem == null && goodCal == null)) return

    val headline = goodItem?.title ?: "${goodCal?.countryOrCurrency}: ${goodCal?.title} (Actual ${goodCal?.actual ?: "Released"} vs Forecast ${goodCal?.forecast})"
    val sub = goodItem?.let {
        "${it.source} • ${it.relevantMarket} • ${it.published} — High-impact positive catalyst detected. Confirm structure & volatility before entry."
    } ?: "Macro release beat forecast (${goodCal?.scheduledTimeWarsaw}). Expect elevated volatility."

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(BullEmeraldMuted.copy(alpha = 0.72f))
            .border(1.5.dp, BullEmerald, RoundedCornerShape(12.dp))
            .clickable(onClick = onOpenNews)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Icon(
            imageVector = Icons.Default.Campaign,
            contentDescription = "Emergency Good News Alert",
            tint = BullEmerald,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "EMERGENCY GOOD NEWS ALERT",
                style = MaterialTheme.typography.labelMedium,
                color = BullEmerald,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = headline,
                style = MaterialTheme.typography.bodySmall,
                color = TextPrimary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = sub,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(
            onClick = onDismiss,
            modifier = Modifier.minimumInteractiveComponentSize()
        ) {
            Icon(Icons.Default.Close, contentDescription = "Dismiss emergency alert", tint = TextPrimary)
        }
    }
}

@Composable
fun CandlestickChartCanvas(
    candles: List<Candle>,
    series: IndicatorSeries?,
    snapshot: IndicatorSnapshot?,
    activeSignal: TradingSignal?,
    fourHourSr: FourHourSupportResistance,
    overlays: ChartOverlayConfig,
    chartHeightDp: Int,
    visibleBarCount: Int,
    decimals: Int,
    modifier: Modifier = Modifier
) {
    if (candles.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(chartHeightDp.dp)
                .background(ObsidianBg, RoundedCornerShape(12.dp))
                .border(1.dp, GlassStroke, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Waiting for live market candles...",
                style = MaterialTheme.typography.bodyMedium,
                color = TextMuted
            )
        }
        return
    }

    val total = candles.size
    val clampedVisible = visibleBarCount.coerceIn(20, min(140, total).coerceAtLeast(20))
    var scrollOffset by remember(candles.size) { mutableFloatStateOf(0f) }
    var selectedIdx by remember(candles.size) { mutableIntStateOf(candles.lastIndex) }

    val endIdx = (total - scrollOffset.roundToInt()).coerceIn(clampedVisible.coerceAtMost(total), total)
    val startIdx = (endIdx - clampedVisible).coerceAtLeast(0)
    val slice = candles.subList(startIdx, endIdx)

    val inspectedCandle = candles[selectedIdx.coerceIn(0, candles.lastIndex)]
    val fmtTime = remember {
        SimpleDateFormat("MM/dd HH:mm", Locale.US).apply { timeZone = IctSmcEngine.formatWarsawTime(0).let { TimeZone.getTimeZone("Europe/Warsaw") } }
    }
    val textMeasurer = rememberTextMeasurer()

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = fmtTime.format(Date(inspectedCandle.timestampEpochSec * 1000L)) + " WAW",
                style = MaterialTheme.typography.labelSmall,
                color = QuantCyan
            )
            Text(
                text = "O ${formatPrice(inspectedCandle.open, decimals)}  H ${formatPrice(inspectedCandle.high, decimals)}  L ${formatPrice(inspectedCandle.low, decimals)}  C ${formatPrice(inspectedCandle.close, decimals)}",
                style = MaterialTheme.typography.labelSmall,
                color = TextPrimary
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(chartHeightDp.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(ObsidianBg)
                .border(1.dp, GlassStroke, RoundedCornerShape(12.dp))
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(candles.size, clampedVisible) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            val deltaBars = dragAmount.x / (size.width / clampedVisible.toFloat().coerceAtLeast(1f))
                            scrollOffset = (scrollOffset + deltaBars).coerceIn(0f, (total - 20).coerceAtLeast(0).toFloat())
                        }
                    }
                    .pointerInput(candles.size, startIdx, endIdx) {
                        detectTapGestures { offset ->
                            val rel = (offset.x / size.width).coerceIn(0f, 0.999f)
                            val localIdx = (rel * slice.size).toInt().coerceIn(0, slice.lastIndex)
                            selectedIdx = startIdx + localIdx
                        }
                    }
            ) {
                val padTop = 18f
                val padBottom = 18f
                val chartHeight = size.height - padTop - padBottom
                val chartWidth = size.width

                var minPrice = slice.minOf { it.low }
                var maxPrice = slice.maxOf { it.high }

                if (overlays.showBollinger && series != null) {
                    val bbSliceU = series.bbUpper.subList(startIdx, endIdx)
                    val bbSliceL = series.bbLower.subList(startIdx, endIdx)
                    maxPrice = max(maxPrice, bbSliceU.max())
                    minPrice = min(minPrice, bbSliceL.min())
                }
                val priceRange = (maxPrice - minPrice).coerceAtLeast(1e-6)
                fun yFor(p: Double): Float {
                    return padTop + chartHeight - (((p - minPrice) / priceRange).toFloat() * chartHeight)
                }

                // Grid
                val gridStroke = Color(0xFF162030)
                repeat(4) { step ->
                    val y = padTop + (chartHeight / 3f) * step
                    drawLine(gridStroke, Offset(0f, y), Offset(chartWidth, y), strokeWidth = 1f)
                }

                // Premium & Discount + Equilibrium + OTE
                if (overlays.showPremiumDiscount && snapshot?.premiumDiscount != null) {
                    val pd = snapshot.premiumDiscount
                    val eqY = yFor(pd.equilibrium.coerceIn(minPrice, maxPrice))
                    if (pd.dealingRangeHigh > pd.equilibrium) {
                        val yHigh = yFor(min(pd.dealingRangeHigh, maxPrice))
                        drawRect(
                            color = BearCrimson.copy(alpha = 0.04f),
                            topLeft = Offset(0f, yHigh),
                            size = Size(chartWidth, (eqY - yHigh).coerceAtLeast(1f))
                        )
                    }
                    if (pd.dealingRangeLow < pd.equilibrium) {
                        val yLow = yFor(max(pd.dealingRangeLow, minPrice))
                        drawRect(
                            color = BullEmerald.copy(alpha = 0.04f),
                            topLeft = Offset(0f, eqY),
                            size = Size(chartWidth, (yLow - eqY).coerceAtLeast(1f))
                        )
                    }
                    if (pd.equilibrium in minPrice..maxPrice) {
                        drawLine(
                            color = TextMuted.copy(alpha = 0.55f),
                            start = Offset(0f, eqY),
                            end = Offset(chartWidth, eqY),
                            strokeWidth = 1.2f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                        )
                    }
                }

                // No-Trade Zone shaded area
                if (overlays.showNoTradeZones && snapshot != null && snapshot.noTradingZone.isActive) {
                    val zLow = snapshot.noTradingZone.zoneLow
                    val zHigh = snapshot.noTradingZone.zoneHigh
                    if (zLow != null && zHigh != null && zHigh >= minPrice && zLow <= maxPrice) {
                        val yTop = yFor(min(zHigh, maxPrice))
                        val yBot = yFor(max(zLow, minPrice))
                        drawRect(
                            color = HoldAmber.copy(alpha = 0.11f),
                            topLeft = Offset(0f, yTop),
                            size = Size(chartWidth, (yBot - yTop).coerceAtLeast(4f))
                        )
                    }
                }

                // Session Ranges (Asian / London / New York)
                snapshot?.sessions?.forEach { sess ->
                    val enabled = when (sess.name) {
                        "Asian" -> overlays.showAsianSession
                        "London" -> overlays.showLondonSession
                        else -> overlays.showNySession
                    }
                    val sessColor = when (sess.name) {
                        "Asian" -> IndigoAccent
                        "London" -> QuantCyan
                        else -> HoldAmber
                    }
                    if (enabled && sess.sessionHigh != null && sess.sessionLow != null &&
                        sess.sessionHigh >= minPrice && sess.sessionLow <= maxPrice
                    ) {
                        val yT = yFor(min(sess.sessionHigh, maxPrice))
                        val yB = yFor(max(sess.sessionLow, minPrice))
                        drawRect(sessColor.copy(alpha = 0.07f), Offset(0f, yT), Size(chartWidth, (yB - yT).coerceAtLeast(2f)))
                        drawLine(sessColor.copy(alpha = 0.45f), Offset(0f, yT), Offset(chartWidth, yT), 1f)
                        drawLine(sessColor.copy(alpha = 0.45f), Offset(0f, yB), Offset(chartWidth, yB), 1f)
                    }
                }

                // 4-Hour Candles Support & Resistance
                if (overlays.show4hSupportResistance) {
                    val dash4h = PathEffect.dashPathEffect(floatArrayOf(14f, 6f), 0f)
                    fourHourSr.supports.forEach { lv ->
                        if (lv in minPrice..maxPrice) {
                            val y = yFor(lv)
                            drawLine(BullEmerald.copy(alpha = 0.7f), Offset(0f, y), Offset(chartWidth, y), strokeWidth = 2f, pathEffect = dash4h)
                            val labelResult = textMeasurer.measure("4H S", TextStyle(color = BullEmerald, fontSize = 9.sp, fontWeight = FontWeight.Bold))
                            drawText(labelResult, topLeft = Offset(6f, (y - 12f).coerceAtLeast(2f)))
                        }
                    }
                    fourHourSr.resistances.forEach { lv ->
                        if (lv in minPrice..maxPrice) {
                            val y = yFor(lv)
                            drawLine(BearCrimson.copy(alpha = 0.7f), Offset(0f, y), Offset(chartWidth, y), strokeWidth = 2f, pathEffect = dash4h)
                            val labelResult = textMeasurer.measure("4H R", TextStyle(color = BearCrimson, fontSize = 9.sp, fontWeight = FontWeight.Bold))
                            drawText(labelResult, topLeft = Offset(6f, (y - 12f).coerceAtLeast(2f)))
                        }
                    }
                }

                val barWidth = chartWidth / slice.size.toFloat().coerceAtLeast(1f)
                val candleBodyWidth = (barWidth * 0.62f).coerceIn(2f, 16f)

                // Triangle Pattern Overlay
                if (overlays.showTrianglePattern && snapshot?.trianglePattern != null) {
                    val tri = snapshot.trianglePattern
                    val x1 = ((tri.startIndex - startIdx).coerceIn(0, slice.lastIndex) + 0.5f) * barWidth
                    val x2 = ((tri.endIndex - startIdx).coerceIn(0, slice.lastIndex) + 0.5f) * barWidth
                    if (x2 > x1) {
                        val yU1 = yFor(tri.upperStartPrice.coerceIn(minPrice, maxPrice))
                        val yU2 = yFor(tri.upperEndPrice.coerceIn(minPrice, maxPrice))
                        val yL1 = yFor(tri.lowerStartPrice.coerceIn(minPrice, maxPrice))
                        val yL2 = yFor(tri.lowerEndPrice.coerceIn(minPrice, maxPrice))
                        val triPath = Path().apply {
                            moveTo(x1, yU1)
                            lineTo(x2, yU2)
                            lineTo(x2, yL2)
                            lineTo(x1, yL1)
                            close()
                        }
                        drawPath(triPath, color = QuantCyan.copy(alpha = 0.08f))
                        drawLine(QuantCyan.copy(alpha = 0.85f), Offset(x1, yU1), Offset(x2, yU2), strokeWidth = 2.4f)
                        drawLine(HoldAmber.copy(alpha = 0.85f), Offset(x1, yL1), Offset(x2, yL2), strokeWidth = 2.4f)
                        val triTag = tri.patternType.replace("_TRIANGLE", " TRI")
                        val triLbl = textMeasurer.measure(triTag, TextStyle(color = QuantCyan, fontSize = 9.sp, fontWeight = FontWeight.Bold))
                        drawText(triLbl, topLeft = Offset(x1.coerceAtMost(chartWidth - 80f), (min(yU1, yU2) - 14f).coerceAtLeast(2f)))
                    }
                }

                // Order Blocks & Breaker Blocks
                if (snapshot != null) {
                    snapshot.orderBlocks.forEach { ob ->
                        val show = when {
                            ob.blockType == "BREAKER_BLOCK" -> overlays.showBreakerBlocks
                            ob.direction == "BULLISH" -> overlays.showBullishOb
                            else -> overlays.showBearishOb
                        }
                        if (show && ob.high >= minPrice && ob.low <= maxPrice) {
                            val localStart = (ob.candleIndex - startIdx).coerceIn(0, slice.lastIndex)
                            val xStart = localStart * barWidth
                            val yTop = yFor(min(ob.high, maxPrice))
                            val yBot = yFor(max(ob.low, minPrice))
                            val obColor = when {
                                ob.blockType == "BREAKER_BLOCK" -> IndigoAccent
                                ob.direction == "BULLISH" -> BullEmerald
                                else -> BearCrimson
                            }
                            val alphaFill = if (ob.mitigated) 0.08f else 0.18f
                            drawRect(
                                color = obColor.copy(alpha = alphaFill),
                                topLeft = Offset(xStart, yTop),
                                size = Size((chartWidth - xStart).coerceAtLeast(8f), (yBot - yTop).coerceAtLeast(3f))
                            )
                            drawLine(
                                color = obColor.copy(alpha = if (ob.mitigated) 0.35f else 0.85f),
                                start = Offset(xStart, yTop),
                                end = Offset(chartWidth, yTop),
                                strokeWidth = 1.4f
                            )
                        }
                    }

                    // FVGs & Inverse FVGs + Consequent Encroachment (50%)
                    snapshot.fairValueGapZones.forEach { fvg ->
                        val show = when {
                            fvg.isInverse -> overlays.showInverseFvg
                            fvg.direction == "BULLISH" -> overlays.showBullishFvg
                            else -> overlays.showBearishFvg
                        }
                        if (show && !fvg.filled && fvg.high >= minPrice && fvg.low <= maxPrice) {
                            val localStart = (fvg.candleIndex - startIdx).coerceIn(0, slice.lastIndex)
                            val xStart = localStart * barWidth
                            val yTop = yFor(min(fvg.high, maxPrice))
                            val yBot = yFor(max(fvg.low, minPrice))
                            val yCe = yFor(fvg.consequentEncroachment.coerceIn(minPrice, maxPrice))
                            val fvgColor = when {
                                fvg.isInverse -> HoldAmber
                                fvg.direction == "BULLISH" -> QuantCyan
                                else -> IndigoAccent
                            }
                            drawRect(
                                color = fvgColor.copy(alpha = 0.15f),
                                topLeft = Offset(xStart, yTop),
                                size = Size((chartWidth - xStart).coerceAtLeast(8f), (yBot - yTop).coerceAtLeast(3f))
                            )
                            drawLine(
                                color = fvgColor.copy(alpha = 0.55f),
                                start = Offset(xStart, yCe),
                                end = Offset(chartWidth, yCe),
                                strokeWidth = 1f,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f), 0f)
                            )
                        }
                    }

                    // Liquidity Pools (BSL, SSL, EQH, EQL, PDH/PDL, PWH/PWL, Sweeps)
                    val liqDash = PathEffect.dashPathEffect(floatArrayOf(5f, 5f), 0f)
                    snapshot.liquidityZones.forEach { liq ->
                        val show = when (liq.side) {
                            "BSL", "ERL" -> overlays.showBsl
                            "SSL", "IDM" -> overlays.showSsl
                            "EQH", "EQL" -> overlays.showEqualHighLow
                            "PDH", "PDL" -> overlays.showPdhPdl
                            "PWH", "PWL" -> overlays.showPwhPwl
                            else -> overlays.showBsl || overlays.showSsl
                        } || (liq.swept && overlays.showLiquiditySweeps)
                        if (show && liq.price in minPrice..maxPrice) {
                            val y = yFor(liq.price)
                            val liqColor = if (liq.swept) HoldAmber else if (liq.side in listOf("BSL", "EQH", "PDH", "PWH")) BearCrimson.copy(alpha = 0.7f) else QuantCyan.copy(alpha = 0.7f)
                            drawLine(
                                color = liqColor,
                                start = Offset(0f, y),
                                end = Offset(chartWidth, y),
                                strokeWidth = if (liq.swept) 2.2f else 1.2f,
                                pathEffect = liqDash
                            )
                            val tag = if (liq.swept) "${liq.side} SWEPT" else liq.side
                            val lbl = textMeasurer.measure(tag, TextStyle(color = liqColor, fontSize = 8.sp, fontWeight = FontWeight.Medium))
                            drawText(lbl, topLeft = Offset(chartWidth - lbl.size.width - 8f, (y - 11f).coerceAtLeast(2f)))
                        }
                    }
                }

                // Signal Entry / SL / TP reference levels
                if (overlays.showEntrySlTp && activeSignal != null && activeSignal.action != SignalAction.HOLD) {
                    if (activeSignal.entryReferencePrice in minPrice..maxPrice) {
                        drawLine(QuantCyan.copy(alpha = 0.85f), Offset(0f, yFor(activeSignal.entryReferencePrice)), Offset(chartWidth, yFor(activeSignal.entryReferencePrice)), 2f)
                    }
                    if (activeSignal.stopLossReference in minPrice..maxPrice) {
                        drawLine(BearCrimson.copy(alpha = 0.85f), Offset(0f, yFor(activeSignal.stopLossReference)), Offset(chartWidth, yFor(activeSignal.stopLossReference)), 2f)
                    }
                    if (activeSignal.takeProfitReference in minPrice..maxPrice) {
                        drawLine(BullEmerald.copy(alpha = 0.85f), Offset(0f, yFor(activeSignal.takeProfitReference)), Offset(chartWidth, yFor(activeSignal.takeProfitReference)), 2f)
                    }
                }

                fun drawSeriesPath(values: List<Double>, color: Color, strokeW: Float = 2f) {
                    if (values.size < endIdx) return
                    val path = Path()
                    for (i in slice.indices) {
                        val x = (i + 0.5f) * barWidth
                        val y = yFor(values[startIdx + i])
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path, color = color, style = Stroke(width = strokeW))
                }

                if (overlays.showBollinger && series != null) {
                    drawSeriesPath(series.bbUpper, TextMuted.copy(alpha = 0.55f), 1.5f)
                    drawSeriesPath(series.bbLower, TextMuted.copy(alpha = 0.55f), 1.5f)
                }
                if (overlays.showEma && series != null) {
                    drawSeriesPath(series.ema9, QuantCyan, 1.8f)
                    drawSeriesPath(series.ema20, HoldAmber, 1.8f)
                    drawSeriesPath(series.ema50, IndigoAccent, 1.8f)
                    drawSeriesPath(series.ema200, BearCrimson.copy(alpha = 0.65f), 1.8f)
                }
                if (overlays.showVwap && series != null) {
                    drawSeriesPath(series.vwap, BullEmerald.copy(alpha = 0.75f), 1.8f)
                }

                // Candles
                slice.forEachIndexed { idx, c ->
                    val cx = (idx + 0.5f) * barWidth
                    val isBull = c.close >= c.open
                    val color = if (isBull) BullEmerald else BearCrimson

                    val yHigh = yFor(c.high)
                    val yLow = yFor(c.low)
                    val yOpen = yFor(c.open)
                    val yClose = yFor(c.close)

                    drawLine(color = color, start = Offset(cx, yHigh), end = Offset(cx, yLow), strokeWidth = 1.6f)

                    val top = min(yOpen, yClose)
                    val bodyH = abs(yClose - yOpen).coerceAtLeast(2f)
                    drawRect(
                        color = color,
                        topLeft = Offset(cx - candleBodyWidth / 2f, top),
                        size = Size(candleBodyWidth, bodyH)
                    )

                    if (startIdx + idx == selectedIdx) {
                        drawLine(
                            color = QuantCyan.copy(alpha = 0.45f),
                            start = Offset(cx, 0f),
                            end = Offset(cx, size.height),
                            strokeWidth = 1.5f
                        )
                    }
                }

                // Market Structure Labels directly on chart (BOS / CHoCH / MSS / HH / HL / LH / LL)
                if (overlays.showBosChochMss && snapshot != null) {
                    snapshot.structureEvents.filter { it.candleIndex in startIdx until endIdx }.takeLast(14).forEach { ev ->
                        val localIdx = ev.candleIndex - startIdx
                        val cx = ((localIdx + 0.5f) * barWidth).coerceIn(6f, chartWidth - 40f)
                        val cy = yFor(ev.price.coerceIn(minPrice, maxPrice))
                        val evColor = if (ev.direction == "BULLISH") BullEmerald else BearCrimson
                        val lbl = textMeasurer.measure(ev.label, TextStyle(color = evColor, fontSize = 8.sp, fontWeight = FontWeight.Bold))
                        val yPos = if (ev.direction == "BULLISH") (cy - 14f).coerceAtLeast(2f) else (cy + 3f).coerceAtMost(chartHeight)
                        drawText(lbl, topLeft = Offset(cx, yPos))
                    }
                }

                // Price Action + Trendline Signals (Pine Script v6 port)
                val pa = snapshot?.priceActionTrendline
                if (pa != null) {
                    // 1. Dynamic Resistance (Red) & Support (Green) Trendlines extended right
                    if (overlays.showPaTrendlines) {
                        listOfNotNull(pa.resistanceTrendline, pa.supportTrendline).forEach { tl ->
                            val lineColor = if (tl.isResistance) BearCrimson else BullEmerald
                            val dx = (tl.endIndex - tl.startIndex).toDouble()
                            val slope = if (dx != 0.0) (tl.endPrice - tl.startPrice) / dx else 0.0
                            val visibleStartIdx = max(tl.startIndex, startIdx)
                            val visibleEndIdx = endIdx - 1
                            if (visibleEndIdx > visibleStartIdx) {
                                val pStart = tl.startPrice + slope * (visibleStartIdx - tl.startIndex)
                                val pEnd = tl.startPrice + slope * (visibleEndIdx - tl.startIndex)
                                val x1 = ((visibleStartIdx - startIdx) + 0.5f) * barWidth
                                val x2 = chartWidth
                                val y1 = yFor(pStart.coerceIn(minPrice, maxPrice))
                                val y2 = yFor(pEnd.coerceIn(minPrice, maxPrice))
                                drawLine(
                                    color = lineColor.copy(alpha = 0.9f),
                                    start = Offset(x1, y1),
                                    end = Offset(x2, y2),
                                    strokeWidth = 3f
                                )
                                val tagTxt = if (tl.isResistance) "RES TL" else "SUP TL"
                                val tlLbl = textMeasurer.measure(tagTxt, TextStyle(color = lineColor, fontSize = 8.sp, fontWeight = FontWeight.Bold))
                                drawText(tlLbl, topLeft = Offset((chartWidth - tlLbl.size.width - 8f).coerceAtLeast(4f), (y2 - 12f).coerceIn(2f, chartHeight)))
                            }
                        }
                    }

                    // 2. Swing Structure Labels (SH / HH / LH above pivot highs; SL / HL / LL below pivot lows)
                    if (overlays.showPaStructure) {
                        pa.swingLabels.filter { it.candleIndex in startIdx until endIdx }.forEach { sw ->
                            val localIdx = sw.candleIndex - startIdx
                            val cx = ((localIdx + 0.5f) * barWidth).coerceIn(10f, chartWidth - 28f)
                            val cy = yFor(sw.price.coerceIn(minPrice, maxPrice))
                            val pillColor = if (sw.isBullishColor) BullEmerald else BearCrimson
                            val measured = textMeasurer.measure(sw.label, TextStyle(color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.Bold))
                            val padX = 5f
                            val padY = 2f
                            val boxW = measured.size.width + padX * 2f
                            val boxH = measured.size.height + padY * 2f
                            val topY = if (sw.isHigh) (cy - boxH - 4f).coerceAtLeast(2f) else (cy + 4f).coerceAtMost(chartHeight - boxH)
                            val leftX = (cx - boxW / 2f).coerceIn(2f, (chartWidth - boxW - 2f).coerceAtLeast(2f))
                            drawRoundRect(
                                color = pillColor.copy(alpha = 0.9f),
                                topLeft = Offset(leftX, topY),
                                size = Size(boxW, boxH),
                                cornerRadius = CornerRadius(6f, 6f)
                            )
                            drawText(measured, topLeft = Offset(leftX + padX, topY + padY))
                        }
                    }

                    // 3. BUY / SELL Breakout Signals (green BUY below bar, red SELL above bar)
                    if (overlays.showPaSignals) {
                        pa.signalMarkers.filter { it.candleIndex in startIdx until endIdx }.forEach { mk ->
                            val localIdx = mk.candleIndex - startIdx
                            val isBuy = mk.action == SignalAction.BUY
                            val cx = ((localIdx + 0.5f) * barWidth).coerceIn(14f, chartWidth - 34f)
                            val cy = yFor(mk.price.coerceIn(minPrice, maxPrice))
                            val sigColor = if (isBuy) BullEmerald else BearCrimson
                            val text = if (isBuy) "▲ BUY" else "▼ SELL"
                            val measured = textMeasurer.measure(text, TextStyle(color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.Bold))
                            val padX = 6f
                            val padY = 3f
                            val boxW = measured.size.width + padX * 2f
                            val boxH = measured.size.height + padY * 2f
                            val topY = if (isBuy) (cy + 6f).coerceAtMost(chartHeight - boxH) else (cy - boxH - 6f).coerceAtLeast(2f)
                            val leftX = (cx - boxW / 2f).coerceIn(2f, (chartWidth - boxW - 2f).coerceAtLeast(2f))
                            drawRoundRect(
                                color = sigColor,
                                topLeft = Offset(leftX, topY),
                                size = Size(boxW, boxH),
                                cornerRadius = CornerRadius(8f, 8f)
                            )
                            drawText(measured, topLeft = Offset(leftX + padX, topY + padY))
                        }
                    }
                }
            }

            Text(
                text = formatPrice(maxPriceLabel(slice), decimals),
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
            )
            Text(
                text = formatPrice(minPriceLabel(slice), decimals),
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
            )
        }
    }
}

private fun maxPriceLabel(slice: List<Candle>): Double = slice.maxOfOrNull { it.high } ?: 0.0
private fun minPriceLabel(slice: List<Candle>): Double = slice.minOfOrNull { it.low } ?: 0.0

@Composable
fun OscillatorSubChartCanvas(
    candles: List<Candle>,
    series: IndicatorSeries?,
    mode: String,
    modifier: Modifier = Modifier
) {
    if (series == null || candles.isEmpty()) return
    val count = min(70, candles.size)
    val startIdx = candles.size - count

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(92.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(ObsidianBg)
            .border(1.dp, GlassStroke, RoundedCornerShape(10.dp))
            .padding(6.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val stepX = w / count.toFloat().coerceAtLeast(1f)

            when (mode) {
                "RSI" -> {
                    val y70 = h * (1f - 0.70f)
                    val y30 = h * (1f - 0.30f)
                    val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                    drawLine(BearCrimson.copy(alpha = 0.45f), Offset(0f, y70), Offset(w, y70), strokeWidth = 1.5f, pathEffect = dash)
                    drawLine(BullEmerald.copy(alpha = 0.45f), Offset(0f, y30), Offset(w, y30), strokeWidth = 1.5f, pathEffect = dash)

                    val path = Path()
                    for (i in 0 until count) {
                        val v = series.rsi14[startIdx + i].coerceIn(0.0, 100.0)
                        val x = (i + 0.5f) * stepX
                        val y = h * (1f - (v / 100.0).toFloat())
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path, QuantCyan, style = Stroke(2.2f))
                }
                "MACD" -> {
                    val histSlice = series.macdHist.subList(startIdx, candles.size)
                    val maxAbs = max(histSlice.maxOfOrNull { abs(it) } ?: 1e-6, 1e-6)
                    val midY = h / 2f
                    drawLine(GlassStroke, Offset(0f, midY), Offset(w, midY), 1f)
                    histSlice.forEachIndexed { idx, v ->
                        val barH = ((abs(v) / maxAbs).toFloat() * (h * 0.45f)).coerceAtLeast(1.5f)
                        val x = (idx + 0.2f) * stepX
                        val color = if (v >= 0) BullEmerald.copy(alpha = 0.8f) else BearCrimson.copy(alpha = 0.8f)
                        drawRect(
                            color = color,
                            topLeft = Offset(x, if (v >= 0) midY - barH else midY),
                            size = Size((stepX * 0.6f).coerceAtLeast(1.5f), barH)
                        )
                    }
                }
                else -> {
                    val pathK = Path()
                    val pathD = Path()
                    for (i in 0 until count) {
                        val kVal = series.stochRsiK[startIdx + i].coerceIn(0.0, 100.0)
                        val dVal = series.stochRsiD[startIdx + i].coerceIn(0.0, 100.0)
                        val x = (i + 0.5f) * stepX
                        val yk = h * (1f - (kVal / 100.0).toFloat())
                        val yd = h * (1f - (dVal / 100.0).toFloat())
                        if (i == 0) {
                            pathK.moveTo(x, yk); pathD.moveTo(x, yd)
                        } else {
                            pathK.lineTo(x, yk); pathD.lineTo(x, yd)
                        }
                    }
                    drawPath(pathK, QuantCyan, style = Stroke(2f))
                    drawPath(pathD, HoldAmber, style = Stroke(1.8f))
                }
            }
        }
    }
}

@Composable
fun LineCurveCanvas(
    values: List<Double>,
    lineColor: Color,
    modifier: Modifier = Modifier,
    referenceDiagonal: Boolean = false
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(140.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(ObsidianBg)
            .border(1.dp, GlassStroke, RoundedCornerShape(10.dp))
            .padding(10.dp)
    ) {
        if (values.size < 2) {
            Text(
                text = "Not enough out-of-sample points yet.",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                modifier = Modifier.align(Alignment.Center)
            )
            return
        }
        Canvas(modifier = Modifier.fillMaxSize()) {
            val minV = if (referenceDiagonal) 0.0 else values.min()
            val maxV = if (referenceDiagonal) 1.0 else values.max()
            val range = (maxV - minV).coerceAtLeast(1e-6)

            if (referenceDiagonal) {
                val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                drawLine(TextMuted.copy(alpha = 0.5f), Offset(0f, size.height), Offset(size.width, 0f), strokeWidth = 1.5f, pathEffect = dash)
            }

            val path = Path()
            val stepX = size.width / (values.size - 1).coerceAtLeast(1)
            values.forEachIndexed { idx, v ->
                val x = idx * stepX
                val y = size.height - (((v - minV) / range).toFloat() * size.height)
                if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, lineColor, style = Stroke(3f))
        }
    }
}

@Composable
fun StatusDot(color: Color) {
    Box(
        modifier = Modifier
            .size(8.dp)
            .clip(CircleShape)
            .background(color)
    )
}

@Composable
fun NoTradingZoneBanner(
    status: NoTradingZoneStatus,
    decimals: Int,
    modifier: Modifier = Modifier
) {
    val (bg, fg) = when (status.classification) {
        NoTradeClassification.CLEAR -> BullEmeraldMuted.copy(alpha = 0.3f) to BullEmerald
        NoTradeClassification.HIGH_RISK_AREA, NoTradeClassification.NO_TRADE -> BearCrimsonMuted.copy(alpha = 0.45f) to BearCrimson
        NoTradeClassification.POTENTIAL_BREAKOUT_AREA -> QuantCyanMutedColor() to QuantCyan
        else -> HoldAmberMuted.copy(alpha = 0.45f) to HoldAmber
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(1.dp, fg.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp)
    ) {
        Icon(
            imageVector = if (status.isActive) Icons.Default.Block else Icons.Default.CheckCircle,
            contentDescription = status.classification.label,
            tint = fg,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (status.isActive) "${status.classification.label} — HOLD Prioritized" else "CLEAR — Outside No-Trade Zone",
                style = MaterialTheme.typography.labelMedium,
                color = fg,
                fontWeight = FontWeight.Bold
            )
            if (status.isActive && status.reasons.isNotEmpty()) {
                val rangeStr = if (status.zoneLow != null && status.zoneHigh != null) {
                    " • Band ${formatPrice(status.zoneLow, decimals)}–${formatPrice(status.zoneHigh, decimals)}"
                } else ""
                Text(
                    text = status.reasons.take(3).joinToString(" • ") + rangeStr,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextPrimary
                )
            }
        }
    }
}

private fun QuantCyanMutedColor() = Color(0xFF0C4A6E)

@Composable
fun TradingSessionsCard(
    sessions: List<TradingSessionInfo>,
    decimals: Int,
    modifier: Modifier = Modifier
) {
    TerminalCard(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Schedule, contentDescription = "Trading Sessions", tint = QuantCyan, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text("3 SESSIONS (EUROPE/WARSAW)", style = MaterialTheme.typography.labelMedium, color = QuantCyan)
            }
            Text("DST Auto", style = MaterialTheme.typography.labelSmall, color = TextMuted)
        }
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            sessions.forEach { s ->
                val accent = if (s.inKillZone) QuantCyan else if (s.isOpen) BullEmerald else TextMuted
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(ElevatedPanel)
                        .border(1.dp, if (s.isOpen) accent.copy(alpha = 0.55f) else GlassStroke, RoundedCornerShape(8.dp))
                        .padding(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = s.name.substringBefore(" "),
                            style = MaterialTheme.typography.labelMedium,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (s.inKillZone) "KZ" else if (s.isOpen) "OPEN" else "CLOSED",
                            style = MaterialTheme.typography.labelSmall,
                            color = accent
                        )
                    }
                    Text(
                        text = s.windowWarsaw.ifEmpty { s.windowUtc },
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (s.countdownText.isNotBlank()) {
                        Text(s.countdownText, style = MaterialTheme.typography.labelSmall, color = QuantCyan, maxLines = 1)
                    }
                    if (s.sessionHigh != null && s.sessionLow != null) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = "H ${formatPrice(s.sessionHigh, decimals)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = BullEmerald
                        )
                        Text(
                            text = "L ${formatPrice(s.sessionLow, decimals)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = BearCrimson
                        )
                    }
                    if (!s.overlapNote.isNullOrBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(s.overlapNote, style = MaterialTheme.typography.labelSmall, color = HoldAmber, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Session timing provides liquidity context only and does not guarantee a trade.",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted
        )
    }
}

@Composable
fun TradingNewsCard(
    assetName: String,
    news: List<NewsItem>,
    isLoading: Boolean,
    modifier: Modifier = Modifier
) {
    val uriHandler = LocalUriHandler.current
    TerminalCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Newspaper, contentDescription = "Trading News", tint = QuantCyan, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text("LIVE TRADING NEWS • $assetName", style = MaterialTheme.typography.labelMedium, color = QuantCyan)
            }
            if (isLoading) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = QuantCyan)
            }
        }
        Spacer(Modifier.height(8.dp))
        if (news.isEmpty()) {
            Text(
                text = if (isLoading) "Loading live market headlines..." else "No live headlines available offline or for this ticker right now.",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted
            )
        } else {
            news.take(5).forEach { item ->
                val impactColor = if (item.impactLevel == "HIGH") BearCrimson else HoldAmber
                val sentColor = when (item.sentimentHint) {
                    "BULLISH" -> BullEmerald
                    "BEARISH" -> BearCrimson
                    else -> TextSecondary
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 5.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(ElevatedPanel)
                        .clickable {
                            if (item.link.startsWith("http")) {
                                runCatching { uriHandler.openUri(item.link) }
                            }
                        }
                        .padding(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "${item.impactLevel} IMPACT",
                                style = MaterialTheme.typography.labelSmall,
                                color = impactColor
                            )
                            Text(
                                text = item.sentimentHint,
                                style = MaterialTheme.typography.labelSmall,
                                color = sentColor
                            )
                            if (item.isGoodNewsEmergency) {
                                Text(
                                    text = "CATALYST",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = BullEmerald,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = "Open article",
                            tint = TextMuted,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "${item.source} • ${item.relevantMarket} • ${if (item.isConfirmed) "Verified RSS" else "Unverified"} • ${item.published}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
