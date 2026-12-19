package com.example.data.firebase

import android.content.Context
import com.example.R
import com.example.data.local.AlertNotificationEntity
import com.example.data.local.SignalRecordEntity
import com.example.data.local.WatchlistSymbolEntity
import com.example.data.model.UserSettings
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

private const val SETTINGS_DOC_ID = "preferences"

class FirestoreSyncRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        }
        return uid
    }

    suspend fun upsertUserProfile(): Result<Unit> {
        var docPath = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            val user = auth.currentUser
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path
            val existing = docRef.get().await()
            val displayName = user?.displayName?.take(120)
            val email = user?.email?.take(200)
            if (existing.exists()) {
                val updates = buildMap<String, Any> {
                    if (!displayName.isNullOrBlank()) put("displayName", displayName)
                    if (!email.isNullOrBlank()) put("email", email)
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.update(updates).await()
            } else {
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to displayName,
                    "email" to email,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    fun observeSettings(): Flow<UserSettings?> = flow {
        val uid = requireUserId()
        val path = "users/$uid/settings/$SETTINGS_DOC_ID"
        emitAll(
            db.collection("users").document(uid)
                .collection("settings").document(SETTINGS_DOC_ID)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserSettingsDoc::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )?.toUserSettings()
                    } else null
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveSettings(settings: UserSettings): Result<Unit> {
        var docPath = "users/unauthenticated/settings/$SETTINGS_DOC_ID"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
                .collection("settings").document(SETTINGS_DOC_ID)
            docPath = docRef.path
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(settings.toFirestoreUpdateMap()).await()
            } else {
                docRef.set(settings.toFirestoreCreateMap(uid)).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    fun observeWatchlist(): Flow<List<WatchlistSymbolEntity>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/watchlist"
        emitAll(
            db.collection("users").document(uid)
                .collection("watchlist")
                .orderBy("addedAtMillis", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        WatchlistItemDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).mapNotNull { doc ->
                        doc.symbol.takeIf { it.isNotBlank() }?.let { doc.toEntity() }
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun setWatchlistSymbol(symbol: String, tracked: Boolean, addedAtMillis: Long = System.currentTimeMillis()): Result<Unit> {
        val docId = docIdForSymbol(symbol)
        var docPath = "users/unauthenticated/watchlist/$docId"
        return try {
            val uid = requireUserId()
            val cleanSymbol = symbol.trim().take(32)
            require(cleanSymbol.isNotEmpty()) { "Symbol must not be blank." }
            val docRef = db.collection("users").document(uid)
                .collection("watchlist").document(docId)
            docPath = docRef.path
            if (tracked) {
                val existing = docRef.get().await()
                if (existing.exists()) {
                    docRef.update(
                        mapOf(
                            "symbol" to cleanSymbol,
                            "addedAtMillis" to addedAtMillis.coerceAtLeast(0L),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                } else {
                    docRef.set(
                        mapOf(
                            "userId" to uid,
                            "symbol" to cleanSymbol,
                            "addedAtMillis" to addedAtMillis.coerceAtLeast(0L),
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            } else {
                docRef.delete().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (tracked) OperationType.WRITE else OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    fun observeSignals(): Flow<List<SignalRecordEntity>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/signals"
        emitAll(
            db.collection("users").document(uid)
                .collection("signals")
                .orderBy("generatedAtMillis", Query.Direction.DESCENDING)
                .limit(200)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SignalRecordDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).map { it.toEntity() }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveSignal(record: SignalRecordEntity): Result<Unit> {
        val docId = sanitizeDocId(record.signalId)
        var docPath = "users/unauthenticated/signals/$docId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
                .collection("signals").document(docId)
            docPath = docRef.path
            val existing = docRef.get().await()
            if (existing.exists()) {
                val safeOutcome = record.outcomeStatus.uppercase()
                    .takeIf { it in setOf("OPEN", "HIT_TP", "HIT_SL", "INVALIDATED", "EXPIRED", "WIN", "LOSS", "BREAKEVEN") }
                    ?: "OPEN"
                docRef.update(
                    mapOf(
                        "outcomeStatus" to safeOutcome,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(record.toFirestoreCreateMap(uid)).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateSignalOutcome(signalId: String, outcome: String): Result<Unit> {
        val docId = sanitizeDocId(signalId)
        var docPath = "users/unauthenticated/signals/$docId"
        return try {
            val uid = requireUserId()
            val safeOutcome = outcome.uppercase()
                .takeIf { it in setOf("OPEN", "HIT_TP", "HIT_SL", "INVALIDATED", "EXPIRED", "WIN", "LOSS", "BREAKEVEN") }
                ?: "OPEN"
            val docRef = db.collection("users").document(uid)
                .collection("signals").document(docId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "outcomeStatus" to safeOutcome,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun clearSignals(): Result<Unit> {
        var colPath = "users/unauthenticated/signals"
        return try {
            val uid = requireUserId()
            val colRef = db.collection("users").document(uid).collection("signals")
            colPath = colRef.path
            val snap = colRef.get().await()
            if (!snap.isEmpty) {
                val batch = db.batch()
                snap.documents.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, colPath)
            Result.failure(e)
        }
    }

    fun observeAlerts(): Flow<List<AlertNotificationEntity>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/alerts"
        emitAll(
            db.collection("users").document(uid)
                .collection("alerts")
                .orderBy("createdAtMillis", Query.Direction.DESCENDING)
                .limit(100)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        AlertNotificationDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).map { it.toEntity() }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveAlert(alert: AlertNotificationEntity): Result<Unit> {
        val docId = sanitizeDocId(alert.alertId)
        var docPath = "users/unauthenticated/alerts/$docId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
                .collection("alerts").document(docId)
            docPath = docRef.path
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "read" to alert.isRead,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(alert.toFirestoreCreateMap(uid)).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun markAlertRead(alertId: String): Result<Unit> {
        val docId = sanitizeDocId(alertId)
        var docPath = "users/unauthenticated/alerts/$docId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
                .collection("alerts").document(docId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "read" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun markAllAlertsRead(): Result<Unit> {
        var colPath = "users/unauthenticated/alerts"
        return try {
            val uid = requireUserId()
            val colRef = db.collection("users").document(uid).collection("alerts")
            colPath = colRef.path
            val snap = colRef.get().await()
            if (!snap.isEmpty) {
                val batch = db.batch()
                snap.documents.forEach { doc ->
                    batch.update(
                        doc.reference,
                        mapOf(
                            "read" to true,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, colPath)
            Result.failure(e)
        }
    }

    suspend fun clearAlerts(): Result<Unit> {
        var colPath = "users/unauthenticated/alerts"
        return try {
            val uid = requireUserId()
            val colRef = db.collection("users").document(uid).collection("alerts")
            colPath = colRef.path
            val snap = colRef.get().await()
            if (!snap.isEmpty) {
                val batch = db.batch()
                snap.documents.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, colPath)
            Result.failure(e)
        }
    }
}
