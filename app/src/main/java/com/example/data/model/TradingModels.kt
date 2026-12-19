package com.example.data.model

enum class MarketType(val label: String) {
    FOREX("Forex"),
    CRYPTO("Crypto"),
    STOCKS("Stocks"),
    METALS("Gold & Metals"),
    INDICES("Indices")
}

enum class SignalAction {
    BUY,
    SELL,
    HOLD
}

enum class Timeframe(val code: String, val label: String, val seconds: Long) {
    M1("1m", "1m", 60L),
    M5("5m", "5m", 300L),
    M15("15m", "15m", 900L),
    M30("30m", "30m", 1800L),
    H1("1h", "1H", 3600L),
    H4("4h", "4H", 14400L),
    D1("1d", "1D", 86400L),
    W1("1w", "1W", 604800L)
}

enum class ChartSizePreset(val label: String, val heightDp: Int) {
    COMPACT("Compact", 220),
    STANDARD("Standard", 300),
    EXPANDED("Expanded", 400),
    FULL("Full", 500)
}

enum class NoTradeClassification(val label: String) {
    CLEAR("CLEAR"),
    NO_TRADE("NO TRADE"),
    WAIT_FOR_CONFIRMATION("WAIT FOR CONFIRMATION"),
    HIGH_RISK_AREA("HIGH-RISK AREA"),
    CONSOLIDATION("CONSOLIDATION"),
    POTENTIAL_BREAKOUT_AREA("POTENTIAL BREAKOUT AREA")
}

data class AssetSpec(
    val symbol: String,
    val displayName: String,
    val marketType: MarketType,
    val exchangeSource: String,
    val tradingSession: String,
    val quoteCurrency: String,
    val yahooTicker: String,
    val binanceSymbol: String? = null,
    val decimals: Int = 2
)

val DEFAULT_ASSET_UNIVERSE: List<AssetSpec> = listOf(
    AssetSpec("EURUSD=X", "EUR/USD", MarketType.FOREX, "FX Interbank", "24/5 UTC", "USD", "EURUSD=X", decimals = 5),
    AssetSpec("GBPUSD=X", "GBP/USD", MarketType.FOREX, "FX Interbank", "24/5 UTC", "USD", "GBPUSD=X", decimals = 5),
    AssetSpec("USDJPY=X", "USD/JPY", MarketType.FOREX, "FX Interbank", "24/5 UTC", "JPY", "USDJPY=X", decimals = 3),
    AssetSpec("BTC-USD", "BTC/USDT", MarketType.CRYPTO, "Binance Spot", "24/7 UTC", "USDT", "BTC-USD", "BTCUSDT", decimals = 2),
    AssetSpec("ETH-USD", "ETH/USDT", MarketType.CRYPTO, "Binance Spot", "24/7 UTC", "USDT", "ETH-USD", "ETHUSDT", decimals = 2),
    AssetSpec("SOL-USD", "SOL/USDT", MarketType.CRYPTO, "Binance Spot", "24/7 UTC", "USDT", "SOL-USD", "SOLUSDT", decimals = 2),
    AssetSpec("AAPL", "Apple Inc.", MarketType.STOCKS, "NASDAQ", "13:30-20:00 UTC", "USD", "AAPL", decimals = 2),
    AssetSpec("NVDA", "NVIDIA Corp.", MarketType.STOCKS, "NASDAQ", "13:30-20:00 UTC", "USD", "NVDA", decimals = 2),
    AssetSpec("MSFT", "Microsoft Corp.", MarketType.STOCKS, "NASDAQ", "13:30-20:00 UTC", "USD", "MSFT", decimals = 2),
    AssetSpec("GC=F", "Gold (XAU/USD)", MarketType.METALS, "COMEX", "23/5 UTC", "USD", "GC=F", decimals = 2),
    AssetSpec("SI=F", "Silver (XAG/USD)", MarketType.METALS, "COMEX", "23/5 UTC", "USD", "SI=F", decimals = 3),
    AssetSpec("^GSPC", "S&P 500", MarketType.INDICES, "NYSE / CME", "13:30-20:00 UTC", "USD", "^GSPC", decimals = 2),
    AssetSpec("^NDX", "NASDAQ 100", MarketType.INDICES, "NASDAQ", "13:30-20:00 UTC", "USD", "^NDX", decimals = 2)
)

data class Candle(
    val timestampEpochSec: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Double,
    val isOutlier: Boolean = false
)

