package com.example.data.firebase

import androidx.annotation.Keep
import com.example.data.local.AlertNotificationEntity
import com.example.data.local.SignalRecordEntity
import com.example.data.local.WatchlistSymbolEntity
import com.example.data.model.UserSettings
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

private val ALLOWED_SIGNAL_ACTIONS = setOf("BUY", "SELL", "HOLD")
private val ALLOWED_OUTCOMES = setOf(
    "OPEN", "HIT_TP", "HIT_SL", "INVALIDATED", "EXPIRED", "WIN", "LOSS", "BREAKEVEN"
)
private val ALLOWED_SEVERITIES = setOf("INFO", "SIGNAL", "WARNING", "EMERGENCY")

/**
 * Encodes ticker symbols (such as EURUSD=X, GC=F, ^GSPC) into Firestore-rule-safe
 * document IDs matching ^[a-zA-Z0-9_\-]+$.
 */
fun docIdForSymbol(symbol: String): String {
    val sanitized = symbol.trim()
        .uppercase()
        .replace("=", "_eq_")
        .replace("^", "_hat_")
        .replace(".", "_dot_")
        .replace("/", "_sl_")
        .replace(Regex("[^A-Za-z0-9_\\-]"), "_")
        .take(128)
    return sanitized.ifEmpty { "UNKNOWN" }
}

/**
 * Ensures signal/alert document IDs always match ^[a-zA-Z0-9_\-]+$.
 */
fun sanitizeDocId(raw: String): String {
    val cleaned = raw.trim()
        .replace(Regex("[^A-Za-z0-9_\\-]"), "_")
        .take(128)
    return cleaned.ifEmpty { "doc_${System.currentTimeMillis()}" }
}

@Keep
@IgnoreExtraProperties
data class UserProfileDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String? = null,
    val email: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UserSettingsDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val backendUrl: String = "http://10.0.2.2:8000/",
    val preferPythonBackend: Boolean = true,
    val accountBalance: Double = 10000.0,
    val riskPerTradePct: Double = 1.0,
    val maxDailyRiskPct: Double = 3.0,
    val maxDrawdownPct: Double = 10.0,
    val minRiskRewardRatio: Double = 1.5,
    val minIndicatorAgreement: Long = 3L,
    val maxStalenessSeconds: Long = 900L,
    val requireMtfConfirmation: Boolean = true,
    val notificationsEnabled: Boolean = true,
    val preNewsRestrictionMinutes: Long = 30L,
    val postNewsRestrictionMinutes: Long = 20L,
    val asianStartUtcHour: Long = 0L,
    val asianEndUtcHour: Long = 9L,
    val londonStartUtcHour: Long = 7L,
    val londonEndUtcHour: Long = 16L,
    val nyStartUtcHour: Long = 13L,
    val nyEndUtcHour: Long = 22L,
    val pivotLength: Long = 5L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toUserSettings(): UserSettings = UserSettings(
        backendUrl = backendUrl.ifBlank { "http://10.0.2.2:8000/" },
        preferPythonBackend = preferPythonBackend,
        accountBalance = accountBalance.coerceIn(0.0, 1_000_000_000.0),
        riskPerTradePct = riskPerTradePct.coerceIn(0.0, 100.0),
        maxDailyRiskPct = maxDailyRiskPct.coerceIn(0.0, 100.0),
        maxDrawdownPct = maxDrawdownPct.coerceIn(0.0, 100.0),
        minRiskRewardRatio = minRiskRewardRatio.coerceIn(0.5, 20.0),
        minIndicatorAgreement = minIndicatorAgreement.toInt().coerceIn(1, 20),
        maxStalenessSeconds = maxStalenessSeconds.coerceIn(10L, 604_800L),
        requireMtfConfirmation = requireMtfConfirmation,
        notificationsEnabled = notificationsEnabled,
        preNewsRestrictionMinutes = preNewsRestrictionMinutes.toInt().coerceIn(0, 240),
        postNewsRestrictionMinutes = postNewsRestrictionMinutes.toInt().coerceIn(0, 240),
        asianStartUtcHour = asianStartUtcHour.toInt().coerceIn(0, 23),
        asianEndUtcHour = asianEndUtcHour.toInt().coerceIn(0, 23),
        londonStartUtcHour = londonStartUtcHour.toInt().coerceIn(0, 23),
        londonEndUtcHour = londonEndUtcHour.toInt().coerceIn(0, 23),
        nyStartUtcHour = nyStartUtcHour.toInt().coerceIn(0, 23),
        nyEndUtcHour = nyEndUtcHour.toInt().coerceIn(0, 23),
        pivotLength = pivotLength.toInt().coerceIn(2, 50)
    )
}

