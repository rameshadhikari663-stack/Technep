package com.example.ai

import android.util.Log
import com.example.data.model.AiIctValidationResult
import com.example.data.model.SignalAction
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "IctAiAnalyst"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

sealed interface AiAnalysisState {
    data object Idle : AiAnalysisState
    data object Loading : AiAnalysisState
    data class Success(val validation: AiIctValidationResult) : AiAnalysisState
    data class Error(val message: String) : AiAnalysisState
}

object IctAiAnalyst {

    private val validationSchema = Schema.obj(
        properties = mapOf(
            "recommendedAction" to Schema.enumeration(
                values = listOf("BUY", "SELL", "HOLD"),
                description = "Recommended directional signal or HOLD when conditions are incomplete or risky."
            ),
            "aiConfidenceScore" to Schema.double(
                description = "Calibrated AI validation confidence from 0.0 to 1.0; keep <= 0.55 for HOLD."
            ),
            "summaryReason" to Schema.string(
                description = "Clear explanation of why the AI selected BUY, SELL, or HOLD."
            ),
            "confirmedObservations" to Schema.array(
                items = Schema.string(),
                description = "Directly observed price-action, session, news, and indicator facts from the snapshot."
            ),
            "inferredPatterns" to Schema.array(
                items = Schema.string(),
                description = "Inferred ICT/SMC price-action interpretations (never claimed as verified institutional orders)."
            ),
            "missingConditions" to Schema.array(
                items = Schema.string(),
                description = "Any ICT/SMC, MTF, or risk-filter conditions still missing before an entry is valid."
            ),
            "noTradeAdvisory" to Schema.string(
                description = "Risk & No-Trade Zone classification commentary including news and volatility cautions."
            ),
            "newsRiskAssessment" to Schema.string(
                description = "Assessment of upcoming/recent economic calendar events and live headlines without assuming positive=up."
            )
        )
    )

    private val systemPrompt = content {
        text(
            "You are QuantPulse's institutional-style ICT & Smart Money Concepts (SMC) AI validator. " +
                "Analyze the structured market telemetry provided (Order Blocks, Breaker/Mitigation blocks, 15m/HTF FVGs, " +
                "BSL/SSL liquidity sweeps vs structure breakouts, BOS/CHoCH/MSS, Premium/Discount OTE, 4H S/R & Triangle patterns, " +
                "Europe/Warsaw sessions, No-Trade Zone diagnostics, and Live News / Economic Calendar). " +
                "Rules: (1) Prioritize HOLD over weak or conflicting setups; (2) Never treat lower-timeframe setups as overriding conflicting higher timeframes; " +
                "(3) Clearly separate Confirmed Observations from Inferred Patterns; (4) Never label Order Blocks, sweeps, or FVGs as verified institutional trading—they are price-action interpretations; " +
                "(5) Do not assume positive news always raises price or negative news always drops price; " +
                "(6) Never fabricate prices, headlines, or events."
        )
    }

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = validationSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt
        )
    }

    private val fallbackModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun validateIctSetup(telemetryPrompt: String): AiAnalysisState {
        return try {
            val jsonString = runWithFallback { model ->
                val buffer = StringBuilder()
                model.generateContentStream(telemetryPrompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                    }
                }
                buffer.toString()
            }
            if (jsonString.isBlank()) {
                return AiAnalysisState.Error("Gemini AI returned an empty response.")
            }

            val obj = JSONObject(jsonString)
            val actionStr = obj.optString("recommendedAction", "HOLD")
            val action = runCatching { SignalAction.valueOf(actionStr) }.getOrDefault(SignalAction.HOLD)
            val conf = obj.optDouble("aiConfidenceScore", 0.5).coerceIn(0.0, 1.0)
            val summary = obj.optString("summaryReason", "")

            fun readStringList(key: String): List<String> {
                val arr = obj.optJSONArray(key) ?: return emptyList()
                return (0 until arr.length()).mapNotNull { idx ->
                    arr.optString(idx).takeIf { it.isNotBlank() }
                }
            }

            AiAnalysisState.Success(
                AiIctValidationResult(
                    recommendedAction = action,
                    aiConfidenceScore = conf,
                    summaryReason = summary,
                    confirmedObservations = readStringList("confirmedObservations"),
                    inferredPatterns = readStringList("inferredPatterns"),
                    missingConditions = readStringList("missingConditions"),
                    noTradeAdvisory = obj.optString("noTradeAdvisory", ""),
                    newsRiskAssessment = obj.optString("newsRiskAssessment", ""),
                    modelUsed = "Gemini 4 Hydrogen (AI Logic)"
                )
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI validation timed out after fallback", e)
            AiAnalysisState.Error("Gemini AI validation timed out. Please retry.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini AI validation failed", e)
            AiAnalysisState.Error(e.localizedMessage ?: "Firebase AI Logic validation failed.")
        }
    }
}