data class DataQualityReport(
    val symbol: String,
    val timeframe: String,
    val sourceFeed: String,
    val totalCandles: Int,
    val missingCandles: Int,
    val duplicatesRemoved: Int,
    val outliersFlagged: Int,
    val stalenessSeconds: Long,
    val isFresh: Boolean,
    val sessionOpen: Boolean,
    val status: String, // HEALTHY | DEGRADED | STALE | OFFLINE
    val warnings: List<String>
)

data class IndicatorSeries(
    val ema9: List<Double>,
    val ema20: List<Double>,
    val ema50: List<Double>,
    val ema100: List<Double>,
    val ema200: List<Double>,
    val bbUpper: List<Double>,
    val bbMiddle: List<Double>,
    val bbLower: List<Double>,
    val vwap: List<Double>,
    val rsi14: List<Double>,
    val macd: List<Double>,
    val macdSignal: List<Double>,
    val macdHist: List<Double>,
    val stochRsiK: List<Double>,
    val stochRsiD: List<Double>,
    val atr14: List<Double>,
    val adx14: List<Double>
)

data class OrderBlockZone(
    val direction: String, // BULLISH | BEARISH
    val low: Double,
    val high: Double,
    val mitigated: Boolean,
    val candleIndex: Int,
    val timestampEpochSec: Long,
    val blockType: String = "ORDER_BLOCK", // ORDER_BLOCK | BREAKER_BLOCK | MITIGATION_BLOCK
    val isValid: Boolean = !mitigated,
    val invalidationReason: String? = null,
    val strength: String = "MODERATE", // STRONG | MODERATE | WEAK
    val retested: Boolean = false,
    val retestCount: Int = 0,
    val hasFvgConfluence: Boolean = false,
    val timeframe: String = "1h",
    val evidence: List<String> = emptyList()
)

data class FairValueGapZone(
    val direction: String, // BULLISH | BEARISH
    val low: Double,
    val high: Double,
    val filled: Boolean,
    val candleIndex: Int,
    val timestampEpochSec: Long,
    val isInverse: Boolean = false,
    val consequentEncroachment: Double = (low + high) / 2.0,
    val fillStatus: String = if (filled) "FULLY_MITIGATED" else "UNFILLED", // UNFILLED | PARTIALLY_FILLED | FULLY_MITIGATED
    val fillPercent: Double = if (filled) 100.0 else 0.0,
    val isBalancedPriceRange: Boolean = false,
    val timeframe: String = "1h"
)

data class Fvg15mSetupAnalysis(
    val fvg15mZones: List<FairValueGapZone> = emptyList(),
    val activeSetupZone: FairValueGapZone? = null,
    val precedingLiquiditySweep: String? = null,
    val subsequentStructureShift: String? = null,
    val priceReturnedToFvg: Boolean = false,
    val htfAligned: Boolean = false,
    val htfBias: String = "NEUTRAL",
    val entryRef: Double? = null,
    val stopLossRef: Double? = null,
    val takeProfitRef: Double? = null,
    val summary: String = "No active 15m FVG setup evaluated yet."
)

data class LiquidityZone(
    val side: String, // BSL | SSL | EQH | EQL | PDH | PDL | PWH | PWL | PSH | PSL | IRL | ERL | IDM
    val price: Double,
    val swept: Boolean,
    val category: String = side,
    val isConfirmedBreakout: Boolean = false,
    val sweepEvidence: String? = null,
    val candleIndex: Int? = null,
    val timestampEpochSec: Long? = null
)

data class MarketStructureEvent(
    val type: String, // BOS | CHOCH | MSS | HH | HL | LH | LL | DISPLACEMENT | REJECTION
    val direction: String, // BULLISH | BEARISH
    val price: Double,
    val candleIndex: Int,
    val timestampEpochSec: Long,
    val label: String,
    val description: String
)

data class PremiumDiscountAnalysis(
    val dealingRangeHigh: Double,
    val dealingRangeLow: Double,
    val equilibrium: Double,
    val currentZone: String, // PREMIUM | DISCOUNT | EQUILIBRIUM
    val currentPositionPct: Double,
    val oteHigh: Double, // 0.618 retracement level
    val oteLow: Double,  // 0.786 retracement level
    val fibLevels: Map<String, Double>
)

data class TrianglePattern(
    val patternType: String, // ASCENDING_TRIANGLE | DESCENDING_TRIANGLE | SYMMETRICAL_TRIANGLE
    val startIndex: Int,
    val endIndex: Int,
    val upperStartPrice: Double,
    val upperEndPrice: Double,
    val lowerStartPrice: Double,
    val lowerEndPrice: Double,
    val apexPrice: Double,
    val breakoutDirection: String, // BULLISH_BREAKOUT | BEARISH_BREAKDOWN | CONVERGING
    val confidence: Double
)

