package com.example.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.cos
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.model.DistanceUnit
import com.example.data.model.GroundedDestination
import com.example.ui.viewmodel.GroundingUiState
import com.example.ui.viewmodel.PlannerUiState
import com.example.util.StepCalculator
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.maps.android.compose.Circle
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberCameraPositionState
import kotlin.math.roundToLong

@Composable
fun MapExplorerScreen(
    plannerState: PlannerUiState,
    groundingState: GroundingUiState,
    todaySteps: Long,
    onTargetStepsChanged: (Long) -> Unit,
    onRoundTripChanged: (Boolean) -> Unit,
    onOriginUpdated: (LatLng, String) -> Unit,
    onMapDestinationSelected: (LatLng, String, String?) -> Unit,
    onGenerateReachPin: (Double, String) -> Unit,
    onClearRoute: () -> Unit,
    onSaveRoute: () -> Unit,
    onLogRouteSteps: (Long, String) -> Unit,
    onDiscoverDestinations: () -> Unit,
    onSaveCalibration: (Long, Double, DistanceUnit, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showCalibrationDialog by remember { mutableStateOf(false) }
    var hasLocationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        )
    }

    @SuppressLint("MissingPermission")
    fun fetchCurrentLocation() {
        val client = LocationServices.getFusedLocationProviderClient(context)
        client.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, null)
            .addOnSuccessListener { loc ->
                if (loc != null) {
                    onOriginUpdated(LatLng(loc.latitude, loc.longitude), "My Current Location")
                } else {
                    client.lastLocation.addOnSuccessListener { last ->
                        if (last != null) {
                            onOriginUpdated(LatLng(last.latitude, last.longitude), "My Last Known Location")
                        }
                    }
                }
            }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val granted = perms[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        hasLocationPermission = granted
        if (granted) {
            fetchCurrentLocation()
        }
    }

    LaunchedEffect(hasLocationPermission) {
        if (hasLocationPermission) {
            fetchCurrentLocation()
        }
    }

    if (showCalibrationDialog) {
        CalibrationDialog(
            currentGoal = plannerState.targetSteps,
            currentStrideCm = plannerState.strideLengthCm,
            currentUnit = plannerState.preferredUnit,
            currentRoundTrip = plannerState.roundTrip,
            onDismiss = { showCalibrationDialog = false },
            onSave = { goal, stride, unit, roundTrip ->
                onSaveCalibration(goal, stride, unit, roundTrip)
                showCalibrationDialog = false
            }
        )
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWideLayout = maxWidth >= 780.dp

        if (isWideLayout) {
            Row(modifier = Modifier.fillMaxSize()) {
                MapCanvasSection(
                    plannerState = plannerState,
                    hasLocationPermission = hasLocationPermission,
                    onRequestLocation = {
                        if (hasLocationPermission) fetchCurrentLocation()
                        else locationPermissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_COARSE_LOCATION,
                                Manifest.permission.ACCESS_FINE_LOCATION
                            )
                        )
                    },
                    onMapClick = { latLng ->
                        onMapDestinationSelected(latLng, "Custom Map Pin", null)
                    },
                    onMapLongClick = { latLng ->
                        onOriginUpdated(latLng, "Custom Start Pin")
                    },
                    onRoundTripChanged = onRoundTripChanged,
                    modifier = Modifier
                        .weight(1.2f)
                        .fillMaxHeight()
                )
                PlannerControlsSection(
                    plannerState = plannerState,
                    groundingState = groundingState,
                    todaySteps = todaySteps,
                    onTargetStepsChanged = onTargetStepsChanged,
                    onRoundTripChanged = onRoundTripChanged,
                    onOpenCalibration = { showCalibrationDialog = true },
                    onGenerateReachPin = onGenerateReachPin,
                    onClearRoute = onClearRoute,
                    onSaveRoute = onSaveRoute,
                    onLogRouteSteps = onLogRouteSteps,
                    onDiscoverDestinations = onDiscoverDestinations,
                    onPlotGroundedDestination = { dest ->
                        dest.latLng?.let {
                            onMapDestinationSelected(it, dest.name, dest.mapsUri)
                        }
                    },
                    onOpenExternalMaps = { uri ->
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)))
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                MapCanvasSection(
                    plannerState = plannerState,
                    hasLocationPermission = hasLocationPermission,
                    onRequestLocation = {
                        if (hasLocationPermission) fetchCurrentLocation()
                        else locationPermissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_COARSE_LOCATION,
                                Manifest.permission.ACCESS_FINE_LOCATION
                            )
                        )
                    },
                    onMapClick = { latLng ->
                        onMapDestinationSelected(latLng, "Custom Map Pin", null)
                    },
                    onMapLongClick = { latLng ->
                        onOriginUpdated(latLng, "Custom Start Pin")
                    },
                    onRoundTripChanged = onRoundTripChanged,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(0.47f)
                )
                PlannerControlsSection(
                    plannerState = plannerState,
                    groundingState = groundingState,
                    todaySteps = todaySteps,
                    onTargetStepsChanged = onTargetStepsChanged,
                    onRoundTripChanged = onRoundTripChanged,
                    onOpenCalibration = { showCalibrationDialog = true },
                    onGenerateReachPin = onGenerateReachPin,
                    onClearRoute = onClearRoute,
                    onSaveRoute = onSaveRoute,
                    onLogRouteSteps = onLogRouteSteps,
                    onDiscoverDestinations = onDiscoverDestinations,
                    onPlotGroundedDestination = { dest ->
                        dest.latLng?.let {
                            onMapDestinationSelected(it, dest.name, dest.mapsUri)
                        }
                    },
                    onOpenExternalMaps = { uri ->
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)))
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(0.53f)
                )
            }
        }
    }
}

