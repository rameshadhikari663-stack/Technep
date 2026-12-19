package com.example.data.repository

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.example.ai.AiAnalysisState
import com.example.ai.IctAiAnalyst
import com.example.data.local.AlertDao
import com.example.data.local.AlertNotificationEntity
import com.example.data.local.QuantDatabase
import com.example.data.local.SettingsDataStore
import com.example.data.local.SignalDao
import com.example.data.local.SignalRecordEntity
import com.example.data.local.WatchlistDao
import com.example.data.local.WatchlistSymbolEntity
import com.example.data.model.AssetSpec
import com.example.data.model.BacktestReport
import com.example.data.model.Candle
import com.example.data.model.DEFAULT_ASSET_UNIVERSE
import com.example.data.model.DataQualityReport
import com.example.data.model.EconomicCalendarEvent
import com.example.data.model.FourHourSupportResistance
import com.example.data.model.MarketQuote
import com.example.data.model.MarketType
import com.example.data.model.ModelVote
import com.example.data.model.NewsItem
import com.example.data.model.NewsRiskAssessment
import com.example.data.model.QualityGates
import com.example.data.model.SignalAction
import com.example.data.model.Timeframe
import com.example.data.model.TradingSignal
import com.example.data.model.UserSettings
import com.example.data.model.WalkForwardMetrics
import com.example.data.remote.NetworkClients
import com.example.domain.quant.IctSmcEngine
import com.example.domain.quant.QuantEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import kotlin.math.abs

class TradingRepository(private val context: Context) {
    private val db = QuantDatabase.getInstance(context)
    private val signalDao: SignalDao = db.signalDao()
    private val watchlistDao: WatchlistDao = db.watchlistDao()
    private val alertDao: AlertDao = db.alertDao()
    val settingsStore = SettingsDataStore(context)

    val signalHistoryFlow: Flow<List<SignalRecordEntity>> = signalDao.observeAllSignals()
    val watchlistFlow: Flow<List<WatchlistSymbolEntity>> = watchlistDao.observeWatchlist()
    val alertsFlow: Flow<List<AlertNotificationEntity>> = alertDao.observeAlerts()

    private val triggeredEmergencyIds = mutableSetOf<String>()

    suspend fun ensureDefaultWatchlist() = withContext(Dispatchers.IO) {
        val current = watchlistDao.observeWatchlist().first()
        if (current.isEmpty()) {
            listOf("BTC-USD", "ETH-USD", "EURUSD=X", "GC=F", "AAPL", "NVDA", "^GSPC").forEach { sym ->
                watchlistDao.addSymbol(WatchlistSymbolEntity(sym))
            }
        }
    }

    suspend fun toggleWatchlist(symbol: String, currentlyTracked: Boolean) = withContext(Dispatchers.IO) {
        if (currentlyTracked) watchlistDao.removeSymbol(symbol)
        else watchlistDao.addSymbol(WatchlistSymbolEntity(symbol))
    }