fun UserSettings.toFirestoreCreateMap(userId: String): Map<String, Any> = mapOf(
    "userId" to userId,
    "backendUrl" to backendUrl.take(500),
    "preferPythonBackend" to preferPythonBackend,
    "accountBalance" to accountBalance.coerceIn(0.0, 1_000_000_000.0),
    "riskPerTradePct" to riskPerTradePct.coerceIn(0.0, 100.0),
    "maxDailyRiskPct" to maxDailyRiskPct.coerceIn(0.0, 100.0),
    "maxDrawdownPct" to maxDrawdownPct.coerceIn(0.0, 100.0),
    "minRiskRewardRatio" to minRiskRewardRatio.coerceIn(0.5, 20.0),
    "minIndicatorAgreement" to minIndicatorAgreement.coerceIn(1, 20).toLong(),
    "maxStalenessSeconds" to maxStalenessSeconds.coerceIn(10L, 604_800L),
    "requireMtfConfirmation" to requireMtfConfirmation,
    "notificationsEnabled" to notificationsEnabled,
    "preNewsRestrictionMinutes" to preNewsRestrictionMinutes.coerceIn(0, 240).toLong(),
    "postNewsRestrictionMinutes" to postNewsRestrictionMinutes.coerceIn(0, 240).toLong(),
    "asianStartUtcHour" to asianStartUtcHour.coerceIn(0, 23).toLong(),
    "asianEndUtcHour" to asianEndUtcHour.coerceIn(0, 23).toLong(),
    "londonStartUtcHour" to londonStartUtcHour.coerceIn(0, 23).toLong(),
    "londonEndUtcHour" to londonEndUtcHour.coerceIn(0, 23).toLong(),
    "nyStartUtcHour" to nyStartUtcHour.coerceIn(0, 23).toLong(),
    "nyEndUtcHour" to nyEndUtcHour.coerceIn(0, 23).toLong(),
    "pivotLength" to pivotLength.coerceIn(2, 50).toLong(),
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
)

fun UserSettings.toFirestoreUpdateMap(): Map<String, Any> = mapOf(
    "backendUrl" to backendUrl.take(500),
    "preferPythonBackend" to preferPythonBackend,
    "accountBalance" to accountBalance.coerceIn(0.0, 1_000_000_000.0),
    "riskPerTradePct" to riskPerTradePct.coerceIn(0.0, 100.0),
    "maxDailyRiskPct" to maxDailyRiskPct.coerceIn(0.0, 100.0),
    "maxDrawdownPct" to maxDrawdownPct.coerceIn(0.0, 100.0),
    "minRiskRewardRatio" to minRiskRewardRatio.coerceIn(0.5, 20.0),
    "minIndicatorAgreement" to minIndicatorAgreement.coerceIn(1, 20).toLong(),
    "maxStalenessSeconds" to maxStalenessSeconds.coerceIn(10L, 604_800L),
    "requireMtfConfirmation" to requireMtfConfirmation,
    "notificationsEnabled" to notificationsEnabled,
    "preNewsRestrictionMinutes" to preNewsRestrictionMinutes.coerceIn(0, 240).toLong(),
    "postNewsRestrictionMinutes" to postNewsRestrictionMinutes.coerceIn(0, 240).toLong(),
    "asianStartUtcHour" to asianStartUtcHour.coerceIn(0, 23).toLong(),
    "asianEndUtcHour" to asianEndUtcHour.coerceIn(0, 23).toLong(),
    "londonStartUtcHour" to londonStartUtcHour.coerceIn(0, 23).toLong(),
    "londonEndUtcHour" to londonEndUtcHour.coerceIn(0, 23).toLong(),
    "nyStartUtcHour" to nyStartUtcHour.coerceIn(0, 23).toLong(),
    "nyEndUtcHour" to nyEndUtcHour.coerceIn(0, 23).toLong(),
    "pivotLength" to pivotLength.coerceIn(2, 50).toLong(),
    "updatedAt" to FieldValue.serverTimestamp()
)

@Keep
@IgnoreExtraProperties
data class WatchlistItemDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val symbol: String = "",
    val addedAtMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toEntity(): WatchlistSymbolEntity = WatchlistSymbolEntity(
        symbol = symbol,
        addedAtMillis = addedAtMillis
    )
}

