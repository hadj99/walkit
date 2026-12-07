package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.DailyProgress
import com.example.data.model.DistanceUnit
import com.example.ui.viewmodel.ChartRange
import com.example.ui.viewmodel.PlannerUiState
import com.example.ui.viewmodel.UiState
import com.example.util.StepCalculator
import kotlin.math.max

data class ChartDayPoint(
    val dateKey: String,
    val steps: Long,
    val goalSteps: Long,
    val distanceMeters: Double,
    val note: String?
)

@Composable
fun HistoryChartsScreen(
    plannerState: PlannerUiState,
    historyState: UiState<List<DailyProgress>>,
    onRangeSelected: (ChartRange) -> Unit,
    onDateSelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        when (historyState) {
            is UiState.Loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            is UiState.Error -> {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.padding(20.dp)
                ) {
                    Text(
                        text = historyState.message,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
            is UiState.Success -> {
                val logs = historyState.data
                val dateKeys = remember(plannerState.chartRange) {
                    StepCalculator.recentDateKeys(plannerState.chartRange.days)
                }
                val logByDate = remember(logs) { logs.associateBy { it.dateKey } }
                val chartPoints = remember(dateKeys, logByDate, plannerState.targetSteps, plannerState.strideLengthCm) {
                    dateKeys.map { key ->
                        val entry = logByDate[key]
                        ChartDayPoint(
                            dateKey = key,
                            steps = entry?.steps ?: 0L,
                            goalSteps = entry?.goalSteps ?: plannerState.targetSteps,
                            distanceMeters = entry?.distanceMeters
                                ?: StepCalculator.stepsToMeters(entry?.steps ?: 0L, plannerState.strideLengthCm),
                            note = entry?.note
                        )
                    }
                }

                val selectedPoint = chartPoints.firstOrNull { it.dateKey == plannerState.selectedDateKey }
                    ?: chartPoints.lastOrNull()

                val totalSteps = chartPoints.sumOf { it.steps }
                val totalDistance = chartPoints.sumOf { it.distanceMeters }
                val activeDays = chartPoints.count { it.steps > 0L }
                val avgSteps = if (activeDays > 0) totalSteps / activeDays else 0L
                val streak = remember(logs, plannerState.targetSteps) {
                    computeStreak(logs, plannerState.targetSteps)
                }

                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = 700.dp)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "Historical Tracking",
                                    style = MaterialTheme.typography.headlineMedium
                                )
                                Text(
                                    text = "Tap any bar to inspect steps & map distance",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                ChartRange.entries.forEach { range ->
                                    FilterChip(
                                        selected = plannerState.chartRange == range,
                                        onClick = { onRangeSelected(range) },
                                        label = { Text(range.label) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                        ),
                                        modifier = Modifier.testTag("chart_range_${range.days}")
                                    )
                                }
                            }
                        }
                    }

                    item {
                        StepHistoryChartCard(
                            points = chartPoints,
                            selectedPoint = selectedPoint,
                            targetSteps = plannerState.targetSteps,
                            unit = plannerState.preferredUnit,
                            onSelectPoint = { onDateSelected(it.dateKey) }
                        )
                    }

                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            KpiCard(
                                icon = Icons.AutoMirrored.Filled.DirectionsWalk,
                                label = "${plannerState.chartRange.days}D Steps",
                                value = StepCalculator.formatSteps(totalSteps),
                                modifier = Modifier.weight(1f)
                            )
                            KpiCard(
                                icon = Icons.Default.Timeline,
                                label = "Total Distance",
                                value = StepCalculator.formatDistance(totalDistance, plannerState.preferredUnit),
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            KpiCard(
                                icon = Icons.Default.LocalFireDepartment,
                                label = "Goal Streak",
                                value = "$streak ${if (streak == 1) "day" else "days"}",
                                modifier = Modifier.weight(1f)
                            )
                            KpiCard(
                                icon = Icons.Default.EmojiEvents,
                                label = "Daily Average",
                                value = StepCalculator.formatSteps(avgSteps),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    item {
                        Text(
                            text = "Daily Log Breakdown",
                            style = MaterialTheme.typography.titleLarge
                        )
                    }

                    if (logs.isEmpty()) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                shape = RoundedCornerShape(22.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(18.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Image(
                                        painter = painterResource(id = R.drawable.img_empty_history),
                                        contentDescription = "Empty walking history illustration",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(150.dp)
                                            .clip(RoundedCornerShape(16.dp))
                                    )
                                    Text(
                                        text = "Your walking chart starts today",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = "Log steps on the Daily Log tab or complete a mapped route to build your historical chart and streak.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else {
                        items(logs, key = { it.dateKey }) { log ->
                            DailyHistoryRow(log = log, unit = plannerState.preferredUnit)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepHistoryChartCard(
    points: List<ChartDayPoint>,
    selectedPoint: ChartDayPoint?,
    targetSteps: Long,
    unit: DistanceUnit,
    onSelectPoint: (ChartDayPoint) -> Unit
) {
    val barColorDefault = MaterialTheme.colorScheme.secondary
    val barColorGoalMet = MaterialTheme.colorScheme.tertiary
    val barColorSelected = MaterialTheme.colorScheme.primary
    val goalLineColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.7f)
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val trendLineColor = MaterialTheme.colorScheme.primary

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(24.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (selectedPoint != null) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = StepCalculator.shortDateLabel(selectedPoint.dateKey),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Text(
                                text = "${StepCalculator.formatSteps(selectedPoint.steps)} steps",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = StepCalculator.formatDistance(selectedPoint.distanceMeters, unit),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                            val pct = ((selectedPoint.steps * 100.0) / selectedPoint.goalSteps.coerceAtLeast(1L)).toInt()
                            Text(
                                text = "$pct% of ${StepCalculator.formatSteps(selectedPoint.goalSteps)} goal",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            val maxValue = remember(points, targetSteps) {
                max(
                    targetSteps.toFloat() * 1.15f,
                    (points.maxOfOrNull { it.steps } ?: 10_000L).toFloat() * 1.1f
                ).coerceAtLeast(1_000f)
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("history_bar_chart")
                        .pointerInput(points) {
                            detectTapGestures { offset ->
                                if (points.isNotEmpty()) {
                                    val slotWidth = size.width.toFloat() / points.size.toFloat()
                                    val idx = (offset.x / slotWidth).toInt().coerceIn(0, points.lastIndex)
                                    onSelectPoint(points[idx])
                                }
                            }
                        }
                ) {
                    val count = points.size.coerceAtLeast(1)
                    val slotWidth = size.width / count
                    val barWidth = (slotWidth * 0.56f).coerceIn(6.dp.toPx(), 28.dp.toPx())
                    val topPad = 12.dp.toPx()
                    val bottomPad = 8.dp.toPx()
                    val chartHeight = (size.height - topPad - bottomPad).coerceAtLeast(1f)

                    // Subtle horizontal grid lines
                    listOf(0.25f, 0.5f, 0.75f).forEach { fraction ->
                        val y = topPad + chartHeight * (1f - fraction)
                        drawLine(
                            color = gridColor,
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = 1.dp.toPx()
                        )
                    }

                    // Dashed goal line
                    val goalY = topPad + chartHeight * (1f - (targetSteps.toFloat() / maxValue).coerceIn(0f, 1f))
                    drawLine(
                        color = goalLineColor,
                        start = Offset(0f, goalY),
                        end = Offset(size.width, goalY),
                        strokeWidth = 2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
                    )

                    val trendPath = Path()
                    points.forEachIndexed { index, pt ->
                        val ratio = (pt.steps.toFloat() / maxValue).coerceIn(0f, 1f)
                        val barHeight = (chartHeight * ratio).coerceAtLeast(if (pt.steps > 0L) 6.dp.toPx() else 3.dp.toPx())
                        val centerX = slotWidth * index + slotWidth / 2f
                        val left = centerX - barWidth / 2f
                        val top = topPad + chartHeight - barHeight

                        val isSelected = pt.dateKey == selectedPoint?.dateKey
                        val color = when {
                            isSelected -> barColorSelected
                            pt.steps >= pt.goalSteps -> barColorGoalMet
                            else -> barColorDefault
                        }

                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(color, color.copy(alpha = 0.65f)),
                                startY = top,
                                endY = top + barHeight
                            ),
                            topLeft = Offset(left, top),
                            size = Size(barWidth, barHeight),
                            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                        )

                        if (index == 0) trendPath.moveTo(centerX, top)
                        else trendPath.lineTo(centerX, top)
                    }

                    if (points.size > 1) {
                        drawPath(
                            path = trendPath,
                            color = trendLineColor.copy(alpha = 0.45f),
                            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                }
            }

            // Bottom axis labels
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (points.size <= 7) {
                    points.forEach { pt ->
                        val isSelected = pt.dateKey == selectedPoint?.dateKey
                        Text(
                            text = StepCalculator.shortDayLabel(pt.dateKey),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    val sampleIndices = listOf(0, 7, 14, 21, points.lastIndex)
                    sampleIndices.distinct().forEach { idx ->
                        Text(
                            text = StepCalculator.shortDateLabel(points[idx].dateKey),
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
private fun KpiCard(
    icon: ImageVector,
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(18.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun DailyHistoryRow(
    log: DailyProgress,
    unit: DistanceUnit
) {
    val ratio = (log.steps.toFloat() / log.goalSteps.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
    val goalMet = log.steps >= log.goalSteps

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = StepCalculator.shortDateLabel(log.dateKey),
                        style = MaterialTheme.typography.titleMedium
                    )
                    if (!log.note.isNullOrBlank()) {
                        Text(
                            text = log.note,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "${StepCalculator.formatSteps(log.steps)} steps",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (goalMet) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${StepCalculator.formatDistance(log.distanceMeters, unit)} • ${log.caloriesBurned} kcal",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            LinearProgressIndicator(
                progress = { ratio },
                color = if (goalMet) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(4.dp))
            )
        }
    }
}

private fun computeStreak(logs: List<DailyProgress>, fallbackGoal: Long): Int {
    if (logs.isEmpty()) return 0
    val byDate = logs.associateBy { it.dateKey }
    val recent = StepCalculator.recentDateKeys(60).reversed()
    var streak = 0
    for (idx in recent.indices) {
        val entry = byDate[recent[idx]]
        if (idx == 0 && entry == null) {
            // Today might not be logged yet; check from yesterday
            continue
        }
        val goal = entry?.goalSteps ?: fallbackGoal
        if (entry != null && entry.steps >= goal) {
            streak++
        } else {
            break
        }
    }
    return streak
}
