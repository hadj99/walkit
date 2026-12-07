package com.example.data.model

import androidx.annotation.Keep
import com.google.android.gms.maps.model.LatLng
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class DistanceUnit(val label: String) {
    KM("km"),
    MILES("mi");

    companion object {
        fun fromRaw(raw: String?): DistanceUnit =
            entries.firstOrNull { it.name == raw } ?: KM
    }
}

@Keep
@IgnoreExtraProperties
data class UserStrideProfile(
    val userId: String = "",
    val dailyStepGoal: Long = 10_000L,
    val strideLengthCm: Double = 76.2,
    val preferredUnit: String = DistanceUnit.KM.name,
    val roundTripDefault: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DailyProgress(
    @DocumentId val id: String = "",
    val userId: String = "",
    val dateKey: String = "",
    val steps: Long = 0L,
    val goalSteps: Long = 10_000L,
    val distanceMeters: Double = 0.0,
    val caloriesBurned: Long = 0L,
    val activeMinutes: Long = 0L,
    val note: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SavedWalkRoute(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val destinationName: String = "",
    val targetSteps: Long = 10_000L,
    val routeDistanceMeters: Double = 0.0,
    val estimatedDurationMinutes: Long = 0L,
    val originLat: Double = 0.0,
    val originLng: Double = 0.0,
    val destLat: Double = 0.0,
    val destLng: Double = 0.0,
    val roundTrip: Boolean = true,
    val completed: Boolean = false,
    val placeUri: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class GroundedDestination(
    val name: String,
    val subtitle: String,
    val placeId: String?,
    val mapsUri: String?,
    val latLng: LatLng?,
    val estimatedDistanceMeters: Double,
    val estimatedSteps: Long
)

data class ActiveRouteState(
    val origin: LatLng,
    val destination: LatLng,
    val destinationName: String,
    val polylinePoints: List<LatLng>,
    val oneWayDistanceMeters: Double,
    val totalWalkDistanceMeters: Double,
    val estimatedDurationMinutes: Long,
    val estimatedSteps: Long,
    val roundTrip: Boolean,
    val streetRouted: Boolean,
    val placeUri: String? = null
)