@Composable
private fun MapCanvasSection(
    plannerState: PlannerUiState,
    hasLocationPermission: Boolean,
    onRequestLocation: () -> Unit,
    onMapClick: (LatLng) -> Unit,
    onMapLongClick: (LatLng) -> Unit,
    onRoundTripChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val cameraPositionState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(plannerState.origin, 12.5f)
    }

    val originMarkerState = remember { MarkerState(position = plannerState.origin) }
    LaunchedEffect(plannerState.origin) {
        originMarkerState.position = plannerState.origin
    }

    val destMarkerState = remember { MarkerState(position = plannerState.origin) }
    LaunchedEffect(plannerState.activeRoute) {
        val route = plannerState.activeRoute
        if (route != null) {
            destMarkerState.position = route.destination
            val builder = LatLngBounds.Builder().include(route.origin).include(route.destination)
            route.polylinePoints.forEach { builder.include(it) }
            runCatching {
                cameraPositionState.animate(
                    CameraUpdateFactory.newLatLngBounds(builder.build(), 110),
                    durationMs = 550
                )
            }
        } else {
            val zoom = when {
                plannerState.mapReachRadiusMeters > 10_000 -> 11.2f
                plannerState.mapReachRadiusMeters > 5_000 -> 12.1f
                plannerState.mapReachRadiusMeters > 2_000 -> 13.0f
                else -> 14.0f
            }
            runCatching {
                cameraPositionState.animate(
                    CameraUpdateFactory.newLatLngZoom(plannerState.origin, zoom),
                    durationMs = 450
                )
            }
        }
    }

    val primaryColor = MaterialTheme.colorScheme.secondary
    val routeColor = MaterialTheme.colorScheme.primary
    val activeRoute = plannerState.activeRoute

    // Without a Maps API key the GoogleMap surface would render blank grey. Use a
    // self-contained reach canvas (radar rings + origin/destination markers) instead,
    // so tapping still plans routes in standalone builds.
    val mapAvailable = plannerState.isMapsKeyConfigured

    Box(modifier = modifier) {
        if (!mapAvailable) {
            RoutingFallbackCanvas(
                plannerState = plannerState,
                hasLocationPermission = hasLocationPermission,
                onMapClick = onMapClick,
                onMapLongClick = onMapLongClick,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("fallback_map_canvas")
            )
        } else {
        GoogleMap(
            modifier = Modifier
                .fillMaxSize()
                .testTag("google_map_canvas"),
            cameraPositionState = cameraPositionState,
            properties = MapProperties(
                isMyLocationEnabled = hasLocationPermission
            ),
            uiSettings = MapUiSettings(
                zoomControlsEnabled = false,
                myLocationButtonEnabled = false,
                compassEnabled = true
            ),
            onMapClick = onMapClick,
            onMapLongClick = onMapLongClick
        ) {
            Circle(
                center = plannerState.origin,
                radius = plannerState.mapReachRadiusMeters,
                fillColor = primaryColor.copy(alpha = 0.14f),
                strokeColor = primaryColor.copy(alpha = 0.85f),
                strokeWidth = 5f
            )

            Marker(
                state = originMarkerState,
                title = "Start Point",
                snippet = plannerState.originLabel,
                icon = BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_GREEN)
            )

            if (activeRoute != null) {
                Marker(
                    state = destMarkerState,
                    title = activeRoute.destinationName,
                    snippet = "${StepCalculator.formatSteps(activeRoute.estimatedSteps)} steps (${StepCalculator.formatDistance(activeRoute.totalWalkDistanceMeters, plannerState.preferredUnit)})",
                    icon = BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_ORANGE)
                )

                Polyline(
                    points = activeRoute.polylinePoints,
                    color = if (activeRoute.streetRouted) routeColor else MaterialTheme.colorScheme.tertiary,
                    width = 12f
                )
            }
        }
        }

        // Top Floating Telemetry HUD
        Surface(
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
            tonalElevation = 6.dp,
            shadowElevation = 6.dp,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${StepCalculator.formatSteps(plannerState.targetSteps)} STEPS ON MAP",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                            fontWeight = FontWeight.Bold
                        )
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = StepCalculator.formatDistance(
                                    plannerState.totalTargetDistanceMeters,
                                    plannerState.preferredUnit
                                ),
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            val altUnit = if (plannerState.preferredUnit == DistanceUnit.KM) {
                                DistanceUnit.MILES
                            } else {
                                DistanceUnit.KM
                            }
                            Text(
                                text = "(${StepCalculator.formatDistance(plannerState.totalTargetDistanceMeters, altUnit)})",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 2.dp)
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = if (plannerState.roundTrip) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.tertiaryContainer
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onRoundTripChanged(!plannerState.roundTrip) }
                                .minimumInteractiveComponentSize()
                                .testTag("trip_mode_toggle")
                        ) {
                            Text(
                                text = if (plannerState.roundTrip) "Round Trip" else "One Way",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (plannerState.roundTrip) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onTertiaryContainer
                                },
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }

                        Surface(
                            color = MaterialTheme.colorScheme.primary,
                            shape = CircleShape,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onRequestLocation)
                                .testTag("gps_recenter_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.MyLocation,
                                    contentDescription = "Center map on my location",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }

                Text(
                    text = if (plannerState.roundTrip) {
                        "Green ring = ${StepCalculator.formatDistance(plannerState.mapReachRadiusMeters, plannerState.preferredUnit)} out & back • Tap map to route, long-press to move start"
                    } else {
                        "Green ring = ${StepCalculator.formatDistance(plannerState.mapReachRadiusMeters, plannerState.preferredUnit)} reach • Tap map to route, long-press to move start"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                if (!plannerState.isMapsKeyConfigured) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.85f))
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Add MAPS_API_KEY in AI Studio Secrets for full map tiles & street routes.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
            }
        }

        if (plannerState.isComputingRoute) {
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(12.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text(
                        text = "Calculating real walking route...",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

/**
 * Keyless, fully-offline stand-in for the Google map: draws the step-reach rings and the
 * active route in a local metric projection. Taps/double-taps map to real lat/lng using a
 * simple equirectangular projection around the planner origin.
 */
@Composable
private fun RoutingFallbackCanvas(
    plannerState: PlannerUiState,
    hasLocationPermission: Boolean,
    onMapClick: (LatLng) -> Unit,
    onMapLongClick: (LatLng) -> Unit,
    modifier: Modifier = Modifier
) {
    val origin = plannerState.origin
    val route = plannerState.activeRoute
    val primaryColor = MaterialTheme.colorScheme.secondary
    val routeColor = MaterialTheme.colorScheme.primary
    val surfaceColor = MaterialTheme.colorScheme.surface
    val gridColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant

    // Visible half-extent in metres, padded around the reach radius.
    val halfExtent = maxOf(plannerState.mapReachRadiusMeters * 1.35, 300.0)
    val metersPerDegLat = 111_320.0
    val metersPerDegLng = 111_320.0 * cos(Math.toRadians(origin.latitude)).coerceAtLeast(0.2)

    var canvasSize by remember { mutableStateOf(Size.Zero) }

    fun screenToLatLng(offset: Offset): LatLng {
        if (canvasSize == Size.Zero) return origin
        val scaleX = (2 * halfExtent) / canvasSize.width
        val scaleY = (2 * halfExtent) / canvasSize.height
        val dxMeters = (offset.x - canvasSize.width / 2f) * scaleX
        val dyMeters = (canvasSize.height / 2f - offset.y) * scaleY
        return LatLng(
            origin.latitude + dyMeters / metersPerDegLat,
            origin.longitude + dxMeters / metersPerDegLng
        )
    }

    fun latLngToOffset(point: LatLng): Offset {
        if (canvasSize == Size.Zero) return Offset.Zero
        val dxMeters = (point.longitude - origin.longitude) * metersPerDegLng
        val dyMeters = (point.latitude - origin.latitude) * metersPerDegLat
        return Offset(
            (canvasSize.width / 2f + dxMeters / (2 * halfExtent) * canvasSize.width).toFloat(),
            (canvasSize.height / 2f - dyMeters / (2 * halfExtent) * canvasSize.height).toFloat()
        )
    }

    BoxWithConstraints(modifier = modifier) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(plannerState.origin) {
                    detectTapGestures(
                        onTap = { offset -> onMapClick(screenToLatLng(offset)) },
                        onLongPress = { offset -> onMapLongClick(screenToLatLng(offset)) }
                    )
                }
        ) {
            canvasSize = size
            drawRect(color = surfaceColor)

            // Metric grid every 100 m.
            val gridStepPx = (100.0 / (2 * halfExtent) * size.width).toFloat()
            if (gridStepPx > 18f) {
                var x = size.width / 2f % gridStepPx
                while (x <= size.width) {
                    drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.5f)
                    x += gridStepPx
                }
                var y = size.height / 2f % gridStepPx
                while (y <= size.height) {
                    drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.5f)
                    y += gridStepPx
                }
            }

            val pxPerMeter = size.width / (2 * halfExtent)
            val centre = Offset(size.width / 2f, size.height / 2f)

            // Step-reach rings.
            listOf(1.0, 0.66, 0.33).forEach { factor ->
                drawCircle(
                    color = primaryColor.copy(alpha = 0.30f),
                    radius = (plannerState.mapReachRadiusMeters * factor * pxPerMeter).toFloat(),
                    center = centre,
                    style = Stroke(width = 4f)
                )
            }
            drawCircle(
                color = primaryColor.copy(alpha = 0.10f),
                radius = (plannerState.mapReachRadiusMeters * pxPerMeter).toFloat(),
                center = centre
            )

            // Active route: dashed straight line origin -> destination.
            if (route != null) {
                val start = latLngToOffset(route.origin)
                val end = latLngToOffset(route.destination)
                drawLine(
                    color = routeColor,
                    start = start,
                    end = end,
                    strokeWidth = 10f
                )
                drawCircle(color = routeColor, radius = 16f, center = end)
                drawCircle(color = surfaceColor, radius = 8f, center = end)
            }

            // Origin dot.
            drawCircle(color = primaryColor, radius = 18f, center = centre)
            drawCircle(color = surfaceColor, radius = 9f, center = centre)
        }

        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(12.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(surfaceColor.copy(alpha = 0.88f))
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Text(
                text = "Offline reach view",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Tap to route • Long-press to move start",
                style = MaterialTheme.typography.labelSmall,
                color = labelColor
            )
        }

        Text(
            text = "No Maps API key in this build. Distances are straight-line " +
                "estimates; add MAPS_API_KEY for Google map tiles and street routing.",
            style = MaterialTheme.typography.labelSmall,
            color = labelColor,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(10.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(surfaceColor.copy(alpha = 0.9f))
                .padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun PlannerControlsSection(
    plannerState: PlannerUiState,
    groundingState: GroundingUiState,
    todaySteps: Long,
    onTargetStepsChanged: (Long) -> Unit,
    onRoundTripChanged: (Boolean) -> Unit,
    onOpenCalibration: () -> Unit,
    onGenerateReachPin: (Double, String) -> Unit,
    onClearRoute: () -> Unit,
    onSaveRoute: () -> Unit,
    onLogRouteSteps: (Long, String) -> Unit,
    onDiscoverDestinations: () -> Unit,
    onPlotGroundedDestination: (GroundedDestination) -> Unit,
    onOpenExternalMaps: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    val presets = listOf(3_000L, 5_000L, 8_000L, 10_000L, 12_000L, 15_000L)

    Column(
        modifier = modifier
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Step-to-Distance Converter Card
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(22.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Step-to-Map Calculator",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = "Stride ${plannerState.strideLengthCm.toInt()} cm • ${StepCalculator.formatDuration(plannerState.estimatedDurationMinutes)} • ~${plannerState.estimatedCalories} kcal",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onOpenCalibration,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("open_calibration_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = "Calibrate stride and units",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Slider(
                    value = plannerState.targetSteps.toFloat(),
                    onValueChange = { raw ->
                        val snapped = ((raw / 500f).roundToLong() * 500L).coerceIn(1_000L, 30_000L)
                        onTargetStepsChanged(snapped)
                    },
                    valueRange = 1_000f..30_000f,
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.secondary
                    ),
                    modifier = Modifier.testTag("step_goal_slider")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    presets.forEach { preset ->
                        val selected = plannerState.targetSteps == preset
                        FilterChip(
                            selected = selected,
                            onClick = { onTargetStepsChanged(preset) },
                            label = {
                                Text(
                                    text = "${preset / 1000}k",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier.testTag("preset_${preset}_chip")
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Text(
                    text = "Drop a ${StepCalculator.formatSteps(plannerState.targetSteps)}-step reach pin on the map:",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        0.0 to "North",
                        90.0 to "East",
                        180.0 to "South",
                        270.0 to "West"
                    ).forEach { (bearing, dir) ->
                        OutlinedButton(
                            onClick = { onGenerateReachPin(bearing, dir) },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("reach_pin_${dir.lowercase()}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Explore,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(text = dir, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                        }
                    }
                }
            }
        }

        // Active Plotted Walking Route Card
        AnimatedVisibility(visible = plannerState.activeRoute != null) {
            val route = plannerState.activeRoute
            if (route != null) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    ),
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f),
                            RoundedCornerShape(22.dp)
                        )
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Route,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = route.destinationName,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = onClearRoute,
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Clear route"
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            RouteMetricPill(
                                label = if (route.roundTrip) "ROUND-TRIP" else "ONE-WAY",
                                value = StepCalculator.formatDistance(route.totalWalkDistanceMeters, plannerState.preferredUnit)
                            )
                            RouteMetricPill(
                                label = "EST. STEPS",
                                value = StepCalculator.formatSteps(route.estimatedSteps)
                            )
                            RouteMetricPill(
                                label = "WALK TIME",
                                value = StepCalculator.formatDuration(route.estimatedDurationMinutes)
                            )
                        }

                        val diff = route.estimatedSteps - plannerState.targetSteps
                        val deltaText = when {
                            diff in -250L..250L -> "Right on your ${StepCalculator.formatSteps(plannerState.targetSteps)}-step target!"
                            diff > 0 -> "+${StepCalculator.formatSteps(diff)} steps beyond your target"
                            else -> "${StepCalculator.formatSteps(-diff)} steps short of your target"
                        }
                        Text(
                            text = deltaText,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )

                        if (!plannerState.routeNotice.isNullOrBlank()) {
                            Text(
                                text = plannerState.routeNotice,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            FilledTonalButton(
                                onClick = onSaveRoute,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("save_route_button")
                            ) {
                                Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Save Route")
                            }

                            Button(
                                onClick = {
                                    onLogRouteSteps(
                                        todaySteps + route.estimatedSteps,
                                        "Walked to ${route.destinationName}"
                                    )
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("log_route_steps_button")
                            ) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Log Walk")
                            }
                        }
                    }
                }
            }
        }

        // Gemini + Google Maps Grounding Discovery Card
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(22.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        shape = CircleShape,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Real Destinations for Your Steps",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Discover real parks & landmarks at ~${StepCalculator.formatDistance(plannerState.mapReachRadiusMeters, plannerState.preferredUnit)} away",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Button(
                    onClick = onDiscoverDestinations,
                    enabled = groundingState !is GroundingUiState.Loading,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("discover_places_button")
                ) {
                    if (groundingState is GroundingUiState.Loading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = MaterialTheme.colorScheme.onSecondary,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Searching Google Maps...")
                    } else {
                        Icon(
                            imageVector = Icons.Default.AddLocationAlt,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Find Places for ${StepCalculator.formatSteps(plannerState.targetSteps)} Steps")
                    }
                }

                when (groundingState) {
                    is GroundingUiState.Idle -> {
                        Text(
                            text = "Tap above to ask Gemini with Google Maps Grounding for real pedestrian destinations near your current map pin.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    is GroundingUiState.Loading -> Unit
                    is GroundingUiState.Error -> {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text(
                                text = groundingState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                    is GroundingUiState.Success -> {
                        if (groundingState.destinations.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                groundingState.destinations.forEach { dest ->
                                    GroundedPlaceCard(
                                        destination = dest,
                                        unit = plannerState.preferredUnit,
                                        onPlot = { onPlotGroundedDestination(dest) },
                                        onOpenMaps = { dest.mapsUri?.let(onOpenExternalMaps) }
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = groundingState.summaryText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = groundingState.attributionNote,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RouteMetricPill(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun GroundedPlaceCard(
    destination: GroundedDestination,
    unit: DistanceUnit,
    onPlot: () -> Unit,
    onOpenMaps: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Place,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = destination.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = destination.subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (destination.latLng != null) {
                    FilledTonalButton(
                        onClick = onPlot,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.AutoMirrored.Filled.DirectionsWalk, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Route on Map", style = MaterialTheme.typography.labelLarge)
                    }
                }
                if (!destination.mapsUri.isNullOrBlank()) {
                    OutlinedButton(
                        onClick = onOpenMaps,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Google Maps", style = MaterialTheme.typography.labelLarge)
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = StepCalculator.formatDistance(destination.estimatedDistanceMeters, unit),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun CalibrationDialog(
    currentGoal: Long,
    currentStrideCm: Double,
    currentUnit: DistanceUnit,
    currentRoundTrip: Boolean,
    onDismiss: () -> Unit,
    onSave: (Long, Double, DistanceUnit, Boolean) -> Unit
) {
    var goalText by remember { mutableStateOf(currentGoal.toString()) }
    var strideCm by remember { mutableDoubleStateOf(currentStrideCm) }
    var heightText by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf(currentUnit) }
    var roundTrip by remember { mutableStateOf(currentRoundTrip) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("Stride & Goal Calibration", style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = goalText,
                    onValueChange = { input -> goalText = input.filter { it.isDigit() } },
                    label = { Text("Daily Step Goal") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Column {
                    Text(
                        text = "Stride Length: ${strideCm.toInt()} cm (${String.format("%.1f", strideCm / 2.54)} in)",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Slider(
                        value = strideCm.toFloat(),
                        onValueChange = { strideCm = it.toDouble() },
                        valueRange = 45f..110f
                    )
                }

                OutlinedTextField(
                    value = heightText,
                    onValueChange = { input ->
                        val filtered = input.filter { it.isDigit() }
                        heightText = filtered
                        filtered.toDoubleOrNull()?.takeIf { it in 120.0..220.0 }?.let { h ->
                            strideCm = StepCalculator.strideFromHeightCm(h)
                        }
                    },
                    label = { Text("Or estimate from height (cm, e.g. 175)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Distance Unit", style = MaterialTheme.typography.bodyLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DistanceUnit.entries.forEach { option ->
                            FilterChip(
                                selected = unit == option,
                                onClick = { unit = option },
                                label = { Text(option.name) }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Round-trip map reach by default", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = roundTrip, onCheckedChange = { roundTrip = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val goal = (goalText.toLongOrNull() ?: currentGoal).coerceIn(1000L, 100_000L)
                    onSave(goal, strideCm, unit, roundTrip)
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
