package com.example.domain.quant

import com.example.data.model.Candle
import com.example.data.model.FairValueGapZone
import com.example.data.model.FourHourSupportResistance
import com.example.data.model.Fvg15mSetupAnalysis
import com.example.data.model.IndicatorSeries
import com.example.data.model.LiquidityZone
import com.example.data.model.MarketStructureEvent
import com.example.data.model.NewsRiskAssessment
import com.example.data.model.NoTradeClassification
import com.example.data.model.NoTradingZoneStatus
import com.example.data.model.OrderBlockZone
import com.example.data.model.PremiumDiscountAnalysis
import com.example.data.model.PriceActionSignalMarker
import com.example.data.model.PriceActionTrendlineResult
import com.example.data.model.SignalAction
import com.example.data.model.SwingPointLabel
import com.example.data.model.Timeframe
import com.example.data.model.TradingSessionInfo
import com.example.data.model.TrendlineLine
import com.example.data.model.TrianglePattern
import com.example.data.model.UserSettings
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Advanced ICT (Inner Circle Trader) & Smart Money Concepts (SMC) Engine.
 * All structures are deterministic price-action interpretations from OHLCV candles.
 */
object IctSmcEngine {

    private val warsawTz: TimeZone get() = TimeZone.getTimeZone("Europe/Warsaw")
    private val utcTz: TimeZone get() = TimeZone.getTimeZone("UTC")

    fun formatWarsawTime(epochMillis: Long): String {
        val fmt = SimpleDateFormat("HH:mm z", Locale.US).apply { timeZone = warsawTz }
        return fmt.format(Date(epochMillis))
    }

    fun formatWarsawDateTime(epochMillis: Long): String {
        val fmt = SimpleDateFormat("MMM dd HH:mm z", Locale.US).apply { timeZone = warsawTz }
        return fmt.format(Date(epochMillis))
    }

