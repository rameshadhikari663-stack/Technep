package com.example.data.remote

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class BackendHealthDto(
    val status: String,
    val mode: String,
    @Json(name = "auto_execution") val autoExecution: Boolean
)

@JsonClass(generateAdapter = true)
data class BackendDataQualityDto(
    val symbol: String,
    val timeframe: String,
    @Json(name = "source_feed") val sourceFeed: String,
    @Json(name = "total_candles") val totalCandles: Int,
    @Json(name = "missing_candles") val missingCandles: Int,
    @Json(name = "duplicates_removed") val duplicatesRemoved: Int,
    @Json(name = "outliers_flagged") val outliersFlagged: Int,
    @Json(name = "staleness_seconds") val stalenessSeconds: Double,
    @Json(name = "is_fresh") val isFresh: Boolean,
    @Json(name = "session_open") val sessionOpen: Boolean,
    val status: String,
    val warnings: List<String> = emptyList()
)

@JsonClass(generateAdapter = true)
data class BackendModelVoteDto(
    @Json(name = "model_name") val modelName: String,
    val category: String,
    @Json(name = "raw_score") val rawScore: Double,
    @Json(name = "calibrated_probability") val calibratedProbability: Double,
    val direction: String
)

@JsonClass(generateAdapter = true)
data class BackendQualityGatesDto(
    @Json(name = "indicators_agree") val indicatorsAgree: Boolean,
    @Json(name = "higher_timeframe_aligned") val higherTimeframeAligned: Boolean,
    @Json(name = "volatility_acceptable") val volatilityAcceptable: Boolean,
    @Json(name = "outside_no_trading_zone") val outsideNoTradingZone: Boolean = true,
    @Json(name = "risk_reward_met") val riskRewardMet: Boolean,
    @Json(name = "data_fresh") val dataFresh: Boolean,
    @Json(name = "model_validated") val modelValidated: Boolean
)

@JsonClass(generateAdapter = true)
data class BackendNewsItemDto(
    val title: String,
    val link: String,
    val published: String,
    val source: String,
    @Json(name = "impact_level") val impactLevel: String,
    @Json(name = "sentiment_hint") val sentimentHint: String
)

@JsonClass(generateAdapter = true)
data class BackendSignalDto(
    @Json(name = "signal_id") val signalId: String,
    @Json(name = "asset_name") val assetName: String,
    val symbol: String,
    @Json(name = "market_type") val marketType: String,
    val action: String,
    @Json(name = "entry_reference_price") val entryReferencePrice: Double,
    @Json(name = "stop_loss_reference") val stopLossReference: Double,
    @Json(name = "take_profit_reference") val takeProfitReference: Double,
    @Json(name = "risk_reward_ratio") val riskRewardRatio: Double,
    @Json(name = "signal_timestamp") val signalTimestamp: String,
    @Json(name = "trading_timeframe") val tradingTimeframe: String,
    @Json(name = "trend_direction") val trendDirection: String,
    @Json(name = "supporting_indicators") val supportingIndicators: List<String> = emptyList(),
    @Json(name = "calibrated_confidence") val calibratedConfidence: Double,
    @Json(name = "raw_ensemble_score") val rawEnsembleScore: Double,
    @Json(name = "signal_expiration_time") val signalExpirationTime: String,
    @Json(name = "multi_timeframe_alignment") val multiTimeframeAlignment: Map<String, String> = emptyMap(),
    @Json(name = "model_votes") val modelVotes: List<BackendModelVoteDto> = emptyList(),
    @Json(name = "quality_gates") val qualityGates: BackendQualityGatesDto,
    val regime: String,
    val rationale: String,
    @Json(name = "data_quality") val dataQuality: BackendDataQualityDto
)

interface PythonBackendApi {
    @GET("api/v1/health")
    suspend fun health(): Response<BackendHealthDto>

    @GET("api/v1/signals/{symbol}")
    suspend fun getSignal(
        @Path("symbol") symbol: String,
        @Query("timeframe") timeframe: String,
        @Query("min_rr") minRr: Double,
        @Query("atr_mult") atrMult: Double
    ): Response<BackendSignalDto>

    @GET("api/v1/news/{symbol}")
    suspend fun getNews(
        @Path("symbol") symbol: String,
        @Query("limit") limit: Int = 12
    ): Response<List<BackendNewsItemDto>>
}

interface BinancePublicApi {
    @GET("api/v3/klines")
    suspend fun getKlines(
        @Query("symbol") symbol: String,
        @Query("interval") interval: String,
        @Query("limit") limit: Int = 260
    ): Response<ResponseBody>
}

interface YahooFinanceApi {
    @GET("v8/finance/chart/{symbol}")
    suspend fun getChart(
        @Path("symbol") symbol: String,
        @Query("interval") interval: String,
        @Query("range") range: String
    ): Response<ResponseBody>
}

interface YahooNewsRssApi {
    @GET("rss/2.0/headline")
    suspend fun getHeadlineFeed(
        @Query("s") symbol: String,
        @Query("region") region: String = "US",
        @Query("lang") lang: String = "en-US"
    ): Response<ResponseBody>
}

interface EconomicCalendarFeedApi {
    @GET("ff_calendar_thisweek.json")
    suspend fun getWeeklyCalendar(): Response<ResponseBody>
}

object NetworkClients {
    val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .addInterceptor(HttpLoggingInterceptor().apply { level = HttpLoggingInterceptor.Level.BASIC })
        .addInterceptor { chain ->
            val req = chain.request().newBuilder()
                .header("User-Agent", "QuantPulse-Android/1.0")
                .build()
            chain.proceed(req)
        }
        .build()

    val binanceApi: BinancePublicApi = Retrofit.Builder()
        .baseUrl("https://api.binance.com/")
        .client(okHttpClient)
        .build()
        .create(BinancePublicApi::class.java)

    val yahooApi: YahooFinanceApi = Retrofit.Builder()
        .baseUrl("https://query1.finance.yahoo.com/")
        .client(okHttpClient)
        .build()
        .create(YahooFinanceApi::class.java)

    val yahooNewsRssApi: YahooNewsRssApi = Retrofit.Builder()
        .baseUrl("https://feeds.finance.yahoo.com/")
        .client(okHttpClient)
        .build()
        .create(YahooNewsRssApi::class.java)

    val economicCalendarApi: EconomicCalendarFeedApi = Retrofit.Builder()
        .baseUrl("https://nfs.faireconomy.media/")
        .client(okHttpClient)
        .build()
        .create(EconomicCalendarFeedApi::class.java)

    fun createBackendApi(baseUrl: String): PythonBackendApi? {
        return try {
            val normalized = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
            Retrofit.Builder()
                .baseUrl(normalized)
                .client(
                    okHttpClient.newBuilder()
                        .connectTimeout(2, TimeUnit.SECONDS)
                        .readTimeout(8, TimeUnit.SECONDS)
                        .build()
                )
                .addConverterFactory(MoshiConverterFactory.create(moshi))
                .build()
                .create(PythonBackendApi::class.java)
        } catch (_: Exception) {
            null
        }
    }
}
