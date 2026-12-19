package com.example

import com.example.data.model.Candle
import com.example.data.model.DEFAULT_ASSET_UNIVERSE
import com.example.data.model.MarketType
import com.example.data.model.SignalAction
import com.example.data.model.Timeframe
import com.example.data.model.UserSettings
import com.example.domain.quant.QuantEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

class QuantEngineTest {

    private fun buildFreshSeries(count: Int = 180): List<Candle> {
        val nowSec = System.currentTimeMillis() / 1000L
        val startSec = nowSec - (count * 3600L)
        return (0 until count).map { i ->
            val base = 50000.0 + i * 25.0 + sin(i * 0.25) * 220.0
            Candle(
                timestampEpochSec = startSec + i * 3600L,
                open = base - 15.0,
                high = base + 95.0,
                low = base - 90.0,
                close = base + 20.0,
                volume = 1200.0 + (i % 7) * 140.0
            )
        }
    }

    @Test
    fun cleanCandles_deduplicatesAndValidatesFreshness() {
        val base = buildFreshSeries(90)
        val withDupes = base + base.takeLast(4)
        val (cleaned, quality) = QuantEngine.cleanAndValidateCandles(
            rawCandles = withDupes,
            symbol = "BTC-USD",
            timeframe = Timeframe.H1,
            sourceFeed = "TestFeed",
            marketType = MarketType.CRYPTO,
            maxStalenessSec = 7200L
        )
        assertEquals(90, cleaned.size)
        assertEquals(4, quality.duplicatesRemoved)
        assertTrue(quality.isFresh)
        assertEquals("HEALTHY", quality.status)
    }

    @Test
    fun signalQualityFilter_returnsHoldWhenOffline() {
        val asset = DEFAULT_ASSET_UNIVERSE.first { it.symbol == "BTC-USD" }
        val (_, quality) = QuantEngine.cleanAndValidateCandles(
            rawCandles = emptyList(),
            symbol = asset.symbol,
            timeframe = Timeframe.H1,
            sourceFeed = "Unavailable",
            marketType = asset.marketType,
            maxStalenessSec = 900L
        )
        val signal = QuantEngine.generateSignal(
            asset = asset,
            timeframe = Timeframe.H1,
            candles = emptyList(),
            quality = quality,
            mtfTrends = mapOf("1d" to "BULLISH"),
            settings = UserSettings()
        )
        assertEquals(SignalAction.HOLD, signal.action)
        assertFalse(signal.qualityGates.dataFresh)
    }

    @Test
    fun indicatorsAndWalkForwardAndBacktest_produceValidMetrics() {
        val candles = buildFreshSeries(200)
        val (series, snap) = QuantEngine.computeIndicators(candles)
        assertTrue(snap.rsi14 in 0.0..100.0)
        assertTrue(snap.atr14 > 0.0)
        assertTrue(snap.bbUpper >= snap.bbMiddle && snap.bbMiddle >= snap.bbLower)

        val wf = QuantEngine.evaluateWalkForward(candles, series, "BTC-USD", "1h")
        assertTrue(wf.brierScore in 0.0..1.0)
        assertTrue(wf.outOfSampleAccuracy in 0.0..1.0)

        val bt = QuantEngine.runOutOfSampleBacktest(candles, series, "BTC-USD", "1h")
        assertEquals(10000.0, bt.initialCapital, 0.01)
        assertTrue(bt.maxDrawdownPct >= 0.0)
    }

    @Test
    fun riskCalculator_computesAtrStopAndTriggersDailyWarning() {
        val res = QuantEngine.calculateRiskPlan(
            accountBalance = 10000.0,
            riskPerTradePct = 1.5,
            maxDailyRiskPct = 3.0,
            currentDailyRiskPct = 2.0,
            currentDrawdownPct = 8.5,
            maxDrawdownPct = 10.0,
            entryPrice = 2000.0,
            atr14 = 20.0,
            atrMultiplier = 1.5,
            rewardToRiskRatio = 2.0,
            direction = SignalAction.BUY
        )
        assertEquals(150.0, res.riskAmountUsd, 0.01)
        assertEquals(1970.0, res.stopLossPrice, 0.01)
        assertEquals(2060.0, res.takeProfitPrice, 0.01)
        assertEquals(5.0, res.recommendedPositionUnits, 0.01)
        assertTrue(res.warnings.any { it.contains("Daily Risk Limit") })
        assertTrue(res.warnings.any { it.contains("Drawdown Guard") })
    }

