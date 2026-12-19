package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.UserSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "quantpulse_settings")

class SettingsDataStore(private val context: Context) {
    private object Keys {
        val BACKEND_URL = stringPreferencesKey("backend_url")
        val PREFER_BACKEND = booleanPreferencesKey("prefer_backend")
        val ACCOUNT_BALANCE = doublePreferencesKey("account_balance")
        val RISK_PER_TRADE = doublePreferencesKey("risk_per_trade_pct")
        val MAX_DAILY_RISK = doublePreferencesKey("max_daily_risk_pct")
        val MAX_DRAWDOWN = doublePreferencesKey("max_drawdown_pct")
        val MIN_RR = doublePreferencesKey("min_risk_reward_ratio")
        val MIN_AGREEMENT = intPreferencesKey("min_indicator_agreement")
        val MAX_STALENESS = longPreferencesKey("max_staleness_seconds")
        val REQUIRE_MTF = booleanPreferencesKey("require_mtf")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val PRE_NEWS_MIN = intPreferencesKey("pre_news_restriction_min")
        val POST_NEWS_MIN = intPreferencesKey("post_news_restriction_min")
        val ASIAN_START_UTC = intPreferencesKey("asian_start_utc")
        val ASIAN_END_UTC = intPreferencesKey("asian_end_utc")
        val LONDON_START_UTC = intPreferencesKey("london_start_utc")
        val LONDON_END_UTC = intPreferencesKey("london_end_utc")
        val NY_START_UTC = intPreferencesKey("ny_start_utc")
        val NY_END_UTC = intPreferencesKey("ny_end_utc")
        val PIVOT_LENGTH = intPreferencesKey("pivot_length")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        UserSettings(
            backendUrl = prefs[Keys.BACKEND_URL] ?: "http://10.0.2.2:8000/",
            preferPythonBackend = prefs[Keys.PREFER_BACKEND] ?: true,
            accountBalance = prefs[Keys.ACCOUNT_BALANCE] ?: 10000.0,
            riskPerTradePct = prefs[Keys.RISK_PER_TRADE] ?: 1.0,
            maxDailyRiskPct = prefs[Keys.MAX_DAILY_RISK] ?: 3.0,
            maxDrawdownPct = prefs[Keys.MAX_DRAWDOWN] ?: 10.0,
            minRiskRewardRatio = prefs[Keys.MIN_RR] ?: 1.5,
            minIndicatorAgreement = prefs[Keys.MIN_AGREEMENT] ?: 3,
            maxStalenessSeconds = prefs[Keys.MAX_STALENESS] ?: 900L,
            requireMtfConfirmation = prefs[Keys.REQUIRE_MTF] ?: true,
            notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true,
            preNewsRestrictionMinutes = prefs[Keys.PRE_NEWS_MIN] ?: 30,
            postNewsRestrictionMinutes = prefs[Keys.POST_NEWS_MIN] ?: 20,
            asianStartUtcHour = prefs[Keys.ASIAN_START_UTC] ?: 0,
            asianEndUtcHour = prefs[Keys.ASIAN_END_UTC] ?: 9,
            londonStartUtcHour = prefs[Keys.LONDON_START_UTC] ?: 7,
            londonEndUtcHour = prefs[Keys.LONDON_END_UTC] ?: 16,
            nyStartUtcHour = prefs[Keys.NY_START_UTC] ?: 13,
            nyEndUtcHour = prefs[Keys.NY_END_UTC] ?: 22,
            pivotLength = (prefs[Keys.PIVOT_LENGTH] ?: 5).coerceAtLeast(2)
        )
    }

    suspend fun updateSettings(transform: (UserSettings) -> UserSettings) {
        context.dataStore.edit { prefs ->
            val current = UserSettings(
                backendUrl = prefs[Keys.BACKEND_URL] ?: "http://10.0.2.2:8000/",
                preferPythonBackend = prefs[Keys.PREFER_BACKEND] ?: true,
                accountBalance = prefs[Keys.ACCOUNT_BALANCE] ?: 10000.0,
                riskPerTradePct = prefs[Keys.RISK_PER_TRADE] ?: 1.0,
                maxDailyRiskPct = prefs[Keys.MAX_DAILY_RISK] ?: 3.0,
                maxDrawdownPct = prefs[Keys.MAX_DRAWDOWN] ?: 10.0,
                minRiskRewardRatio = prefs[Keys.MIN_RR] ?: 1.5,
                minIndicatorAgreement = prefs[Keys.MIN_AGREEMENT] ?: 3,
                maxStalenessSeconds = prefs[Keys.MAX_STALENESS] ?: 900L,
                requireMtfConfirmation = prefs[Keys.REQUIRE_MTF] ?: true,
                notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true,
                preNewsRestrictionMinutes = prefs[Keys.PRE_NEWS_MIN] ?: 30,
                postNewsRestrictionMinutes = prefs[Keys.POST_NEWS_MIN] ?: 20,
                asianStartUtcHour = prefs[Keys.ASIAN_START_UTC] ?: 0,
                asianEndUtcHour = prefs[Keys.ASIAN_END_UTC] ?: 9,
                londonStartUtcHour = prefs[Keys.LONDON_START_UTC] ?: 7,
                londonEndUtcHour = prefs[Keys.LONDON_END_UTC] ?: 16,
                nyStartUtcHour = prefs[Keys.NY_START_UTC] ?: 13,
                nyEndUtcHour = prefs[Keys.NY_END_UTC] ?: 22,
                pivotLength = (prefs[Keys.PIVOT_LENGTH] ?: 5).coerceAtLeast(2)
            )
            val updated = transform(current)
            prefs[Keys.BACKEND_URL] = updated.backendUrl
            prefs[Keys.PREFER_BACKEND] = updated.preferPythonBackend
            prefs[Keys.ACCOUNT_BALANCE] = updated.accountBalance
            prefs[Keys.RISK_PER_TRADE] = updated.riskPerTradePct
            prefs[Keys.MAX_DAILY_RISK] = updated.maxDailyRiskPct
            prefs[Keys.MAX_DRAWDOWN] = updated.maxDrawdownPct
            prefs[Keys.MIN_RR] = updated.minRiskRewardRatio
            prefs[Keys.MIN_AGREEMENT] = updated.minIndicatorAgreement
            prefs[Keys.MAX_STALENESS] = updated.maxStalenessSeconds
            prefs[Keys.REQUIRE_MTF] = updated.requireMtfConfirmation
            prefs[Keys.NOTIFICATIONS_ENABLED] = updated.notificationsEnabled
            prefs[Keys.PRE_NEWS_MIN] = updated.preNewsRestrictionMinutes
            prefs[Keys.POST_NEWS_MIN] = updated.postNewsRestrictionMinutes
            prefs[Keys.ASIAN_START_UTC] = updated.asianStartUtcHour
            prefs[Keys.ASIAN_END_UTC] = updated.asianEndUtcHour
            prefs[Keys.LONDON_START_UTC] = updated.londonStartUtcHour
            prefs[Keys.LONDON_END_UTC] = updated.londonEndUtcHour
            prefs[Keys.NY_START_UTC] = updated.nyStartUtcHour
            prefs[Keys.NY_END_UTC] = updated.nyEndUtcHour
            prefs[Keys.PIVOT_LENGTH] = updated.pivotLength.coerceAtLeast(2)
        }
    }
}
