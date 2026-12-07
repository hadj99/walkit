package com.example.data.repository

import android.content.Context
import com.example.data.model.DailyProgress
import com.example.data.model.DistanceUnit
import com.example.data.model.SavedWalkRoute
import com.example.data.model.UserStrideProfile
import com.example.util.StepCalculator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject

/**
 * Firestore-free implementation used for standalone (side-loaded) builds that have no
 * Firebase configuration. Progress and saved routes are persisted locally in SharedPreferences
 * so the app keeps working offline, across restarts, with no account.
 */
class LocalStrideRepository(context: Context) : StrideStore {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val profileState = MutableStateFlow(loadProfile())
    private val progressState = MutableStateFlow(loadProgress())
    private val routesState = MutableStateFlow(loadRoutes())

    override fun observeProfile(userId: String): Flow<UserStrideProfile?> = profileState

    override fun observeDailyProgress(userId: String): Flow<List<DailyProgress>> = progressState

    override fun observeSavedRoutes(userId: String): Flow<List<SavedWalkRoute>> = routesState

    override suspend fun upsertProfile(
        userId: String,
        dailyStepGoal: Long,
        strideLengthCm: Double,
        preferredUnit: DistanceUnit,
        roundTripDefault: Boolean
    ): Result<Unit> = runCatching {
        val goal = dailyStepGoal.coerceIn(1000L, 100_000L)
        val stride = strideLengthCm.coerceIn(30.0, 150.0)
        val updated = UserStrideProfile(
            userId = LOCAL_USER_ID,
            dailyStepGoal = goal,
            strideLengthCm = stride,
            preferredUnit = preferredUnit.name,
            roundTripDefault = roundTripDefault,
            createdAt = profileState.value?.createdAt,
            updatedAt = nowTimestamp()
        )
        profileState.value = updated
        persistProfile(updated)
    }

    override suspend fun logDailySteps(
        userId: String,
        dateKey: String,
        steps: Long,
        goalSteps: Long,
        strideLengthCm: Double,
        note: String? = null
    ): Result<Unit> = runCatching {
        require(Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(dateKey)) {
            "Invalid dateKey format: $dateKey"
        }
        val clampedSteps = steps.coerceIn(0L, 250_000L)
        val distanceMeters = StepCalculator.stepsToMeters(clampedSteps, strideLengthCm)
        val cleanNote = note?.trim()?.take(200)?.takeIf { it.isNotEmpty() }
        val existing = progressState.value.firstOrNull { it.dateKey == dateKey }
        val updated = DailyProgress(
            id = dateKey,
            userId = LOCAL_USER_ID,
            dateKey = dateKey,
            steps = clampedSteps,
            goalSteps = goalSteps.coerceIn(1000L, 100_000L),
            distanceMeters = distanceMeters,
            caloriesBurned = StepCalculator.estimateCalories(clampedSteps),
            activeMinutes = StepCalculator.estimateWalkMinutes(distanceMeters),
            note = cleanNote ?: existing?.note,
            createdAt = existing?.createdAt ?: nowTimestamp(),
            updatedAt = nowTimestamp()
        )
        val list = (progressState.value.filterNot { it.dateKey == dateKey } + updated)
            .sortedByDescending { it.dateKey }
        progressState.value = list
        persistProgress(list)
    }

    override suspend fun saveWalkRoute(userId: String, route: SavedWalkRoute): Result<Unit> = runCatching {
        val newRoute = route.copy(
            id = System.currentTimeMillis().toString(),
            userId = LOCAL_USER_ID,
            createdAt = nowTimestamp(),
            updatedAt = nowTimestamp()
        )
        val list = listOf(newRoute) + routesState.value
        routesState.value = list
        persistRoutes(list)
    }

    override suspend fun toggleRouteCompleted(userId: String, routeId: String, completed: Boolean): Result<Unit> = runCatching {
        val list = routesState.value.map {
            if (it.id == routeId) it.copy(completed = completed, updatedAt = nowTimestamp()) else it
        }
        routesState.value = list
        persistRoutes(list)
    }

    override suspend fun deleteWalkRoute(userId: String, routeId: String): Result<Unit> = runCatching {
        val list = routesState.value.filterNot { it.id == routeId }
        routesState.value = list
        persistRoutes(list)
    }

    // ---- persistence -------------------------------------------------------

    private fun persistProfile(profile: UserStrideProfile) {
        prefs.edit().putString(KEY_PROFILE, profile.toJson().toString()).apply()
    }

    private fun persistProgress(list: List<DailyProgress>) {
        val array = JSONArray()
        list.forEach { array.put(it.toJson()) }
        prefs.edit().putString(KEY_PROGRESS, array.toString()).apply()
    }

