package com.example.util

import com.example.data.model.DistanceUnit
import com.google.android.gms.maps.model.LatLng
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

object StepCalculator {
    private const val EARTH_RADIUS_METERS = 6_371_000.0
    private const val AVERAGE_WALK_METERS_PER_MIN = 82.0 // ~4.92 km/h brisk walk
    private const val KCAL_PER_STEP = 0.042

    fun stepsToMeters(steps: Long, strideLengthCm: Double): Double {
        val safeSteps = steps.coerceAtLeast(0L)
        val safeStride = strideLengthCm.coerceIn(30.0, 150.0)
        return safeSteps * (safeStride / 100.0)
    }

    fun metersToSteps(meters: Double, strideLengthCm: Double): Long {
        val safeMeters = meters.coerceAtLeast(0.0)
        val safeStrideM = (strideLengthCm.coerceIn(30.0, 150.0)) / 100.0
        return (safeMeters / safeStrideM).roundToLong()
    }

    fun estimateWalkMinutes(distanceMeters: Double): Long {
        if (distanceMeters <= 0.0) return 0L
        return (distanceMeters / AVERAGE_WALK_METERS_PER_MIN).roundToLong().coerceAtLeast(1L)
    }

    fun estimateCalories(steps: Long): Long {
        return (steps.coerceAtLeast(0L) * KCAL_PER_STEP).roundToLong()
    }

    fun strideFromHeightCm(heightCm: Double): Double {
        // Standard anthropometric walking stride ~ 0.415 * height
        return (heightCm.coerceIn(120.0, 220.0) * 0.415)
    }

    fun formatSteps(steps: Long): String =
        NumberFormat.getIntegerInstance(Locale.US).format(steps)

    fun formatDistance(meters: Double, unit: DistanceUnit): String {
        return when (unit) {
            DistanceUnit.KM -> {
                val km = meters / 1000.0
                if (km >= 10.0) String.format(Locale.US, "%.1f km", km)
                else String.format(Locale.US, "%.2f km", km)
            }
            DistanceUnit.MILES -> {
                val miles = meters / 1609.344
                if (miles >= 10.0) String.format(Locale.US, "%.1f mi", miles)
                else String.format(Locale.US, "%.2f mi", miles)
            }
        }
    }

    fun formatDuration(minutes: Long): String {
        if (minutes < 60L) return "${minutes}m"
        val hrs = minutes / 60L
        val mins = minutes % 60L
        return if (mins == 0L) "${hrs}h" else "${hrs}h ${mins}m"
    }

    fun haversineMeters(a: LatLng, b: LatLng): Double {
        val dLat = Math.toRadians(b.latitude - a.latitude)
        val dLon = Math.toRadians(b.longitude - a.longitude)
        val lat1 = Math.toRadians(a.latitude)
        val lat2 = Math.toRadians(b.latitude)
        val h = sin(dLat / 2) * sin(dLat / 2) +
            cos(lat1) * cos(lat2) * sin(dLon / 2) * sin(dLon / 2)
        return 2.0 * EARTH_RADIUS_METERS * atan2(sqrt(h), sqrt(1.0 - h))
    }

    fun destinationPoint(origin: LatLng, bearingDegrees: Double, distanceMeters: Double): LatLng {
        val angularDistance = distanceMeters / EARTH_RADIUS_METERS
        val bearing = Math.toRadians(bearingDegrees)
        val lat1 = Math.toRadians(origin.latitude)
        val lon1 = Math.toRadians(origin.longitude)

        val lat2 = kotlin.math.asin(
            sin(lat1) * cos(angularDistance) +
                cos(lat1) * sin(angularDistance) * cos(bearing)
        )
        val lon2 = lon1 + atan2(
            sin(bearing) * sin(angularDistance) * cos(lat1),
            cos(angularDistance) - sin(lat1) * sin(lat2)
        )
        return LatLng(Math.toDegrees(lat2), Math.toDegrees(lon2))
    }

    fun decodePolyline(encoded: String): List<LatLng> {
        val poly = mutableListOf<LatLng>()
        var index = 0
        val len = encoded.length
        var lat = 0
        var lng = 0

        while (index < len) {
            var b: Int
            var shift = 0
            var result = 0
            do {
                b = encoded[index++].code - 63
                result = result or ((b and 0x1f) shl shift)
                shift += 5
            } while (b >= 0x20 && index < len)
            val dlat = if ((result and 1) != 0) (result shr 1).inv() else (result shr 1)
            lat += dlat

            shift = 0
            result = 0
            while (index < len) {
                b = encoded[index++].code - 63
                result = result or ((b and 0x1f) shl shift)
                shift += 5
                if (b < 0x20) break
            }
            val dlng = if ((result and 1) != 0) (result shr 1).inv() else (result shr 1)
            lng += dlng

            poly.add(LatLng(lat.toDouble() / 1E5, lng.toDouble() / 1E5))
        }
        return poly
    }

    fun todayDateKey(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return sdf.format(Calendar.getInstance().time)
    }

    fun recentDateKeys(days: Int): List<String> {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val cal = Calendar.getInstance()
        val result = mutableListOf<String>()
        cal.add(Calendar.DAY_OF_YEAR, -(days - 1))
        repeat(days) {
            result.add(sdf.format(cal.time))
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return result
    }

    fun shortDayLabel(dateKey: String): String {
        return try {
            val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val date = parser.parse(dateKey) ?: return dateKey.takeLast(2)
            SimpleDateFormat("EEE", Locale.US).format(date)
        } catch (_: Exception) {
            dateKey.takeLast(2)
        }
    }

    fun shortDateLabel(dateKey: String): String {
        return try {
            val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val date = parser.parse(dateKey) ?: return dateKey
            SimpleDateFormat("MMM d", Locale.US).format(date)
        } catch (_: Exception) {
            dateKey
        }
    }
}
