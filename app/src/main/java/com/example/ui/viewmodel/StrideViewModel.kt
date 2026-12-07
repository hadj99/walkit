package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.model.ActiveRouteState
import com.example.data.model.DailyProgress
import com.example.data.model.DistanceUnit
import com.example.data.model.GroundedDestination
import com.example.data.model.SavedWalkRoute
import com.example.data.model.UserStrideProfile
import com.example.data.remote.ComputeRoutesRequest
import com.example.data.remote.RouteLatLng
import com.example.data.remote.RouteLocation
import com.example.data.remote.RouteWaypoint
import com.example.data.remote.RoutesApiService
import com.example.data.repository.MapsGroundingRepository
import com.example.data.repository.StrideStore
import com.example.util.StepCalculator
import com.google.android.gms.maps.model.LatLng
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.roundToLong

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

sealed interface GroundingUiState {
    data object Idle : GroundingUiState
    data object Loading : GroundingUiState
    data class Success(
        val summaryText: String,
        val destinations: List<GroundedDestination>,
        val attributionNote: String
    ) : GroundingUiState
    data class Error(val message: String) : GroundingUiState
}

enum class ChartRange(val days: Int, val label: String) {
    WEEK(7, "7 Days"),
    MONTH(30, "30 Days")
}

data class PlannerUiState(
    val targetSteps: Long = 10_000L,
    val strideLengthCm: Double = 76.2,
    val preferredUnit: DistanceUnit = DistanceUnit.KM,
    val roundTrip: Boolean = true,
    val origin: LatLng = LatLng(37.7749, -122.4194),
    val originLabel: String = "San Francisco (Tap map or GPS)",
    val activeRoute: ActiveRouteState? = null,
    val isComputingRoute: Boolean = false,
    val routeNotice: String? = null,
    val chartRange: ChartRange = ChartRange.WEEK,
    val selectedDateKey: String = StepCalculator.todayDateKey(),
    val liveSessionSteps: Long = 0L,
    val isMapsKeyConfigured: Boolean = BuildConfig.MAPS_API_KEY.isNotBlank() &&
        BuildConfig.MAPS_API_KEY != "YOUR_GOOGLE_MAPS_API_KEY"
) {
    val totalTargetDistanceMeters: Double
        get() = StepCalculator.stepsToMeters(targetSteps, strideLengthCm)

    val mapReachRadiusMeters: Double
        get() = if (roundTrip) totalTargetDistanceMeters / 2.0 else totalTargetDistanceMeters

    val estimatedDurationMinutes: Long
        get() = StepCalculator.estimateWalkMinutes(totalTargetDistanceMeters)

    val estimatedCalories: Long
        get() = StepCalculator.estimateCalories(targetSteps)
}

