package com.example.data.repository

import com.example.data.model.DailyProgress
import com.example.data.model.DistanceUnit
import com.example.data.model.SavedWalkRoute
import com.example.data.model.UserStrideProfile
import kotlinx.coroutines.flow.Flow

/**
 * Storage contract shared by the cloud (Firestore) and offline (local) backends.
 * Both are identical with respect to `userId`: the local backend simply ignores it.
 */
interface StrideStore {
    fun observeProfile(userId: String): Flow<UserStrideProfile?>
    fun observeDailyProgress(userId: String): Flow<List<DailyProgress>>
    fun observeSavedRoutes(userId: String): Flow<List<SavedWalkRoute>>

    suspend fun upsertProfile(
        userId: String,
        dailyStepGoal: Long,
        strideLengthCm: Double,
        preferredUnit: DistanceUnit,
        roundTripDefault: Boolean
    ): Result<Unit>

    suspend fun logDailySteps(
        userId: String,
        dateKey: String,
        steps: Long,
        goalSteps: Long,
        strideLengthCm: Double,
        note: String? = null
    ): Result<Unit>

    suspend fun saveWalkRoute(userId: String, route: SavedWalkRoute): Result<Unit>
    suspend fun toggleRouteCompleted(userId: String, routeId: String, completed: Boolean): Result<Unit>
    suspend fun deleteWalkRoute(userId: String, routeId: String): Result<Unit>
}