@Keep
@IgnoreExtraProperties
data class SignalRecordDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val symbol: String = "",
    val assetName: String = "",
    val marketType: String = "",
    val action: String = "HOLD",
    val timeframe: String = "",
    val entryPrice: Double = 0.0,
    val stopLoss: Double = 0.0,
    val takeProfit: Double = 0.0,
    val riskRewardRatio: Double = 0.0,
    val calibratedConfidence: Double = 0.0,
    val rawEnsembleScore: Double = 0.0,
    val trendDirection: String = "",
    val regime: String = "",
    val supportingIndicatorsSummary: String = "",
    val rationale: String = "",
    val engineOrigin: String = "",
    val dataStatus: String = "",
    val generatedAtMillis: Long = 0L,
    val expiresAtMillis: Long = 0L,
    val outcomeStatus: String = "OPEN",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toEntity(): SignalRecordEntity = SignalRecordEntity(
        signalId = id,
        symbol = symbol,
        assetName = assetName,
        marketType = marketType,
        action = action,
        timeframe = timeframe,
        entryPrice = entryPrice,
        stopLoss = stopLoss,
        takeProfit = takeProfit,
        riskRewardRatio = riskRewardRatio,
        calibratedConfidence = calibratedConfidence,
        rawEnsembleScore = rawEnsembleScore,
        trendDirection = trendDirection,
        regime = regime,
        supportingIndicatorsSummary = supportingIndicatorsSummary,
        rationale = rationale,
        engineOrigin = engineOrigin,
        dataStatus = dataStatus,
        generatedAtMillis = generatedAtMillis,
        expiresAtMillis = expiresAtMillis,
        outcomeStatus = outcomeStatus
    )
}

fun SignalRecordEntity.toFirestoreCreateMap(userId: String): Map<String, Any> {
    val safeAction = action.uppercase().takeIf { it in ALLOWED_SIGNAL_ACTIONS } ?: "HOLD"
    val safeOutcome = outcomeStatus.uppercase().takeIf { it in ALLOWED_OUTCOMES } ?: "OPEN"
    return mapOf(
        "userId" to userId,
        "symbol" to symbol.trim().take(32).ifEmpty { "UNKNOWN" },
        "assetName" to assetName.take(120),
        "marketType" to marketType.take(40),
        "action" to safeAction,
        "timeframe" to timeframe.trim().take(16).ifEmpty { "1h" },
        "entryPrice" to entryPrice.coerceAtLeast(0.0).let { if (it.isFinite()) it else 0.0 },
        "stopLoss" to stopLoss.coerceAtLeast(0.0).let { if (it.isFinite()) it else 0.0 },
        "takeProfit" to takeProfit.coerceAtLeast(0.0).let { if (it.isFinite()) it else 0.0 },
        "riskRewardRatio" to riskRewardRatio.coerceIn(0.0, 100.0).let { if (it.isFinite()) it else 0.0 },
        "calibratedConfidence" to calibratedConfidence.coerceIn(0.0, 1.0).let { if (it.isFinite()) it else 0.0 },
        "rawEnsembleScore" to rawEnsembleScore.coerceIn(-100.0, 100.0).let { if (it.isFinite()) it else 0.0 },
        "trendDirection" to trendDirection.take(40),
        "regime" to regime.take(60),
        "supportingIndicatorsSummary" to supportingIndicatorsSummary.take(2000),
        "rationale" to rationale.take(4000),
        "engineOrigin" to engineOrigin.take(80),
        "dataStatus" to dataStatus.take(80),
        "generatedAtMillis" to generatedAtMillis.coerceAtLeast(0L),
        "expiresAtMillis" to expiresAtMillis.coerceAtLeast(0L),
        "outcomeStatus" to safeOutcome,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class AlertNotificationDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val message: String = "",
    val severity: String = "INFO",
    val symbol: String = "",
    val createdAtMillis: Long = 0L,
    val read: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toEntity(): AlertNotificationEntity = AlertNotificationEntity(
        alertId = id,
        title = title,
        message = message,
        severity = severity,
        symbol = symbol,
        createdAtMillis = createdAtMillis,
        isRead = read
    )
}

fun AlertNotificationEntity.toFirestoreCreateMap(userId: String): Map<String, Any> {
    val safeSeverity = severity.uppercase().takeIf { it in ALLOWED_SEVERITIES } ?: "INFO"
    return mapOf(
        "userId" to userId,
        "title" to title.trim().take(200).ifEmpty { "Alert" },
        "message" to message.take(2000),
        "severity" to safeSeverity,
        "symbol" to symbol.take(32),
        "createdAtMillis" to createdAtMillis.coerceAtLeast(0L),
        "read" to isRead,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}
