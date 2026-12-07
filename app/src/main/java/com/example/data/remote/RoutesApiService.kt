package com.example.data.remote

import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class ComputeRoutesRequest(
    val origin: RouteWaypoint,
    val destination: RouteWaypoint,
    val travelMode: String = "WALK",
    val polylineQuality: String = "OVERVIEW"
)

@JsonClass(generateAdapter = true)
data class RouteWaypoint(
    val location: RouteLocation
)

@JsonClass(generateAdapter = true)
data class RouteLocation(
    val latLng: RouteLatLng
)

@JsonClass(generateAdapter = true)
data class RouteLatLng(
    val latitude: Double,
    val longitude: Double
)

@JsonClass(generateAdapter = true)
data class ComputeRoutesResponse(
    val routes: List<ComputedRoute>? = null
)

@JsonClass(generateAdapter = true)
data class ComputedRoute(
    val distanceMeters: Int? = null,
    val duration: String? = null,
    val polyline: RoutePolyline? = null
)

@JsonClass(generateAdapter = true)
data class RoutePolyline(
    val encodedPolyline: String? = null
)

interface RoutesApiService {
    @POST("directions/v2:computeRoutes")
    suspend fun computeRoutes(
        @Header("X-Goog-Api-Key") apiKey: String,
        @Header("X-Goog-FieldMask")
        fieldMask: String = "routes.duration,routes.distanceMeters,routes.polyline.encodedPolyline",
        @Body request: ComputeRoutesRequest
    ): Response<ComputeRoutesResponse>

    companion object {
        fun create(): RoutesApiService {
            val moshi = Moshi.Builder()
                .addLast(KotlinJsonAdapterFactory())
                .build()
            val logging = HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.BASIC
            }
            val client = OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .addInterceptor(logging)
                .build()
            return Retrofit.Builder()
                .baseUrl("https://routes.googleapis.com/")
                .client(client)
                .addConverterFactory(MoshiConverterFactory.create(moshi))
                .build()
                .create(RoutesApiService::class.java)
        }
    }
}
