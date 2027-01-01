package com.abrar.motolog.ui.destination.routeinfo

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.Umbrella
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abrar.motolog.shared.domain.model.Coordinates
import org.maplibre.compose.expressions.dsl.const
import org.maplibre.compose.layers.CircleLayer
import org.maplibre.compose.sources.GeoJsonData
import org.maplibre.compose.sources.rememberGeoJsonSource

/**
 * The route preview's fuel and weather state, provided once by the destination screen so the
 * summary card and the map can both read it without threading it through every layout.
 */
val LocalRouteInfoState = compositionLocalOf { RouteInfoUiState() }

/** Fuel stations on the preview map. Maps are always the light style, so a fixed blue reads well. */
val FuelMarkerColor = Color(0xFF1A73E8)

/** Fuel station markers for the route preview map; call it inside the map's layer content. */
@Composable
fun FuelStationLayer(points: List<Coordinates>) {
    val json = remember(points) { fuelPointsJson(points) }
    val source = rememberGeoJsonSource(GeoJsonData.JsonString(json))
    CircleLayer(
        id = "preview-fuel-stations",
        source = source,
        color = const(FuelMarkerColor),
        radius = const(5.dp),
        strokeColor = const(Color.White),
        strokeWidth = const(1.5.dp)
    )
}

internal fun fuelPointsJson(points: List<Coordinates>): String =
    points.joinToString(
        prefix = "{\"type\":\"FeatureCollection\",\"features\":[",
        postfix = "]}",
        separator = ","
    ) { "{\"type\":\"Feature\",\"properties\":{},\"geometry\":{\"type\":\"Point\",\"coordinates\":[${it.longitude},${it.latitude}]}}" }

/**
 * Fuel and weather lines for the route summary card. Shows nothing when there is nothing to say.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RouteInfoSection(
    state: RouteInfoUiState,
    modifier: Modifier = Modifier
) {
    if (state.hidden) return
    var showStations by rememberSaveable { mutableStateOf(false) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("route_info_section"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        when {
            state.needsOnlineNote -> QuietLine(
                "Fuel stations and weather need online routing (Settings › Navigation)."
            )

            state.unavailable -> QuietLine("Fuel stations and weather aren't available right now.")

            else -> {
                // Fuel
                when {
                    state.fuelLoading -> LoadingLine(Icons.Default.LocalGasStation, "Looking for fuel stations…")
                    state.fuelSummary != null -> InfoLine(
                        icon = Icons.Default.LocalGasStation,
                        iconTint = FuelMarkerColor,
                        text = state.fuelSummary,
                        onClick = if (state.stations.isNotEmpty()) ({ showStations = true }) else null,
                        modifier = Modifier.testTag("route_info_fuel")
                    )
                }
                state.rangeWarning?.let { warning ->
                    InfoLine(
                        icon = Icons.Default.Warning,
                        iconTint = MaterialTheme.colorScheme.error,
                        text = warning,
                        textColor = MaterialTheme.colorScheme.error
                    )
                }

                // Weather
                when {
                    state.weatherLoading -> LoadingLine(Icons.Default.WbSunny, "Checking the weather…")
                    state.weatherSummary != null -> {
                        val wet = state.weatherChips.any { it.rainLikely }
                        InfoLine(
                            icon = if (wet) Icons.Default.Umbrella else Icons.Default.WbSunny,
                            iconTint = if (wet) MaterialTheme.colorScheme.primary else muted,
                            text = state.weatherSummary,
                            modifier = Modifier.testTag("route_info_weather")
                        )
                        if (state.weatherChips.size > 1) WeatherChipRow(state.weatherChips)
                        Text(
                            text = "Forecast by Open-Meteo",
                            style = MaterialTheme.typography.labelSmall,
                            color = muted
                        )
                    }
                }
            }
        }
    }

    if (showStations) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
        ModalBottomSheet(
            onDismissRequest = { showStations = false },
            sheetState = sheetState
        ) {
            FuelStationList(state)
        }
    }
}

@Composable
private fun InfoLine(
    icon: ImageVector,
    iconTint: Color,
    text: String,
    modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    onClick: (() -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = if (onClick != null) 48.dp else 32.dp)
            .clip(RoundedCornerShape(8.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = textColor,
            modifier = Modifier.weight(1f)
        )
        if (onClick != null) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "Show fuel stations",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun LoadingLine(icon: ImageVector, text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 32.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
    }
}

@Composable
private fun QuietLine(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 2.dp)
    )
}

@Composable
private fun WeatherChipRow(chips: List<WeatherChip>) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        chips.forEach { chip ->
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (chip.rainLikely) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
            ) {
                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                    Text(
                        text = chip.time,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (chip.rainLikely) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = chip.place,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (chip.rainLikely) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = listOfNotNull(chip.temperature, chip.rain?.let { "rain $it" }).joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (chip.rainLikely) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun FuelStationList(state: RouteInfoUiState) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
    ) {
        Text(
            text = "Fuel stations on the way",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        state.fuelSummary?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp, bottom = 8.dp)
            )
        }
        LazyColumn(modifier = Modifier.fillMaxWidth()) {
            items(state.stations, key = { it.id }) { row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.LocalGasStation,
                        contentDescription = null,
                        tint = FuelMarkerColor,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = row.name,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = listOfNotNull(row.brand, row.detour, row.openingHours?.let { "Open $it" }).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = row.along,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            }
        }
        Text(
            text = "From OpenStreetMap. Opening hours may be out of date.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 12.dp)
        )
    }
}
