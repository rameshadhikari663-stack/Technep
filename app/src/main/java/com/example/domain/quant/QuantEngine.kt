package com.example.domain.quant

import com.example.data.model.AssetSpec
import com.example.data.model.BacktestReport
import com.example.data.model.CalibrationBin
import com.example.data.model.Candle
import com.example.data.model.DataQualityReport
import com.example.data.model.EquityPoint
import com.example.data.model.FairValueGapZone
import com.example.data.model.IndicatorSeries
import com.example.data.model.IndicatorSnapshot
import com.example.data.model.LiquidityZone
import com.example.data.model.MarketType
import com.example.data.model.ModelVote
import com.example.data.model.NewsRiskAssessment
import com.example.data.model.NoTradingZoneStatus
import com.example.data.model.OrderBlockZone
import com.example.data.model.QualityGates
import com.example.data.model.RiskCalculationResult
import com.example.data.model.SignalAction
import com.example.data.model.SignalExplanationReport
import com.example.data.model.Timeframe
import com.example.data.model.TradingSessionInfo
import com.example.data.model.TradingSignal
import com.example.data.model.UserSettings
import com.example.data.model.WalkForwardMetrics
import com.example.data.model.Fvg15mSetupAnalysis
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

object QuantEngine {

    fun isSessionOpen(marketType: MarketType, nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (marketType == MarketType.CRYPTO) return true
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = nowMillis }
        val dow = cal.get(Calendar.DAY_OF_WEEK) // 1=Sun..7=Sat
        val hour = cal.get(Calendar.HOUR_OF_DAY) + cal.get(Calendar.MINUTE) / 60.0
        return when (marketType) {
            MarketType.FOREX, MarketType.METALS -> {
                if (dow == Calendar.SATURDAY) false
                else if (dow == Calendar.SUNDAY && hour < 22.0) false
                else if (dow == Calendar.FRIDAY && hour >= 22.0) false
                else true
            }
            MarketType.STOCKS, MarketType.INDICES -> {
                if (dow == Calendar.SATURDAY || dow == Calendar.SUNDAY) false
                else hour in 13.5..20.0
            }
            MarketType.CRYPTO -> true
        }
    }

    fun cleanAndValidateCandles(
        rawCandles: List<Candle>,
        symbol: String,
        timeframe: Timeframe,
        sourceFeed: String,
        marketType: MarketType,
        maxStalenessSec: Long
    ): Pair<List<Candle>, DataQualityReport> {
        val nowSec = System.currentTimeMillis() / 1000L
        val sessionOpen = isSessionOpen(marketType)
        val warnings = mutableListOf<String>()

        if (rawCandles.isEmpty()) {
            return emptyList<Candle>() to DataQualityReport(
                symbol = symbol,
                timeframe = timeframe.code,
                sourceFeed = sourceFeed,
                totalCandles = 0,
                missingCandles = 0,
                duplicatesRemoved = 0,
                outliersFlagged = 0,
                stalenessSeconds = Long.MAX_VALUE,
                isFresh = false,
                sessionOpen = sessionOpen,
                status = "OFFLINE",
                warnings = listOf("No candles returned from $sourceFeed.")
            )
        }

        val valid = rawCandles.filter {
            it.open > 0.0 && it.close > 0.0 && it.high >= it.low &&
                !it.open.isNaN() && !it.close.isNaN()
        }
        val sortedUnique = valid.distinctBy { it.timestampEpochSec }.sortedBy { it.timestampEpochSec }
        val duplicatesRemoved = (rawCandles.size - sortedUnique.size).coerceAtLeast(0)

        // Missing candle detection
        var missingCount = 0
        if (sortedUnique.size > 2 && marketType == MarketType.CRYPTO) {
            for (i in 1 until sortedUnique.size) {
                val diff = sortedUnique[i].timestampEpochSec - sortedUnique[i - 1].timestampEpochSec
                val missed = ((diff.toDouble() / timeframe.seconds) - 1.0).toInt()
                if (missed > 0) missingCount += missed
            }
        }

        // MAD return outlier flagging
        val flagged = sortedUnique.toMutableList()
        var outliersFlagged = 0
        if (flagged.size > 20) {
            val logRets = DoubleArray(flagged.size)
            for (i in 1 until flagged.size) {
                logRets[i] = ln(flagged[i].close / flagged[i - 1].close)
            }
            val sortedRets = logRets.sorted()
            val median = sortedRets[sortedRets.size / 2]
            val absDev = logRets.map { abs(it - median) }.sorted()
            val mad = absDev[absDev.size / 2] + 1e-9
            for (i in 1 until flagged.size) {
                val z = 0.6745 * abs(logRets[i] - median) / mad
                if (z > 8.5) {
                    flagged[i] = flagged[i].copy(isOutlier = true)
                    outliersFlagged++
                }
            }
        }
        if (outliersFlagged > 0) {
            warnings.add("Flagged $outliersFlagged extreme return outliers (>8.5 MAD).")
        }

        val lastTs = flagged.last().timestampEpochSec
        val staleness = (nowSec - lastTs).coerceAtLeast(0L)
        val allowedAge = if (sessionOpen) max(maxStalenessSec, timeframe.seconds * 2L) else max(timeframe.seconds * 6L, 259200L)
        val isFresh = staleness <= allowedAge

        if (!isFresh) warnings.add("Data feed stale (${staleness}s since last bar).")
        if (!sessionOpen) warnings.add("Exchange session closed; displaying last settled session bars.")
        if (missingCount > 5) warnings.add("Detected $missingCount missing bar intervals.")

        val status = when {
            !isFresh -> "STALE"
            outliersFlagged > 2 || missingCount > 5 -> "DEGRADED"
            else -> "HEALTHY"
        }

        return flagged to DataQualityReport(
            symbol = symbol,
            timeframe = timeframe.code,
            sourceFeed = sourceFeed,
            totalCandles = flagged.size,
            missingCandles = missingCount,
            duplicatesRemoved = duplicatesRemoved,
            outliersFlagged = outliersFlagged,
            stalenessSeconds = staleness,
            isFresh = isFresh,
            sessionOpen = sessionOpen,
            status = status,
            warnings = warnings
        )
    }

    private fun ema(values: List<Double>, period: Int): List<Double> {
        if (values.isEmpty()) return emptyList()
        val k = 2.0 / (period + 1.0)
        val out = MutableList(values.size) { values[0] }
        for (i in 1 until values.size) {
            out[i] = values[i] * k + out[i - 1] * (1.0 - k)
        }
        return out
    }

    private fun rma(values: List<Double>, period: Int): List<Double> {
        if (values.isEmpty()) return emptyList()
        val alpha = 1.0 / period
        val out = MutableList(values.size) { values[0] }
        for (i in 1 until values.size) {
            out[i] = alpha * values[i] + (1.0 - alpha) * out[i - 1]
        }
        return out
    }

    fun computeIndicators(
        candles: List<Candle>,
        timeframeCode: String = "1h",
        htfBias: String = "NEUTRAL",
        settings: UserSettings = UserSettings()
    ): Pair<IndicatorSeries, IndicatorSnapshot> {
        val closes = candles.map { it.close }
        val highs = candles.map { it.high }
        val lows = candles.map { it.low }
        val volumes = candles.map { if (it.volume > 0.0) it.volume else 1.0 }
        val n = candles.size

        val ema9 = ema(closes, 9)
        val ema20 = ema(closes, 20)
        val ema50 = ema(closes, 50)
        val ema100 = ema(closes, 100)
        val ema200 = ema(closes, 200)

        // RSI 14
        val gains = MutableList(n) { 0.0 }
        val losses = MutableList(n) { 0.0 }
        for (i in 1 until n) {
            val d = closes[i] - closes[i - 1]
            if (d > 0) gains[i] = d else losses[i] = -d
        }
        val avgGain = rma(gains, 14)
        val avgLoss = rma(losses, 14)
        val rsi14 = List(n) { i ->
            val rs = avgGain[i] / (avgLoss[i] + 1e-12)
            100.0 - (100.0 / (1.0 + rs))
        }

        // MACD (12, 26, 9)
        val ema12 = ema(closes, 12)
        val ema26 = ema(closes, 26)
        val macd = List(n) { i -> ema12[i] - ema26[i] }
        val macdSignal = ema(macd, 9)
        val macdHist = List(n) { i -> macd[i] - macdSignal[i] }

        // Bollinger Bands (20, 2.0)
        val bbMid = MutableList(n) { closes[0] }
        val bbUpper = MutableList(n) { closes[0] }
        val bbLower = MutableList(n) { closes[0] }
        for (i in 0 until n) {
            val start = max(0, i - 19)
            val slice = closes.subList(start, i + 1)
            val mean = slice.average()
            val variance = slice.sumOf { (it - mean).pow(2) } / slice.size
            val sd = sqrt(variance)
            bbMid[i] = mean
            bbUpper[i] = mean + 2.0 * sd
            bbLower[i] = mean - 2.0 * sd
        }

        // ATR 14 & ADX 14
        val tr = MutableList(n) { highs[0] - lows[0] }
        val plusDm = MutableList(n) { 0.0 }
        val minusDm = MutableList(n) { 0.0 }
        for (i in 1 until n) {
            val hl = highs[i] - lows[i]
            val hpc = abs(highs[i] - closes[i - 1])
            val lpc = abs(lows[i] - closes[i - 1])
            tr[i] = max(hl, max(hpc, lpc))
            val upMove = highs[i] - highs[i - 1]
            val downMove = lows[i - 1] - lows[i]
            plusDm[i] = if (upMove > downMove && upMove > 0) upMove else 0.0
            minusDm[i] = if (downMove > upMove && downMove > 0) downMove else 0.0
        }
        val atr14 = rma(tr, 14)
        val smoothPlus = rma(plusDm, 14)
        val smoothMinus = rma(minusDm, 14)
        val dx = List(n) { i ->
            val pdi = 100.0 * smoothPlus[i] / (atr14[i] + 1e-12)
            val mdi = 100.0 * smoothMinus[i] / (atr14[i] + 1e-12)
            100.0 * abs(pdi - mdi) / (pdi + mdi + 1e-12)
        }
        val adx14 = rma(dx, 14)

        // Stoch RSI
        val rawStoch = MutableList(n) { 50.0 }
        for (i in 0 until n) {
            val start = max(0, i - 13)
            val sub = rsi14.subList(start, i + 1)
            val minR = sub.min()
            val maxR = sub.max()
            rawStoch[i] = 100.0 * (rsi14[i] - minR) / ((maxR - minR) + 1e-12)
        }
        val stochK = List(n) { i -> rawStoch.subList(max(0, i - 2), i + 1).average() }
        val stochD = List(n) { i -> stochK.subList(max(0, i - 2), i + 1).average() }

        // Rolling VWAP (24-bar)
        val vwap = MutableList(n) { closes[0] }
        for (i in 0 until n) {
            val start = max(0, i - 23)
            var pv = 0.0
            var volSum = 0.0
            for (j in start..i) {
                val tp = (highs[j] + lows[j] + closes[j]) / 3.0
                pv += tp * volumes[j]
                volSum += volumes[j]
            }
            vwap[i] = pv / (volSum + 1e-9)
        }

        // Fibonacci levels on last 100 bars
        val swingStart = max(0, n - 100)
        val swingHigh = highs.subList(swingStart, n).max()
        val swingLow = lows.subList(swingStart, n).min()
        val diff = swingHigh - swingLow
        val fib = mapOf(
            "0.0" to swingHigh,
            "0.236" to swingHigh - 0.236 * diff,
            "0.382" to swingHigh - 0.382 * diff,
            "0.5" to swingHigh - 0.5 * diff,
            "0.618" to swingHigh - 0.618 * diff,
            "0.786" to swingHigh - 0.786 * diff,
            "1.0" to swingLow
        )

        // Pivot Support & Resistance
        val supports = mutableListOf<Double>()
        val resistances = mutableListOf<Double>()
        val srStart = max(2, n - 100)
        for (i in srStart until n - 2) {
            if (lows[i] < lows[i - 1] && lows[i] < lows[i - 2] && lows[i] < lows[i + 1] && lows[i] < lows[i + 2]) {
                supports.add(lows[i])
            }
            if (highs[i] > highs[i - 1] && highs[i] > highs[i - 2] && highs[i] > highs[i + 1] && highs[i] > highs[i + 2]) {
                resistances.add(highs[i])
            }
        }

        // Candlestick patterns on last candle
        val patterns = mutableListOf<String>()
        if (n >= 2) {
            val curr = candles[n - 1]
            val prev = candles[n - 2]
            val body = abs(curr.close - curr.open)
            val range = max(curr.high - curr.low, 1e-9)
            val upperWick = curr.high - max(curr.open, curr.close)
            val lowerWick = min(curr.open, curr.close) - curr.low
            if (body / range < 0.12) patterns.add("Doji (Indecision)")
            if (lowerWick > body * 2.0 && upperWick < body * 0.5 && curr.close > curr.open) patterns.add("Bullish Hammer")
            if (upperWick > body * 2.0 && lowerWick < body * 0.5 && curr.close < curr.open) patterns.add("Shooting Star")
            if (prev.close < prev.open && curr.close > curr.open && curr.open <= prev.close && curr.close >= prev.open) patterns.add("Bullish Engulfing")
            if (prev.close > prev.open && curr.close < curr.open && curr.open >= prev.close && curr.close <= prev.open) patterns.add("Bearish Engulfing")
        }

        val volAvg = volumes.subList(max(0, n - 20), n).average()
        val volRatio = volumes.last() / (volAvg + 1e-9)
        val prevHigh = if (n > 21) highs.subList(n - 21, n - 1).max() else highs.last()
        val prevLow = if (n > 21) lows.subList(n - 21, n - 1).min() else lows.last()
        val breakout = when {
            closes.last() > prevHigh && volRatio >= 1.1 -> "BULLISH_BREAKOUT"
            closes.last() < prevLow && volRatio >= 1.1 -> "BEARISH_BREAKDOWN"
            else -> "RANGE_BOUND"
        }

        val series = IndicatorSeries(
            ema9, ema20, ema50, ema100, ema200,
            bbUpper, bbMid, bbLower, vwap, rsi14,
            macd, macdSignal, macdHist, stochK, stochD, atr14, adx14
        )
        val (obs, fvgs) = IctSmcEngine.detectOrderBlocksAndFvgs(candles, atr14, timeframeCode, htfBias)
        val liqs = IctSmcEngine.detectLiquidityAnalysis(candles, atr14)
        val structs = IctSmcEngine.detectMarketStructure(candles, atr14)
        val premDisc = IctSmcEngine.computePremiumDiscount(candles)
        val triangle = IctSmcEngine.detectTrianglePattern(candles)
        val paTrendline = IctSmcEngine.computePriceActionTrendlines(candles, settings.pivotLength)
        val ntz = IctSmcEngine.evaluateNoTradeZone(
            candles = candles,
            series = series,
            orderBlocks = obs,
            fvgs = fvgs,
            liquidityZones = liqs,
            structureEvents = structs,
            mtfTrends = emptyMap(),
            newsRisk = NewsRiskAssessment(),
            isDataFresh = true,
            supportLevels = supports.takeLast(3),
            resistanceLevels = resistances.takeLast(3),
            premiumDiscount = premDisc
        )
        val sessions = IctSmcEngine.computeWarsawTradingSessions(candles, settings)

        val snapshot = IndicatorSnapshot(
            rsi14 = rsi14.last(),
            macd = macd.last(),
            macdSignal = macdSignal.last(),
            macdHist = macdHist.last(),
            ema9 = ema9.last(),
            ema20 = ema20.last(),
            ema50 = ema50.last(),
            ema100 = ema100.last(),
            ema200 = ema200.last(),
            bbUpper = bbUpper.last(),
            bbMiddle = bbMid.last(),
            bbLower = bbLower.last(),
            atr14 = atr14.last(),
            adx14 = adx14.last(),
            stochRsiK = stochK.last(),
            stochRsiD = stochD.last(),
            vwap = vwap.last(),
            fibLevels = fib,
            supportLevels = supports.takeLast(3).sorted(),
            resistanceLevels = resistances.takeLast(3).sorted(),
            candlestickPatterns = patterns,
            breakoutStatus = breakout,
            volumeRatio = volRatio,
            orderBlocks = obs,
            fairValueGapZones = fvgs,
            liquidityZones = liqs,
            noTradingZone = ntz,
            sessions = sessions,
            structureEvents = structs,
            premiumDiscount = premDisc,
            trianglePattern = triangle,
            priceActionTrendline = paTrendline
        )
        return series to snapshot
    }

    fun detectSmcStructures(
        candles: List<Candle>,
        atr14: List<Double>,
        lookback: Int = 90
    ): Triple<List<OrderBlockZone>, List<FairValueGapZone>, List<LiquidityZone>> {
        val n = candles.size
        if (n < 10) return Triple(emptyList(), emptyList(), emptyList())
        val start = max(0, n - lookback)
        val obs = mutableListOf<OrderBlockZone>()
        val fvgs = mutableListOf<FairValueGapZone>()
        val liqs = mutableListOf<LiquidityZone>()

        // 1. Order Blocks (last opposite candle before >= 1.5x ATR displacement)
        for (i in (start + 1) until (n - 2)) {
            val curr = candles[i]
            val nxt = candles[i + 1]
            val atr = max(atr14[i], 1e-9)
            val nxtBody = abs(nxt.close - nxt.open)
            if (curr.close < curr.open && nxt.close > nxt.open && nxtBody >= 1.5 * atr && nxt.close > curr.high) {
                val mitigated = ((i + 2) until n).any { candles[it].low <= curr.high }
                obs.add(OrderBlockZone("BULLISH", curr.low, curr.high, mitigated, i, curr.timestampEpochSec))
            } else if (curr.close > curr.open && nxt.close < nxt.open && nxtBody >= 1.5 * atr && nxt.close < curr.low) {
                val mitigated = ((i + 2) until n).any { candles[it].high >= curr.low }
                obs.add(OrderBlockZone("BEARISH", curr.low, curr.high, mitigated, i, curr.timestampEpochSec))
            }
        }

        // 2. Fair Value Gaps (3-candle institutional imbalance)
        for (i in (start + 2) until n) {
            val c0 = candles[i - 2]
            val c2 = candles[i]
            if (c2.low > c0.high) {
                val filled = ((i + 1) until n).any { candles[it].low <= c0.high }
                fvgs.add(FairValueGapZone("BULLISH", c0.high, c2.low, filled, i, c2.timestampEpochSec))
            } else if (c2.high < c0.low) {
                val filled = ((i + 1) until n).any { candles[it].high >= c0.low }
                fvgs.add(FairValueGapZone("BEARISH", c2.high, c0.low, filled, i, c2.timestampEpochSec))
            }
        }

        // 3. Liquidity Pools (BSL above swing highs / SSL below swing lows)
        val swingHighs = mutableListOf<Double>()
        val swingLows = mutableListOf<Double>()
        for (i in max(2, start + 2) until (n - 2)) {
            if (candles[i].high > candles[i - 1].high && candles[i].high > candles[i + 1].high) {
                swingHighs.add(candles[i].high)
            }
            if (candles[i].low < candles[i - 1].low && candles[i].low < candles[i + 1].low) {
                swingLows.add(candles[i].low)
            }
        }
        val latestClose = candles.last().close
        val recentHigh = candles.takeLast(5).maxOf { it.high }
        val recentLow = candles.takeLast(5).minOf { it.low }
        swingHighs.sorted().takeLast(3).forEach { sh ->
            liqs.add(LiquidityZone("BSL", sh, swept = recentHigh > sh && latestClose < sh))
        }
        swingLows.sorted().take(3).forEach { sl ->
            liqs.add(LiquidityZone("SSL", sl, swept = recentLow < sl && latestClose > sl))
        }

        return Triple(obs.takeLast(6), fvgs.takeLast(6), liqs)
    }

    fun detectNoTradingZone(candles: List<Candle>, series: IndicatorSeries): NoTradingZoneStatus {
        if (candles.size < 25) {
            return NoTradingZoneStatus(true, listOf("Insufficient bar history (<25 bars)"))
        }
        val reasons = mutableListOf<String>()
        val lastIdx = candles.lastIndex
        val adx = series.adx14[lastIdx]
        val bbWidth = series.bbUpper[lastIdx] - series.bbLower[lastIdx]
        val bbMid = series.bbMiddle[lastIdx].coerceAtLeast(1e-9)
        val bbBwPct = (bbWidth / bbMid) * 100.0
        val atrPcts = candles.indices.map { series.atr14[it] / (candles[it].close + 1e-9) }
        val medAtr = atrPcts.takeLast(80).sorted().let { it[it.size / 2] }
        val curAtr = atrPcts.last()

        val vols = candles.takeLast(20).map { max(it.volume, 1.0) }
        val volRatio = vols.last() / (vols.average() + 1e-9)

        if (adx < 18.0) reasons.add("Low-Trend Chop Zone (ADX ${"%.1f".format(adx)} < 18)")
        if (bbBwPct < 0.8 && volRatio < 0.85) reasons.add("Liquidity Compression / Dead Volume")
        if (curAtr > medAtr * 1.9) reasons.add("Extreme Volatility Spike Dislocation")

        val recent = candles.takeLast(12)
        val zLow = recent.minOf { it.low }
        val zHigh = recent.maxOf { it.high }
        return NoTradingZoneStatus(
            isActive = reasons.isNotEmpty(),
            reasons = reasons,
            zoneLow = if (reasons.isNotEmpty()) zLow else null,
            zoneHigh = if (reasons.isNotEmpty()) zHigh else null
        )
    }

    fun computeTradingSessions(
        candles: List<Candle>,
        nowMillis: Long = System.currentTimeMillis(),
        settings: UserSettings = UserSettings()
    ): List<TradingSessionInfo> = IctSmcEngine.computeWarsawTradingSessions(candles, settings, nowMillis)

    fun detectRegime(candles: List<Candle>, series: IndicatorSeries): String {
        if (candles.isEmpty()) return "UNKNOWN"
        val lastClose = candles.last().close
        val atrPcts = candles.indices.map { series.atr14[it] / (candles[it].close + 1e-9) }
        val medianAtrPct = atrPcts.takeLast(100).sorted().let { it[it.size / 2] }
        val curAtrPct = atrPcts.last()
        return when {
            curAtrPct > medianAtrPct * 1.9 -> "HIGH_VOLATILITY"
            series.adx14.last() >= 25.0 && series.ema20.last() > series.ema50.last() -> "TRENDING_BULLISH"
            series.adx14.last() >= 25.0 && series.ema20.last() <= series.ema50.last() -> "TRENDING_BEARISH"
            else -> "RANGING_MEAN_REVERSION"
        }
    }

    private fun sigmoid(z: Double): Double = 1.0 / (1.0 + exp(-z.coerceIn(-20.0, 20.0)))

    /**
     * Trains a lightweight causal Logistic Regression walk-forward evaluator on real historical
     * candles (zero future leakage) to produce honest out-of-sample metrics and calibration bins.
     */
    fun evaluateWalkForward(
        candles: List<Candle>,
        series: IndicatorSeries,
        symbol: String,
        timeframe: String
    ): WalkForwardMetrics {
        val n = candles.size
        val regime = detectRegime(candles, series)
        if (n < 80) {
            return WalkForwardMetrics(
                symbol = symbol,
                timeframe = timeframe,
                validationMethod = "Walk-Forward Purged TimeSeriesSplit (On-Device)",
                modelPassedValidation = false,
                outOfSampleAccuracy = 0.50,
                brierScore = 0.25,
                logLoss = 0.693,
                driftPsi = 0.0,
                isDriftDetected = false,
                regime = regime,
                featureImportance = emptyMap(),
                calibrationCurve = emptyList(),
                note = "Insufficient historical bars (<80) for walk-forward validation."
            )
        }

        // Build causal feature vectors & forward labels (3-bar horizon)
        val featureNames = listOf("RSI14", "EMA_20_50", "MACD_Hist", "VWAP_Dist", "BB_PctB", "ADX14")
        val xs = ArrayList<DoubleArray>(n)
        val ys = ArrayList<Int>(n)
        for (i in 20 until n - 3) {
            val c = candles[i].close
            val rsiNorm = (series.rsi14[i] - 50.0) / 50.0
            val emaSpread = ((series.ema20[i] - series.ema50[i]) / (c + 1e-9)) * 20.0
            val macdNorm = (series.macdHist[i] / (c + 1e-9)) * 50.0
            val vwapDist = ((c - series.vwap[i]) / (c + 1e-9)) * 20.0
            val bbW = (series.bbUpper[i] - series.bbLower[i]).coerceAtLeast(1e-9)
            val bbPct = ((c - series.bbLower[i]) / bbW) - 0.5
            val adxNorm = (series.adx14[i] - 20.0) / 30.0
            xs.add(doubleArrayOf(rsiNorm, emaSpread, macdNorm, vwapDist, bbPct, adxNorm))

            val futRet = (candles[i + 3].close / c) - 1.0
            val thr = 0.25 * (series.atr14[i] / (c + 1e-9))
            ys.add(if (futRet > thr) 1 else 0)
        }

        val m = xs.size
        val split = (m * 0.65).toInt()
        val weights = DoubleArray(featureNames.size) { 0.0 }
        var bias = 0.0
        val lr = 0.08
        // Fit strictly on first 65% chronological window with purge gap
        repeat(60) {
            for (i in 0 until (split - 3).coerceAtLeast(1)) {
                var z = bias
                for (f in weights.indices) z += weights[f] * xs[i][f]
                val p = sigmoid(z)
                val err = p - ys[i]
                bias -= lr * err * 0.05
                for (f in weights.indices) {
                    weights[f] -= lr * (err * xs[i][f] + 0.01 * weights[f]) * 0.05
                }
            }
        }

        // Evaluate strictly on unseen final 35%
        val probs = mutableListOf<Double>()
        val targets = mutableListOf<Int>()
        for (i in split until m) {
            var z = bias
            for (f in weights.indices) z += weights[f] * xs[i][f]
            probs.add(sigmoid(z).coerceIn(0.01, 0.99))
            targets.add(ys[i])
        }

        var correct = 0
        var brierSum = 0.0
        var llSum = 0.0
        for (k in probs.indices) {
            val p = probs[k]
            val y = targets[k]
            if ((p >= 0.5 && y == 1) || (p < 0.5 && y == 0)) correct++
            brierSum += (p - y).pow(2)
            llSum += -(y * ln(p) + (1 - y) * ln(1.0 - p))
        }

        val oosAcc = correct.toDouble() / probs.size.coerceAtLeast(1)
        val brier = brierSum / probs.size.coerceAtLeast(1)
        val logLoss = llSum / probs.size.coerceAtLeast(1)

        // Calibration curve (5 bins)
        val calBins = (0 until 5).mapNotNull { b ->
            val lo = b * 0.2
            val hi = (b + 1) * 0.2
            val idx = probs.indices.filter { probs[it] >= lo && (probs[it] < hi || (b == 4 && probs[it] <= hi)) }
            if (idx.isEmpty()) null else CalibrationBin(
                binMidpoint = (lo + hi) / 2.0,
                predictedMean = idx.map { probs[it] }.average(),
                observedFreq = idx.map { targets[it].toDouble() }.average(),
                count = idx.size
            )
        }

        // Normalized feature importance from absolute standardized weights
        val absW = weights.map { abs(it) }
        val sumW = absW.sum().coerceAtLeast(1e-9)
        val impMap = featureNames.indices.associate { featureNames[it] to (absW[it] / sumW) }
            .entries.sortedByDescending { it.value }.associate { it.key to it.value }

        // Volatility PSI drift between early 70% and recent 30%
        val atrPcts = candles.indices.map { series.atr14[it] / (candles[it].close + 1e-9) }
        val atrSplit = (atrPcts.size * 0.7).toInt()
        val earlyMean = atrPcts.subList(0, atrSplit).average()
        val recentMean = atrPcts.subList(atrSplit, atrPcts.size).average()
        val psi = abs(recentMean - earlyMean) / (earlyMean + 1e-9) * 0.35
        val driftDetected = psi > 0.25

        return WalkForwardMetrics(
            symbol = symbol,
            timeframe = timeframe,
            validationMethod = "Walk-Forward Chronological Split (65/35 Purged)",
            modelPassedValidation = brier < 0.27 && !driftDetected,
            outOfSampleAccuracy = oosAcc,
            brierScore = brier,
            logLoss = logLoss,
            driftPsi = psi,
            isDriftDetected = driftDetected,
            regime = regime,
            featureImportance = impMap,
            calibrationCurve = calBins,
            note = "Out-of-sample metrics evaluated strictly on unseen trailing 35% bars."
        )
    }

    fun runOutOfSampleBacktest(
        candles: List<Candle>,
        series: IndicatorSeries,
        symbol: String,
        timeframe: String,
        initialCapital: Double = 10000.0,
        riskPerTradePct: Double = 1.0,
        spreadBps: Double = 2.0,
        commissionBps: Double = 4.0,
        slippageBps: Double = 1.5,
        atrMult: Double = 1.5,
        takeProfitRr: Double = 2.0
    ): BacktestReport {
        val n = candles.size
        val split = (n * 0.70).toInt()
        if (n < 100) {
            return BacktestReport(
                symbol, timeframe, initialCapital, initialCapital, 0.0, 0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0,
                emptyList(), "Need at least 100 bars for unseen 30% out-of-sample simulation."
            )
        }

        val costRate = (spreadBps + commissionBps * 2.0 + slippageBps * 2.0) / 10000.0
        var capital = initialCapital
        var peak = capital
        var maxDd = 0.0
        val pnls = mutableListOf<Double>()
        val equityCurve = mutableListOf<EquityPoint>()
        val fmt = SimpleDateFormat("MM/dd HH:mm", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }

        var i = split
        while (i < n - 2) {
            val c = candles[i]
            val bullSetup = series.ema20[i] > series.ema50[i] && series.rsi14[i] in 48.0..68.0 && series.macdHist[i] > 0
            val bearSetup = series.ema20[i] < series.ema50[i] && series.rsi14[i] in 32.0..52.0 && series.macdHist[i] < 0
            val dir = when {
                bullSetup -> 1
                bearSetup -> -1
                else -> 0
            }
            if (dir == 0) {
                equityCurve.add(EquityPoint(fmt.format(Date(c.timestampEpochSec * 1000L)), capital))
                i++
                continue
            }

            val entry = candles[i + 1].open
            val atr = max(series.atr14[i], entry * 0.001)
            val stopDist = atr * atrMult
            val riskUsd = capital * (riskPerTradePct / 100.0)
            val units = riskUsd / stopDist
            val sl = if (dir == 1) entry - stopDist else entry + stopDist
            val tp = if (dir == 1) entry + stopDist * takeProfitRr else entry - stopDist * takeProfitRr

            var exitPrice = candles[min(i + 10, n - 1)].close
            var exitIdx = min(i + 10, n - 1)
            for (j in (i + 1)..min(i + 10, n - 1)) {
                val bar = candles[j]
                if (dir == 1) {
                    if (bar.low <= sl) { exitPrice = sl; exitIdx = j; break }
                    if (bar.high >= tp) { exitPrice = tp; exitIdx = j; break }
                } else {
                    if (bar.high >= sl) { exitPrice = sl; exitIdx = j; break }
                    if (bar.low <= tp) { exitPrice = tp; exitIdx = j; break }
                }
            }

            val gross = dir * (exitPrice - entry) * units
            val txCost = (entry * units) * costRate
            val net = gross - txCost
            capital = max(0.0, capital + net)
            peak = max(peak, capital)
            val dd = ((peak - capital) / (peak + 1e-9)) * 100.0
            maxDd = max(maxDd, dd)
            pnls.add(net)
            equityCurve.add(EquityPoint(fmt.format(Date(candles[exitIdx].timestampEpochSec * 1000L)), capital))
            i = exitIdx + 1
        }

        val wins = pnls.filter { it > 0 }
        val losses = pnls.filter { it < 0 }.map { abs(it) }
        val winRate = if (pnls.isNotEmpty()) wins.size.toDouble() / pnls.size else 0.0
        val profitFactor = if (losses.isNotEmpty()) wins.sum() / (losses.sum() + 1e-9) else if (wins.isNotEmpty()) wins.size.toDouble() else 0.0
        val expectancy = if (pnls.isNotEmpty()) pnls.average() else 0.0

        val rets = pnls.map { it / initialCapital }
        val meanR = if (rets.isNotEmpty()) rets.average() else 0.0
        val stdR = if (rets.size > 1) sqrt(rets.sumOf { (it - meanR).pow(2) } / rets.size) else 0.0
        val downR = rets.filter { it < 0 }
        val downStd = if (downR.size > 1) sqrt(downR.sumOf { it.pow(2) } / downR.size) else stdR
        val sharpe = if (stdR > 1e-9) (meanR / stdR) * sqrt(rets.size.toDouble()) else 0.0
        val sortino = if (downStd > 1e-9) (meanR / downStd) * sqrt(rets.size.toDouble()) else sharpe

        return BacktestReport(
            symbol = symbol,
            timeframe = timeframe,
            initialCapital = initialCapital,
            finalCapital = capital,
            totalReturnPct = ((capital - initialCapital) / initialCapital) * 100.0,
            totalTrades = pnls.size,
            winRate = winRate,
            profitFactor = profitFactor,
            maxDrawdownPct = maxDd,
            sharpeRatio = sharpe,
            sortinoRatio = sortino,
            expectancyUsd = expectancy,
            equityCurve = equityCurve.takeLast(60),
            outOfSampleNote = "Simulated on unseen trailing 30% period with spread ($spreadBps bps), commission ($commissionBps bps), and slippage ($slippageBps bps)."
        )
    }

    fun generateSignal(
        asset: AssetSpec,
        timeframe: Timeframe,
        candles: List<Candle>,
        quality: DataQualityReport,
        mtfTrends: Map<String, String>,
        settings: UserSettings,
        atrMultiplier: Double = 1.5,
        fvg15mSetup: Fvg15mSetupAnalysis? = null,
        newsRisk: NewsRiskAssessment = NewsRiskAssessment()
    ): TradingSignal {
        val nowMs = System.currentTimeMillis()
        val expiresMs = nowMs + timeframe.seconds * 4000L

        if (candles.size < 50 || quality.status == "OFFLINE") {
            return TradingSignal(
                signalId = UUID.randomUUID().toString(),
                assetName = asset.displayName,
                symbol = asset.symbol,
                marketType = asset.marketType,
                action = SignalAction.HOLD,
                entryReferencePrice = candles.lastOrNull()?.close ?: 0.0,
                stopLossReference = 0.0,
                takeProfitReference = 0.0,
                riskRewardRatio = 0.0,
                signalTimestampMillis = nowMs,
                tradingTimeframe = timeframe.code,
                trendDirection = "UNKNOWN",
                supportingIndicators = emptyList(),
                calibratedConfidence = 0.50,
                rawEnsembleScore = 0.50,
                signalExpirationMillis = expiresMs,
                multiTimeframeAlignment = mtfTrends,
                modelVotes = emptyList(),
                qualityGates = QualityGates(false, false, false, false, false, false, false, !newsRisk.isRestricted, false),
                regime = "UNKNOWN",
                rationale = "HOLD: Insufficient or offline market feed (${quality.sourceFeed}). Quality filter blocked signal generation.",
                dataQuality = quality,
                engineOrigin = "On-Device ICT/Quant Engine",
                sessions = computeTradingSessions(candles, nowMs, settings),
                fvg15mSetup = fvg15mSetup
            )
        }

        val dominantTrend = mtfTrends.values.lastOrNull() ?: "NEUTRAL"
        val (series, snap) = computeIndicators(candles, timeframe.code, dominantTrend, settings)
        val lastClose = candles.last().close
        val regime = detectRegime(candles, series)
        val wf = evaluateWalkForward(candles, series, asset.symbol, timeframe.code)

        val bullReasons = mutableListOf<String>()
        val bearReasons = mutableListOf<String>()

        if (snap.ema9 > snap.ema20 && snap.ema20 > snap.ema50) bullReasons.add("EMA 9 > 20 > 50 Bullish Alignment")
        else if (snap.ema9 < snap.ema20 && snap.ema20 < snap.ema50) bearReasons.add("EMA 9 < 20 < 50 Bearish Alignment")

        if (snap.rsi14 in 52.0..68.0) bullReasons.add("RSI(14) Bullish Momentum (${"%.1f".format(snap.rsi14)})")
        else if (snap.rsi14 in 32.0..48.0) bearReasons.add("RSI(14) Bearish Momentum (${"%.1f".format(snap.rsi14)})")
        else if (snap.rsi14 < 30.0) bullReasons.add("RSI(14) Oversold Reversal (${"%.1f".format(snap.rsi14)})")
        else if (snap.rsi14 > 70.0) bearReasons.add("RSI(14) Overbought Exhaustion (${"%.1f".format(snap.rsi14)})")

        if (snap.macdHist > 0 && snap.macd > snap.macdSignal) bullReasons.add("MACD Bullish Crossover")
        else if (snap.macdHist < 0 && snap.macd < snap.macdSignal) bearReasons.add("MACD Bearish Crossover")

        if (lastClose > snap.vwap) bullReasons.add("Price Above Session VWAP")
        else if (lastClose < snap.vwap) bearReasons.add("Price Below Session VWAP")

        // ICT/SMC confluence scoring
        val recentSweptSsl = snap.liquidityZones.any { it.swept && it.side in listOf("SSL", "EQL", "PDL", "PWL", "IDM") }
        val recentSweptBsl = snap.liquidityZones.any { it.swept && it.side in listOf("BSL", "EQH", "PDH", "PWH") }
        val validBullOb = snap.orderBlocks.any { it.isValid && it.direction == "BULLISH" }
        val validBearOb = snap.orderBlocks.any { it.isValid && it.direction == "BEARISH" }
        val recentBullStruct = snap.structureEvents.takeLast(5).any { it.direction == "BULLISH" && it.type in listOf("BOS", "MSS", "CHoCH") }
        val recentBearStruct = snap.structureEvents.takeLast(5).any { it.direction == "BEARISH" && it.type in listOf("BOS", "MSS", "CHoCH") }
        val bullFvg15 = fvg15mSetup?.activeSetupZone?.direction == "BULLISH"
        val bearFvg15 = fvg15mSetup?.activeSetupZone?.direction == "BEARISH"

        if (recentSweptSsl) bullReasons.add("Sell-Side Liquidity (SSL/EQL) Sweep Detected")
        if (recentSweptBsl) bearReasons.add("Buy-Side Liquidity (BSL/EQH) Sweep Detected")
        if (validBullOb) bullReasons.add("Valid Bullish Order Block Zone")
        if (validBearOb) bearReasons.add("Valid Bearish Order Block Zone")
        if (recentBullStruct) bullReasons.add("Bullish Market Structure (BOS/MSS)")
        if (recentBearStruct) bearReasons.add("Bearish Market Structure (BOS/MSS)")
        if (bullFvg15) bullReasons.add("15m Bullish FVG Setup")
        if (bearFvg15) bearReasons.add("15m Bearish FVG Setup")
        if (snap.premiumDiscount?.currentZone == "DISCOUNT") bullReasons.add("Price in Discount Zone (${"%.0f".format(snap.premiumDiscount.currentPositionPct)}%)")
        if (snap.premiumDiscount?.currentZone == "PREMIUM") bearReasons.add("Price in Premium Zone (${"%.0f".format(snap.premiumDiscount.currentPositionPct)}%)")

        // Price Action + Trendline Signals (Pivot Length)
        snap.priceActionTrendline?.let { pa ->
            val lastN = candles.lastIndex
            val recentPaBuy = pa.latestBuySignal || pa.signalMarkers.any { it.action == SignalAction.BUY && lastN - it.candleIndex <= 2 }
            val recentPaSell = pa.latestSellSignal || pa.signalMarkers.any { it.action == SignalAction.SELL && lastN - it.candleIndex <= 2 }
            if (recentPaBuy) bullReasons.add("Price Action Structure Breakout BUY (${pa.lastHighLabel ?: "SH"})")
            if (recentPaSell) bearReasons.add("Price Action Structure Breakdown SELL (${pa.lastLowLabel ?: "SL"})")
            if (pa.latestBearTrendBreak) bullReasons.add("Resistance Trendline Breakout (Bullish Cross)")
            if (pa.latestBullTrendBreak) bearReasons.add("Support Trendline Breakdown (Bearish Cross)")
        }

        val trendScore = sigmoid(((snap.ema20 - snap.ema50) / (lastClose + 1e-9)) * 80.0)
        val momScore = sigmoid((snap.rsi14 - 50.0) / 10.0)
        val macdScore = sigmoid((snap.macdHist / (lastClose + 1e-9)) * 200.0)
        val volScore = sigmoid(((lastClose - snap.vwap) / (lastClose + 1e-9)) * 80.0)
        val ictBiasRaw = (0.5 +
            (if (recentBullStruct) 0.12 else 0.0) - (if (recentBearStruct) 0.12 else 0.0) +
            (if (validBullOb) 0.08 else 0.0) - (if (validBearOb) 0.08 else 0.0) +
            (if (recentSweptSsl) 0.08 else 0.0) - (if (recentSweptBsl) 0.08 else 0.0)).coerceIn(0.15, 0.85)
        val rawEnsemble = (trendScore + momScore + macdScore + volScore + ictBiasRaw) / 5.0
        val shrinkage = (1.0 - (wf.brierScore * 1.4)).coerceIn(0.35, 0.85)
        val calibratedProbUp = 0.5 + (rawEnsemble - 0.5) * shrinkage

        val votes = listOf(
            ModelVote("Trend EMA Factor", "Quant", trendScore, 0.5 + (trendScore - 0.5) * shrinkage, if (trendScore >= 0.56) SignalAction.BUY else if (trendScore <= 0.44) SignalAction.SELL else SignalAction.HOLD),
            ModelVote("Momentum RSI/Stoch", "Quant", momScore, 0.5 + (momScore - 0.5) * shrinkage, if (momScore >= 0.56) SignalAction.BUY else if (momScore <= 0.44) SignalAction.SELL else SignalAction.HOLD),
            ModelVote("MACD Histogram", "Quant", macdScore, 0.5 + (macdScore - 0.5) * shrinkage, if (macdScore >= 0.56) SignalAction.BUY else if (macdScore <= 0.44) SignalAction.SELL else SignalAction.HOLD),
            ModelVote("VWAP Institutional", "Quant", volScore, 0.5 + (volScore - 0.5) * shrinkage, if (volScore >= 0.56) SignalAction.BUY else if (volScore <= 0.44) SignalAction.SELL else SignalAction.HOLD),
            ModelVote("ICT/SMC Structure", "ICT", ictBiasRaw, 0.5 + (ictBiasRaw - 0.5) * shrinkage, if (ictBiasRaw >= 0.56) SignalAction.BUY else if (ictBiasRaw <= 0.44) SignalAction.SELL else SignalAction.HOLD)
        )

        val proposed = when {
            bullReasons.size >= settings.minIndicatorAgreement && bullReasons.size > bearReasons.size && calibratedProbUp >= 0.55 -> SignalAction.BUY
            bearReasons.size >= settings.minIndicatorAgreement && bearReasons.size > bullReasons.size && (1.0 - calibratedProbUp) >= 0.55 -> SignalAction.SELL
            else -> SignalAction.HOLD
        }
        val supporting = if (bullReasons.size >= bearReasons.size) bullReasons else bearReasons
        val dirConfidence = when (proposed) {
            SignalAction.BUY -> calibratedProbUp
            SignalAction.SELL -> 1.0 - calibratedProbUp
            SignalAction.HOLD -> max(calibratedProbUp, 1.0 - calibratedProbUp)
        }

        val stopDist = max(snap.atr14 * atrMultiplier, lastClose * 0.001)
        val sl = if (proposed == SignalAction.SELL) lastClose + stopDist else lastClose - stopDist
        val tp = if (proposed == SignalAction.SELL) lastClose - stopDist * settings.minRiskRewardRatio else lastClose + stopDist * settings.minRiskRewardRatio
        val rr = abs(tp - lastClose) / (abs(lastClose - sl) + 1e-9)

        val resolvedTrend = if (dominantTrend == "NEUTRAL") (if (snap.ema20 > snap.ema50) "BULLISH" else "BEARISH") else dominantTrend
        val indicatorsAgree = proposed != SignalAction.HOLD && supporting.size >= settings.minIndicatorAgreement
        val mtfAligned = !settings.requireMtfConfirmation ||
            (proposed == SignalAction.BUY && resolvedTrend == "BULLISH") ||
            (proposed == SignalAction.SELL && resolvedTrend == "BEARISH")
        val volAcceptable = regime != "HIGH_VOLATILITY"
        val rrMet = rr >= settings.minRiskRewardRatio
        val dataFresh = quality.isFresh && quality.status != "OFFLINE"
        val modelValidated = wf.modelPassedValidation
        val newsRiskClear = !newsRisk.isRestricted

        // Re-evaluate full No-Trade Zone including MTF, News Risk & R:R
        val fullNtz = IctSmcEngine.evaluateNoTradeZone(
            candles = candles,
            series = series,
            orderBlocks = snap.orderBlocks,
            fvgs = snap.fairValueGapZones,
            liquidityZones = snap.liquidityZones,
            structureEvents = snap.structureEvents,
            mtfTrends = mtfTrends,
            newsRisk = newsRisk,
            isDataFresh = dataFresh,
            supportLevels = snap.supportLevels,
            resistanceLevels = snap.resistanceLevels,
            premiumDiscount = snap.premiumDiscount,
            riskRewardOk = rrMet
        )
        val outsideNtz = !fullNtz.isActive

        val ictSetupComplete = when (proposed) {
            SignalAction.BUY -> (recentBullStruct || validBullOb) && (bullFvg15 || recentSweptSsl || snap.fairValueGapZones.any { it.direction == "BULLISH" && !it.filled })
            SignalAction.SELL -> (recentBearStruct || validBearOb) && (bearFvg15 || recentSweptBsl || snap.fairValueGapZones.any { it.direction == "BEARISH" && !it.filled })
            SignalAction.HOLD -> false
        }

        val gates = QualityGates(
            indicatorsAgree = indicatorsAgree,
            higherTimeframeAligned = mtfAligned,
            volatilityAcceptable = volAcceptable,
            outsideNoTradingZone = outsideNtz,
            riskRewardMet = rrMet,
            dataFresh = dataFresh,
            modelValidated = modelValidated,
            newsRiskClear = newsRiskClear,
            ictSetupComplete = ictSetupComplete
        )

        val allPassed = indicatorsAgree && mtfAligned && volAcceptable && outsideNtz && rrMet && dataFresh && modelValidated && newsRiskClear
        val finalAction = if (allPassed) proposed else SignalAction.HOLD

        val missingConditions = buildList {
            if (!indicatorsAgree) add("Multi-factor / ICT indicator agreement below threshold (${settings.minIndicatorAgreement})")
            if (!mtfAligned) add("Higher timeframe ($resolvedTrend) does not align with proposed direction")
            if (!volAcceptable) add("Volatility regime is HIGH_VOLATILITY")
            if (!outsideNtz) add("Inside ${fullNtz.classification.label}: ${fullNtz.reasons.firstOrNull() ?: "Unfavorable structure"}")
            if (!rrMet) add("Risk/Reward below ${settings.minRiskRewardRatio}")
            if (!dataFresh) add("Market feed is stale or offline")
            if (!modelValidated) add("Walk-forward model validation / drift gate failed")
            if (!newsRiskClear) add("News Risk Filter active: ${newsRisk.reason}")
            if (!ictSetupComplete) add("Incomplete ICT sequence (needs Sweep + BOS/MSS + OB/15m FVG alignment)")
        }

        val activeSessions = snap.sessions.filter { it.isOpen }
        val sessionSupports = activeSessions.any { it.name in listOf("London", "New York") || it.inKillZone }
        val latestStruct = snap.structureEvents.lastOrNull { it.type in listOf("BOS", "CHoCH", "MSS") }
        val sweptZone = snap.liquidityZones.lastOrNull { it.swept }
        val primaryOb = snap.orderBlocks.lastOrNull { it.isValid }

        val explanation = SignalExplanationReport(
            whySelected = if (finalAction == SignalAction.HOLD) {
                "HOLD prioritized (${fullNtz.classification.label}): ${missingConditions.take(3).joinToString("; ").ifEmpty { "No complete directional ICT/SMC alignment." }}"
            } else {
                "${finalAction.name} validated on ${asset.displayName} (${timeframe.code}): HTF ($resolvedTrend) agrees, ICT structure + ${supporting.take(3).joinToString(", ")}, Calibrated Confidence ${"%.1f".format(Locale.US, dirConfidence * 100)}%."
            },
            detectedConditions = supporting,
            liquiditySwept = sweptZone != null,
            liquiditySweepDetail = sweptZone?.sweepEvidence ?: "No confirmed liquidity sweep on recent bars.",
            orderBlockIdentified = primaryOb != null,
            orderBlockDetail = primaryOb?.let { "${it.strength} ${it.direction} ${it.blockType} [${"%.4f".format(Locale.US, it.low)}–${"%.4f".format(Locale.US, it.high)}] (${it.timeframe})" } ?: "No valid unmitigated Order Block nearby.",
            fvg15mExists = fvg15mSetup?.activeSetupZone != null,
            fvg15mDetail = fvg15mSetup?.summary ?: "15m FVG scan pending.",
            structureEventOccurred = latestStruct?.let { "${it.direction} ${it.type} (${it.description})" } ?: "None on recent lookback",
            sessionSupportsSetup = sessionSupports,
            sessionDetail = if (activeSessions.isEmpty()) "Off-peak session window" else activeSessions.joinToString(" + ") { "${it.name} (${it.windowWarsaw}, ${it.countdownText})" },
            htfAgrees = mtfAligned,
            htfDetail = "Dominant HTF Bias: $resolvedTrend across ${mtfTrends.entries.joinToString { "${it.key}=${it.value}" }}",
            newsCreatesRisk = !newsRiskClear,
            newsRiskDetail = newsRisk.reason,
            missingConditions = missingConditions,
            confirmedObservations = buildList {
                add("Last Close: ${"%.4f".format(Locale.US, lastClose)} | RSI(14): ${"%.1f".format(Locale.US, snap.rsi14)} | ADX(14): ${"%.1f".format(Locale.US, snap.adx14)}")
                add("Regime: $regime | Data Status: ${quality.status} (${quality.sourceFeed})")
                add("Dealing Range Zone: ${snap.premiumDiscount?.currentZone ?: "N/A"} (${"%.0f".format(Locale.US, snap.premiumDiscount?.currentPositionPct ?: 50.0)}%)")
            },
            inferredPatterns = buildList {
                primaryOb?.let { add("Inferred ${it.direction} ${it.blockType} (${it.evidence.joinToString(", ")})") }
                fvg15mSetup?.activeSetupZone?.let { add("Inferred 15m ${it.direction} FVG [${it.fillStatus}]") }
                sweptZone?.let { add("Inferred ${it.side} liquidity sweep at ${"%.4f".format(Locale.US, it.price)}") }
                snap.trianglePattern?.let { add("Inferred ${it.patternType.replace("_", " ")} (${it.breakoutDirection})") }
            }
        )

        return TradingSignal(
            signalId = UUID.randomUUID().toString(),
            assetName = asset.displayName,
            symbol = asset.symbol,
            marketType = asset.marketType,
            action = finalAction,
            entryReferencePrice = lastClose,
            stopLossReference = sl,
            takeProfitReference = tp,
            riskRewardRatio = rr,
            signalTimestampMillis = nowMs,
            tradingTimeframe = timeframe.code,
            trendDirection = resolvedTrend,
            supportingIndicators = supporting,
            calibratedConfidence = dirConfidence,
            rawEnsembleScore = rawEnsemble,
            signalExpirationMillis = expiresMs,
            multiTimeframeAlignment = mtfTrends,
            modelVotes = votes,
            qualityGates = gates,
            regime = regime,
            rationale = explanation.whySelected,
            dataQuality = quality,
            engineOrigin = "On-Device ICT/SMC + Quant Engine (${quality.sourceFeed})",
            orderBlocks = snap.orderBlocks,
            fairValueGaps = snap.fairValueGapZones,
            liquidityZones = snap.liquidityZones,
            noTradingZone = fullNtz,
            sessions = snap.sessions,
            structureEvents = snap.structureEvents,
            premiumDiscount = snap.premiumDiscount,
            fvg15mSetup = fvg15mSetup,
            explanation = explanation
        )
    }

    fun calculateRiskPlan(
        accountBalance: Double,
        riskPerTradePct: Double,
        maxDailyRiskPct: Double,
        currentDailyRiskPct: Double,
        currentDrawdownPct: Double,
        maxDrawdownPct: Double,
        entryPrice: Double,
        atr14: Double,
        atrMultiplier: Double,
        rewardToRiskRatio: Double,
        direction: SignalAction
    ): RiskCalculationResult {
        val riskAmount = accountBalance * (riskPerTradePct / 100.0)
        val stopDist = max(atr14 * atrMultiplier, entryPrice * 0.0005)
        val sl = if (direction == SignalAction.SELL) entryPrice + stopDist else max(0.00001, entryPrice - stopDist)
        val tp = if (direction == SignalAction.SELL) max(0.00001, entryPrice - stopDist * rewardToRiskRatio) else entryPrice + stopDist * rewardToRiskRatio
        val units = riskAmount / stopDist
        val notional = units * entryPrice
        val remainingDaily = maxDailyRiskPct - currentDailyRiskPct
        val ddUtil = (currentDrawdownPct / maxDrawdownPct.coerceAtLeast(0.1)) * 100.0

        val warnings = mutableListOf<String>()
        if (remainingDaily < riskPerTradePct) {
            warnings.add("Daily Risk Limit Exceeded: Remaining daily risk (${"%.2f".format(remainingDaily)}%) is below trade risk (${"%.2f".format(riskPerTradePct)}%).")
        }
        if (ddUtil >= 80.0) {
            warnings.add("Drawdown Guard Alert: Drawdown is at ${"%.1f".format(ddUtil)}% of your ${"%.1f".format(maxDrawdownPct)}% maximum.")
        }
        if ((atr14 / entryPrice.coerceAtLeast(1e-6)) > 0.035) {
            warnings.add("High Volatility Warning: ATR exceeds 3.5% of price; consider cutting size in half.")
        }
        warnings.add("News & Capital Risk Notice: Verify high-impact macro calendar releases before taking exposure. Never risk capital you cannot afford to lose.")

        return RiskCalculationResult(
            riskAmountUsd = riskAmount,
            stopLossPrice = sl,
            takeProfitPrice = tp,
            stopDistance = stopDist,
            recommendedPositionUnits = units,
            positionNotionalUsd = notional,
            riskRewardRatio = rewardToRiskRatio,
            remainingDailyRiskPct = remainingDaily,
            drawdownUtilizationPct = ddUtil,
            warnings = warnings
        )
    }
}