data class FourHourSupportResistance(
    val supports: List<Double> = emptyList(),
    val resistances: List<Double> = emptyList(),
    val last4hClose: Double? = null,
    val candleCount: Int = 0
)

data class SwingPointLabel(
    val candleIndex: Int,
    val timestampEpochSec: Long,
    val price: Double,
    val isHigh: Boolean,
    val label: String, // SH | HH | LH | SL | HL | LL
    val isBullishColor: Boolean
)

data class TrendlineLine(
    val isResistance: Boolean,
    val startIndex: Int,
    val startPrice: Double,
    val endIndex: Int,
    val endPrice: Double,
    val projectedCurrentPrice: Double
)

data class PriceActionSignalMarker(
    val candleIndex: Int,
    val timestampEpochSec: Long,
    val price: Double,
    val action: SignalAction,
    val triggerType: String // STRUCTURE_BREAKOUT | TRENDLINE_BREAK
)

data class PriceActionTrendlineResult(
    val pivotLength: Int = 5,
    val lastHigh: Double? = null,
    val prevHigh: Double? = null,
    val lastHighLabel: String? = null,
    val lastLow: Double? = null,
    val prevLow: Double? = null,
    val lastLowLabel: String? = null,
    val swingLabels: List<SwingPointLabel> = emptyList(),
    val resistanceTrendline: TrendlineLine? = null,
    val supportTrendline: TrendlineLine? = null,
    val signalMarkers: List<PriceActionSignalMarker> = emptyList(),
    val latestBuySignal: Boolean = false,
    val latestSellSignal: Boolean = false,
    val latestBullTrendBreak: Boolean = false,
    val latestBearTrendBreak: Boolean = false
)

data class NoTradingZoneStatus(
    val isActive: Boolean,
    val reasons: List<String> = emptyList(),
    val zoneLow: Double? = null,
    val zoneHigh: Double? = null,
    val classification: NoTradeClassification = if (isActive) NoTradeClassification.NO_TRADE else NoTradeClassification.CLEAR,
    val detectedConditions: List<String> = reasons,
    val newsRiskBlocked: Boolean = false
)

data class TradingSessionInfo(
    val name: String, // Asian | London | New York
    val windowUtc: String,
    val isOpen: Boolean,
    val overlapNote: String? = null,
    val sessionHigh: Double? = null,
    val sessionLow: Double? = null,
    val subLabel: String = "",
    val windowWarsaw: String = "",
    val inKillZone: Boolean = false,
    val countdownText: String = "",
    val liquidityRangePct: Double? = null,
    val isConsolidating: Boolean = false,
    val sweptPriorSessionHigh: Boolean = false,
    val sweptPriorSessionLow: Boolean = false,
    val sessionFvgDetected: Boolean = false,
    val breakoutDetected: Boolean = false,
    val reversalOpportunity: Boolean = false,
    val advisoryNote: String = "Session timing provides context only and does not guarantee a trading opportunity."
)

data class NewsItem(
    val title: String,
    val link: String,
    val published: String,
    val source: String,
    val impactLevel: String, // HIGH | MEDIUM | LOW
    val sentimentHint: String, // BULLISH | BEARISH | NEUTRAL
    val publishedEpochMillis: Long = System.currentTimeMillis(),
    val relevantMarket: String = "Global Markets",
    val affectedAssets: List<String> = emptyList(),
    val relevanceScore: Double = 0.5,
    val isConfirmed: Boolean = true,
    val isGoodNewsEmergency: Boolean = false,
    val emergencyReason: String? = null
)

data class EconomicCalendarEvent(
    val id: String,
    val title: String,
    val countryOrCurrency: String,
    val scheduledTimeUtc: String,
    val scheduledTimeWarsaw: String,
    val scheduledEpochMillis: Long,
    val importance: String, // HIGH | MEDIUM | LOW
    val previous: String,
    val forecast: String,
    val actual: String? = null,
    val isReleased: Boolean = false,
    val isGoodNewsCatalyst: Boolean = false,
    val affectedMarkets: List<String> = emptyList()
)

data class NewsRiskAssessment(
    val isRestricted: Boolean = false,
    val reason: String = "No imminent high-impact macro news restriction.",
    val upcomingHighImpactEvents: List<EconomicCalendarEvent> = emptyList(),
    val emergencyGoodNewsItem: NewsItem? = null,
    val emergencyCalendarCatalyst: EconomicCalendarEvent? = null
)

