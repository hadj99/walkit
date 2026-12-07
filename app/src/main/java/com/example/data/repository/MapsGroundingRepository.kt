package com.example.data.repository

import android.util.Log
import com.example.data.model.DistanceUnit
import com.example.data.model.GroundedDestination
import com.example.util.StepCalculator
import com.google.android.gms.maps.model.LatLng
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.ToolConfig
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.retrievalConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import java.util.Locale

data class GroundingDiscoveryResult(
    val summaryText: String,
    val destinations: List<GroundedDestination>,
    val attributionNote: String
)

class MapsGroundingRepository {

    private fun buildModel(
        modelName: String,
        level: ThinkingLevel,
        origin: LatLng
    ): GenerativeModel {
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            tools = listOf(Tool.googleMaps()),
            toolConfig = ToolConfig(
                retrievalConfig = retrievalConfig {
                    latLng = com.google.firebase.ai.type.LatLng(
                        latitude = origin.latitude,
                        longitude = origin.longitude
                    )
                    languageCode = Locale.getDefault().toLanguageTag()
                }
            ),
            systemInstruction = content {
                text(
                    "You are an expert walking route scout grounded in Google Maps. " +
                        "Suggest real, pedestrian-friendly parks, waterfronts, trails, landmarks, or neighborhoods " +
                        "near the requested distance from the user's starting coordinates. " +
                        "Be concise, factual, and helpful."
                )
            }
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        origin: LatLng,
        block: suspend (GenerativeModel) -> T
    ): T {
        val primary by lazy {
            buildModel("gemini-4-hydrogen", ThinkingLevel.LOW, origin)
        }
        val fallback by lazy {
            buildModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, origin)
        }
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun discoverWalkingDestinations(
        origin: LatLng,
        targetSteps: Long,
        strideLengthCm: Double,
        roundTrip: Boolean,
        unit: DistanceUnit
    ): GroundingDiscoveryResult {
        val totalDistanceMeters = StepCalculator.stepsToMeters(targetSteps, strideLengthCm)
        val oneWayMeters = if (roundTrip) totalDistanceMeters / 2.0 else totalDistanceMeters
        val oneWayLabel = StepCalculator.formatDistance(oneWayMeters, unit)
        val totalLabel = StepCalculator.formatDistance(totalDistanceMeters, unit)
        val tripType = if (roundTrip) "round-trip (out and back)" else "one-way"

        val prompt = """
            I am starting near coordinates (${String.format(Locale.US, "%.5f", origin.latitude)}, ${String.format(Locale.US, "%.5f", origin.longitude)})
            and want to walk ${StepCalculator.formatSteps(targetSteps)} steps ($totalLabel total, $tripType).
            Find 4 real, notable walking destinations (parks, scenic paths, plazas, waterfronts, or landmarks)
            that are approximately $oneWayLabel away from my starting point.
            For each place, write one short line in this exact format:
            - Place Name | ~distance | short pedestrian highlight | (lat, lng)
            Keep the total response under 160 words.
        """.trimIndent()

        val response = runWithFallback(origin) { model ->
            model.generateContent(prompt)
        }

        val rawText = response.text?.trim().orEmpty()
        if (rawText.isBlank()) {
            throw IllegalStateException("Gemini returned an empty response.")
        }

        val candidate = response.candidates.firstOrNull()
        val groundingChunks = candidate?.groundingMetadata?.groundingChunks
            ?.mapNotNull { it.maps }
            .orEmpty()

        val parsedLines = parseStructuredLines(rawText, oneWayMeters, targetSteps, roundTrip)
        val mergedDestinations = if (groundingChunks.isNotEmpty()) {
            groundingChunks.mapIndexed { idx, chunk ->
                val chunkTitle = chunk.title.orEmpty()
                val matchedLine = if (chunkTitle.isNotBlank()) {
                    parsedLines.firstOrNull {
                        it.name.contains(chunkTitle, ignoreCase = true) ||
                            chunkTitle.contains(it.name, ignoreCase = true)
                    }
                } else {
                    null
                } ?: parsedLines.getOrNull(idx)

                GroundedDestination(
                    name = chunkTitle.ifBlank { matchedLine?.name ?: "Walking Destination" },
                    subtitle = matchedLine?.subtitle ?: "Grounded via Google Maps",
                    placeId = chunk.placeId?.takeIf { it.isNotBlank() },
                    mapsUri = chunk.uri?.takeIf { it.isNotBlank() },
                    latLng = matchedLine?.latLng,
                    estimatedDistanceMeters = matchedLine?.estimatedDistanceMeters ?: oneWayMeters,
                    estimatedSteps = matchedLine?.estimatedSteps ?: targetSteps
                )
            }
        } else {
            parsedLines
        }

        return GroundingDiscoveryResult(
            summaryText = rawText,
            destinations = mergedDestinations,
            attributionNote = "Powered by Gemini with Google Maps Grounding"
        )
    }

    private fun parseStructuredLines(
        text: String,
        fallbackOneWayMeters: Double,
        targetSteps: Long,
        roundTrip: Boolean
    ): List<GroundedDestination> {
        val coordRegex = Regex("\\((-?\\d+(?:\\.\\d+)?)\\s*,\\s*(-?\\d+(?:\\.\\d+)?)\\)")
        return text.lines()
            .map { it.trim().removePrefix("-").removePrefix("*").trim() }
            .filter { it.contains("|") }
            .mapNotNull { line ->
                val parts = line.split("|").map { it.trim() }
                if (parts.isEmpty() || parts[0].isBlank()) return@mapNotNull null
                val name = parts[0].replace(Regex("^\\d+\\.\\s*"), "").trim()
                val subtitle = parts.getOrNull(2).orEmpty().ifBlank { parts.getOrNull(1).orEmpty() }
                val coordMatch = coordRegex.find(line)
                val latLng = if (coordMatch != null) {
                    val lat = coordMatch.groupValues[1].toDoubleOrNull()
                    val lng = coordMatch.groupValues[2].toDoubleOrNull()
                    if (lat != null && lng != null && lat in -90.0..90.0 && lng in -180.0..180.0) {
                        LatLng(lat, lng)
                    } else null
                } else null

                val totalMeters = if (roundTrip) fallbackOneWayMeters * 2.0 else fallbackOneWayMeters
                GroundedDestination(
                    name = name,
                    subtitle = subtitle.ifBlank { "Pedestrian destination" },
                    placeId = null,
                    mapsUri = null,
                    latLng = latLng,
                    estimatedDistanceMeters = totalMeters,
                    estimatedSteps = targetSteps
                )
            }
    }

    private companion object {
        const val TAG = "MapsGroundingRepo"
        const val PRIMARY_TIMEOUT_MS = 25_000L
        const val FALLBACK_TIMEOUT_MS = 35_000L
        val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
            "unavailable",
            "overloaded",
            "high demand",
            "resource exhausted",
            "resource_exhausted",
            "quota",
            "rate limit",
            "too many requests",
            "deadline exceeded"
        )
    }
}
