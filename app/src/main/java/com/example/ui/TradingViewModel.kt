package com.example.ui

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.AiAnalysisState
import com.example.data.firebase.FirestoreSyncRepository
import com.example.data.local.AlertNotificationEntity
import com.example.data.local.SignalRecordEntity
import com.example.data.model.AssetSpec
import com.example.data.model.BacktestReport
import com.example.data.model.ChartOverlayConfig
import com.example.data.model.ChartSizePreset
import com.example.data.model.DEFAULT_ASSET_UNIVERSE
import com.example.data.model.EconomicCalendarEvent
import com.example.data.model.FourHourSupportResistance
import com.example.data.model.Fvg15mSetupAnalysis
import com.example.data.model.MarketQuote
import com.example.data.model.MarketType
import com.example.data.model.NewsItem
import com.example.data.model.NewsRiskAssessment
import com.example.data.model.RiskCalculationResult
import com.example.data.model.SignalAction
import com.example.data.model.Timeframe
import com.example.data.model.TradingSessionInfo
import com.example.data.model.TradingSignal
import com.example.data.model.UserSettings
import com.example.data.model.WalkForwardMetrics
import com.example.data.repository.TradingRepository
import com.example.domain.quant.QuantEngine
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TerminalUiState(
    val selectedAsset: AssetSpec = DEFAULT_ASSET_UNIVERSE.first { it.symbol == "BTC-USD" },
    val selectedTimeframe: Timeframe = Timeframe.H1,
    val selectedMarketFilter: MarketType? = null,
    val watchlistQuotes: List<MarketQuote> = emptyList(),
    val activeQuote: MarketQuote? = null,
    val activeSignal: TradingSignal? = null,
    val walkForwardMetrics: WalkForwardMetrics? = null,
    val backtestReport: BacktestReport? = null,
    val riskResult: RiskCalculationResult? = null,
    val marketNews: List<NewsItem> = emptyList(),
    val economicCalendar: List<EconomicCalendarEvent> = emptyList(),
    val newsRisk: NewsRiskAssessment = NewsRiskAssessment(),
    val fourHourSr: FourHourSupportResistance = FourHourSupportResistance(),
    val fvg15mSetup: Fvg15mSetupAnalysis? = null,
    val mtfAll8Trends: Map<String, String> = emptyMap(),
    val sessions: List<TradingSessionInfo> = QuantEngine.computeTradingSessions(emptyList()),
    val chartSizePreset: ChartSizePreset = ChartSizePreset.STANDARD,
    val chartOverlayConfig: ChartOverlayConfig = ChartOverlayConfig(),
    val aiAnalysisState: AiAnalysisState = AiAnalysisState.Idle,
    val emergencyBannerDismissed: Boolean = false,
    val isBackendReachable: Boolean = false,
    val isRefreshingMarket: Boolean = false,
    val isGeneratingSignal: Boolean = false,
    val isEvaluatingModel: Boolean = false,
    val isLoadingNews: Boolean = false,
    val isCloudSyncActive: Boolean = false,
    val statusBanner: String? = null
)

