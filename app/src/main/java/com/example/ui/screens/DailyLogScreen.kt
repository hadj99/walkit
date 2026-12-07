package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.model.DailyProgress
import com.example.data.model.SavedWalkRoute
import com.example.ui.viewmodel.PlannerUiState
import com.example.ui.viewmodel.UiState
import com.example.util.StepCalculator
import com.google.android.gms.maps.model.LatLng

@Composable
fun DailyLogScreen(
    plannerState: PlannerUiState,
    historyState: UiState<List<DailyProgress>>,
    savedRoutesState: UiState<List<SavedWalkRoute>>,
    onAddStepsToday: (Long, Long) -> Unit,
    onSetStepsForDate: (String, Long, String?) -> Unit,
    onSensorStepsUpdate: (Long) -> Unit,
    onToggleRouteCompleted: (SavedWalkRoute, Long) -> Unit,
    onOpenRouteOnMap: (LatLng, String, String?) -> Unit,
    onDeleteRoute: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val todayKey = remember { StepCalculator.todayDateKey() }
    val todayEntry = (historyState as? UiState.Success)?.data?.firstOrNull { it.dateKey == todayKey }
    val todaySteps = todayEntry?.steps ?: 0L
    val goalSteps = plannerState.targetSteps

    var showCustomLogDialog by remember { mutableStateOf(false) }
    var isSensorTracking by remember { mutableStateOf(false) }

    val sensorManager = remember(context) {
        context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    }
    val stepSensor = remember(sensorManager) {
        sensorManager?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
    }

    var hasActivityPermission by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACTIVITY_RECOGNITION
                ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val activityPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasActivityPermission = granted
        if (granted) isSensorTracking = true
    }

    DisposableEffect(isSensorTracking, hasActivityPermission, stepSensor) {
        var baseline: Float? = null
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent?) {
                val total = event?.values?.firstOrNull() ?: return
                val base = baseline ?: total
                baseline = base
                val delta = (total - base).toLong().coerceAtLeast(0L)
                onSensorStepsUpdate(delta)
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        if (isSensorTracking && hasActivityPermission && stepSensor != null && sensorManager != null) {
            sensorManager.registerListener(listener, stepSensor, SensorManager.SENSOR_DELAY_UI)
        }
        onDispose {
            sensorManager?.unregisterListener(listener)
        }
    }

    if (showCustomLogDialog) {
        LogStepsDialog(
            initialDateKey = todayKey,
            initialSteps = todaySteps,
            initialNote = todayEntry?.note.orEmpty(),
            onDismiss = { showCustomLogDialog = false },
            onSave = { dateKey, steps, note ->
                onSetStepsForDate(dateKey, steps, note)
                showCustomLogDialog = false
            }
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 700.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                TodayProgressHeroCard(
                    todayKey = todayKey,
                    todaySteps = todaySteps,
                    goalSteps = goalSteps,
                    strideCm = plannerState.strideLengthCm,
                    preferredUnit = plannerState.preferredUnit,
                    note = todayEntry?.note,
                    onEditClick = { showCustomLogDialog = true },
                    onQuickAdd = { delta -> onAddStepsToday(delta, todaySteps) }
                )
            }

            if (stepSensor != null) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = CircleShape,
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Sensors,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Live Hardware Step Counter",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = if (isSensorTracking) {
                                        "Session: +${StepCalculator.formatSteps(plannerState.liveSessionSteps)} steps detected"
                                    } else {
                                        "Count real-time steps while walking"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (isSensorTracking && plannerState.liveSessionSteps > 0L) {
                                FilledTonalButton(
                                    onClick = {
                                        onAddStepsToday(plannerState.liveSessionSteps, todaySteps)
                                        onSensorStepsUpdate(0L)
                                    },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Text("Sync")
                                }
                            } else {
                                OutlinedButton(
                                    onClick = {
                                        if (!hasActivityPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                            activityPermLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
                                        } else {
                                            isSensorTracking = !isSensorTracking
                                        }
                                    },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Text(if (isSensorTracking) "Pause" else "Start")
                                }
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Saved Walking Routes",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = "${(savedRoutesState as? UiState.Success)?.data?.size ?: 0} saved",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            when (savedRoutesState) {
                is UiState.Loading -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                }
                is UiState.Error -> {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Text(
                                text = savedRoutesState.message,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                }
                is UiState.Success -> {
                    if (savedRoutesState.data.isEmpty()) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                                shape = RoundedCornerShape(20.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Map,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(32.dp)
                                    )
                                    Text(
                                        text = "No saved routes yet",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = "Tap any destination on the Map Explorer tab and save it here to track your walks.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else {
                        items(savedRoutesState.data, key = { it.id }) { route ->
                            SavedRouteCard(
                                route = route,
                                unit = plannerState.preferredUnit,
                                onToggleCompleted = { onToggleRouteCompleted(route, todaySteps) },
                                onOpenMap = {
                                    onOpenRouteOnMap(
                                        LatLng(route.destLat, route.destLng),
                                        route.destinationName,
                                        route.placeUri
                                    )
                                },
                                onDelete = { onDeleteRoute(route.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TodayProgressHeroCard(
    todayKey: String,
    todaySteps: Long,
    goalSteps: Long,
    strideCm: Double,
    preferredUnit: com.example.data.model.DistanceUnit,
    note: String?,
    onEditClick: () -> Unit,
    onQuickAdd: (Long) -> Unit
) {
    val progressRatio = (todaySteps.toFloat() / goalSteps.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1.5f)
    val animatedProgress by animateFloatAsState(
        targetValue = progressRatio.coerceAtMost(1f),
        animationSpec = spring(stiffness = 220f),
        label = "step_ring"
    )
    val distanceMeters = StepCalculator.stepsToMeters(todaySteps, strideCm)
    val calories = StepCalculator.estimateCalories(todaySteps)
    val minutes = StepCalculator.estimateWalkMinutes(distanceMeters)

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(26.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "TODAY • ${StepCalculator.shortDateLabel(todayKey).uppercase()}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Text(
                        text = "Daily Step Progress",
                        style = MaterialTheme.typography.headlineMedium
                    )
                }
                FilledTonalButton(
                    onClick = onEditClick,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("edit_today_steps_button")
                ) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Log / Edit")
                }
            }

            val trackColor = MaterialTheme.colorScheme.surfaceVariant
            val arcColor = if (todaySteps >= goalSteps) {
                MaterialTheme.colorScheme.tertiary
            } else {
                MaterialTheme.colorScheme.secondary
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(196.dp)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val stroke = Stroke(width = 18.dp.toPx(), cap = StrokeCap.Round)
                    drawArc(
                        color = trackColor,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = stroke
                    )
                    drawArc(
                        color = arcColor,
                        startAngle = -90f,
                        sweepAngle = animatedProgress * 360f,
                        useCenter = false,
                        style = stroke
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = StepCalculator.formatSteps(todaySteps),
                        style = MaterialTheme.typography.displayMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "of ${StepCalculator.formatSteps(goalSteps)} steps",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Surface(
                        color = arcColor.copy(alpha = 0.15f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = "${(progressRatio * 100).toInt()}% goal",
                            style = MaterialTheme.typography.labelLarge,
                            color = arcColor,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                StatChip(
                    icon = Icons.AutoMirrored.Filled.DirectionsWalk,
                    label = "Distance",
                    value = StepCalculator.formatDistance(distanceMeters, preferredUnit)
                )
                StatChip(
                    icon = Icons.Default.Timer,
                    label = "Active",
                    value = StepCalculator.formatDuration(minutes)
                )
                StatChip(
                    icon = Icons.Default.LocalFireDepartment,
                    label = "Burned",
                    value = "$calories kcal"
                )
            }

            if (!note.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "\"$note\"",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(500L, 1_000L, 2_500L, 5_000L).forEach { delta ->
                    FilledTonalButton(
                        onClick = { onQuickAdd(delta) },
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("quick_add_${delta}_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                        Text(
                            text = if (delta >= 1000) "${delta / 1000}k" else "$delta",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatChip(icon: ImageVector, label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(text = value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SavedRouteCard(
    route: SavedWalkRoute,
    unit: com.example.data.model.DistanceUnit,
    onToggleCompleted: () -> Unit,
    onOpenMap: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(18.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            IconButton(
                onClick = onToggleCompleted,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = if (route.completed) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                    contentDescription = if (route.completed) "Completed" else "Mark walk completed",
                    tint = if (route.completed) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = route.destinationName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${StepCalculator.formatSteps(route.targetSteps)} steps • ${StepCalculator.formatDistance(route.routeDistanceMeters, unit)} • ${if (route.roundTrip) "Round-trip" else "One-way"}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = onOpenMap,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = Icons.Default.Map,
                    contentDescription = "Show route on map",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = "Delete saved route",
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun LogStepsDialog(
    initialDateKey: String,
    initialSteps: Long,
    initialNote: String,
    onDismiss: () -> Unit,
    onSave: (String, Long, String?) -> Unit
) {
    val recentDates = remember { StepCalculator.recentDateKeys(7).reversed() }
    var selectedDate by remember { mutableStateOf(initialDateKey) }
    var stepsText by remember { mutableStateOf(initialSteps.toString()) }
    var noteText by remember { mutableStateOf(initialNote) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log Daily Steps", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Select Date", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    recentDates.take(4).forEach { key ->
                        val selected = selectedDate == key
                        FilledTonalButton(
                            onClick = { selectedDate = key },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = if (key == initialDateKey) "Today" else StepCalculator.shortDateLabel(key),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = stepsText,
                    onValueChange = { input -> stepsText = input.filter { it.isDigit() } },
                    label = { Text("Total Steps") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("log_steps_input")
                )
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it.take(200) },
                    label = { Text("Walk Note (optional)") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val steps = (stepsText.toLongOrNull() ?: 0L).coerceIn(0L, 250_000L)
                    onSave(selectedDate, steps, noteText.takeIf { it.isNotBlank() })
                },
                modifier = Modifier.testTag("confirm_log_steps_button")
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
