package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.model.DailyProgress
import com.example.data.model.DistanceUnit
import com.example.data.model.SavedWalkRoute
import com.example.data.model.UserStrideProfile
import com.example.util.StepCalculator
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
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

class StrideRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) : StrideStore {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(expectedUserId: String): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        check(uid == expectedUserId) { "Signed-in user changed; refusing cross-user operation." }
        return uid
    }

    private fun unwrapAndLogStreamError(error: Throwable, op: OperationType, path: String, uid: String) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, op, path)
        }
    }

    override fun observeProfile(userId: String): Flow<UserStrideProfile?> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserStrideProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else {
                        null
                    }
                }
                .catch { error ->
                    unwrapAndLogStreamError(error, OperationType.GET, path, uid)
                    throw error
                }
        )
    }

    override suspend fun upsertProfile(
        userId: String,
        dailyStepGoal: Long,
        strideLengthCm: Double,
        preferredUnit: DistanceUnit,
        roundTripDefault: Boolean
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            val clampedGoal = dailyStepGoal.coerceIn(1000L, 100_000L)
            val clampedStride = strideLengthCm.coerceIn(30.0, 150.0)
            val docRef = db.collection("users").document(uid)

            db.runTransaction { transaction ->
                val existing = transaction.get(docRef)
                if (existing.exists()) {
                    transaction.update(
                        docRef,
                        mapOf(
                            "dailyStepGoal" to clampedGoal,
                            "strideLengthCm" to clampedStride,
                            "preferredUnit" to preferredUnit.name,
                            "roundTripDefault" to roundTripDefault,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                } else {
                    transaction.set(
                        docRef,
                        mapOf(
                            "userId" to uid,
                            "dailyStepGoal" to clampedGoal,
                            "strideLengthCm" to clampedStride,
                            "preferredUnit" to preferredUnit.name,
                            "roundTripDefault" to roundTripDefault,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                null
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    override fun observeDailyProgress(userId: String): Flow<List<DailyProgress>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/dailyProgress"
        emitAll(
            db.collection("users").document(uid).collection("dailyProgress")
                .orderBy("dateKey", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        DailyProgress::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    unwrapAndLogStreamError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    override suspend fun logDailySteps(
        userId: String,
        dateKey: String,
        steps: Long,
        goalSteps: Long,
        strideLengthCm: Double,
        note: String? = null
    ): Result<Unit> {
        val path = "users/$userId/dailyProgress/$dateKey"
        return try {
            val uid = requireUserId(userId)
            require(Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(dateKey)) {
                "Invalid dateKey format: $dateKey"
            }
            val clampedSteps = steps.coerceIn(0L, 250_000L)
            val clampedGoal = goalSteps.coerceIn(1000L, 100_000L)
            val distanceMeters = StepCalculator.stepsToMeters(clampedSteps, strideLengthCm)
                .coerceIn(0.0, 300_000.0)
            val calories = StepCalculator.estimateCalories(clampedSteps).coerceIn(0L, 20_000L)
            val activeMinutes = StepCalculator.estimateWalkMinutes(distanceMeters).coerceIn(0L, 1440L)
            val cleanNote = note?.trim()?.take(200)?.takeIf { it.isNotEmpty() }

            val docRef = db.collection("users").document(uid)
                .collection("dailyProgress").document(dateKey)

            db.runTransaction { transaction ->
                val existing = transaction.get(docRef)
                if (existing.exists()) {
                    val updateMap = mutableMapOf<String, Any?>(
                        "steps" to clampedSteps,
                        "goalSteps" to clampedGoal,
                        "distanceMeters" to distanceMeters,
                        "caloriesBurned" to calories,
                        "activeMinutes" to activeMinutes,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    if (cleanNote != null) {
                        updateMap["note"] = cleanNote
                    }
                    @Suppress("UNCHECKED_CAST")
                    transaction.update(docRef, updateMap.filterValues { it != null } as Map<String, Any>)
                } else {
                    val createMap = mutableMapOf<String, Any?>(
                        "userId" to uid,
                        "dateKey" to dateKey,
                        "steps" to clampedSteps,
                        "goalSteps" to clampedGoal,
                        "distanceMeters" to distanceMeters,
                        "caloriesBurned" to calories,
                        "activeMinutes" to activeMinutes,
                        "note" to cleanNote,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    @Suppress("UNCHECKED_CAST")
                    transaction.set(docRef, createMap.filterValues { it != null } as Map<String, Any>)
                }
                null
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    override fun observeSavedRoutes(userId: String): Flow<List<SavedWalkRoute>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/walkRoutes"
        emitAll(
            db.collection("users").document(uid).collection("walkRoutes")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SavedWalkRoute::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    unwrapAndLogStreamError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    override suspend fun saveWalkRoute(userId: String, route: SavedWalkRoute): Result<Unit> {
        var path = "users/$userId/walkRoutes"
        return try {
            val uid = requireUserId(userId)
            val docRef = db.collection("users").document(uid).collection("walkRoutes").document()
            path = docRef.path

            val safeTitle = route.title.trim().ifBlank { "Walking Route" }.take(120)
            val safeDest = route.destinationName.trim().ifBlank { "Destination" }.take(120)
            val safeSteps = route.targetSteps.coerceIn(100L, 250_000L)
            val safeDist = route.routeDistanceMeters.coerceIn(0.0, 300_000.0)
            val safeMins = route.estimatedDurationMinutes.coerceIn(0L, 1440L)
            val safeUri = route.placeUri?.trim()?.take(500)?.takeIf { it.isNotEmpty() }

            val payload = mapOf(
                "userId" to uid,
                "title" to safeTitle,
                "destinationName" to safeDest,
                "targetSteps" to safeSteps,
                "routeDistanceMeters" to safeDist,
                "estimatedDurationMinutes" to safeMins,
                "originLat" to route.originLat.coerceIn(-90.0, 90.0),
                "originLng" to route.originLng.coerceIn(-180.0, 180.0),
                "destLat" to route.destLat.coerceIn(-90.0, 90.0),
                "destLng" to route.destLng.coerceIn(-180.0, 180.0),
                "roundTrip" to route.roundTrip,
                "completed" to route.completed,
                "placeUri" to safeUri,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            @Suppress("UNCHECKED_CAST")
            docRef.set(payload as Map<String, Any>).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    override suspend fun toggleRouteCompleted(userId: String, routeId: String, completed: Boolean): Result<Unit> {
        val path = "users/$userId/walkRoutes/$routeId"
        return try {
            val uid = requireUserId(userId)
            require(routeId.isNotBlank()) { "Route ID must not be blank" }
            db.collection("users").document(uid).collection("walkRoutes").document(routeId)
                .update(
                    mapOf(
                        "completed" to completed,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    override suspend fun deleteWalkRoute(userId: String, routeId: String): Result<Unit> {
        val path = "users/$userId/walkRoutes/$routeId"
        return try {
            val uid = requireUserId(userId)
            require(routeId.isNotBlank()) { "Route ID must not be blank" }
            db.collection("users").document(uid).collection("walkRoutes").document(routeId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