class StrideViewModel(
    private val repository: StrideStore,
    private val groundingRepository: MapsGroundingRepository,
    private val routesApiService: RoutesApiService,
    private val currentUserId: String
) : ViewModel() {

    private val _plannerState = MutableStateFlow(PlannerUiState())
    val plannerState: StateFlow<PlannerUiState> = _plannerState.asStateFlow()

    private val _groundingState = MutableStateFlow<GroundingUiState>(GroundingUiState.Idle)
    val groundingState: StateFlow<GroundingUiState> = _groundingState.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private var hasAppliedSavedProfile = false

    val profileState: StateFlow<UiState<UserStrideProfile>> = repository.observeProfile(currentUserId)
        .map<UserStrideProfile?, UiState<UserStrideProfile>> { saved ->
            val profile = saved ?: UserStrideProfile(userId = currentUserId)
            if (!hasAppliedSavedProfile && saved != null) {
                hasAppliedSavedProfile = true
                _plannerState.update { state ->
                    state.copy(
                        targetSteps = saved.dailyStepGoal,
                        strideLengthCm = saved.strideLengthCm,
                        preferredUnit = DistanceUnit.fromRaw(saved.preferredUnit),
                        roundTrip = saved.roundTripDefault
                    )
                }
            }
            UiState.Success(profile)
        }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing profile", rootError)
            emit(UiState.Error(rootError.message ?: "Failed to load profile"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val historyState: StateFlow<UiState<List<DailyProgress>>> = repository.observeDailyProgress(currentUserId)
        .map<List<DailyProgress>, UiState<List<DailyProgress>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing daily progress", rootError)
            emit(UiState.Error(rootError.message ?: "Failed to load daily progress"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val savedRoutesState: StateFlow<UiState<List<SavedWalkRoute>>> = repository.observeSavedRoutes(currentUserId)
        .map<List<SavedWalkRoute>, UiState<List<SavedWalkRoute>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing saved routes", rootError)
            emit(UiState.Error(rootError.message ?: "Failed to load saved routes"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun setTargetSteps(steps: Long) {
        _plannerState.update { state ->
            val clamped = steps.coerceIn(500L, 100_000L)
            state.copy(targetSteps = clamped)
        }
    }

    fun setRoundTrip(roundTrip: Boolean) {
        _plannerState.update { state ->
            val updatedRoute = state.activeRoute?.let { route ->
                val totalDist = if (roundTrip) route.oneWayDistanceMeters * 2.0 else route.oneWayDistanceMeters
                route.copy(
                    roundTrip = roundTrip,
                    totalWalkDistanceMeters = totalDist,
                    estimatedDurationMinutes = StepCalculator.estimateWalkMinutes(totalDist),
                    estimatedSteps = StepCalculator.metersToSteps(totalDist, state.strideLengthCm)
                )
            }
            state.copy(roundTrip = roundTrip, activeRoute = updatedRoute)
        }
    }

    fun setUnit(unit: DistanceUnit) {
        _plannerState.update { it.copy(preferredUnit = unit) }
        saveProfilePreferences()
    }

    fun setChartRange(range: ChartRange) {
        _plannerState.update { it.copy(chartRange = range) }
    }

    fun selectChartDate(dateKey: String) {
        _plannerState.update { it.copy(selectedDateKey = dateKey) }
    }

    fun updateOrigin(origin: LatLng, label: String) {
        _plannerState.update { it.copy(origin = origin, originLabel = label) }
    }

    fun updateCalibration(
        dailyStepGoal: Long,
        strideLengthCm: Double,
        preferredUnit: DistanceUnit,
        roundTripDefault: Boolean
    ) {
        _plannerState.update { state ->
            val updatedRoute = state.activeRoute?.let { route ->
                route.copy(
                    estimatedSteps = StepCalculator.metersToSteps(route.totalWalkDistanceMeters, strideLengthCm)
                )
            }
            state.copy(
                targetSteps = dailyStepGoal.coerceIn(1000L, 100_000L),
                strideLengthCm = strideLengthCm.coerceIn(30.0, 150.0),
                preferredUnit = preferredUnit,
                roundTrip = roundTripDefault,
                activeRoute = updatedRoute
            )
        }
        saveProfilePreferences()
    }

    private fun saveProfilePreferences() {
        val state = _plannerState.value
        viewModelScope.launch {
            val result = repository.upsertProfile(
                userId = currentUserId,
                dailyStepGoal = state.targetSteps,
                strideLengthCm = state.strideLengthCm,
                preferredUnit = state.preferredUnit,
                roundTripDefault = state.roundTrip
            )
            if (result.isFailure) {
                _statusMessage.value = "Could not sync settings: ${result.exceptionOrNull()?.localizedMessage ?: "Error"}"
            }
        }
    }

    fun generateGoalReachPin(bearingDegrees: Double, directionLabel: String) {
        val state = _plannerState.value
        val dest = StepCalculator.destinationPoint(
            origin = state.origin,
            bearingDegrees = bearingDegrees,
            distanceMeters = state.mapReachRadiusMeters
        )
        computeWalkingRoute(
            destination = dest,
            destinationName = "${StepCalculator.formatSteps(state.targetSteps)} Step Point ($directionLabel)",
            placeUri = null
        )
    }

    fun computeWalkingRoute(
        destination: LatLng,
        destinationName: String,
        placeUri: String? = null
    ) {
        val state = _plannerState.value
        val origin = state.origin
        val roundTrip = state.roundTrip
        val strideCm = state.strideLengthCm

        viewModelScope.launch {
            _plannerState.update { it.copy(isComputingRoute = true, routeNotice = null) }
            try {
                if (state.isMapsKeyConfigured) {
                    val response = routesApiService.computeRoutes(
                        apiKey = BuildConfig.MAPS_API_KEY,
                        request = ComputeRoutesRequest(
                            origin = RouteWaypoint(RouteLocation(RouteLatLng(origin.latitude, origin.longitude))),
                            destination = RouteWaypoint(RouteLocation(RouteLatLng(destination.latitude, destination.longitude))),
                            travelMode = "WALK"
                        )
                    )
                    val route = response.body()?.routes?.firstOrNull()
                    val encoded = route?.polyline?.encodedPolyline
                    if (response.isSuccessful && !encoded.isNullOrBlank()) {
                        val decoded = StepCalculator.decodePolyline(encoded)
                        val oneWayDist = (route.distanceMeters ?: StepCalculator.haversineMeters(origin, destination).toInt()).toDouble()
                        val totalDist = if (roundTrip) oneWayDist * 2.0 else oneWayDist
                        val oneWaySecs = route.duration?.removeSuffix("s")?.toLongOrNull()
                        val totalMins = if (oneWaySecs != null) {
                            val rawMins = (oneWaySecs / 60.0).roundToLong().coerceAtLeast(1L)
                            if (roundTrip) rawMins * 2L else rawMins
                        } else {
                            StepCalculator.estimateWalkMinutes(totalDist)
                        }
                        val steps = StepCalculator.metersToSteps(totalDist, strideCm)
                        _plannerState.update {
                            it.copy(
                                isComputingRoute = false,
                                activeRoute = ActiveRouteState(
                                    origin = origin,
                                    destination = destination,
                                    destinationName = destinationName,
                                    polylinePoints = decoded,
                                    oneWayDistanceMeters = oneWayDist,
                                    totalWalkDistanceMeters = totalDist,
                                    estimatedDurationMinutes = totalMins,
                                    estimatedSteps = steps,
                                    roundTrip = roundTrip,
                                    streetRouted = true,
                                    placeUri = placeUri
                                )
                            )
                        }
                        return@launch
                    } else {
                        Log.w(TAG, "Routes API fallback (${response.code()}): ${response.errorBody()?.string()}")
                    }
                }

                // Fallback geodesic distance when Routes API key is missing or unavailable
                val directMeters = StepCalculator.haversineMeters(origin, destination)
                val estimatedStreetMeters = directMeters * 1.18 // realistic pedestrian street factor
                val totalDist = if (roundTrip) estimatedStreetMeters * 2.0 else estimatedStreetMeters
                val steps = StepCalculator.metersToSteps(totalDist, strideCm)
                val notice = if (!state.isMapsKeyConfigured) {
                    "Showing straight-line reach. Add MAPS_API_KEY in Secrets for street-by-street Google Maps tiles & Routes."
                } else {
                    "Street route unavailable for this pin; showing estimated pedestrian distance."
                }
                _plannerState.update {
                    it.copy(
                        isComputingRoute = false,
                        routeNotice = notice,
                        activeRoute = ActiveRouteState(
                            origin = origin,
                            destination = destination,
                            destinationName = destinationName,
                            polylinePoints = listOf(origin, destination),
                            oneWayDistanceMeters = estimatedStreetMeters,
                            totalWalkDistanceMeters = totalDist,
                            estimatedDurationMinutes = StepCalculator.estimateWalkMinutes(totalDist),
                            estimatedSteps = steps,
                            roundTrip = roundTrip,
                            streetRouted = false,
                            placeUri = placeUri
                        )
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Route calculation failed", e)
                val directMeters = StepCalculator.haversineMeters(origin, destination) * 1.18
                val totalDist = if (roundTrip) directMeters * 2.0 else directMeters
                _plannerState.update {
                    it.copy(
                        isComputingRoute = false,
                        routeNotice = "Using offline distance estimate (${e.localizedMessage ?: "network error"}).",
                        activeRoute = ActiveRouteState(
                            origin = origin,
                            destination = destination,
                            destinationName = destinationName,
                            polylinePoints = listOf(origin, destination),
                            oneWayDistanceMeters = directMeters,
                            totalWalkDistanceMeters = totalDist,
                            estimatedDurationMinutes = StepCalculator.estimateWalkMinutes(totalDist),
                            estimatedSteps = StepCalculator.metersToSteps(totalDist, strideCm),
                            roundTrip = roundTrip,
                            streetRouted = false,
                            placeUri = placeUri
                        )
                    )
                }
            }
        }
    }

    fun clearActiveRoute() {
        _plannerState.update { it.copy(activeRoute = null, routeNotice = null) }
    }

    fun discoverGroundedDestinations() {
        val state = _plannerState.value
        if (!BuildConfig.FIREBASE_CONFIGURED) {
            _groundingState.value = GroundingUiState.Error(
                "Destination suggestions need the app's Firebase + Gemini configuration. " +
                    "Tap the map to plan a route instead."
            )
            return
        }
        viewModelScope.launch {
            _groundingState.value = GroundingUiState.Loading
            try {
                val result = groundingRepository.discoverWalkingDestinations(
                    origin = state.origin,
                    targetSteps = state.targetSteps,
                    strideLengthCm = state.strideLengthCm,
                    roundTrip = state.roundTrip,
                    unit = state.preferredUnit
                )
                _groundingState.value = GroundingUiState.Success(
                    summaryText = result.summaryText,
                    destinations = result.destinations,
                    attributionNote = result.attributionNote
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Maps grounding timed out", e)
                _groundingState.value = GroundingUiState.Error("Discovery timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Maps grounding failed", e)
                _groundingState.value = GroundingUiState.Error(
                    e.localizedMessage ?: "Could not load Google Maps suggestions."
                )
            }
        }
    }

    fun saveActiveRoute() {
        val route = _plannerState.value.activeRoute ?: return
        viewModelScope.launch {
            val model = SavedWalkRoute(
                userId = currentUserId,
                title = "${StepCalculator.formatSteps(route.estimatedSteps)} Steps • ${route.destinationName}",
                destinationName = route.destinationName,
                targetSteps = route.estimatedSteps,
                routeDistanceMeters = route.totalWalkDistanceMeters,
                estimatedDurationMinutes = route.estimatedDurationMinutes,
                originLat = route.origin.latitude,
                originLng = route.origin.longitude,
                destLat = route.destination.latitude,
                destLng = route.destination.longitude,
                roundTrip = route.roundTrip,
                completed = false,
                placeUri = route.placeUri
            )
            val result = repository.saveWalkRoute(currentUserId, model)
            _statusMessage.value = if (result.isSuccess) {
                "Route saved to your Walking Log!"
            } else {
                "Failed to save route: ${result.exceptionOrNull()?.localizedMessage ?: "Error"}"
            }
        }
    }

    fun logStepsForToday(newTotalSteps: Long, note: String? = null) {
        logStepsForDate(StepCalculator.todayDateKey(), newTotalSteps, note)
    }

    fun addStepsToToday(deltaSteps: Long, currentTodaySteps: Long) {
        val updated = (currentTodaySteps + deltaSteps).coerceIn(0L, 250_000L)
        logStepsForDate(StepCalculator.todayDateKey(), updated, null)
    }

    fun logStepsForDate(dateKey: String, steps: Long, note: String? = null) {
        val state = _plannerState.value
        viewModelScope.launch {
            val result = repository.logDailySteps(
                userId = currentUserId,
                dateKey = dateKey,
                steps = steps,
                goalSteps = state.targetSteps,
                strideLengthCm = state.strideLengthCm,
                note = note
            )
            _statusMessage.value = if (result.isSuccess) {
                "Saved ${StepCalculator.formatSteps(steps)} steps for ${StepCalculator.shortDateLabel(dateKey)}"
            } else {
                "Failed to save progress: ${result.exceptionOrNull()?.localizedMessage ?: "Error"}"
            }
        }
    }

    fun toggleRouteCompleted(route: SavedWalkRoute, currentTodaySteps: Long) {
        val newCompleted = !route.completed
        viewModelScope.launch {
            val result = repository.toggleRouteCompleted(currentUserId, route.id, newCompleted)
            if (result.isSuccess && newCompleted) {
                val added = (currentTodaySteps + route.targetSteps).coerceIn(0L, 250_000L)
                repository.logDailySteps(
                    userId = currentUserId,
                    dateKey = StepCalculator.todayDateKey(),
                    steps = added,
                    goalSteps = _plannerState.value.targetSteps,
                    strideLengthCm = _plannerState.value.strideLengthCm,
                    note = "Completed ${route.destinationName}"
                )
                _statusMessage.value = "Logged +${StepCalculator.formatSteps(route.targetSteps)} steps from route!"
            } else if (result.isFailure) {
                _statusMessage.value = "Could not update route status."
            }
        }
    }

    fun deleteRoute(routeId: String) {
        viewModelScope.launch {
            val result = repository.deleteWalkRoute(currentUserId, routeId)
            if (result.isFailure) {
                _statusMessage.value = "Failed to delete route."
            }
        }
    }

    fun updateLiveSensorSteps(delta: Long) {
        _plannerState.update { it.copy(liveSessionSteps = delta.coerceAtLeast(0L)) }
    }

    private companion object {
        const val TAG = "StrideViewModel"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