    suspend fun checkBackendHealth(backendUrl: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val api = NetworkClients.createBackendApi(backendUrl) ?: return@withContext false
            val resp = api.health()
            resp.isSuccessful && resp.body()?.status == "ok"
        } catch (_: Exception) {
            false
        }
    }

    suspend fun fetchCandles(
        asset: AssetSpec,
        timeframe: Timeframe,
        settings: UserSettings
    ): Pair<List<Candle>, DataQualityReport> = withContext(Dispatchers.IO) {
        var rawCandles: List<Candle> = emptyList()
        var feedName = "Unavailable"

        if (asset.binanceSymbol != null) {
            try {
                val resp = NetworkClients.binanceApi.getKlines(asset.binanceSymbol, timeframe.code, 260)
                if (resp.isSuccessful) {
                    val body = resp.body()?.string().orEmpty()
                    if (body.isNotEmpty()) {
                        rawCandles = parseBinanceKlines(body)
                        feedName = "Binance Spot"
                    }
                }
            } catch (_: Exception) {
            }
        }

        if (rawCandles.isEmpty()) {
            try {
                val (interval, range) = when (timeframe) {
                    Timeframe.M1 -> "1m" to "5d"
                    Timeframe.M5 -> "5m" to "1mo"
                    Timeframe.M15 -> "15m" to "1mo"
                    Timeframe.M30 -> "30m" to "1mo"
                    Timeframe.H1 -> "60m" to "3mo"
                    Timeframe.H4 -> "60m" to "6mo"
                    Timeframe.D1 -> "1d" to "2y"
                    Timeframe.W1 -> "1wk" to "5y"
                }
                val resp = NetworkClients.yahooApi.getChart(asset.yahooTicker, interval, range)
                if (resp.isSuccessful) {
                    val body = resp.body()?.string().orEmpty()
                    if (body.isNotEmpty()) {
                        val parsed = parseYahooChart(body)
                        rawCandles = if (timeframe == Timeframe.H4) resampleTo4h(parsed) else parsed
                        feedName = "Yahoo Finance"
                    }
                }
            } catch (_: Exception) {
            }
        }

        QuantEngine.cleanAndValidateCandles(
            rawCandles = rawCandles,
            symbol = asset.symbol,
            timeframe = timeframe,
            sourceFeed = feedName,
            marketType = asset.marketType,
            maxStalenessSec = settings.maxStalenessSeconds
        )
    }

    suspend fun fetchFourHourSupportResistance(
        asset: AssetSpec,
        settings: UserSettings
    ): FourHourSupportResistance = withContext(Dispatchers.IO) {
        val (candles4h, _) = fetchCandles(asset, Timeframe.H4, settings)
        IctSmcEngine.computeFourHourSupportResistance(candles4h)
    }

    suspend fun fetchAll8TimeframeTrends(
        asset: AssetSpec,
        settings: UserSettings
    ): Map<String, String> = coroutineScope {
        val out = linkedMapOf<String, String>()
        val jobs = Timeframe.entries.map { tf ->
            async(Dispatchers.IO) {
                val (candles, _) = fetchCandles(asset, tf, settings)
                if (candles.size >= 40) {
                    val (_, snap) = QuantEngine.computeIndicators(candles, tf.code, "NEUTRAL", settings)
                    val lastStruct = snap.structureEvents.lastOrNull { it.type in listOf("BOS", "MSS", "CHoCH") }
                    val bias = when {
                        lastStruct != null && snap.ema20 > snap.ema50 && lastStruct.direction == "BULLISH" -> "BULLISH"
                        lastStruct != null && snap.ema20 < snap.ema50 && lastStruct.direction == "BEARISH" -> "BEARISH"
                        snap.ema20 > snap.ema50 -> "BULLISH"
                        else -> "BEARISH"
                    }
                    tf.code to bias
                } else {
                    tf.code to "NEUTRAL"
                }
            }
        }
        jobs.awaitAll().forEach { (k, v) -> out[k] = v }
        out
    }

    suspend fun buildQuote(
        asset: AssetSpec,
        timeframe: Timeframe,
        settings: UserSettings
    ): MarketQuote = withContext(Dispatchers.IO) {
        val (candles, quality) = fetchCandles(asset, timeframe, settings)
        if (candles.size < 20) {
            return@withContext MarketQuote(
                asset = asset,
                lastPrice = candles.lastOrNull()?.close,
                changePct24h = null,
                atr14 = null,
                rsi14 = null,
                adx14 = null,
                regime = "UNKNOWN",
                latestSignal = SignalAction.HOLD,
                calibratedConfidence = 0.50,
                dataQuality = quality,
                candles = candles,
                indicatorSeries = null,
                indicatorSnapshot = null
            )
        }

        val (series, snap) = QuantEngine.computeIndicators(candles, timeframe.code, "NEUTRAL", settings)
        val regime = QuantEngine.detectRegime(candles, series)
        val last = candles.last().close
        val lookbackIdx = (candles.size - 25).coerceAtLeast(0)
        val prev = candles[lookbackIdx].close
        val changePct = ((last - prev) / prev.coerceAtLeast(1e-9)) * 100.0

        val quickAction = when {
            !quality.isFresh || regime == "HIGH_VOLATILITY" || snap.noTradingZone.isActive -> SignalAction.HOLD
            snap.ema20 > snap.ema50 && snap.rsi14 in 52.0..68.0 && snap.macdHist > 0 -> SignalAction.BUY
            snap.ema20 < snap.ema50 && snap.rsi14 in 32.0..48.0 && snap.macdHist < 0 -> SignalAction.SELL
            else -> SignalAction.HOLD
        }

        val quickConf = when (quickAction) {
            SignalAction.BUY -> (0.55 + ((snap.rsi14 - 50.0) / 100.0)).coerceIn(0.55, 0.74)
            SignalAction.SELL -> (0.55 + ((50.0 - snap.rsi14) / 100.0)).coerceIn(0.55, 0.74)
            SignalAction.HOLD -> 0.50
        }

        MarketQuote(
            asset = asset,
            lastPrice = last,
            changePct24h = changePct,
            atr14 = snap.atr14,
            rsi14 = snap.rsi14,
            adx14 = snap.adx14,
            regime = regime,
            latestSignal = quickAction,
            calibratedConfidence = quickConf,
            dataQuality = quality,
            candles = candles,
            indicatorSeries = series,
            indicatorSnapshot = snap
        )
    }

    suspend fun refreshUniverse(
        timeframe: Timeframe,
        settings: UserSettings
    ): List<MarketQuote> = coroutineScope {
        DEFAULT_ASSET_UNIVERSE.map { asset ->
            async(Dispatchers.IO) { buildQuote(asset, timeframe, settings) }
        }.awaitAll()
    }

    suspend fun fetchEconomicCalendar(): List<EconomicCalendarEvent> = withContext(Dispatchers.IO) {
        try {
            val resp = NetworkClients.economicCalendarApi.getWeeklyCalendar()
            if (!resp.isSuccessful) return@withContext emptyList()
            val body = resp.body()?.string().orEmpty()
            if (body.isBlank()) return@withContext emptyList()

            val arr = JSONArray(body)
            val list = mutableListOf<EconomicCalendarEvent>()
            val nowMs = System.currentTimeMillis()
            val utcFmt = SimpleDateFormat("MMM dd HH:mm 'UTC'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }

            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val title = obj.optString("title").trim()
                val country = obj.optString("country").trim()
                val dateStr = obj.optString("date").trim()
                val impact = obj.optString("impact", "Low").uppercase(Locale.US)
                val forecast = obj.optString("forecast").trim().ifEmpty { "—" }
                val previous = obj.optString("previous").trim().ifEmpty { "—" }
                val actualRaw = obj.optString("actual").trim()
                val actual = if (actualRaw.isNotEmpty() && !actualRaw.equals("null", true)) actualRaw else null

                if (title.isEmpty() || dateStr.isEmpty()) continue
                val epochMs = parseIsoDateMillis(dateStr) ?: continue
                val isReleased = actual != null || epochMs < nowMs - 60_000L

                val affected = when (country.uppercase(Locale.US)) {
                    "USD" -> listOf("EUR/USD", "GBP/USD", "USD/JPY", "Gold", "S&P 500", "NASDAQ 100", "BTC")
                    "EUR" -> listOf("EUR/USD", "European Indices")
                    "GBP" -> listOf("GBP/USD")
                    "JPY" -> listOf("USD/JPY")
                    else -> listOf("Forex", "Global Indices")
                }

                // Detect positive surprise catalyst when actual is released and beats forecast on growth/employment or cools inflation
                val goodCatalyst = detectPositiveMacroCatalyst(title, actual, forecast, impact)

                list.add(
                    EconomicCalendarEvent(
                        id = "${country}_${title}_${epochMs}".hashCode().toString(),
                        title = title,
                        countryOrCurrency = country.ifEmpty { "GLOBAL" },
                        scheduledTimeUtc = utcFmt.format(Date(epochMs)),
                        scheduledTimeWarsaw = IctSmcEngine.formatWarsawDateTime(epochMs),
                        scheduledEpochMillis = epochMs,
                        importance = when (impact) {
                            "HIGH" -> "HIGH"
                            "MEDIUM" -> "MEDIUM"
                            else -> "LOW"
                        },
                        previous = previous,
                        forecast = forecast,
                        actual = actual,
                        isReleased = isReleased,
                        isGoodNewsCatalyst = goodCatalyst,
                        affectedMarkets = affected
                    )
                )
            }
            list.sortedBy { it.scheduledEpochMillis }
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun fetchMarketNews(asset: AssetSpec, settings: UserSettings): List<NewsItem> = withContext(Dispatchers.IO) {
        val combined = mutableListOf<NewsItem>()

        if (settings.preferPythonBackend) {
            try {
                val api = NetworkClients.createBackendApi(settings.backendUrl)
                val resp = api?.getNews(asset.symbol, 12)
                if (resp != null && resp.isSuccessful && !resp.body().isNullOrEmpty()) {
                    resp.body()!!.forEach {
                        combined.add(
                            NewsItem(
                                title = it.title,
                                link = it.link,
                                published = it.published,
                                source = it.source,
                                impactLevel = it.impactLevel,
                                sentimentHint = it.sentimentHint,
                                relevantMarket = asset.marketType.label,
                                affectedAssets = listOf(asset.displayName),
                                relevanceScore = 0.85,
                                isConfirmed = true
                            )
                        )
                    }
                }
            } catch (_: Exception) {
            }
        }

        // Fetch asset-specific + multi-market macro RSS headlines (Forex, Crypto, Stocks, Gold, Oil, Indices)
        val querySymbols = listOf(asset.yahooTicker, "^GSPC,GC=F,CL=F,EURUSD=X,BTC-USD")
        querySymbols.distinct().forEach { sym ->
            try {
                val resp = NetworkClients.yahooNewsRssApi.getHeadlineFeed(sym)
                if (resp.isSuccessful) {
                    val xml = resp.body()?.string().orEmpty()
                    if (xml.isNotEmpty()) {
                        combined.addAll(parseRssNews(xml, asset))
                    }
                }
            } catch (_: Exception) {
            }
        }

        combined.distinctBy { it.title }.sortedByDescending { it.publishedEpochMillis }.take(30)
    }

    fun assessNewsRisk(
        asset: AssetSpec,
        news: List<NewsItem>,
        calendar: List<EconomicCalendarEvent>,
        settings: UserSettings
    ): NewsRiskAssessment {
        val nowMs = System.currentTimeMillis()
        val preWindowMs = settings.preNewsRestrictionMinutes * 60_000L
        val postWindowMs = settings.postNewsRestrictionMinutes * 60_000L

        val relevantCurrencies = when (asset.marketType) {
            MarketType.FOREX -> listOf("USD", "EUR", "GBP", "JPY")
            MarketType.METALS -> listOf("USD")
            MarketType.INDICES, MarketType.STOCKS -> listOf("USD")
            MarketType.CRYPTO -> listOf("USD")
        }

        val activeWindowEvents = calendar.filter { ev ->
            ev.importance == "HIGH" &&
                (ev.countryOrCurrency in relevantCurrencies || ev.countryOrCurrency == "GLOBAL") &&
                ((ev.scheduledEpochMillis in nowMs..(nowMs + preWindowMs)) ||
                    (ev.scheduledEpochMillis in (nowMs - postWindowMs)..nowMs))
        }

        val recentBreakingHighNews = news.filter { item ->
            item.impactLevel == "HIGH" && abs(nowMs - item.publishedEpochMillis) <= postWindowMs * 3L
        }

        val emergencyGoodNews = news.firstOrNull { it.isGoodNewsEmergency }
        val emergencyCalendar = calendar.firstOrNull {
            it.isGoodNewsCatalyst && abs(nowMs - it.scheduledEpochMillis) <= 4 * 3600_000L
        }

        val restricted = activeWindowEvents.isNotEmpty()
        val reason = when {
            activeWindowEvents.isNotEmpty() -> {
                val ev = activeWindowEvents.first()
                "High-impact ${ev.countryOrCurrency} event (${ev.title}) within ${settings.preNewsRestrictionMinutes}m pre / ${settings.postNewsRestrictionMinutes}m post risk window"
            }
            recentBreakingHighNews.isNotEmpty() -> {
                "Recent high-impact macro news (${recentBreakingHighNews.first().title.take(48)}...) — monitor volatility"
            }
            else -> "No imminent high-impact macro event within configured ${settings.preNewsRestrictionMinutes}m/${settings.postNewsRestrictionMinutes}m filter."
        }

        return NewsRiskAssessment(
            isRestricted = restricted,
            reason = reason,
            upcomingHighImpactEvents = calendar.filter { it.importance == "HIGH" && it.scheduledEpochMillis >= nowMs }.take(5),
            emergencyGoodNewsItem = emergencyGoodNews,
            emergencyCalendarCatalyst = emergencyCalendar
        )
    }

    suspend fun generateAndRecordSignal(
        asset: AssetSpec,
        timeframe: Timeframe,
        settings: UserSettings,
        atrMultiplier: Double = 1.5,
        cachedNews: List<NewsItem> = emptyList(),
        cachedCalendar: List<EconomicCalendarEvent> = emptyList()
    ): Pair<TradingSignal, MarketQuote> = withContext(Dispatchers.IO) {
        val quote = buildQuote(asset, timeframe, settings)
        val mtfTrends = fetchAll8TimeframeTrends(asset, settings)
        val dominantHtfBias = mtfTrends[Timeframe.D1.code] ?: mtfTrends[Timeframe.H4.code] ?: "NEUTRAL"

        // Always perform 15-minute FVG setup analysis
        val (candles15m, _) = if (timeframe == Timeframe.M15) quote.candles to quote.dataQuality else fetchCandles(asset, Timeframe.M15, settings)
        val fvg15mSetup = IctSmcEngine.analyze15mFvgSetup(candles15m, dominantHtfBias, settings.minRiskRewardRatio)

        val news = cachedNews.ifEmpty { fetchMarketNews(asset, settings) }
        val calendar = cachedCalendar.ifEmpty { fetchEconomicCalendar() }
        val newsRisk = assessNewsRisk(asset, news, calendar, settings)

        // Fire emergency good-news alert if detected
        newsRisk.emergencyGoodNewsItem?.let { goodItem ->
            triggerEmergencyGoodNewsAlert(
                id = goodItem.title.hashCode().toString(),
                title = "EMERGENCY CATALYST ALERT: ${goodItem.relevantMarket}",
                message = "${goodItem.title} (${goodItem.source}). ${goodItem.emergencyReason ?: "High-impact positive news detected — watch volatility & confirm structure before acting."}",
                symbol = asset.symbol,
                settings = settings
            )
        }
        newsRisk.emergencyCalendarCatalyst?.let { goodEv ->
            triggerEmergencyGoodNewsAlert(
                id = goodEv.id,
                title = "EMERGENCY GOOD MACRO NEWS: ${goodEv.countryOrCurrency} ${goodEv.title}",
                message = "Actual ${goodEv.actual ?: "Pending"} vs Forecast ${goodEv.forecast} (${goodEv.scheduledTimeWarsaw}). Potential high-impact catalyst.",
                symbol = asset.symbol,
                settings = settings
            )
        }

        // Try Python FastAPI Quantitative Backend first if enabled
        if (settings.preferPythonBackend) {
            try {
                val api = NetworkClients.createBackendApi(settings.backendUrl)
                val resp = api?.getSignal(asset.symbol, timeframe.code, settings.minRiskRewardRatio, atrMultiplier)
                if (resp != null && resp.isSuccessful && resp.body() != null) {
                    val dto = resp.body()!!
                    val isoFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
                        timeZone = TimeZone.getTimeZone("UTC")
                    }
                    val tsMs = runCatching { isoFmt.parse(dto.signalTimestamp.take(19))?.time }.getOrNull() ?: System.currentTimeMillis()
                    val expMs = runCatching { isoFmt.parse(dto.signalExpirationTime.take(19))?.time }.getOrNull() ?: (tsMs + timeframe.seconds * 4000L)
                    val localSignal = QuantEngine.generateSignal(
                        asset = asset,
                        timeframe = timeframe,
                        candles = quote.candles,
                        quality = quote.dataQuality,
                        mtfTrends = mtfTrends,
                        settings = settings,
                        atrMultiplier = atrMultiplier,
                        fvg15mSetup = fvg15mSetup,
                        newsRisk = newsRisk
                    )
                    val backendAction = runCatching { SignalAction.valueOf(dto.action) }.getOrDefault(SignalAction.HOLD)
                    val finalAction = if (newsRisk.isRestricted || localSignal.noTradingZone.isActive) SignalAction.HOLD else backendAction
                    val sig = localSignal.copy(
                        signalId = dto.signalId,
                        action = finalAction,
                        entryReferencePrice = dto.entryReferencePrice,
                        stopLossReference = dto.stopLossReference,
                        takeProfitReference = dto.takeProfitReference,
                        riskRewardRatio = dto.riskRewardRatio,
                        signalTimestampMillis = tsMs,
                        signalExpirationMillis = expMs,
                        calibratedConfidence = dto.calibratedConfidence,
                        rawEnsembleScore = dto.rawEnsembleScore,
                        modelVotes = dto.modelVotes.map {
                            ModelVote(
                                it.modelName,
                                it.category,
                                it.rawScore,
                                it.calibratedProbability,
                                runCatching { SignalAction.valueOf(it.direction) }.getOrDefault(SignalAction.HOLD)
                            )
                        },
                        engineOrigin = "Hybrid Python AI + ICT/SMC Engine"
                    )
                    persistSignalAndNotify(sig, settings)
                    notifyPriceActionBreakoutIfTriggered(asset, timeframe, quote, settings)
                    return@withContext sig to quote
                }
            } catch (_: Exception) {
            }
        }

        val signal = QuantEngine.generateSignal(
            asset = asset,
            timeframe = timeframe,
            candles = quote.candles,
            quality = quote.dataQuality,
            mtfTrends = mtfTrends,
            settings = settings,
            atrMultiplier = atrMultiplier,
            fvg15mSetup = fvg15mSetup,
            newsRisk = newsRisk
        )
        persistSignalAndNotify(signal, settings)
        notifyPriceActionBreakoutIfTriggered(asset, timeframe, quote, settings)
        signal to quote
    }

    suspend fun runGeminiIctValidation(
        signal: TradingSignal,
        fourHourSr: FourHourSupportResistance,
        newsRisk: NewsRiskAssessment,
        triangleDescription: String?
    ): AiAnalysisState = withContext(Dispatchers.IO) {
        val prompt = buildString {
            appendLine("Asset: ${signal.assetName} (${signal.symbol}, ${signal.marketType.label}), Timeframe: ${signal.tradingTimeframe}")
            appendLine("Rule-Engine Proposed Action: ${signal.action.name}, Entry: ${signal.entryReferencePrice}, SL: ${signal.stopLossReference}, TP: ${signal.takeProfitReference}, R:R: ${signal.riskRewardRatio}")
            appendLine("Regime: ${signal.regime} | HTF Dominant Bias: ${signal.trendDirection} | MTF Matrix: ${signal.multiTimeframeAlignment}")
            appendLine("No-Trade Zone Status: ${signal.noTradingZone.classification.label} | Reasons: ${signal.noTradingZone.reasons.joinToString("; ")}")
            appendLine("Order Blocks (${signal.orderBlocks.size}): ${signal.orderBlocks.takeLast(4).joinToString { "${it.direction} ${it.blockType} [${it.low}..${it.high}] valid=${it.isValid} strength=${it.strength}" }}")
            appendLine("FVGs (${signal.fairValueGaps.size}): ${signal.fairValueGaps.takeLast(4).joinToString { "${it.direction} [${it.low}..${it.high}] status=${it.fillStatus} ifvg=${it.isInverse} bpr=${it.isBalancedPriceRange}" }}")
            appendLine("15m FVG Setup: ${signal.fvg15mSetup?.summary ?: "N/A"}")
            appendLine("Liquidity Pools: ${signal.liquidityZones.take(6).joinToString { "${it.side}@${it.price}(swept=${it.swept},breakout=${it.isConfirmedBreakout})" }}")
            appendLine("Market Structure Events: ${signal.structureEvents.takeLast(6).joinToString { "${it.label}@${it.price}" }}")
            appendLine("4H S/R: Supports=${fourHourSr.supports}, Resistances=${fourHourSr.resistances} | Triangle: ${triangleDescription ?: "None"}")
            appendLine("Sessions (Europe/Warsaw): ${signal.sessions.joinToString { "${it.name}(open=${it.isOpen}, kz=${it.inKillZone}, ${it.windowWarsaw})" }}")
            appendLine("News Risk: restricted=${newsRisk.isRestricted}, reason=${newsRisk.reason}")
        }
        IctAiAnalyst.validateIctSetup(prompt)
    }

    private suspend fun triggerEmergencyGoodNewsAlert(
        id: String,
        title: String,
        message: String,
        symbol: String,
        settings: UserSettings
    ) {
        if (!triggeredEmergencyIds.add(id)) return
        alertDao.insertAlert(
            AlertNotificationEntity(
                alertId = "emg_$id",
                title = title,
                message = message,
                severity = "EMERGENCY",
                symbol = symbol,
                createdAtMillis = System.currentTimeMillis()
            )
        )
        if (settings.notificationsEnabled) {
            postSystemNotification(title, message, highPriority = true)
        }
    }

    private suspend fun persistSignalAndNotify(signal: TradingSignal, settings: UserSettings) {
        signalDao.insertSignal(
            SignalRecordEntity(
                signalId = signal.signalId,
                symbol = signal.symbol,
                assetName = signal.assetName,
                marketType = signal.marketType.name,
                action = signal.action.name,
                timeframe = signal.tradingTimeframe,
                entryPrice = signal.entryReferencePrice,
                stopLoss = signal.stopLossReference,
                takeProfit = signal.takeProfitReference,
                riskRewardRatio = signal.riskRewardRatio,
                calibratedConfidence = signal.calibratedConfidence,
                rawEnsembleScore = signal.rawEnsembleScore,
                trendDirection = signal.trendDirection,
                regime = signal.regime,
                supportingIndicatorsSummary = signal.supportingIndicators.joinToString(" | "),
                rationale = signal.rationale,
                engineOrigin = signal.engineOrigin,
                dataStatus = signal.dataQuality.status,
                generatedAtMillis = signal.signalTimestampMillis,
                expiresAtMillis = signal.signalExpirationMillis
            )
        )

        if (signal.action != SignalAction.HOLD) {
            val title = "${signal.action.name} Signal: ${signal.assetName} (${signal.tradingTimeframe})"
            val msg = "Entry ${"%.4f".format(signal.entryReferencePrice)} | SL ${"%.4f".format(signal.stopLossReference)} | TP ${"%.4f".format(signal.takeProfitReference)} | Conf ${"%.1f".format(signal.calibratedConfidence * 100)}%"
            alertDao.insertAlert(
                AlertNotificationEntity(
                    alertId = UUID.randomUUID().toString(),
                    title = title,
                    message = msg,
                    severity = "SIGNAL",
                    symbol = signal.symbol,
                    createdAtMillis = signal.signalTimestampMillis
                )
            )
            if (settings.notificationsEnabled) postSystemNotification(title, msg, highPriority = false)
        } else if (!signal.dataQuality.isFresh || signal.regime == "HIGH_VOLATILITY" || signal.noTradingZone.newsRiskBlocked) {
            val title = "Risk / No-Trade Alert: ${signal.assetName}"
            val msg = signal.dataQuality.warnings.firstOrNull() ?: signal.rationale
            alertDao.insertAlert(
                AlertNotificationEntity(
                    alertId = UUID.randomUUID().toString(),
                    title = title,
                    message = msg,
                    severity = "WARNING",
                    symbol = signal.symbol,
                    createdAtMillis = signal.signalTimestampMillis
                )
            )
        }
    }

    private suspend fun notifyPriceActionBreakoutIfTriggered(
        asset: AssetSpec,
        timeframe: Timeframe,
        quote: MarketQuote,
        settings: UserSettings
    ) {
        val pa = quote.indicatorSnapshot?.priceActionTrendline ?: return
        val barTs = quote.candles.lastOrNull()?.timestampEpochSec ?: return
        if (pa.latestBuySignal) {
            val id = "pa_buy_${asset.symbol}_${timeframe.code}_$barTs"
            if (triggeredEmergencyIds.add(id)) {
                val title = "Buy Signal: ${asset.displayName} (${timeframe.label})"
                val msg = "Bullish structure breakout above ${pa.lastHigh?.let { "%.4f".format(it) } ?: "Swing High"} (Pivot=${pa.pivotLength})"
                alertDao.insertAlert(
                    AlertNotificationEntity(
                        alertId = id,
                        title = title,
                        message = msg,
                        severity = "SIGNAL",
                        symbol = asset.symbol,
                        createdAtMillis = System.currentTimeMillis()
                    )
                )
                if (settings.notificationsEnabled) postSystemNotification(title, msg, highPriority = false)
            }
        } else if (pa.latestSellSignal) {
            val id = "pa_sell_${asset.symbol}_${timeframe.code}_$barTs"
            if (triggeredEmergencyIds.add(id)) {
                val title = "Sell Signal: ${asset.displayName} (${timeframe.label})"
                val msg = "Bearish structure breakout below ${pa.lastLow?.let { "%.4f".format(it) } ?: "Swing Low"} (Pivot=${pa.pivotLength})"
                alertDao.insertAlert(
                    AlertNotificationEntity(
                        alertId = id,
                        title = title,
                        message = msg,
                        severity = "SIGNAL",
                        symbol = asset.symbol,
                        createdAtMillis = System.currentTimeMillis()
                    )
                )
                if (settings.notificationsEnabled) postSystemNotification(title, msg, highPriority = false)
            }
        }
    }

    private fun postSystemNotification(title: String, message: String, highPriority: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channelId = if (highPriority) "quantpulse_emergency_news" else "quantpulse_signals"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                if (highPriority) "Emergency Good News & Macro Alerts" else "QuantPulse Signals",
                if (highPriority) NotificationManager.IMPORTANCE_HIGH else NotificationManager.IMPORTANCE_DEFAULT
            )
            manager.createNotificationChannel(channel)
        }
        val notif = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(if (highPriority) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()
        manager.notify((System.currentTimeMillis() % 10000).toInt(), notif)
    }

    suspend fun evaluateModelAndBacktest(
        asset: AssetSpec,
        timeframe: Timeframe,
        settings: UserSettings
    ): Pair<WalkForwardMetrics?, BacktestReport?> = withContext(Dispatchers.IO) {
        val (candles, _) = fetchCandles(asset, timeframe, settings)
        if (candles.size < 80) return@withContext null to null
        val (series, _) = QuantEngine.computeIndicators(candles, timeframe.code, "NEUTRAL", settings)
        val wf = QuantEngine.evaluateWalkForward(candles, series, asset.symbol, timeframe.code)
        val bt = QuantEngine.runOutOfSampleBacktest(
            candles = candles,
            series = series,
            symbol = asset.symbol,
            timeframe = timeframe.code,
            initialCapital = settings.accountBalance,
            riskPerTradePct = settings.riskPerTradePct
        )
        wf to bt
    }

    suspend fun updateSignalOutcome(signalId: String, outcome: String) = withContext(Dispatchers.IO) {
        signalDao.updateOutcome(signalId, outcome)
    }

    suspend fun clearSignalHistory() = withContext(Dispatchers.IO) { signalDao.clearAll() }
    suspend fun markAlertRead(alertId: String) = withContext(Dispatchers.IO) { alertDao.markRead(alertId) }
    suspend fun markAllAlertsRead() = withContext(Dispatchers.IO) { alertDao.markAllRead() }
    suspend fun clearAlerts() = withContext(Dispatchers.IO) { alertDao.clearAlerts() }

    private fun parseRssNews(xml: String, asset: AssetSpec): List<NewsItem> {
        val items = mutableListOf<NewsItem>()
        val highImpactKeys = listOf("fomc", "fed", "rate", "cpi", "inflation", "nfp", "payroll", "ecb", "boe", "boj", "gdp", "earnings", "sec", "etf", "tariff", "unemployment", "ppi", "gold", "oil")
        val bullKeys = listOf("rally", "surge", "jump", "gain", "breakout", "inflow", "beat", "bull", "approve", "cut rates", "cooling inflation", "record high", "upgrade", "stronger")
        val bearKeys = listOf("drop", "fall", "plunge", "selloff", "crash", "outflow", "miss", "bear", "slump", "recession", "hike", "downgrade")

        val parser = org.xmlpull.v1.XmlPullParserFactory.newInstance().newPullParser()
        parser.setInput(java.io.StringReader(xml))
        var eventType = parser.eventType
        var inItem = false
        var title = ""
        var link = ""
        var pubDate = ""
        var currentTag = ""

        val rfcFmt = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss Z", Locale.US)

        while (eventType != org.xmlpull.v1.XmlPullParser.END_DOCUMENT && items.size < 16) {
            when (eventType) {
                org.xmlpull.v1.XmlPullParser.START_TAG -> {
                    currentTag = parser.name
                    if (currentTag.equals("item", ignoreCase = true)) {
                        inItem = true
                        title = ""
                        link = ""
                        pubDate = ""
                    }
                }
                org.xmlpull.v1.XmlPullParser.TEXT -> {
                    if (inItem) {
                        when (currentTag) {
                            "title" -> title += parser.text
                            "link" -> link += parser.text
                            "pubDate" -> pubDate += parser.text
                        }
                    }
                }
                org.xmlpull.v1.XmlPullParser.END_TAG -> {
                    if (parser.name.equals("item", ignoreCase = true) && inItem) {
                        val cleanTitle = title.trim()
                        if (cleanTitle.isNotEmpty()) {
                            val lower = cleanTitle.lowercase(Locale.US)
                            val isHigh = highImpactKeys.any { lower.contains(it) }
                            val impact = if (isHigh) "HIGH" else "MEDIUM"
                            val sentiment = when {
                                bullKeys.any { lower.contains(it) } -> "BULLISH"
                                bearKeys.any { lower.contains(it) } -> "BEARISH"
                                else -> "NEUTRAL"
                            }
                            val pubMs = runCatching { rfcFmt.parse(pubDate.trim())?.time }.getOrNull() ?: System.currentTimeMillis()
                            val market = when {
                                lower.contains("btc") || lower.contains("crypto") || lower.contains("eth") || lower.contains("bitcoin") -> "Crypto"
                                lower.contains("gold") || lower.contains("silver") || lower.contains("metal") -> "Gold & Metals"
                                lower.contains("oil") || lower.contains("crude") || lower.contains("opec") -> "Oil & Commodities"
                                lower.contains("fed") || lower.contains("ecb") || lower.contains("cpi") || lower.contains("nfp") || lower.contains("forex") || lower.contains("dollar") || lower.contains("eur") -> "Forex & Macro"
                                lower.contains("s&p") || lower.contains("nasdaq") || lower.contains("dow") -> "Indices"
                                else -> asset.marketType.label
                            }
                            val affected = buildList {
                                if (lower.contains("bitcoin") || lower.contains("btc")) add("BTC/USDT")
                                if (lower.contains("gold") || lower.contains("xau")) add("Gold (XAU)")
                                if (lower.contains("oil")) add("Crude Oil")
                                if (lower.contains("fed") || lower.contains("cpi") || lower.contains("nfp") || lower.contains("dollar")) {
                                    add("EUR/USD"); add("USD/JPY"); add("S&P 500")
                                }
                                if (lower.contains("ecb") || lower.contains("euro")) add("EUR/USD")
                                if (lower.contains("apple") || lower.contains("aapl")) add("AAPL")
                                if (lower.contains("nvidia") || lower.contains("nvda")) add("NVDA")
                                if (isEmpty()) add(asset.displayName)
                            }
                            val isEmergencyGood = isHigh && sentiment == "BULLISH" &&
                                (System.currentTimeMillis() - pubMs) <= 24 * 3600_000L
                            items.add(
                                NewsItem(
                                    title = cleanTitle,
                                    link = link.trim(),
                                    published = pubDate.trim(),
                                    source = "Yahoo Finance RSS",
                                    impactLevel = impact,
                                    sentimentHint = sentiment,
                                    publishedEpochMillis = pubMs,
                                    relevantMarket = market,
                                    affectedAssets = affected.distinct(),
                                    relevanceScore = if (isHigh) 0.92 else 0.65,
                                    isConfirmed = true,
                                    isGoodNewsEmergency = isEmergencyGood,
                                    emergencyReason = if (isEmergencyGood) "High-impact bullish catalyst headline detected" else null
                                )
                            )
                        }
                        inItem = false
                    }
                    currentTag = ""
                }
            }
            eventType = parser.next()
        }
        return items
    }

    private fun detectPositiveMacroCatalyst(
        title: String,
        actual: String?,
        forecast: String,
        impact: String
    ): Boolean {
        if (!impact.equals("HIGH", ignoreCase = true) || actual.isNullOrBlank() || forecast == "—") return false
        val actNum = actual.replace(Regex("[^0-9.\\-]"), "").toDoubleOrNull() ?: return false
        val fcNum = forecast.replace(Regex("[^0-9.\\-]"), "").toDoubleOrNull() ?: return false
        val lower = title.lowercase(Locale.US)
        return when {
            lower.contains("cpi") || lower.contains("ppi") || lower.contains("unemployment") || lower.contains("claims") -> actNum < fcNum
            lower.contains("nfp") || lower.contains("payroll") || lower.contains("gdp") || lower.contains("retail") || lower.contains("pmi") -> actNum > fcNum
            else -> false
        }
    }

    private fun parseIsoDateMillis(raw: String): Long? {
        val formats = listOf(
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ssZ",
            "yyyy-MM-dd'T'HH:mm:ss'Z'"
        )
        for (pattern in formats) {
            val res = runCatching {
                SimpleDateFormat(pattern, Locale.US).parse(raw)?.time
            }.getOrNull()
            if (res != null) return res
        }
        return null
    }

    private fun parseBinanceKlines(jsonText: String): List<Candle> {
        val arr = JSONArray(jsonText)
        val list = ArrayList<Candle>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.getJSONArray(i)
            list.add(
                Candle(
                    timestampEpochSec = item.getLong(0) / 1000L,
                    open = item.getString(1).toDouble(),
                    high = item.getString(2).toDouble(),
                    low = item.getString(3).toDouble(),
                    close = item.getString(4).toDouble(),
                    volume = item.getString(5).toDouble()
                )
            )
        }
        return list
    }

    private fun parseYahooChart(jsonText: String): List<Candle> {
        val root = JSONObject(jsonText)
        val result = root.getJSONObject("chart").getJSONArray("result").getJSONObject(0)
        val timestamps = result.optJSONArray("timestamp") ?: return emptyList()
        val quote = result.getJSONObject("indicators").getJSONArray("quote").getJSONObject(0)
        val opens = quote.getJSONArray("open")
        val highs = quote.getJSONArray("high")
        val lows = quote.getJSONArray("low")
        val closes = quote.getJSONArray("close")
        val volumes = quote.optJSONArray("volume")
        val list = ArrayList<Candle>(timestamps.length())
        for (i in 0 until timestamps.length()) {
            if (opens.isNull(i) || highs.isNull(i) || lows.isNull(i) || closes.isNull(i)) continue
            list.add(
                Candle(
                    timestampEpochSec = timestamps.getLong(i),
                    open = opens.getDouble(i),
                    high = highs.getDouble(i),
                    low = lows.getDouble(i),
                    close = closes.getDouble(i),
                    volume = if (volumes != null && !volumes.isNull(i)) volumes.getDouble(i) else 0.0
                )
            )
        }
        return list
    }

    private fun resampleTo4h(hourly: List<Candle>): List<Candle> {
        if (hourly.isEmpty()) return emptyList()
        return hourly.groupBy { it.timestampEpochSec / 14400L }
            .toSortedMap()
            .values
            .map { bucket ->
                Candle(
                    timestampEpochSec = bucket.first().timestampEpochSec,
                    open = bucket.first().open,
                    high = bucket.maxOf { it.high },
                    low = bucket.minOf { it.low },
                    close = bucket.last().close,
                    volume = bucket.sumOf { it.volume }
                )
            }
    }
}