    @Test
    fun smcZones_detectOrderBlockFvgAndLiquidity() {
        val nowSec = System.currentTimeMillis() / 1000L
        val candles = MutableList(70) { i ->
            val p = 100.0 + (i % 4) * 0.2
            Candle(
                timestampEpochSec = nowSec - (80 - i) * 3600L,
                open = p,
                high = p + 0.5,
                low = p - 0.5,
                close = p + 0.1,
                volume = 1000.0
            )
        }
        // Swing low & high + Bullish Order Block followed by displacement + Bullish FVG
        candles[50] = Candle(nowSec - 30 * 3600L, 100.0, 102.0, 99.0, 100.2, 1200.0)
        candles[51] = Candle(nowSec - 29 * 3600L, 100.2, 104.5, 100.0, 103.5, 1800.0) // Swing high at 104.5
        candles[52] = Candle(nowSec - 28 * 3600L, 103.5, 103.8, 98.2, 98.8, 1500.0)  // Swing low at 98.2
        candles[58] = Candle(nowSec - 22 * 3600L, 101.0, 101.2, 99.8, 100.1, 1400.0) // Bearish candle (Bullish OB)
        candles[59] = Candle(nowSec - 21 * 3600L, 100.2, 105.0, 100.1, 104.8, 3200.0) // Strong displacement > 1.5*ATR
        candles[60] = Candle(nowSec - 20 * 3600L, 104.9, 107.0, 103.5, 106.5, 2500.0) // Leaves Bullish FVG (103.5 > 101.2)
        for (i in 61 until 70) {
            val p = 106.2 + (i % 3) * 0.2
            candles[i] = Candle(nowSec - (80 - i) * 3600L, p, p + 0.4, p - 0.3, p + 0.1, 1100.0)
        }

        val (_, snap) = QuantEngine.computeIndicators(candles)
        assertTrue(snap.orderBlocks.any { it.direction == "BULLISH" })
        assertTrue(snap.fairValueGapZones.any { it.direction == "BULLISH" && !it.filled })
        assertTrue(snap.liquidityZones.any { it.side == "BSL" } && snap.liquidityZones.any { it.side == "SSL" })
    }

    @Test
    fun noTradingZone_blocksSignalIntoHoldDuringFlatChop() {
        val nowSec = System.currentTimeMillis() / 1000L
        val flatCandles = (0 until 90).map { i ->
            val p = 100.0 + if (i % 2 == 0) 0.04 else -0.04
            Candle(
                timestampEpochSec = nowSec - (90 - i) * 3600L,
                open = p,
                high = p + 0.05,
                low = p - 0.05,
                close = p,
                volume = 400.0
            )
        }
        val asset = DEFAULT_ASSET_UNIVERSE.first { it.symbol == "EURUSD=X" }
        val (cleaned, quality) = QuantEngine.cleanAndValidateCandles(
            rawCandles = flatCandles,
            symbol = asset.symbol,
            timeframe = Timeframe.H1,
            sourceFeed = "TestFeed",
            marketType = asset.marketType,
            maxStalenessSec = 7200L
        )
        val signal = QuantEngine.generateSignal(
            asset = asset,
            timeframe = Timeframe.H1,
            candles = cleaned,
            quality = quality,
            mtfTrends = mapOf("1d" to "BULLISH"),
            settings = UserSettings(minIndicatorAgreement = 2)
        )
        assertTrue(signal.noTradingZone.isActive)
        assertFalse(signal.qualityGates.outsideNoTradingZone)
        assertEquals(SignalAction.HOLD, signal.action)
    }

    @Test
    fun tradingSessions_detectsAsianLondonUsAndOverlap() {
        val candles = buildFreshSeries(48)
        // 14:30 UTC -> London (07-16) and US (13-22) both open -> Overlap
        val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
            set(2026, 5, 10, 14, 30, 0)
        }
        val sessions = QuantEngine.computeTradingSessions(candles, nowMillis = cal.timeInMillis)
        assertEquals(3, sessions.size)
        val asian = sessions.first { it.name == "Asian" }
        val london = sessions.first { it.name == "London" }
        val us = sessions.first { it.name.startsWith("US") }
        assertFalse(asian.isOpen)
        assertTrue(london.isOpen)
        assertTrue(us.isOpen)
        assertTrue(london.overlapNote?.contains("Overlap") == true)
        assertTrue(us.sessionHigh != null && us.sessionLow != null)
    }
}

