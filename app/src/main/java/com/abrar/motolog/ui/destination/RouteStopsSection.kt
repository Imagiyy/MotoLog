package com.abrar.motolog.ui.destination

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abrar.motolog.shared.domain.model.Destination
import com.abrar.motolog.shared.domain.model.PlannedRoute
import com.abrar.motolog.ui.theme.ThemeColors
import java.util.Locale

/** What the stop list on the route preview can do. */
data class RouteStopActions(
    val onAddStop: () -> Unit = {},
    val onCancelAddStop: () -> Unit = {},
    val onMoveStopUp: (Int) -> Unit = {},
    val onMoveStopDown: (Int) -> Unit = {},
    val onRemoveStop: (Int) -> Unit = {}
)

/** "Start: My location → Stop 1 → Stop 2 → Destination". */
internal fun routeStopsSummary(stopCount: Int): String =
    (listOf("Start: My location") + (1..stopCount).map { "Stop $it" } + "Destination").joinToString(" → ")

/**
 * Stops between the start and the destination: a one-line overview, one row per stop with
 * up / down / remove buttons (glove-sized, no dragging), and "Add stop".
 */
@Composable
internal fun RouteStopsEditor(
    stops: List<Destination>,
    canAddStop: Boolean,
    palette: ThemeColors,
    actions: RouteStopActions,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (stops.isNotEmpty()) {
            Text(
                text = routeStopsSummary(stops.size),
                style = MaterialTheme.typography.bodySmall,
                color = palette.mutedText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            stops.forEachIndexed { index, stop ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(palette.accentContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${index + 1}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = palette.onAccentContainer
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stop.displayName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { actions.onMoveStopUp(index) },
                        enabled = index > 0,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Move Stop ${index + 1} earlier")
                    }
                    IconButton(
                        onClick = { actions.onMoveStopDown(index) },
                        enabled = index < stops.lastIndex,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Move Stop ${index + 1} later")
                    }
                    IconButton(
                        onClick = { actions.onRemoveStop(index) },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Remove Stop ${index + 1}")
                    }
                }
            }
        }
        if (canAddStop) {
            OutlinedButton(
                onClick = actions.onAddStop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Add stop")
            }
        } else if (stops.size >= DestinationUiState.MAX_STOPS) {
            Text(
                text = "Up to ${DestinationUiState.MAX_STOPS} stops",
                style = MaterialTheme.typography.bodySmall,
                color = palette.mutedText
            )
        }
    }
}

/** Distance and time of each leg: "To Stop 1 · 12.3 km · 18 min", ..., "To destination · ...". */
@Composable
internal fun RouteLegsSummary(
    route: PlannedRoute,
    useMetricUnits: Boolean,
    palette: ThemeColors,
    modifier: Modifier = Modifier
) {
    if (route.legs.size < 2) return
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        route.legs.forEachIndexed { i, leg ->
            val target = route.stops.getOrNull(i)?.label ?: if (i == route.legs.lastIndex) "destination" else "Stop ${i + 1}"
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "To $target",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.onSurface
                )
                Text(
                    text = "${formatLegDistance(leg.distanceMeters, useMetricUnits)} · ${formatLegDuration(leg.durationSeconds)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.mutedText
                )
            }
        }
    }
}

internal fun formatLegDistance(meters: Double, metric: Boolean): String =
    if (metric) String.format(Locale.US, "%.1f km", meters / 1000.0)
    else String.format(Locale.US, "%.1f mi", meters / 1609.344)

internal fun formatLegDuration(seconds: Long): String {
    val minutes = ((seconds + 30) / 60).coerceAtLeast(1)
    return if (minutes >= 60) "${minutes / 60} h ${minutes % 60} min" else "$minutes min"
}
