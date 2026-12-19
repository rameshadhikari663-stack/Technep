package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "signal_history")
data class SignalRecordEntity(
    @PrimaryKey val signalId: String,
    val symbol: String,
    val assetName: String,
    val marketType: String,
    val action: String,
    val timeframe: String,
    val entryPrice: Double,
    val stopLoss: Double,
    val takeProfit: Double,
    val riskRewardRatio: Double,
    val calibratedConfidence: Double,
    val rawEnsembleScore: Double,
    val trendDirection: String,
    val regime: String,
    val supportingIndicatorsSummary: String,
    val rationale: String,
    val engineOrigin: String,
    val dataStatus: String,
    val generatedAtMillis: Long,
    val expiresAtMillis: Long,
    val outcomeStatus: String = "OPEN"
)

@Entity(tableName = "watchlist_symbols")
data class WatchlistSymbolEntity(
    @PrimaryKey val symbol: String,
    val addedAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "alert_notifications")
data class AlertNotificationEntity(
    @PrimaryKey val alertId: String,
    val title: String,
    val message: String,
    val severity: String, // INFO | SIGNAL | WARNING
    val symbol: String,
    val createdAtMillis: Long,
    val isRead: Boolean = false
)

@Dao
interface SignalDao {
    @Query("SELECT * FROM signal_history ORDER BY generatedAtMillis DESC LIMIT 200")
    fun observeAllSignals(): Flow<List<SignalRecordEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSignal(record: SignalRecordEntity)

    @Query("UPDATE signal_history SET outcomeStatus = :outcome WHERE signalId = :signalId")
    suspend fun updateOutcome(signalId: String, outcome: String)

    @Query("DELETE FROM signal_history")
    suspend fun clearAll()
}

@Dao
interface WatchlistDao {
    @Query("SELECT * FROM watchlist_symbols ORDER BY addedAtMillis ASC")
    fun observeWatchlist(): Flow<List<WatchlistSymbolEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addSymbol(item: WatchlistSymbolEntity)

    @Query("DELETE FROM watchlist_symbols WHERE symbol = :symbol")
    suspend fun removeSymbol(symbol: String)
}

@Dao
interface AlertDao {
    @Query("SELECT * FROM alert_notifications ORDER BY createdAtMillis DESC LIMIT 100")
    fun observeAlerts(): Flow<List<AlertNotificationEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAlert(alert: AlertNotificationEntity)

    @Query("UPDATE alert_notifications SET isRead = 1 WHERE alertId = :alertId")
    suspend fun markRead(alertId: String)

    @Query("UPDATE alert_notifications SET isRead = 1")
    suspend fun markAllRead()

    @Query("DELETE FROM alert_notifications")
    suspend fun clearAlerts()
}

@Database(
    entities = [SignalRecordEntity::class, WatchlistSymbolEntity::class, AlertNotificationEntity::class],
    version = 1,
    exportSchema = false
)
abstract class QuantDatabase : RoomDatabase() {
    abstract fun signalDao(): SignalDao
    abstract fun watchlistDao(): WatchlistDao
    abstract fun alertDao(): AlertDao

    companion object {
        @Volatile
        private var INSTANCE: QuantDatabase? = null

        fun getInstance(context: Context): QuantDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    QuantDatabase::class.java,
                    "quantpulse_local.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