data class SignalExplanationReport(
    val whySelected: String,
    val detectedConditions: List<String>,
    val liquiditySwept: Boolean,
    val liquiditySweepDetail: String,
    val orderBlockIdentified: Boolean,
    val orderBlockDetail: String,
    val fvg15mExists: Boolean,
    val fvg15mDetail: String,
    val structureEventOccurred: String,
    val sessionSupportsSetup: Boolean,
    val sessionDetail: String,
    val htfAgrees: Boolean,
    val htfDetail: String,
    val newsCreatesRisk: Boolean,
    val newsRiskDetail: String,
    val missingConditions: List<String>,
    val confirmedObservations: List<String>,
    val inferredPatterns: List<String>,
    val interpretationDisclaimer: String = "Order Blocks, Fair Value Gaps, and Liquidity Sweeps are price-action interpretations, not verified institutional trading activity."
)

data class AiIctValidationResult(
    val recommendedAction: SignalAction,
    val aiConfidenceScore: Double,
    val summaryReason: String,
    val confirmedObservations: List<String>,
    val inferredPatterns: List<String>,
    val missingConditions: List<String>,
    val noTradeAdvisory: String,
    val newsRiskAssessment: String,
    val modelUsed: String
)

data class ChartOverlayConfig(
    val showBullishOb: Boolean = true,
    val showBearishOb: Boolean = true,
    val showBreakerBlocks: Boolean = true,
    val showBullishFvg: Boolean = true,
    val showBearishFvg: Boolean = true,
    val showInverseFvg: Boolean = true,
    val showBsl: Boolean = true,
    val showSsl: Boolean = true,
    val showEqualHighLow: Boolean = true,
    val showLiquiditySweeps: Boolean = true,
    val showBosChochMss: Boolean = true,
    val showPremiumDiscount: Boolean = true,
    val showNoTradeZones: Boolean = true,
    val showAsianSession: Boolean = false,
    val showLondonSession: Boolean = false,
    val showNySession: Boolean = false,
    val showPdhPdl: Boolean = true,
    val showPwhPwl: Boolean = false,
    val showEntrySlTp: Boolean = true,
    val show4hSupportResistance: Boolean = true,
    val showTrianglePattern: Boolean = true,
    val showPaStructure: Boolean = true,
    val showPaTrendlines: Boolean = true,
    val showPaSignals: Boolean = true,
    val showEma: Boolean = true,
    val showBollinger: Boolean = false,
    val showVwap: Boolean = true
)

data class IndicatorSnapshot(
    val rsi14: Double,
    val macd: Double,
    val macdSignal: Double,
    val macdHist: Double,
    val ema9: Double,
    val ema20: Double,
    val ema50: Double,
    val ema100: Double,
    val ema200: Double,
    val bbUpper: Double,
    val bbMiddle: Double,
    val bbLower: Double,
    val atr14: Double,
    val adx14: Double,
    val stochRsiK: Double,
    val stochRsiD: Double,
    val vwap: Double,
    val fibLevels: Map<String, Double>,
    val supportLevels: List<Double>,
    val resistanceLevels: List<Double>,
    val candlestickPatterns: List<String>,
    val breakoutStatus: String,
    val volumeRatio: Double,
    val orderBlocks: List<OrderBlockZone> = emptyList(),
    val fairValueGapZones: List<FairValueGapZone> = emptyList(),
    val liquidityZones: List<LiquidityZone> = emptyList(),
    val noTradingZone: NoTradingZoneStatus = NoTradingZoneStatus(false),
    val sessions: List<TradingSessionInfo> = emptyList(),
    val structureEvents: List<MarketStructureEvent> = emptyList(),
    val premiumDiscount: PremiumDiscountAnalysis? = null,
    val trianglePattern: TrianglePattern? = null,
    val priceActionTrendline: PriceActionTrendlineResult? = null
)

data class ModelVote(
    val modelName: String,
    val category: String,
    val rawScore: Double,
    val calibratedProbability: Double,
    val direction: SignalAction
)

data class QualityGates(
    val indicatorsAgree: Boolean,
    val higherTimeframeAligned: Boolean,
    val volatilityAcceptable: Boolean,
    val outsideNoTradingZone: Boolean,
    val riskRewardMet: Boolean,
    val dataFresh: Boolean,
    val modelValidated: Boolean,
    val newsRiskClear: Boolean = true,
    val ictSetupComplete: Boolean = true
)