    fun formatUtcWindowToWarsawWindow(startUtcHour: Int, endUtcHour: Int): String {
        val now = System.currentTimeMillis()
        val calUtc = Calendar.getInstance(utcTz).apply {
            timeInMillis = now
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        calUtc.set(Calendar.HOUR_OF_DAY, startUtcHour.coerceIn(0, 23))
        val startMs = calUtc.timeInMillis
        calUtc.set(Calendar.HOUR_OF_DAY, endUtcHour.coerceIn(0, 23))
        val endMs = calUtc.timeInMillis
        val fmt = SimpleDateFormat("HH:mm", Locale.US).apply { timeZone = warsawTz }
        val tzAbbr = SimpleDateFormat("z", Locale.US).apply { timeZone = warsawTz }.format(Date(now))
        return "${fmt.format(Date(startMs))} - ${fmt.format(Date(endMs))} $tzAbbr"
    }

    fun detectMarketStructure(
        candles: List<Candle>,
        atr14: List<Double>,
        lookback: Int = 100
    ): List<MarketStructureEvent> {
        val n = candles.size
        if (n < 12) return emptyList()
        val start = max(2, n - lookback)
        val events = mutableListOf<MarketStructureEvent>()

        val swingHighs = mutableListOf<Pair<Int, Double>>()
        val swingLows = mutableListOf<Pair<Int, Double>>()

        for (i in start until (n - 2)) {
            val c = candles[i]
            if (c.high > candles[i - 1].high && c.high >= candles[i - 2].high &&
                c.high > candles[i + 1].high && c.high >= candles[i + 2].high
            ) {
                val prev = swingHighs.lastOrNull()?.second
                val label = if (prev == null || c.high > prev) "HH" else "LH"
                swingHighs.add(i to c.high)
                events.add(
                    MarketStructureEvent(
                        type = label,
                        direction = if (label == "HH") "BULLISH" else "BEARISH",
                        price = c.high,
                        candleIndex = i,
                        timestampEpochSec = c.timestampEpochSec,
                        label = label,
                        description = if (label == "HH") "Higher High swing formed" else "Lower High swing formed"
                    )
                )
            }
            if (c.low < candles[i - 1].low && c.low <= candles[i - 2].low &&
                c.low < candles[i + 1].low && c.low <= candles[i + 2].low
            ) {
                val prev = swingLows.lastOrNull()?.second
                val label = if (prev == null || c.low > prev) "HL" else "LL"
                swingLows.add(i to c.low)
                events.add(
                    MarketStructureEvent(
                        type = label,
                        direction = if (label == "HL") "BULLISH" else "BEARISH",
                        price = c.low,
                        candleIndex = i,
                        timestampEpochSec = c.timestampEpochSec,
                        label = label,
                        description = if (label == "HL") "Higher Low swing formed" else "Lower Low swing formed"
                    )
                )
            }
        }

        // Detect BOS, CHoCH, MSS & Displacement
        var currentTrend = "NEUTRAL"
        var lastConfirmedHigh = swingHighs.firstOrNull()?.second ?: candles[start].high
        var lastConfirmedLow = swingLows.firstOrNull()?.second ?: candles[start].low
        var highBrokenIdx = -1
        var lowBrokenIdx = -1

        for (i in (start + 3) until n) {
            val c = candles[i]
            val atr = max(atr14.getOrElse(i) { 0.0 }, c.close * 0.0005)
            val body = abs(c.close - c.open)
            val range = max(c.high - c.low, 1e-9)

            // Update tracked swings prior to current bar
            swingHighs.lastOrNull { it.first < i - 2 }?.let { lastConfirmedHigh = it.second }
            swingLows.lastOrNull { it.first < i - 2 }?.let { lastConfirmedLow = it.second }

            // Bullish structure break (close above last swing high)
            if (c.close > lastConfirmedHigh && i > highBrokenIdx + 2) {
                val isReversal = currentTrend == "BEARISH"
                val type = when {
                    isReversal && body >= 1.3 * atr -> "MSS"
                    isReversal -> "CHoCH"
                    else -> "BOS"
                }
                currentTrend = "BULLISH"
                highBrokenIdx = i
                events.add(
                    MarketStructureEvent(
                        type = type,
                        direction = "BULLISH",
                        price = lastConfirmedHigh,
                        candleIndex = i,
                        timestampEpochSec = c.timestampEpochSec,
                        label = "$type ↑",
                        description = "Bullish $type: candle closed above swing high"
                    )
                )
            } else if (c.close < lastConfirmedLow && i > lowBrokenIdx + 2) {
                val isReversal = currentTrend == "BULLISH"
                val type = when {
                    isReversal && body >= 1.3 * atr -> "MSS"
                    isReversal -> "CHoCH"
                    else -> "BOS"
                }
                currentTrend = "BEARISH"
                lowBrokenIdx = i
                events.add(
                    MarketStructureEvent(
                        type = type,
                        direction = "BEARISH",
                        price = lastConfirmedLow,
                        candleIndex = i,
                        timestampEpochSec = c.timestampEpochSec,
                        label = "$type ↓",
                        description = "Bearish $type: candle closed below swing low"
                    )
                )
            }

            // Strong Displacement or Rejection candles on recent bars
            if (i >= n - 15) {
                if (body >= 1.75 * atr && body / range >= 0.65) {
                    val dir = if (c.close > c.open) "BULLISH" else "BEARISH"
                    events.add(
                        MarketStructureEvent(
                            type = "DISPLACEMENT",
                            direction = dir,
                            price = c.close,
                            candleIndex = i,
                            timestampEpochSec = c.timestampEpochSec,
                            label = if (dir == "BULLISH") "DISP ↑" else "DISP ↓",
                            description = "$dir displacement candle (${"%.1f".format(Locale.US, body / atr)}x ATR)"
                        )
                    )
                } else {
                    val upperWick = c.high - max(c.open, c.close)
                    val lowerWick = min(c.open, c.close) - c.low
                    if (lowerWick > body * 2.2 && lowerWick > 0.55 * range) {
                        events.add(
                            MarketStructureEvent(
                                type = "REJECTION",
                                direction = "BULLISH",
                                price = c.low,
                                candleIndex = i,
                                timestampEpochSec = c.timestampEpochSec,
                                label = "REJ ↑",
                                description = "Strong bullish rejection wick"
                            )
                        )
                    } else if (upperWick > body * 2.2 && upperWick > 0.55 * range) {
                        events.add(
                            MarketStructureEvent(
                                type = "REJECTION",
                                direction = "BEARISH",
                                price = c.high,
                                candleIndex = i,
                                timestampEpochSec = c.timestampEpochSec,
                                label = "REJ ↓",
                                description = "Strong bearish rejection wick"
                            )
                        )
                    }
                }
            }
        }

        return events.sortedBy { it.candleIndex }.takeLast(28)
    }

    fun detectOrderBlocksAndFvgs(
        candles: List<Candle>,
        atr14: List<Double>,
        timeframeCode: String,
        htfBias: String = "NEUTRAL",
        lookback: Int = 110
    ): Pair<List<OrderBlockZone>, List<FairValueGapZone>> {
        val n = candles.size
        if (n < 10) return emptyList<OrderBlockZone>() to emptyList()
        val start = max(0, n - lookback)

        // First detect FVGs (standard, partial/full mitigation, consequent encroachment, IFVG, BPR)
        val rawFvgs = mutableListOf<FairValueGapZone>()
        for (i in (start + 2) until n) {
            val c0 = candles[i - 2]
            val c2 = candles[i]
            if (c2.low > c0.high) {
                val low = c0.high
                val high = c2.low
                val ce = (low + high) / 2.0
                val width = (high - low).coerceAtLeast(1e-9)
                var maxPenetration = low
                var closedThrough = false
                for (j in (i + 1) until n) {
                    val bar = candles[j]
                    if (bar.low < high) {
                        maxPenetration = min(high, max(low, bar.low))
                    }
                    if (bar.close < low) {
                        closedThrough = true
                    }
                }
                val lowestSeen = ((i + 1) until n).minOfOrNull { candles[it].low } ?: high
                val fillPct = if (lowestSeen >= high) 0.0 else ((high - max(low, lowestSeen)) / width * 100.0).coerceIn(0.0, 100.0)
                val fillStatus = when {
                    fillPct >= 99.0 -> "FULLY_MITIGATED"
                    fillPct > 5.0 -> "PARTIALLY_FILLED"
                    else -> "UNFILLED"
                }
                rawFvgs.add(
                    FairValueGapZone(
                        direction = if (closedThrough) "BEARISH" else "BULLISH",
                        low = low,
                        high = high,
                        filled = fillPct >= 99.0 && !closedThrough,
                        candleIndex = i,
                        timestampEpochSec = c2.timestampEpochSec,
                        isInverse = closedThrough,
                        consequentEncroachment = ce,
                        fillStatus = if (closedThrough) "INVERTED_IFVG" else fillStatus,
                        fillPercent = fillPct,
                        timeframe = timeframeCode
                    )
                )
            } else if (c2.high < c0.low) {
                val low = c2.high
                val high = c0.low
                val ce = (low + high) / 2.0
                val width = (high - low).coerceAtLeast(1e-9)
                var closedThrough = false
                for (j in (i + 1) until n) {
                    if (candles[j].close > high) closedThrough = true
                }
                val highestSeen = ((i + 1) until n).maxOfOrNull { candles[it].high } ?: low
                val fillPct = if (highestSeen <= low) 0.0 else ((min(high, highestSeen) - low) / width * 100.0).coerceIn(0.0, 100.0)
                val fillStatus = when {
                    fillPct >= 99.0 -> "FULLY_MITIGATED"
                    fillPct > 5.0 -> "PARTIALLY_FILLED"
                    else -> "UNFILLED"
                }
                rawFvgs.add(
                    FairValueGapZone(
                        direction = if (closedThrough) "BULLISH" else "BEARISH",
                        low = low,
                        high = high,
                        filled = fillPct >= 99.0 && !closedThrough,
                        candleIndex = i,
                        timestampEpochSec = c2.timestampEpochSec,
                        isInverse = closedThrough,
                        consequentEncroachment = ce,
                        fillStatus = if (closedThrough) "INVERTED_IFVG" else fillStatus,
                        fillPercent = fillPct,
                        timeframe = timeframeCode
                    )
                )
            }
        }

        // Mark Balanced Price Ranges (BPR): overlapping Bullish & Bearish FVGs
        val fvgsWithBpr = rawFvgs.mapIndexed { idx, z ->
            val overlapsOpposing = rawFvgs.anyIndexed { oIdx, other ->
                oIdx != idx && other.direction != z.direction && other.low <= z.high && other.high >= z.low
            }
            z.copy(isBalancedPriceRange = overlapsOpposing)
        }

        // Order Blocks + Breaker Blocks + Mitigation Blocks
        val obs = mutableListOf<OrderBlockZone>()
        for (i in (start + 1) until (n - 2)) {
            val curr = candles[i]
            val nxt = candles[i + 1]
            val atr = max(atr14.getOrElse(i) { 0.0 }, curr.close * 0.0005)
            val nxtBody = abs(nxt.close - nxt.open)

            val isBullishOb = curr.close < curr.open && nxt.close > nxt.open && nxtBody >= 1.35 * atr && nxt.close > curr.high
            val isBearishOb = curr.close > curr.open && nxt.close < nxt.open && nxtBody >= 1.35 * atr && nxt.close < curr.low

            if (isBullishOb || isBearishOb) {
                val baseDir = if (isBullishOb) "BULLISH" else "BEARISH"
                val obLow = curr.low
                val obHigh = curr.high

                var retestCount = 0
                var touched = false
                var brokenThrough = false
                var breakerConfirmed = false

                for (j in (i + 2) until n) {
                    val bar = candles[j]
                    val inZone = bar.low <= obHigh && bar.high >= obLow
                    if (inZone) {
                        if (!touched) retestCount++
                        touched = true
                    } else {
                        touched = false
                    }
                    if (isBullishOb && bar.close < obLow) {
                        brokenThrough = true
                        if (abs(bar.close - bar.open) >= 1.1 * atr) breakerConfirmed = true
                    } else if (isBearishOb && bar.close > obHigh) {
                        brokenThrough = true
                        if (abs(bar.close - bar.open) >= 1.1 * atr) breakerConfirmed = true
                    }
                }

                val hasFvg = fvgsWithBpr.any { f ->
                    abs(f.candleIndex - (i + 1)) <= 2 && f.low <= obHigh * 1.004 && f.high >= obLow * 0.996
                }

                // Determine block classification (Order Block vs Breaker vs Mitigation)
                val blockType = when {
                    brokenThrough && breakerConfirmed -> "BREAKER_BLOCK"
                    retestCount >= 2 && !brokenThrough -> "MITIGATION_BLOCK"
                    else -> "ORDER_BLOCK"
                }
                val effectiveDir = if (blockType == "BREAKER_BLOCK") {
                    if (baseDir == "BULLISH") "BEARISH" else "BULLISH"
                } else baseDir

                val isValid = when (blockType) {
                    "BREAKER_BLOCK" -> true
                    "MITIGATION_BLOCK" -> !brokenThrough
                    else -> !brokenThrough
                }

                val evidence = buildList {
                    add("Displacement ${"%.1f".format(Locale.US, nxtBody / atr)}x ATR")
                    if (hasFvg) add("FVG Confluence")
                    if (retestCount > 0) add("Retested ${retestCount}x")
                    if (blockType == "BREAKER_BLOCK") add("Failed $baseDir OB flipped to $effectiveDir Breaker")
                    if (htfBias == effectiveDir) add("HTF ($htfBias) Aligned")
                }

                val strengthScore = (if (nxtBody >= 1.8 * atr) 2 else 1) +
                    (if (hasFvg) 2 else 0) +
                    (if (htfBias == effectiveDir) 1 else 0) +
                    (if (!brokenThrough) 1 else 0)
                val strength = when {
                    strengthScore >= 4 -> "STRONG"
                    strengthScore >= 2 -> "MODERATE"
                    else -> "WEAK"
                }

                obs.add(
                    OrderBlockZone(
                        direction = effectiveDir,
                        low = obLow,
                        high = obHigh,
                        mitigated = retestCount > 0 && blockType != "BREAKER_BLOCK",
                        candleIndex = i,
                        timestampEpochSec = curr.timestampEpochSec,
                        blockType = blockType,
                        isValid = isValid,
                        invalidationReason = if (!isValid) "Price closed beyond OB boundary" else null,
                        strength = strength,
                        retested = retestCount > 0,
                        retestCount = retestCount,
                        hasFvgConfluence = hasFvg,
                        timeframe = timeframeCode,
                        evidence = evidence
                    )
                )
            }
        }

        return obs.takeLast(12) to fvgsWithBpr.takeLast(14)
    }

    fun detectLiquidityAnalysis(
        candles: List<Candle>,
        atr14: List<Double>,
        lookback: Int = 110
    ): List<LiquidityZone> {
        val n = candles.size
        if (n < 15) return emptyList()
        val start = max(2, n - lookback)
        val atr = max(atr14.lastOrNull() ?: 0.0, candles.last().close * 0.001)
        val tol = atr * 0.35

        val swingHighs = mutableListOf<Pair<Int, Double>>()
        val swingLows = mutableListOf<Pair<Int, Double>>()
        for (i in start until (n - 2)) {
            if (candles[i].high > candles[i - 1].high && candles[i].high > candles[i + 1].high) {
                swingHighs.add(i to candles[i].high)
            }
            if (candles[i].low < candles[i - 1].low && candles[i].low < candles[i + 1].low) {
                swingLows.add(i to candles[i].low)
            }
        }

        val pools = mutableListOf<LiquidityZone>()
        val recentSlice = candles.takeLast(min(12, n))
        val latest = candles.last()

        fun evaluateSweepOrBreakout(level: Double, isHighSide: Boolean): Triple<Boolean, Boolean, String?> {
            // Distinguish true liquidity sweep (wick pierce + rejection close back inside) vs confirmed breakout (close beyond with body follow-through)
            val piercers = recentSlice.filter { if (isHighSide) it.high > level else it.low < level }
            if (piercers.isEmpty()) return Triple(false, false, null)

            val lastPiercer = piercers.last()
            val body = abs(lastPiercer.close - lastPiercer.open)
            val range = max(lastPiercer.high - lastPiercer.low, 1e-9)
            val rejectionWick = if (isHighSide) {
                lastPiercer.high - max(lastPiercer.open, lastPiercer.close)
            } else {
                min(lastPiercer.open, lastPiercer.close) - lastPiercer.low
            }

            val closedBackInside = if (isHighSide) lastPiercer.close < level else lastPiercer.close > level
            val wickEvidence = rejectionWick > body * 0.7 && rejectionWick >= 0.25 * atr
            val confirmedBreakout = if (isHighSide) {
                latest.close > level && lastPiercer.close > level && body / range >= 0.45
            } else {
                latest.close < level && lastPiercer.close < level && body / range >= 0.45
            }

            return when {
                closedBackInside && wickEvidence -> Triple(
                    true,
                    false,
                    "Liquidity sweep confirmed: wick pierced ${"%.4f".format(Locale.US, level)} with rejection close back inside range"
                )
                confirmedBreakout -> Triple(
                    false,
                    true,
                    "Confirmed structure breakout beyond ${"%.4f".format(Locale.US, level)} (candle body closed through)"
                )
                else -> Triple(false, false, "Wick touched level without sufficient rejection or breakout confirmation")
            }
        }

        // BSL & ERL (External Range Liquidity)
        swingHighs.maxByOrNull { it.second }?.let { (idx, price) ->
            val (swept, bo, ev) = evaluateSweepOrBreakout(price, true)
            pools.add(LiquidityZone("ERL", price, swept, "EXTERNAL_RANGE", bo, ev, idx, candles[idx].timestampEpochSec))
        }
        swingLows.minByOrNull { it.second }?.let { (idx, price) ->
            val (swept, bo, ev) = evaluateSweepOrBreakout(price, false)
            pools.add(LiquidityZone("ERL", price, swept, "EXTERNAL_RANGE", bo, ev, idx, candles[idx].timestampEpochSec))
        }

        // Swing High BSL / Swing Low SSL
        swingHighs.sortedBy { it.second }.takeLast(2).forEach { (idx, price) ->
            val (swept, bo, ev) = evaluateSweepOrBreakout(price, true)
            pools.add(LiquidityZone("BSL", price, swept, "BSL", bo, ev, idx, candles[idx].timestampEpochSec))
        }
        swingLows.sortedBy { it.second }.take(2).forEach { (idx, price) ->
            val (swept, bo, ev) = evaluateSweepOrBreakout(price, false)
            pools.add(LiquidityZone("SSL", price, swept, "SSL", bo, ev, idx, candles[idx].timestampEpochSec))
        }

        // Equal Highs (EQH) & Equal Lows (EQL)
        for (i in 0 until swingHighs.size) {
            for (j in i + 1 until swingHighs.size) {
                if (abs(swingHighs[i].second - swingHighs[j].second) <= tol) {
                    val avg = (swingHighs[i].second + swingHighs[j].second) / 2.0
                    val (swept, bo, ev) = evaluateSweepOrBreakout(avg, true)
                    pools.add(LiquidityZone("EQH", avg, swept, "EQUAL_HIGHS", bo, ev, swingHighs[j].first, candles[swingHighs[j].first].timestampEpochSec))
                    break
                }
            }
        }
        for (i in 0 until swingLows.size) {
            for (j in i + 1 until swingLows.size) {
                if (abs(swingLows[i].second - swingLows[j].second) <= tol) {
                    val avg = (swingLows[i].second + swingLows[j].second) / 2.0
                    val (swept, bo, ev) = evaluateSweepOrBreakout(avg, false)
                    pools.add(LiquidityZone("EQL", avg, swept, "EQUAL_LOWS", bo, ev, swingLows[j].first, candles[swingLows[j].first].timestampEpochSec))
                    break
                }
            }
        }

        // Inducement (IDM): minor internal swing closest to current price
        val cur = latest.close
        swingLows.filter { it.second < cur }.maxByOrNull { it.first }?.let { (idx, price) ->
            val (swept, bo, ev) = evaluateSweepOrBreakout(price, false)
            pools.add(LiquidityZone("IDM", price, swept, "INDUCEMENT", bo, ev, idx, candles[idx].timestampEpochSec))
        }

        // Previous Day High/Low (PDH / PDL) & Previous Week High/Low (PWH / PWL)
        val cal = Calendar.getInstance(utcTz)
        val byDay = candles.groupBy { bar ->
            cal.timeInMillis = bar.timestampEpochSec * 1000L
            cal.get(Calendar.YEAR) * 1000 + cal.get(Calendar.DAY_OF_YEAR)
        }.toSortedMap()
        if (byDay.size >= 2) {
            val prevDayKey = byDay.keys.elementAt(byDay.size - 2)
            val prevDayBars = byDay[prevDayKey].orEmpty()
            if (prevDayBars.isNotEmpty()) {
                val pdh = prevDayBars.maxOf { it.high }
                val pdl = prevDayBars.minOf { it.low }
                val (sH, bH, eH) = evaluateSweepOrBreakout(pdh, true)
                val (sL, bL, eL) = evaluateSweepOrBreakout(pdl, false)
                pools.add(LiquidityZone("PDH", pdh, sH, "PREV_DAY", bH, eH))
                pools.add(LiquidityZone("PDL", pdl, sL, "PREV_DAY", bL, eL))
            }
        }

        val byWeek = candles.groupBy { bar ->
            cal.timeInMillis = bar.timestampEpochSec * 1000L
            cal.get(Calendar.YEAR) * 100 + cal.get(Calendar.WEEK_OF_YEAR)
        }.toSortedMap()
        if (byWeek.size >= 2) {
            val prevWeekKey = byWeek.keys.elementAt(byWeek.size - 2)
            val prevWeekBars = byWeek[prevWeekKey].orEmpty()
            if (prevWeekBars.isNotEmpty()) {
                val pwh = prevWeekBars.maxOf { it.high }
                val pwl = prevWeekBars.minOf { it.low }
                val (sH, bH, eH) = evaluateSweepOrBreakout(pwh, true)
                val (sL, bL, eL) = evaluateSweepOrBreakout(pwl, false)
                pools.add(LiquidityZone("PWH", pwh, sH, "PREV_WEEK", bH, eH))
                pools.add(LiquidityZone("PWL", pwl, sL, "PREV_WEEK", bL, eL))
            }
        }

        // Deduplicate near-identical prices for same side
        return pools.distinctBy { "${it.side}_${"%.4f".format(Locale.US, it.price)}" }.take(16)
    }

    fun computePremiumDiscount(candles: List<Candle>): PremiumDiscountAnalysis? {
        if (candles.size < 20) return null
        val slice = candles.takeLast(min(100, candles.size))
        val high = slice.maxOf { it.high }
        val low = slice.minOf { it.low }
        val range = (high - low).coerceAtLeast(1e-9)
        val eq = low + 0.5 * range
        val cur = candles.last().close
        val posPct = ((cur - low) / range * 100.0).coerceIn(0.0, 100.0)
        val zone = when {
            posPct > 55.0 -> "PREMIUM"
            posPct < 45.0 -> "DISCOUNT"
            else -> "EQUILIBRIUM"
        }
        val fib = mapOf(
            "0.0" to high,
            "0.236" to high - 0.236 * range,
            "0.382" to high - 0.382 * range,
            "0.5" to eq,
            "0.618" to high - 0.618 * range,
            "0.705" to high - 0.705 * range,
            "0.786" to high - 0.786 * range,
            "1.0" to low
        )
        return PremiumDiscountAnalysis(
            dealingRangeHigh = high,
            dealingRangeLow = low,
            equilibrium = eq,
            currentZone = zone,
            currentPositionPct = posPct,
            oteHigh = high - 0.618 * range,
            oteLow = high - 0.786 * range,
            fibLevels = fib
        )
    }

    fun analyze15mFvgSetup(
        candles15m: List<Candle>,
        htfBias: String,
        minRr: Double
    ): Fvg15mSetupAnalysis {
        if (candles15m.size < 25) {
            return Fvg15mSetupAnalysis(
                htfBias = htfBias,
                summary = "Insufficient 15m candles (${candles15m.size}) for 15-minute FVG setup analysis."
            )
        }
        val atr = computeSimpleAtr(candles15m)
        val (_, fvgs15m) = detectOrderBlocksAndFvgs(candles15m, atr, Timeframe.M15.code, htfBias)
        val liqs15m = detectLiquidityAnalysis(candles15m, atr)
        val structs15m = detectMarketStructure(candles15m, atr)

        val lastPrice = candles15m.last().close
        val lastAtr = atr.lastOrNull() ?: (lastPrice * 0.005)
        val sweptLiq = liqs15m.lastOrNull { it.swept }
        val activeFvg = fvgs15m.lastOrNull { !it.filled && !it.isInverse } ?: fvgs15m.lastOrNull()

        val shiftAfterFvg = if (activeFvg != null) {
            structs15m.lastOrNull {
                it.candleIndex >= activeFvg.candleIndex - 1 && it.type in listOf("MSS", "CHoCH", "BOS")
            }
        } else null

        val returnedToFvg = if (activeFvg != null) {
            val recent = candles15m.takeLast(8)
            recent.any { it.low <= activeFvg.high && it.high >= activeFvg.low }
        } else false

        val htfAligned = activeFvg != null && (activeFvg.direction == htfBias)

        var entry: Double? = null
        var sl: Double? = null
        var tp: Double? = null
        if (activeFvg != null) {
            entry = activeFvg.consequentEncroachment
            if (activeFvg.direction == "BULLISH") {
                sl = activeFvg.low - lastAtr * 0.5
                tp = entry + (entry - sl) * minRr
            } else {
                sl = activeFvg.high + lastAtr * 0.5
                tp = entry - (sl - entry) * minRr
            }
        }

        val sweepText = sweptLiq?.let { "${it.side} swept at ${"%.4f".format(Locale.US, it.price)}" }
        val shiftText = shiftAfterFvg?.let { "${it.direction} ${it.type} at ${"%.4f".format(Locale.US, it.price)}" }

        val summary = buildString {
            append("Detected ${fvgs15m.size} 15m FVG(s) (${fvgs15m.count { !it.filled }} open). ")
            if (activeFvg != null) {
                append("Focus ${activeFvg.direction} FVG [${"%.4f".format(Locale.US, activeFvg.low)}–${"%.4f".format(Locale.US, activeFvg.high)}], CE=${"%.4f".format(Locale.US, activeFvg.consequentEncroachment)}. ")
                append(if (returnedToFvg) "Price returned to FVG. " else "Awaiting retrace into FVG. ")
                append(if (htfAligned) "Aligned with HTF ($htfBias)." else "Caution: HTF bias is $htfBias.")
            }
        }

        return Fvg15mSetupAnalysis(
            fvg15mZones = fvgs15m,
            activeSetupZone = activeFvg,
            precedingLiquiditySweep = sweepText,
            subsequentStructureShift = shiftText,
            priceReturnedToFvg = returnedToFvg,
            htfAligned = htfAligned,
            htfBias = htfBias,
            entryRef = entry,
            stopLossRef = sl,
            takeProfitRef = tp,
            summary = summary
        )
    }

    fun detectTrianglePattern(candles: List<Candle>): TrianglePattern? {
        val n = candles.size
        if (n < 30) return null
        val lookback = min(65, n)
        val start = n - lookback
        val sub = candles.subList(start, n)

        val highs = mutableListOf<Pair<Int, Double>>()
        val lows = mutableListOf<Pair<Int, Double>>()
        for (i in 2 until sub.size - 2) {
            if (sub[i].high > sub[i - 1].high && sub[i].high > sub[i + 1].high) {
                highs.add((start + i) to sub[i].high)
            }
            if (sub[i].low < sub[i - 1].low && sub[i].low < sub[i + 1].low) {
                lows.add((start + i) to sub[i].low)
            }
        }
        if (highs.size < 2 || lows.size < 2) return null

        val h1 = highs[highs.size - 2]
        val h2 = highs.last()
        val l1 = lows[lows.size - 2]
        val l2 = lows.last()
        if (h2.first <= h1.first || l2.first <= l1.first) return null

        val upperSlope = (h2.second - h1.second) / (h2.first - h1.first).toDouble()
        val lowerSlope = (l2.second - l1.second) / (l2.first - l1.first).toDouble()

        val segStart = min(h1.first, l1.first)
        val segEnd = n - 1
        val upperStart = h1.second + upperSlope * (segStart - h1.first)
        val upperEnd = h1.second + upperSlope * (segEnd - h1.first)
        val lowerStart = l1.second + lowerSlope * (segStart - l1.first)
        val lowerEnd = l1.second + lowerSlope * (segEnd - l1.first)

        val initialWidth = upperStart - lowerStart
        val endWidth = upperEnd - lowerEnd
        if (initialWidth <= 0 || endWidth <= 0 || endWidth >= initialWidth * 0.92) return null

        val avgPrice = candles.last().close.coerceAtLeast(1e-9)
        val normUpperSlope = upperSlope / avgPrice
        val normLowerSlope = lowerSlope / avgPrice

        val patternType = when {
            abs(normUpperSlope) < 0.0008 && normLowerSlope > 0.0005 -> "ASCENDING_TRIANGLE"
            abs(normLowerSlope) < 0.0008 && normUpperSlope < -0.0005 -> "DESCENDING_TRIANGLE"
            normUpperSlope < -0.0004 && normLowerSlope > 0.0004 -> "SYMMETRICAL_TRIANGLE"
            else -> return null
        }

        val lastClose = candles.last().close
        val boDir = when {
            lastClose > upperEnd -> "BULLISH_BREAKOUT"
            lastClose < lowerEnd -> "BEARISH_BREAKDOWN"
            else -> "CONVERGING"
        }
        val convergence = (1.0 - (endWidth / initialWidth)).coerceIn(0.4, 0.95)
        return TrianglePattern(
            patternType = patternType,
            startIndex = segStart,
            endIndex = segEnd,
            upperStartPrice = upperStart,
            upperEndPrice = upperEnd,
            lowerStartPrice = lowerStart,
            lowerEndPrice = lowerEnd,
            apexPrice = (upperEnd + lowerEnd) / 2.0,
            breakoutDirection = boDir,
            confidence = convergence
        )
    }

    /**
     * Exact causal Kotlin port of "Price Action + Trendline Signals" (Pine Script v6):
     * - ta.pivothigh / ta.pivotlow with configurable pivotLength (min 2, default 5)
     * - SH / HH / LH and SL / HL / LL swing structure labels
     * - Dynamic Red Resistance (prevHigh -> lastHigh) and Green Support (prevLow -> lastLow) trendlines extended right
     * - bullBreak (crossover close, lastHigh), bearBreak (crossunder close, lastLow)
     * - bullTrendBreak (crossunder close, supportLine) and bearTrendBreak (crossover close, resistanceLine)
     */
    fun computePriceActionTrendlines(
        candles: List<Candle>,
        pivotLength: Int = 5
    ): PriceActionTrendlineResult {
        val len = pivotLength.coerceAtLeast(2)
        val n = candles.size
        if (n < len * 2 + 2) {
            return PriceActionTrendlineResult(pivotLength = len)
        }

        var lastHigh: Double? = null
        var prevHigh: Double? = null
        var lastHighBar: Int? = null
        var prevHighBar: Int? = null
        var lastHighLabel: String? = null

        var lastLow: Double? = null
        var prevLow: Double? = null
        var lastLowBar: Int? = null
        var prevLowBar: Int? = null
        var lastLowLabel: String? = null

        var resLine: TrendlineLine? = null
        var supLine: TrendlineLine? = null

        val swingLabels = mutableListOf<SwingPointLabel>()
        val signalMarkers = mutableListOf<PriceActionSignalMarker>()

        var latestBuy = false
        var latestSell = false
        var latestBullTrendBreak = false
        var latestBearTrendBreak = false

        fun linePriceAt(line: TrendlineLine, barIdx: Int): Double {
            val dx = (line.endIndex - line.startIndex)
            if (dx == 0) return line.endPrice
            val slope = (line.endPrice - line.startPrice) / dx.toDouble()
            return line.startPrice + slope * (barIdx - line.startIndex)
        }

        for (i in (len * 2) until n) {
            val pIdx = i - len
            val candHigh = candles[pIdx].high
            val candLow = candles[pIdx].low

            // ta.pivothigh(high, len, len)
            var isPivotHigh = true
            for (k in (pIdx - len)..(pIdx + len)) {
                if (k == pIdx) continue
                if (candles[k].high >= candHigh && k < pIdx) { isPivotHigh = false; break }
                if (candles[k].high > candHigh && k > pIdx) { isPivotHigh = false; break }
            }
            if (isPivotHigh) {
                prevHigh = lastHigh
                prevHighBar = lastHighBar
                lastHigh = candHigh
                lastHighBar = pIdx
                val lbl = when {
                    prevHigh == null -> "SH"
                    candHigh > prevHigh -> "HH"
                    else -> "LH"
                }
                lastHighLabel = lbl
                swingLabels.add(
                    SwingPointLabel(
                        candleIndex = pIdx,
                        timestampEpochSec = candles[pIdx].timestampEpochSec,
                        price = candHigh,
                        isHigh = true,
                        label = lbl,
                        isBullishColor = prevHigh == null || candHigh > prevHigh
                    )
                )
                if (prevHigh != null && prevHighBar != null) {
                    val temp = TrendlineLine(
                        isResistance = true,
                        startIndex = prevHighBar,
                        startPrice = prevHigh,
                        endIndex = pIdx,
                        endPrice = candHigh,
                        projectedCurrentPrice = candHigh
                    )
                    resLine = temp.copy(projectedCurrentPrice = linePriceAt(temp, n - 1))
                }
            }

            // ta.pivotlow(low, len, len)
            var isPivotLow = true
            for (k in (pIdx - len)..(pIdx + len)) {
                if (k == pIdx) continue
                if (candles[k].low <= candLow && k < pIdx) { isPivotLow = false; break }
                if (candles[k].low < candLow && k > pIdx) { isPivotLow = false; break }
            }
            if (isPivotLow) {
                prevLow = lastLow
                prevLowBar = lastLowBar
                lastLow = candLow
                lastLowBar = pIdx
                val lbl = when {
                    prevLow == null -> "SL"
                    candLow > prevLow -> "HL"
                    else -> "LL"
                }
                lastLowLabel = lbl
                swingLabels.add(
                    SwingPointLabel(
                        candleIndex = pIdx,
                        timestampEpochSec = candles[pIdx].timestampEpochSec,
                        price = candLow,
                        isHigh = false,
                        label = lbl,
                        isBullishColor = prevLow == null || candLow > prevLow
                    )
                )
                if (prevLow != null && prevLowBar != null) {
                    val temp = TrendlineLine(
                        isResistance = false,
                        startIndex = prevLowBar,
                        startPrice = prevLow,
                        endIndex = pIdx,
                        endPrice = candLow,
                        projectedCurrentPrice = candLow
                    )
                    supLine = temp.copy(projectedCurrentPrice = linePriceAt(temp, n - 1))
                }
            }

            // Breakout & Trendline cross signals on bar i
            val prevClose = candles[i - 1].close
            val currClose = candles[i].close

            val bullBreak = lastHigh != null && prevClose <= lastHigh && currClose > lastHigh
            val bearBreak = lastLow != null && prevClose >= lastLow && currClose < lastLow

            val bullTrendBreak = supLine?.let { sl ->
                prevClose >= linePriceAt(sl, i - 1) && currClose < linePriceAt(sl, i)
            } ?: false
            val bearTrendBreak = resLine?.let { rl ->
                prevClose <= linePriceAt(rl, i - 1) && currClose > linePriceAt(rl, i)
            } ?: false

            if (bullBreak) {
                signalMarkers.add(
                    PriceActionSignalMarker(
                        candleIndex = i,
                        timestampEpochSec = candles[i].timestampEpochSec,
                        price = candles[i].low,
                        action = SignalAction.BUY,
                        triggerType = "STRUCTURE_BREAKOUT"
                    )
                )
            }
            if (bearBreak) {
                signalMarkers.add(
                    PriceActionSignalMarker(
                        candleIndex = i,
                        timestampEpochSec = candles[i].timestampEpochSec,
                        price = candles[i].high,
                        action = SignalAction.SELL,
                        triggerType = "STRUCTURE_BREAKOUT"
                    )
                )
            }

            if (i == n - 1) {
                latestBuy = bullBreak
                latestSell = bearBreak
                latestBullTrendBreak = bullTrendBreak
                latestBearTrendBreak = bearTrendBreak
            }
        }

        return PriceActionTrendlineResult(
            pivotLength = len,
            lastHigh = lastHigh,
            prevHigh = prevHigh,
            lastHighLabel = lastHighLabel,
            lastLow = lastLow,
            prevLow = prevLow,
            lastLowLabel = lastLowLabel,
            swingLabels = swingLabels.takeLast(50),
            resistanceTrendline = resLine?.copy(projectedCurrentPrice = linePriceAt(resLine, n - 1)),
            supportTrendline = supLine?.copy(projectedCurrentPrice = linePriceAt(supLine, n - 1)),
            signalMarkers = signalMarkers.takeLast(40),
            latestBuySignal = latestBuy,
            latestSellSignal = latestSell,
            latestBullTrendBreak = latestBullTrendBreak,
            latestBearTrendBreak = latestBearTrendBreak
        )
    }

    fun computeFourHourSupportResistance(candles4h: List<Candle>): FourHourSupportResistance {
        if (candles4h.size < 10) return FourHourSupportResistance(candleCount = candles4h.size)
        val n = candles4h.size
        val start = max(2, n - 120)
        val supports = mutableListOf<Double>()
        val resistances = mutableListOf<Double>()
        for (i in start until (n - 2)) {
            val l = candles4h[i].low
            val h = candles4h[i].high
            if (l < candles4h[i - 1].low && l < candles4h[i - 2].low && l < candles4h[i + 1].low && l < candles4h[i + 2].low) {
                supports.add(l)
            }
            if (h > candles4h[i - 1].high && h > candles4h[i - 2].high && h > candles4h[i + 1].high && h > candles4h[i + 2].high) {
                resistances.add(h)
            }
        }
        val lastClose = candles4h.last().close
        val nearSupports = supports.filter { it <= lastClose * 1.01 }.sortedDescending().take(3)
        val nearResistances = resistances.filter { it >= lastClose * 0.99 }.sorted().take(3)
        return FourHourSupportResistance(
            supports = if (nearSupports.isNotEmpty()) nearSupports else supports.takeLast(3).sorted(),
            resistances = if (nearResistances.isNotEmpty()) nearResistances else resistances.takeLast(3).sorted(),
            last4hClose = lastClose,
            candleCount = n
        )
    }

    fun computeWarsawTradingSessions(
        candles: List<Candle>,
        settings: UserSettings = UserSettings(),
        nowMillis: Long = System.currentTimeMillis()
    ): List<TradingSessionInfo> {
        val calUtc = Calendar.getInstance(utcTz).apply { timeInMillis = nowMillis }
        val nowMinutesUtc = calUtc.get(Calendar.HOUR_OF_DAY) * 60 + calUtc.get(Calendar.MINUTE)

        fun isHourInWindow(hour: Int, startH: Int, endH: Int): Boolean {
            return if (startH < endH) hour in startH until endH
            else hour >= startH || hour < endH
        }

        fun countdownLabel(startH: Int, endH: Int, isOpen: Boolean): String {
            val targetH = if (isOpen) endH else startH
            val targetMin = targetH * 60
            var diff = targetMin - nowMinutesUtc
            if (diff <= 0) diff += 24 * 60
            val hrs = diff / 60
            val mins = diff % 60
            return if (isOpen) "Closes in ${hrs}h ${mins}m" else "Opens in ${hrs}h ${mins}m"
        }

        fun sessionMetrics(startH: Int, endH: Int): Triple<Double?, Double?, Boolean> {
            val c = Calendar.getInstance(utcTz)
            val matching = candles.filter { bar ->
                c.timeInMillis = bar.timestampEpochSec * 1000L
                isHourInWindow(c.get(Calendar.HOUR_OF_DAY), startH, endH)
            }.takeLast(24)
            if (matching.isEmpty()) return Triple(null, null, false)
            val hi = matching.maxOf { it.high }
            val lo = matching.minOf { it.low }
            val rangePct = ((hi - lo) / lo.coerceAtLeast(1e-9)) * 100.0
            return Triple(hi, lo, rangePct < 0.65)
        }

        val currentHour = calUtc.get(Calendar.HOUR_OF_DAY)
        val asianOpen = isHourInWindow(currentHour, settings.asianStartUtcHour, settings.asianEndUtcHour)
        val londonOpen = isHourInWindow(currentHour, settings.londonStartUtcHour, settings.londonEndUtcHour)
        val nyOpen = isHourInWindow(currentHour, settings.nyStartUtcHour, settings.nyEndUtcHour)

        val (ah, al, aConsol) = sessionMetrics(settings.asianStartUtcHour, settings.asianEndUtcHour)
        val (lh, ll, lConsol) = sessionMetrics(settings.londonStartUtcHour, settings.londonEndUtcHour)
        val (uh, ul, uConsol) = sessionMetrics(settings.nyStartUtcHour, settings.nyEndUtcHour)

        val recent = candles.takeLast(8)
        val recentHigh = recent.maxOfOrNull { it.high }
        val recentLow = recent.minOfOrNull { it.low }
        val latestClose = candles.lastOrNull()?.close

        val asianSweptHigh = ah != null && recentHigh != null && latestClose != null && recentHigh > ah && latestClose < ah
        val asianSweptLow = al != null && recentLow != null && latestClose != null && recentLow < al && latestClose > al
        val londonSweptHigh = lh != null && recentHigh != null && latestClose != null && recentHigh > lh && latestClose < lh
        val londonSweptLow = ll != null && recentLow != null && latestClose != null && recentLow < ll && latestClose > ll

        val atr = computeSimpleAtr(candles)
        val (_, fvgs) = detectOrderBlocksAndFvgs(candles, atr, "1h")
        val hasRecentFvg = fvgs.any { !it.filled }

        val londonKz = currentHour in settings.londonStartUtcHour until min(24, settings.londonStartUtcHour + 3)
        val nyKz = currentHour in settings.nyStartUtcHour until min(24, settings.nyStartUtcHour + 3)
        val nyAm = currentHour in settings.nyStartUtcHour until min(24, settings.nyStartUtcHour + 4)
        val nyPm = currentHour in (settings.nyStartUtcHour + 4) until settings.nyEndUtcHour

        return listOf(
            TradingSessionInfo(
                name = "Asian",
                subLabel = "Tokyo Session & Range",
                windowUtc = "%02d:00 - %02d:00 UTC".format(settings.asianStartUtcHour, settings.asianEndUtcHour),
                windowWarsaw = formatUtcWindowToWarsawWindow(settings.asianStartUtcHour, settings.asianEndUtcHour),
                isOpen = asianOpen,
                inKillZone = asianOpen && currentHour < settings.asianStartUtcHour + 3,
                countdownText = countdownLabel(settings.asianStartUtcHour, settings.asianEndUtcHour, asianOpen),
                overlapNote = if (asianOpen && londonOpen) "Tokyo / London Overlap" else null,
                sessionHigh = ah,
                sessionLow = al,
                liquidityRangePct = if (ah != null && al != null) ((ah - al) / al.coerceAtLeast(1e-9)) * 100.0 else null,
                isConsolidating = aConsol,
                sweptPriorSessionHigh = asianSweptHigh,
                sweptPriorSessionLow = asianSweptLow,
                sessionFvgDetected = hasRecentFvg,
                breakoutDetected = ah != null && latestClose != null && (latestClose > ah || (al != null && latestClose < al)),
                reversalOpportunity = asianSweptHigh || asianSweptLow
            ),
            TradingSessionInfo(
                name = "London",
                subLabel = if (londonKz) "London Kill Zone Active" else "London Session",
                windowUtc = "%02d:00 - %02d:00 UTC".format(settings.londonStartUtcHour, settings.londonEndUtcHour),
                windowWarsaw = formatUtcWindowToWarsawWindow(settings.londonStartUtcHour, settings.londonEndUtcHour),
                isOpen = londonOpen,
                inKillZone = londonKz,
                countdownText = countdownLabel(settings.londonStartUtcHour, settings.londonEndUtcHour, londonOpen),
                overlapNote = when {
                    londonOpen && nyOpen -> "London / NY Overlap (Peak Liquidity)"
                    asianOpen && londonOpen -> "Tokyo / London Overlap"
                    else -> null
                },
                sessionHigh = lh,
                sessionLow = ll,
                liquidityRangePct = if (lh != null && ll != null) ((lh - ll) / ll.coerceAtLeast(1e-9)) * 100.0 else null,
                isConsolidating = lConsol,
                sweptPriorSessionHigh = asianSweptHigh,
                sweptPriorSessionLow = asianSweptLow,
                sessionFvgDetected = hasRecentFvg,
                breakoutDetected = ah != null && al != null && latestClose != null && (latestClose > ah || latestClose < al),
                reversalOpportunity = asianSweptHigh || asianSweptLow
            ),
            TradingSessionInfo(
                name = "New York",
                subLabel = when {
                    nyKz -> "NY Kill Zone (AM)"
                    nyAm -> "NY AM Session"
                    nyPm -> "NY PM Session"
                    else -> "US / New York Session"
                },
                windowUtc = "%02d:00 - %02d:00 UTC".format(settings.nyStartUtcHour, settings.nyEndUtcHour),
                windowWarsaw = formatUtcWindowToWarsawWindow(settings.nyStartUtcHour, settings.nyEndUtcHour),
                isOpen = nyOpen,
                inKillZone = nyKz,
                countdownText = countdownLabel(settings.nyStartUtcHour, settings.nyEndUtcHour, nyOpen),
                overlapNote = if (londonOpen && nyOpen) "London / NY Overlap (Peak Liquidity)" else null,
                sessionHigh = uh,
                sessionLow = ul,
                liquidityRangePct = if (uh != null && ul != null) ((uh - ul) / ul.coerceAtLeast(1e-9)) * 100.0 else null,
                isConsolidating = uConsol,
                sweptPriorSessionHigh = londonSweptHigh,
                sweptPriorSessionLow = londonSweptLow,
                sessionFvgDetected = hasRecentFvg,
                breakoutDetected = lh != null && ll != null && latestClose != null && (latestClose > lh || latestClose < ll),
                reversalOpportunity = londonSweptHigh || londonSweptLow
            )
        )
    }

    fun evaluateNoTradeZone(
        candles: List<Candle>,
        series: IndicatorSeries,
        orderBlocks: List<OrderBlockZone>,
        fvgs: List<FairValueGapZone>,
        liquidityZones: List<LiquidityZone>,
        structureEvents: List<MarketStructureEvent>,
        mtfTrends: Map<String, String>,
        newsRisk: NewsRiskAssessment,
        isDataFresh: Boolean,
        supportLevels: List<Double>,
        resistanceLevels: List<Double>,
        premiumDiscount: PremiumDiscountAnalysis?,
        riskRewardOk: Boolean = true
    ): NoTradingZoneStatus {
        val reasons = mutableListOf<String>()
        if (candles.size < 25) {
            return NoTradingZoneStatus(
                isActive = true,
                reasons = listOf("Insufficient bar history (<25 bars)"),
                classification = NoTradeClassification.NO_TRADE,
                detectedConditions = listOf("Insufficient market history")
            )
        }

        val lastIdx = candles.lastIndex
        val lastClose = candles.last().close
        val adx = series.adx14[lastIdx]
        val bbWidth = series.bbUpper[lastIdx] - series.bbLower[lastIdx]
        val bbMid = series.bbMiddle[lastIdx].coerceAtLeast(1e-9)
        val bbBwPct = (bbWidth / bbMid) * 100.0
        val atrPcts = candles.indices.map { series.atr14[it] / (candles[it].close + 1e-9) }
        val medAtr = atrPcts.takeLast(80).sorted().let { it[it.size / 2] }
        val curAtr = atrPcts.last()
        val vols = candles.takeLast(20).map { max(it.volume, 1.0) }
        val volRatio = vols.last() / (vols.average() + 1e-9)

        var newsBlocked = false
        if (!isDataFresh) {
            reasons.add("Unreliable or stale market data feed")
        }
        if (newsRisk.isRestricted) {
            reasons.add(newsRisk.reason)
            newsBlocked = true
        }
        if (curAtr > medAtr * 1.9) {
            reasons.add("Abnormal volatility spike (${"%.1f".format(Locale.US, curAtr / (medAtr + 1e-9))}x median ATR)")
        }
        if (adx < 18.0) {
            reasons.add("Sideways & choppy market (ADX ${"%.1f".format(Locale.US, adx)} < 18)")
        }
        if (bbBwPct < 0.8 && volRatio < 0.85) {
            reasons.add("Low-volatility consolidation / dead volume")
        }

        // Conflicting HTF vs LTF
        val dirs = mtfTrends.values.filter { it == "BULLISH" || it == "BEARISH" }.distinct()
        if (dirs.size > 1) {
            reasons.add("Conflicting higher & lower timeframe directions")
        }

        // Trapped between opposing liquidity zones
        val bsl = liquidityZones.filter { it.side == "BSL" && it.price > lastClose }.minOfOrNull { it.price }
        val ssl = liquidityZones.filter { it.side == "SSL" && it.price < lastClose }.maxOfOrNull { it.price }
        val atr = series.atr14[lastIdx].coerceAtLeast(1e-9)
        if (bsl != null && ssl != null && (bsl - ssl) < atr * 2.2) {
            reasons.add("Price trapped between opposing BSL & SSL liquidity pools")
        }

        // Price trapped mid-range between S/R
        val nearestSup = supportLevels.filter { it < lastClose }.maxOrNull()
        val nearestRes = resistanceLevels.filter { it > lastClose }.minOrNull()
        if (nearestSup != null && nearestRes != null && (nearestRes - nearestSup) < atr * 2.0) {
            reasons.add("Price compressed between tight Support & Resistance")
        }

        // Unclear structure
        val recentBos = structureEvents.takeLast(4)
        if (recentBos.none { it.type in listOf("BOS", "MSS", "CHoCH") }) {
            reasons.add("Unclear market structure (no recent BOS/MSS)")
        }

        // Low-quality OBs or poorly positioned FVGs
        if (orderBlocks.isNotEmpty() && orderBlocks.none { it.isValid && it.strength != "WEAK" }) {
            reasons.add("Only weak or invalidated Order Blocks nearby")
        }
        val openFvg = fvgs.lastOrNull { !it.filled }
        if (openFvg != null && premiumDiscount != null) {
            if ((openFvg.direction == "BULLISH" && premiumDiscount.currentZone == "PREMIUM") ||
                (openFvg.direction == "BEARISH" && premiumDiscount.currentZone == "DISCOUNT")
            ) {
                reasons.add("Poorly positioned ${openFvg.direction} FVG inside ${premiumDiscount.currentZone} zone")
            }
        }
        if (!riskRewardOk) {
            reasons.add("Insufficient Risk/Reward ratio")
        }

        val classification = when {
            !isDataFresh || newsBlocked || curAtr > medAtr * 1.9 -> NoTradeClassification.HIGH_RISK_AREA
            bbBwPct < 0.85 && adx < 20.0 -> NoTradeClassification.CONSOLIDATION
            bsl != null && ssl != null && (bsl - ssl) < atr * 2.5 -> NoTradeClassification.POTENTIAL_BREAKOUT_AREA
            reasons.size >= 3 -> NoTradeClassification.NO_TRADE
            reasons.isNotEmpty() -> NoTradeClassification.WAIT_FOR_CONFIRMATION
            else -> NoTradeClassification.CLEAR
        }

        val recent = candles.takeLast(12)
        val zLow = recent.minOf { it.low }
        val zHigh = recent.maxOf { it.high }
        return NoTradingZoneStatus(
            isActive = reasons.isNotEmpty(),
            reasons = reasons,
            zoneLow = if (reasons.isNotEmpty()) zLow else null,
            zoneHigh = if (reasons.isNotEmpty()) zHigh else null,
            classification = classification,
            detectedConditions = reasons,
            newsRiskBlocked = newsBlocked
        )
    }

    private fun computeSimpleAtr(candles: List<Candle>, period: Int = 14): List<Double> {
        if (candles.isEmpty()) return emptyList()
        val tr = MutableList(candles.size) { candles[0].high - candles[0].low }
        for (i in 1 until candles.size) {
            val hl = candles[i].high - candles[i].low
            val hpc = abs(candles[i].high - candles[i - 1].close)
            val lpc = abs(candles[i].low - candles[i - 1].close)
            tr[i] = max(hl, max(hpc, lpc))
        }
        val alpha = 1.0 / period
        val atr = MutableList(candles.size) { tr[0] }
        for (i in 1 until candles.size) {
            atr[i] = alpha * tr[i] + (1.0 - alpha) * atr[i - 1]
        }
        return atr
    }

    private inline fun <T> List<T>.anyIndexed(predicate: (Int, T) -> Boolean): Boolean {
        for (i in indices) {
            if (predicate(i, this[i])) return true
        }
        return false
    }
}