    private fun persistRoutes(list: List<SavedWalkRoute>) {
        val array = JSONArray()
        list.forEach { array.put(it.toJson()) }
        prefs.edit().putString(KEY_ROUTES, array.toString()).apply()
    }

    private fun loadProfile(): UserStrideProfile? = runCatching {
        prefs.getString(KEY_PROFILE, null)?.let { profileFromJson(JSONObject(it)) }
    }.getOrNull()

    private fun loadProgress(): List<DailyProgress> = runCatching {
        val raw = prefs.getString(KEY_PROGRESS, null) ?: return emptyList()
        val array = JSONArray(raw)
        (0 until array.length()).map { dailyProgressFromJson(array.getJSONObject(it)) }
            .sortedByDescending { it.dateKey }
    }.getOrDefault(emptyList())

    private fun loadRoutes(): List<SavedWalkRoute> = runCatching {
        val raw = prefs.getString(KEY_ROUTES, null) ?: return emptyList()
        val array = JSONArray(raw)
        (0 until array.length()).map { savedRouteFromJson(array.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    private fun nowTimestamp() = com.google.firebase.Timestamp.now()

    companion object {
        const val LOCAL_USER_ID = "local-user"
        private const val PREFS_NAME = "stridemap_local_store"
        private const val KEY_PROFILE = "profile"
        private const val KEY_PROGRESS = "daily_progress"
        private const val KEY_ROUTES = "walk_routes"
    }
}

// ---- minimal JSON mapping (only the fields the UI needs) -------------------

private fun UserStrideProfile.toJson() = JSONObject().apply {
    put("userId", userId)
    put("dailyStepGoal", dailyStepGoal)
    put("strideLengthCm", strideLengthCm)
    put("preferredUnit", preferredUnit)
    put("roundTripDefault", roundTripDefault)
}

private fun profileFromJson(json: JSONObject): UserStrideProfile =
    UserStrideProfile(
        userId = json.optString("userId", LocalStrideRepository.LOCAL_USER_ID),
        dailyStepGoal = json.optLong("dailyStepGoal", 10_000L),
        strideLengthCm = json.optDouble("strideLengthCm", 76.2),
        preferredUnit = json.optString("preferredUnit", DistanceUnit.KM.name),
        roundTripDefault = json.optBoolean("roundTripDefault", true),
        updatedAt = com.google.firebase.Timestamp.now()
    )

private fun DailyProgress.toJson() = JSONObject().apply {
    put("id", id)
    put("dateKey", dateKey)
    put("steps", steps)
    put("goalSteps", goalSteps)
    put("distanceMeters", distanceMeters)
    put("caloriesBurned", caloriesBurned)
    put("activeMinutes", activeMinutes)
    put("note", note ?: JSONObject.NULL)
}

private fun dailyProgressFromJson(json: JSONObject): DailyProgress = DailyProgress(
    id = json.optString("id"),
    userId = LocalStrideRepository.LOCAL_USER_ID,
    dateKey = json.optString("dateKey"),
    steps = json.optLong("steps"),
    goalSteps = json.optLong("goalSteps", 10_000L),
    distanceMeters = json.optDouble("distanceMeters", 0.0),
    caloriesBurned = json.optLong("caloriesBurned", 0L),
    activeMinutes = json.optLong("activeMinutes", 0L),
    note = json.optString("note").takeIf { it.isNotEmpty() && it != "null" }
)

private fun SavedWalkRoute.toJson() = JSONObject().apply {
    put("id", id)
    put("title", title)
    put("destinationName", destinationName)
    put("targetSteps", targetSteps)
    put("routeDistanceMeters", routeDistanceMeters)
    put("estimatedDurationMinutes", estimatedDurationMinutes)
    put("originLat", originLat)
    put("originLng", originLng)
    put("destLat", destLat)
    put("destLng", destLng)
    put("roundTrip", roundTrip)
    put("completed", completed)
    put("placeUri", placeUri ?: JSONObject.NULL)
}

private fun savedRouteFromJson(json: JSONObject): SavedWalkRoute = SavedWalkRoute(
    id = json.optString("id"),
    userId = LocalStrideRepository.LOCAL_USER_ID,
    title = json.optString("title"),
    destinationName = json.optString("destinationName"),
    targetSteps = json.optLong("targetSteps", 10_000L),
    routeDistanceMeters = json.optDouble("routeDistanceMeters", 0.0),
    estimatedDurationMinutes = json.optLong("estimatedDurationMinutes", 0L),
    originLat = json.optDouble("originLat", 0.0),
    originLng = json.optDouble("originLng", 0.0),
    destLat = json.optDouble("destLat", 0.0),
    destLng = json.optDouble("destLng", 0.0),
    roundTrip = json.optBoolean("roundTrip", true),
    completed = json.optBoolean("completed", false),
    placeUri = json.optString("placeUri").takeIf { it.isNotEmpty() && it != "null" }
)