data class TradingSignal(
    val signalId: String,
    val assetName: String,
    val symbol: String,
    val marketType: MarketType,
    val action: SignalAction,
    val entryReferencePrice: Double,
    val stopLossReference: Double,
    val takeProfitReference: Double,
    val riskRewardRatio: Double,
    val signalTimestampMillis: Long,
    val tradingTimeframe: String,
    val trendDirection: String,
    val supportingIndicators: List<String>,
    val calibratedConfidence: Double,
    val rawEnsembleScore: Double,
    val signalExpirationMillis: Long,
    val multiTimeframeAlignment: Map<String, String>,
    val modelVotes: List<ModelVote>,
    val qualityGates: QualityGates,
    val regime: String,
    val rationale: String,
    val dataQuality: DataQualityReport,
    val engineOrigin: String,
    val orderBlocks: List<OrderBlockZone> = emptyList(),
    val fairValueGaps: List<FairValueGapZone> = emptyList(),
    val liquidityZones: List<LiquidityZone> = emptyList(),
    val noTradingZone: NoTradingZoneStatus = NoTradingZoneStatus(false),
    val sessions: List<TradingSessionInfo> = emptyList(),
    val structureEvents: List<MarketStructureEvent> = emptyList(),
    val premiumDiscount: PremiumDiscountAnalysis? = null,
    val fvg15mSetup: Fvg15mSetupAnalysis? = null,
    val explanation: SignalExplanationReport? = null,
    val aiValidation: AiIctValidationResult? = null
)

data class MarketQuote(
    val asset: AssetSpec,
    val lastPrice: Double?,
    val changePct24h: Double?,
    val atr14: Double?,
    val rsi14: Double?,
    val adx14: Double?,
    val regime: String,
    val latestSignal: SignalAction,
    val calibratedConfidence: Double,
    val dataQuality: DataQualityReport,
    val candles: List<Candle>,
    val indicatorSeries: IndicatorSeries?,
    val indicatorSnapshot: IndicatorSnapshot?
)

data class CalibrationBin(
    val binMidpoint: Double,
    val predictedMean: Double,
    val observedFreq: Double,
    val count: Int
)

data class WalkForwardMetrics(
    val symbol: String,
    val timeframe: String,
    val validationMethod: String,
    val modelPassedValidation: Boolean,
    val outOfSampleAccuracy: Double,
    val brierScore: Double,
    val logLoss: Double,
    val driftPsi: Double,
    val isDriftDetected: Boolean,
    val regime: String,
    val featureImportance: Map<String, Double>,
    val calibrationCurve: List<CalibrationBin>,
    val note: String
)

data class EquityPoint(
    val label: String,
    val equity: Double
)

data class BacktestReport(
    val symbol: String,
    val timeframe: String,
    val initialCapital: Double,
    val finalCapital: Double,
    val totalReturnPct: Double,
    val totalTrades: Int,
    val winRate: Double,
    val profitFactor: Double,
    val maxDrawdownPct: Double,
    val sharpeRatio: Double,
    val sortinoRatio: Double,
    val expectancyUsd: Double,
    val equityCurve: List<EquityPoint>,
    val outOfSampleNote: String
)

data class RiskCalculationResult(
    val riskAmountUsd: Double,
    val stopLossPrice: Double,
    val takeProfitPrice: Double,
    val stopDistance: Double,
    val recommendedPositionUnits: Double,
    val positionNotionalUsd: Double,
    val riskRewardRatio: Double,
    val remainingDailyRiskPct: Double,
    val drawdownUtilizationPct: Double,
    val warnings: List<String>
)

data class UserSettings(
    val backendUrl: String = "http://10.0.2.2:8000/",
    val preferPythonBackend: Boolean = true,
    val accountBalance: Double = 10000.0,
    val riskPerTradePct: Double = 1.0,
    val maxDailyRiskPct: Double = 3.0,
    val maxDrawdownPct: Double = 10.0,
    val minRiskRewardRatio: Double = 1.5,
    val minIndicatorAgreement: Int = 3,
    val maxStalenessSeconds: Long = 900L,
    val requireMtfConfirmation: Boolean = true,
    val notificationsEnabled: Boolean = true,
    val preNewsRestrictionMinutes: Int = 30,
    val postNewsRestrictionMinutes: Int = 20,
    val asianStartUtcHour: Int = 0,
    val asianEndUtcHour: Int = 9,
    val londonStartUtcHour: Int = 7,
    val londonEndUtcHour: Int = 16,
    val nyStartUtcHour: Int = 13,
    val nyEndUtcHour: Int = 22,
    val pivotLength: Int = 5
)