class TradingViewModel(
    application: Application,
    private val currentUserId: String,
    private val firestoreSync: FirestoreSyncRepository
) : AndroidViewModel(application) {
    private val repository = TradingRepository(application)

    private val _uiState = MutableStateFlow(TerminalUiState())
    val uiState: StateFlow<TerminalUiState> = _uiState.asStateFlow()

    val settings: StateFlow<UserSettings> = repository.settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    val signalHistory: StateFlow<List<SignalRecordEntity>> = repository.signalHistoryFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val watchlistSymbols: StateFlow<Set<String>> = repository.watchlistFlow
        .map { list -> list.map { it.symbol }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val alerts: StateFlow<List<AlertNotificationEntity>> = repository.alertsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        if (currentUserId.isNotBlank()) {
            startCloudSync()
        }
        viewModelScope.launch {
            repository.ensureDefaultWatchlist()
            refreshAll()
        }
    }

    private fun startCloudSync() {
        viewModelScope.launch {
            firestoreSync.upsertUserProfile()
                .onSuccess {
                    _uiState.update { it.copy(isCloudSyncActive = true) }
                }
                .onFailure { err ->
                    Log.w("TradingViewModel", "Profile sync failed: ${err.message}")
                    _uiState.update { it.copy(isCloudSyncActive = false) }
                }
        }

        // Observe synced settings from Firestore
        viewModelScope.launch {
            firestoreSync.observeSettings()
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    Log.w("TradingViewModel", "Cloud settings stream error: ${(fsError ?: error).message}")
                }
                .collect { remoteSettings ->
                    if (remoteSettings != null) {
                        repository.settingsStore.updateSettings { remoteSettings }
                    } else {
                        firestoreSync.saveSettings(settings.value)
                    }
                }
        }

        // Observe synced watchlist from Firestore
        viewModelScope.launch {
            firestoreSync.observeWatchlist()
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    Log.w("TradingViewModel", "Cloud watchlist stream error: ${(fsError ?: error).message}")
                }
                .collect { remoteList ->
                    if (remoteList.isNotEmpty()) {
                        val current = repository.watchlistFlow.first().map { it.symbol }.toSet()
                        remoteList.forEach { item ->
                            if (!current.contains(item.symbol)) {
                                repository.toggleWatchlist(item.symbol, false)
                            }
                        }
                    } else {
                        val local = repository.watchlistFlow.first()
                        local.forEach { entity ->
                            firestoreSync.setWatchlistSymbol(entity.symbol, true, entity.addedAtMillis)
                        }
                    }
                }
        }

        // Observe synced signal history errors safely
        viewModelScope.launch {
            firestoreSync.observeSignals()
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    Log.w("TradingViewModel", "Cloud signals stream error: ${(fsError ?: error).message}")
                }
                .collect { _ ->
                    _uiState.update { it.copy(isCloudSyncActive = true) }
                }
        }

        // Observe synced alerts safely
        viewModelScope.launch {
            firestoreSync.observeAlerts()
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    Log.w("TradingViewModel", "Cloud alerts stream error: ${(fsError ?: error).message}")
                }
                .collect { _ ->
                    _uiState.update { it.copy(isCloudSyncActive = true) }
                }
        }
    }

    companion object {
        fun factory(
            application: Application,
            userId: String,
            firestoreSync: FirestoreSyncRepository
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                TradingViewModel(
                    application = application,
                    currentUserId = userId,
                    firestoreSync = firestoreSync
                )
            }
        }
    }

    fun selectAsset(asset: AssetSpec) {
        _uiState.update { it.copy(selectedAsset = asset, aiAnalysisState = AiAnalysisState.Idle) }
        refreshSelectedAssetAnalysis()
    }

    fun selectTimeframe(tf: Timeframe) {
        _uiState.update { it.copy(selectedTimeframe = tf, aiAnalysisState = AiAnalysisState.Idle) }
        refreshSelectedAssetAnalysis()
    }

    fun setMarketFilter(market: MarketType?) {
        _uiState.update { it.copy(selectedMarketFilter = market) }
    }

    fun setChartSizePreset(preset: ChartSizePreset) {
        _uiState.update { it.copy(chartSizePreset = preset) }
    }

    fun updateChartOverlays(transform: (ChartOverlayConfig) -> ChartOverlayConfig) {
        _uiState.update { it.copy(chartOverlayConfig = transform(it.chartOverlayConfig)) }
    }

    fun setPivotLength(length: Int) {
        val clamped = length.coerceIn(2, 50)
        viewModelScope.launch {
            repository.settingsStore.updateSettings { it.copy(pivotLength = clamped) }
            val updatedSettings = repository.settingsStore.settingsFlow.first()
            firestoreSync.saveSettings(updatedSettings)
            val currentState = _uiState.value
            val quote = currentState.activeQuote
            if (quote != null && quote.candles.isNotEmpty()) {
                val (series, snap) = QuantEngine.computeIndicators(
                    candles = quote.candles,
                    timeframeCode = currentState.selectedTimeframe.code,
                    htfBias = currentState.activeSignal?.trendDirection ?: "NEUTRAL",
                    settings = updatedSettings
                )
                val updatedQuote = quote.copy(indicatorSeries = series, indicatorSnapshot = snap)
                _uiState.update { it.copy(activeQuote = updatedQuote) }
            }
            refreshSelectedAssetAnalysis()
        }
    }

    fun dismissEmergencyBanner() {
        _uiState.update { it.copy(emergencyBannerDismissed = true) }
    }

    fun refreshAll() {
        viewModelScope.launch {
            val currentSettings = settings.value
            val currentAsset = _uiState.value.selectedAsset
            val currentTf = _uiState.value.selectedTimeframe
            _uiState.update { it.copy(isRefreshingMarket = true, statusBanner = null) }

            val backendOnline = if (currentSettings.preferPythonBackend) {
                repository.checkBackendHealth(currentSettings.backendUrl)
            } else false

            val quotes = repository.refreshUniverse(currentTf, currentSettings)
            val activeQuote = quotes.firstOrNull { it.asset.symbol == currentAsset.symbol }
            _uiState.update {
                it.copy(
                    watchlistQuotes = quotes,
                    activeQuote = activeQuote,
                    isBackendReachable = backendOnline,
                    isRefreshingMarket = false
                )
            }
            refreshSelectedAssetAnalysis()
        }
    }

    fun refreshSelectedAssetAnalysis() {
        viewModelScope.launch {
            val currentSettings = settings.value
            val asset = _uiState.value.selectedAsset
            val tf = _uiState.value.selectedTimeframe
            _uiState.update {
                it.copy(
                    isGeneratingSignal = true,
                    isEvaluatingModel = true,
                    isLoadingNews = true,
                    emergencyBannerDismissed = false
                )
            }

            val newsDef = async { repository.fetchMarketNews(asset, currentSettings) }
            val calDef = async { repository.fetchEconomicCalendar() }
            val fourHrDef = async { repository.fetchFourHourSupportResistance(asset, currentSettings) }
            val wfDef = async { repository.evaluateModelAndBacktest(asset, tf, currentSettings) }

            val news = newsDef.await()
            val calendar = calDef.await()
            val fourHourSr = fourHrDef.await()
            val (wf, bt) = wfDef.await()

            val newsRisk = repository.assessNewsRisk(asset, news, calendar, currentSettings)
            val (signal, quote) = repository.generateAndRecordSignal(
                asset = asset,
                timeframe = tf,
                settings = currentSettings,
                cachedNews = news,
                cachedCalendar = calendar
            )

            val entry = quote.lastPrice ?: signal.entryReferencePrice
            val atr = quote.indicatorSnapshot?.atr14 ?: (entry * 0.01).coerceAtLeast(0.0001)
            val riskPreview = if (entry > 0.0) {
                QuantEngine.calculateRiskPlan(
                    accountBalance = currentSettings.accountBalance,
                    riskPerTradePct = currentSettings.riskPerTradePct,
                    maxDailyRiskPct = currentSettings.maxDailyRiskPct,
                    currentDailyRiskPct = 0.0,
                    currentDrawdownPct = 0.0,
                    maxDrawdownPct = currentSettings.maxDrawdownPct,
                    entryPrice = entry,
                    atr14 = atr,
                    atrMultiplier = 1.5,
                    rewardToRiskRatio = currentSettings.minRiskRewardRatio,
                    direction = if (signal.action == SignalAction.SELL) SignalAction.SELL else SignalAction.BUY
                )
            } else null

            _uiState.update { state ->
                val updatedList = if (state.watchlistQuotes.isEmpty()) listOf(quote)
                else state.watchlistQuotes.map { if (it.asset.symbol == quote.asset.symbol) quote else it }
                state.copy(
                    watchlistQuotes = updatedList,
                    activeQuote = quote,
                    activeSignal = signal,
                    walkForwardMetrics = wf,
                    backtestReport = bt,
                    riskResult = riskPreview,
                    marketNews = news,
                    economicCalendar = calendar,
                    newsRisk = newsRisk,
                    fourHourSr = fourHourSr,
                    fvg15mSetup = signal.fvg15mSetup,
                    mtfAll8Trends = signal.multiTimeframeAlignment,
                    sessions = signal.sessions.ifEmpty { quote.indicatorSnapshot?.sessions ?: QuantEngine.computeTradingSessions(quote.candles, settings = currentSettings) },
                    isGeneratingSignal = false,
                    isEvaluatingModel = false,
                    isLoadingNews = false
                )
            }

            // Mirror latest recorded signal and alerts to Firestore
            repository.signalHistoryFlow.first()
                .firstOrNull { it.signalId == signal.signalId }
                ?.let { rec -> firestoreSync.saveSignal(rec) }
            repository.alertsFlow.first().take(5).forEach { alert ->
                firestoreSync.saveAlert(alert)
            }

            // Trigger Firebase AI Logic validation automatically for the active signal
            runAiValidation()
        }
    }

    fun runAiValidation() {
        val state = _uiState.value
        val sig = state.activeSignal ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(aiAnalysisState = AiAnalysisState.Loading) }
            val tri = state.activeQuote?.indicatorSnapshot?.trianglePattern?.let {
                "${it.patternType} (${it.breakoutDirection}, conf=${"%.0f".format(it.confidence * 100)}%)"
            }
            val result = repository.runGeminiIctValidation(
                signal = sig,
                fourHourSr = state.fourHourSr,
                newsRisk = state.newsRisk,
                triangleDescription = tri
            )
            _uiState.update { current ->
                val updatedSig = if (result is AiAnalysisState.Success && current.activeSignal?.signalId == sig.signalId) {
                    current.activeSignal.copy(aiValidation = result.validation)
                } else current.activeSignal
                current.copy(aiAnalysisState = result, activeSignal = updatedSig)
            }
        }
    }

    fun refreshNewsAndCalendar() {
        viewModelScope.launch {
            val currentSettings = settings.value
            val asset = _uiState.value.selectedAsset
            _uiState.update { it.copy(isLoadingNews = true) }
            val news = repository.fetchMarketNews(asset, currentSettings)
            val calendar = repository.fetchEconomicCalendar()
            val newsRisk = repository.assessNewsRisk(asset, news, calendar, currentSettings)
            _uiState.update {
                it.copy(
                    marketNews = news,
                    economicCalendar = calendar,
                    newsRisk = newsRisk,
                    isLoadingNews = false
                )
            }
        }
    }

    fun calculateCustomRisk(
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
    ) {
        val result = QuantEngine.calculateRiskPlan(
            accountBalance, riskPerTradePct, maxDailyRiskPct, currentDailyRiskPct,
            currentDrawdownPct, maxDrawdownPct, entryPrice, atr14, atrMultiplier,
            rewardToRiskRatio, direction
        )
        _uiState.update { it.copy(riskResult = result) }
    }

    fun toggleWatchlist(symbol: String) {
        viewModelScope.launch {
            val isTracked = watchlistSymbols.value.contains(symbol)
            repository.toggleWatchlist(symbol, isTracked)
            firestoreSync.setWatchlistSymbol(symbol, !isTracked)
        }
    }

    fun updateSignalOutcome(signalId: String, outcome: String) {
        viewModelScope.launch {
            repository.updateSignalOutcome(signalId, outcome)
            firestoreSync.updateSignalOutcome(signalId, outcome)
        }
    }

    fun clearSignalHistory() {
        viewModelScope.launch {
            repository.clearSignalHistory()
            firestoreSync.clearSignals()
        }
    }

    fun markAlertRead(alertId: String) {
        viewModelScope.launch {
            repository.markAlertRead(alertId)
            firestoreSync.markAlertRead(alertId)
        }
    }

    fun markAllAlertsRead() {
        viewModelScope.launch {
            repository.markAllAlertsRead()
            firestoreSync.markAllAlertsRead()
        }
    }

    fun clearAlerts() {
        viewModelScope.launch {
            repository.clearAlerts()
            firestoreSync.clearAlerts()
        }
    }

    fun updateSettings(transform: (UserSettings) -> UserSettings) {
        viewModelScope.launch {
            repository.settingsStore.updateSettings(transform)
            val updated = repository.settingsStore.settingsFlow.first()
            firestoreSync.saveSettings(updated)
        }
    }

    fun testBackendConnection(url: String) {
        viewModelScope.launch {
            val ok = repository.checkBackendHealth(url)
            _uiState.update {
                it.copy(
                    isBackendReachable = ok,
                    statusBanner = if (ok) "Connected to Python FastAPI Quant Backend" else "Python backend unreachable — using direct live public feeds"
                )
            }
        }
    }
}
