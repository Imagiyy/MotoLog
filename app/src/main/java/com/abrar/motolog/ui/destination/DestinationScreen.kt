package com.abrar.motolog.ui.destination

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.TwoWheeler
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.abrar.motolog.data.map.MapSupport
import com.abrar.motolog.shared.domain.engine.RideCalculator
import com.abrar.motolog.shared.domain.engine.UnitConverter
import com.abrar.motolog.shared.domain.map.MapStyleProvider
import com.abrar.motolog.shared.domain.model.Destination
import com.abrar.motolog.shared.domain.model.LocationPoint
import com.abrar.motolog.shared.domain.model.PlannedRoute
import com.abrar.motolog.shared.domain.model.RouteAvoidance
import com.abrar.motolog.shared.domain.model.RouteProfile
import com.abrar.motolog.ui.theme.MotoLogTelemetryTypography
import com.abrar.motolog.ui.theme.ThemeColors
import com.abrar.motolog.ui.theme.motoColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.maplibre.compose.camera.CameraAnimation
import org.maplibre.compose.camera.CameraPosition
import org.maplibre.compose.expressions.dsl.const
import org.maplibre.compose.layers.CircleLayer
import org.maplibre.compose.layers.LineLayer
import org.maplibre.compose.map.AndroidRenderMode
import org.maplibre.compose.map.MapUiOptions
import org.maplibre.compose.map.MaplibreMap
import org.maplibre.compose.map.rememberMapState
import org.maplibre.compose.map.renderMode
import org.maplibre.compose.sources.GeoJsonData
import org.maplibre.compose.sources.rememberGeoJsonSource
import org.maplibre.compose.style.BaseStyle
import org.maplibre.spatialk.geojson.BoundingBox
import org.maplibre.spatialk.geojson.Position
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun DestinationScreen(
    onNavigateBack: () -> Unit,
    onNavigationStarted: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DestinationViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = MaterialTheme.motoColors
    val isDarkMap = !palette.isLight

    LaunchedEffect(uiState.navigationStarted) {
        if (uiState.navigationStarted) {
            viewModel.onNavigationHandled()
            onNavigationStarted()
        }
    }

    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background)
            .statusBarsPadding()
    ) {
        if (isLandscape) {
            DestinationLandscapeLayout(
                uiState = uiState,
                palette = palette,
                mapStyleProvider = viewModel.mapStyleProvider,
                isDarkMap = isDarkMap,
                onNavigateBack = onNavigateBack,
                onSearchQueryChanged = viewModel::onSearchQueryChanged,
                onSelectDestination = viewModel::selectDestination,
                onClearSelectedDestination = viewModel::clearSelectedDestination,
                onToggleFavorite = viewModel::toggleFavorite,
                onSetTravelProfile = viewModel::setTravelProfile,
                onToggleAvoidance = viewModel::toggleAvoidance,
                onSelectRouteAlternative = viewModel::selectRouteAlternative,
                onToggleMapPinMode = viewModel::setMapPinMode,
                onConfirmMapPin = viewModel::confirmMapPinDestination,
                onSaveApiKey = viewModel::saveRoutingApiKey,
                onSwitchToKeylessMode = viewModel::switchToKeylessMode,
                onStartNavigation = viewModel::startNavigation,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            DestinationPortraitLayout(
                uiState = uiState,
                palette = palette,
                mapStyleProvider = viewModel.mapStyleProvider,
                isDarkMap = isDarkMap,
                onNavigateBack = onNavigateBack,
                onSearchQueryChanged = viewModel::onSearchQueryChanged,
                onSelectDestination = viewModel::selectDestination,
                onClearSelectedDestination = viewModel::clearSelectedDestination,
                onToggleFavorite = viewModel::toggleFavorite,
                onSetTravelProfile = viewModel::setTravelProfile,
                onToggleAvoidance = viewModel::toggleAvoidance,
                onSelectRouteAlternative = viewModel::selectRouteAlternative,
                onToggleMapPinMode = viewModel::setMapPinMode,
                onConfirmMapPin = viewModel::confirmMapPinDestination,
                onSaveApiKey = viewModel::saveRoutingApiKey,
                onSwitchToKeylessMode = viewModel::switchToKeylessMode,
                onStartNavigation = viewModel::startNavigation,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun DestinationPortraitLayout(
    uiState: DestinationUiState,
    palette: ThemeColors,
    mapStyleProvider: MapStyleProvider?,
    isDarkMap: Boolean,
    onNavigateBack: () -> Unit,
    onSearchQueryChanged: (String) -> Unit,
    onSelectDestination: (Destination) -> Unit,
    onClearSelectedDestination: () -> Unit,
    onToggleFavorite: (Destination) -> Unit,
    onSetTravelProfile: (RouteProfile) -> Unit,
    onToggleAvoidance: (RouteAvoidance) -> Unit,
    onSelectRouteAlternative: (Int) -> Unit,
    onToggleMapPinMode: (Boolean) -> Unit,
    onConfirmMapPin: (Double, Double) -> Unit,
    onSaveApiKey: (String) -> Unit,
    onSwitchToKeylessMode: () -> Unit,
    onStartNavigation: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showApiKeyInput by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize()) {
        // Cockpit Header Bar
        DestinationTopBar(
            title = if (uiState.isMapPinMode) "Select pin on map" else "Destination & route",
            isMapPinMode = uiState.isMapPinMode,
            palette = palette,
            onNavigateBack = {
                if (uiState.isMapPinMode) {
                    onToggleMapPinMode(false)
                } else if (uiState.selectedDestination != null) {
                    onClearSelectedDestination()
                } else {
                    onNavigateBack()
                }
            },
            onToggleMapPinMode = { onToggleMapPinMode(!uiState.isMapPinMode) }
        )

        // Compact Routing Setup / Error Banner (keeps search viewport clear)
        DestinationSetupAndErrorBanner(
            isApiKeyMissing = uiState.isApiKeyMissing,
            showApiKeyInput = showApiKeyInput,
            errorMessage = uiState.errorMessage,
            palette = palette,
            onExpandApiKeyInput = { showApiKeyInput = true },
            onSaveApiKey = { key ->
                onSaveApiKey(key)
                showApiKeyInput = false
            },
            onSwitchToKeylessMode = {
                onSwitchToKeylessMode()
                showApiKeyInput = false
            },
            onDismissApiKeyInput = { showApiKeyInput = false },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 4.dp)
        )

        when {
            // MAP PIN SELECTION MODE
            uiState.isMapPinMode -> {
                MapPinPickerView(
                    currentLocation = uiState.currentLocation,
                    mapStyleProvider = mapStyleProvider,
                    isDarkMap = isDarkMap,
                    palette = palette,
                    isReverseGeocoding = uiState.isReverseGeocoding,
                    onConfirmLocation = onConfirmMapPin,
                    onCancel = { onToggleMapPinMode(false) },
                    modifier = Modifier.fillMaxSize()
                )
            }

            // ROUTE PREVIEW MODE (Destination Selected)
            uiState.selectedDestination != null -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Map Preview on Top (fills flexible height)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        RoutePreviewMapView(
                            currentLocation = uiState.currentLocation,
                            selectedRoute = uiState.selectedRoute,
                            destination = uiState.selectedDestination,
                            mapStyleProvider = mapStyleProvider,
                            isDarkMap = isDarkMap,
                            palette = palette,
                            modifier = Modifier.fillMaxSize()
                        )

                        // Clear destination button over map (>= 48dp glove hit target)
                        Surface(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(12.dp)
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable { onClearSelectedDestination() },
                            color = palette.surface
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Clear Destination",
                                    tint = palette.onSurface,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }

                    // Route Summary and Actions Card at Bottom
                    RouteSummaryCockpitCard(
                        uiState = uiState,
                        palette = palette,
                        onSetTravelProfile = onSetTravelProfile,
                        onToggleAvoidance = onToggleAvoidance,
                        onSelectAlternative = onSelectRouteAlternative,
                        onStartNavigation = onStartNavigation,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp)
                    )
                }
            }

            // SEARCH & FAVORITES MODE
            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp)
                ) {
                    // Search Bar
                    DestinationSearchBar(
                        query = uiState.searchQuery,
                        isSearching = uiState.isSearching,
                        palette = palette,
                        onQueryChanged = onSearchQueryChanged,
                        onClearQuery = { onSearchQueryChanged("") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                    )

                    // Pin on Map button row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = { onToggleMapPinMode(true) },
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.surfaceVariant,
                                contentColor = palette.accent
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Default.Place,
                                contentDescription = "Pick on Map",
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Pick pin on map",
                                style = MotoLogTelemetryTypography.midRideAction
                            )
                        }
                    }

                    // Saved & Favorite Destinations Chips
                    if (uiState.savedDestinations.isNotEmpty() && uiState.searchQuery.isBlank()) {
                        Text(
                            text = "Saved destinations",
                            style = MaterialTheme.typography.labelLarge,
                            color = palette.mutedText,
                            modifier = Modifier.padding(top = 8.dp, bottom = 6.dp)
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            uiState.savedDestinations.forEach { dest ->
                                Surface(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(20.dp))
                                        .clickable { onSelectDestination(dest) },
                                    color = palette.surface
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Star,
                                            contentDescription = "Saved",
                                            tint = palette.accent,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = dest.displayName,
                                            color = palette.onSurface,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                    }

                    // Search Results List
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        contentPadding = PaddingValues(bottom = 16.dp)
                    ) {
                        items(uiState.searchResults, key = { it.id }) { destination ->
                            val isFavorite = uiState.savedDestinations.any { it.id == destination.id }
                            DestinationSearchResultItem(
                                destination = destination,
                                currentLocation = uiState.currentLocation,
                                useMetricUnits = uiState.useMetricUnits,
                                isFavorite = isFavorite,
                                palette = palette,
                                onSelect = { onSelectDestination(destination) },
                                onToggleFavorite = { onToggleFavorite(destination) }
                            )
                        }

                        if (uiState.searchResults.isEmpty() && uiState.searchQuery.isNotBlank() && !uiState.isSearching) {
                            item {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(32.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "No destinations found for \"${uiState.searchQuery}\"",
                                        color = palette.mutedText,
                                        style = MaterialTheme.typography.bodyMedium,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DestinationLandscapeLayout(
    uiState: DestinationUiState,
    palette: ThemeColors,
    mapStyleProvider: MapStyleProvider?,
    isDarkMap: Boolean,
    onNavigateBack: () -> Unit,
    onSearchQueryChanged: (String) -> Unit,
    onSelectDestination: (Destination) -> Unit,
    onClearSelectedDestination: () -> Unit,
    onToggleFavorite: (Destination) -> Unit,
    onSetTravelProfile: (RouteProfile) -> Unit,
    onToggleAvoidance: (RouteAvoidance) -> Unit,
    onSelectRouteAlternative: (Int) -> Unit,
    onToggleMapPinMode: (Boolean) -> Unit,
    onConfirmMapPin: (Double, Double) -> Unit,
    onSaveApiKey: (String) -> Unit,
    onSwitchToKeylessMode: () -> Unit,
    onStartNavigation: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showApiKeyInput by remember { mutableStateOf(false) }

    Row(modifier = modifier.fillMaxSize()) {
        // Left Half: Map View (either pin picker or route preview)
        Box(
            modifier = Modifier
                .weight(1.2f)
                .fillMaxHeight()
        ) {
            if (uiState.isMapPinMode) {
                MapPinPickerView(
                    currentLocation = uiState.currentLocation,
                    mapStyleProvider = mapStyleProvider,
                    isDarkMap = isDarkMap,
                    palette = palette,
                    isReverseGeocoding = uiState.isReverseGeocoding,
                    onConfirmLocation = onConfirmMapPin,
                    onCancel = { onToggleMapPinMode(false) },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                RoutePreviewMapView(
                    currentLocation = uiState.currentLocation,
                    selectedRoute = uiState.selectedRoute,
                    destination = uiState.selectedDestination,
                    mapStyleProvider = mapStyleProvider,
                    isDarkMap = isDarkMap,
                    palette = palette,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // Right Half: Controls, Search, Route Info
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .background(palette.surface)
                .padding(14.dp)
                .verticalScroll(rememberScrollState())
        ) {
            DestinationTopBar(
                title = if (uiState.selectedDestination != null) "Route preview" else "Search destination",
                isMapPinMode = uiState.isMapPinMode,
                palette = palette,
                onNavigateBack = {
                    if (uiState.isMapPinMode) {
                        onToggleMapPinMode(false)
                    } else if (uiState.selectedDestination != null) {
                        onClearSelectedDestination()
                    } else {
                        onNavigateBack()
                    }
                },
                onToggleMapPinMode = { onToggleMapPinMode(!uiState.isMapPinMode) }
            )

            // Compact Routing Setup / Error Banner (keeps search viewport clear)
            DestinationSetupAndErrorBanner(
                isApiKeyMissing = uiState.isApiKeyMissing,
                showApiKeyInput = showApiKeyInput,
                errorMessage = uiState.errorMessage,
                palette = palette,
                onExpandApiKeyInput = { showApiKeyInput = true },
                onSaveApiKey = { key ->
                    onSaveApiKey(key)
                    showApiKeyInput = false
                },
                onSwitchToKeylessMode = {
                    onSwitchToKeylessMode()
                    showApiKeyInput = false
                },
                onDismissApiKeyInput = { showApiKeyInput = false },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
            )

            Spacer(Modifier.height(8.dp))

            if (uiState.selectedDestination != null) {
                RouteSummaryCockpitCard(
                    uiState = uiState,
                    palette = palette,
                    onSetTravelProfile = onSetTravelProfile,
                    onToggleAvoidance = onToggleAvoidance,
                    onSelectAlternative = onSelectRouteAlternative,
                    onStartNavigation = onStartNavigation,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                DestinationSearchBar(
                    query = uiState.searchQuery,
                    isSearching = uiState.isSearching,
                    palette = palette,
                    onQueryChanged = onSearchQueryChanged,
                    onClearQuery = { onSearchQueryChanged("") },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(8.dp))

                Button(
                    onClick = { onToggleMapPinMode(true) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.surfaceVariant,
                        contentColor = palette.accent
                    )
                ) {
                    Icon(imageVector = Icons.Default.Place, contentDescription = "Pick Pin")
                    Spacer(Modifier.width(8.dp))
                    Text("Choose pin on map", style = MotoLogTelemetryTypography.midRideAction)
                }

                Spacer(Modifier.height(10.dp))

                uiState.searchResults.forEach { destination ->
                    val isFavorite = uiState.savedDestinations.any { it.id == destination.id }
                    DestinationSearchResultItem(
                        destination = destination,
                        currentLocation = uiState.currentLocation,
                        useMetricUnits = uiState.useMetricUnits,
                        isFavorite = isFavorite,
                        palette = palette,
                        onSelect = { onSelectDestination(destination) },
                        onToggleFavorite = { onToggleFavorite(destination) }
                    )
                    Spacer(Modifier.height(6.dp))
                }
            }
        }
    }
}

@Composable
private fun DestinationTopBar(
    title: String,
    isMapPinMode: Boolean,
    palette: ThemeColors,
    onNavigateBack: () -> Unit,
    onToggleMapPinMode: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onNavigateBack,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = palette.accent
                )
            }
            Text(
                text = title,
                color = palette.onSurface,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }

        IconButton(
            onClick = onToggleMapPinMode,
            modifier = Modifier.size(48.dp)
        ) {
            Icon(
                imageVector = if (isMapPinMode) Icons.Default.Search else Icons.Default.Map,
                contentDescription = if (isMapPinMode) "Switch to Search" else "Switch to Map Pin",
                tint = palette.accent
            )
        }
    }
}

@Composable
private fun DestinationSearchBar(
    query: String,
    isSearching: Boolean,
    palette: ThemeColors,
    onQueryChanged: (String) -> Unit,
    onClearQuery: () -> Unit,
    modifier: Modifier = Modifier
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    Surface(
        modifier = modifier.clip(RoundedCornerShape(12.dp)),
        shape = RoundedCornerShape(12.dp),
        color = palette.surface,
        shadowElevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = "Search",
                tint = palette.accent,
                modifier = Modifier.size(20.dp)
            )

            OutlinedTextField(
                value = query,
                onValueChange = onQueryChanged,
                placeholder = {
                    Text(
                        text = "Search address, city, or landmark...",
                        color = palette.mutedText,
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                modifier = Modifier.weight(1f),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        keyboardController?.hide()
                        focusManager.clearFocus()
                    }
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent,
                    focusedTextColor = palette.onSurface,
                    unfocusedTextColor = palette.onSurface,
                    cursorColor = palette.accent
                )
            )

            if (isSearching) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = palette.accent,
                    strokeWidth = 2.dp
                )
            } else if (query.isNotBlank()) {
                IconButton(
                    onClick = onClearQuery,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Clear,
                        contentDescription = "Clear",
                        tint = palette.mutedText,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun DestinationSearchResultItem(
    destination: Destination,
    currentLocation: LocationPoint?,
    useMetricUnits: Boolean,
    isFavorite: Boolean,
    palette: ThemeColors,
    onSelect: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val distanceDisplay = remember(destination, currentLocation, useMetricUnits) {
        val distMeters = destination.roadDistanceMeters ?: if (currentLocation != null) {
            RideCalculator.haversineDistanceMeters(
                lat1 = currentLocation.latitude,
                lon1 = currentLocation.longitude,
                lat2 = destination.latitude,
                lon2 = destination.longitude
            )
        } else {
            null
        }

        if (distMeters != null) {
            if (useMetricUnits) {
                if (distMeters >= 1000) {
                    String.format(Locale.US, "%.1f km", distMeters / 1000.0)
                } else {
                    String.format(Locale.US, "%d m", distMeters.roundToInt())
                }
            } else {
                val miles = distMeters / 1609.344
                String.format(Locale.US, "%.1f mi", miles)
            }
        } else {
            null
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onSelect()
            },
        shape = RoundedCornerShape(12.dp),
        color = palette.surface
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(palette.accentContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Place,
                    contentDescription = null,
                    tint = palette.onAccentContainer,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = destination.displayName,
                    color = palette.onSurface,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (destination.roadDistanceMeters != null && distanceDisplay != null) {
                    Text(
                        text = "$distanceDisplay by road",
                        color = palette.accent,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                } else if (destination.isFartherMatch && distanceDisplay != null) {
                    Text(
                        text = "Farther match • $distanceDisplay",
                        color = palette.mutedText,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                } else if (distanceDisplay != null) {
                    Text(
                        text = "$distanceDisplay away",
                        color = palette.accent,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            IconButton(
                onClick = onToggleFavorite,
                modifier = Modifier.size(44.dp)
            ) {
                Icon(
                    imageVector = if (isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                    contentDescription = "Favorite",
                    tint = if (isFavorite) palette.accent else palette.mutedText,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
private fun RouteSummaryCockpitCard(
    uiState: DestinationUiState,
    palette: ThemeColors,
    onSetTravelProfile: (RouteProfile) -> Unit,
    onToggleAvoidance: (RouteAvoidance) -> Unit,
    onSelectAlternative: (Int) -> Unit,
    onStartNavigation: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val selectedRoute = uiState.selectedRoute

    Surface(
        modifier = modifier.clip(RoundedCornerShape(16.dp)),
        shape = RoundedCornerShape(16.dp),
        color = palette.surface,
        shadowElevation = 4.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Destination Name
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.NearMe,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = uiState.selectedDestination?.displayName ?: "Destination",
                    color = palette.onSurface,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            HorizontalDivider(color = palette.surfaceVariant)

            if (uiState.isCalculatingRoute) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        color = palette.accent,
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "Calculating motorcycle route...",
                        color = palette.onSurface,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            } else if (selectedRoute != null) {
                // Route Candidate Alternatives Tabs
                if (uiState.routeCandidates.size > 1) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        uiState.routeCandidates.forEachIndexed { index, candidate ->
                            val isSelected = index == uiState.selectedRouteIndex
                            val etaMins = (candidate.expectedDurationSeconds / 60).coerceAtLeast(1)
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onSelectAlternative(index) },
                                color = if (isSelected) palette.accentContainer else palette.surfaceVariant
                            ) {
                                Column(
                                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = if (index == 0) "Fastest" else "Alt ${index + 1}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isSelected) palette.onAccentContainer else palette.mutedText
                                    )
                                    Text(
                                        text = "${etaMins}m",
                                        style = MotoLogTelemetryTypography.statValue.copy(fontSize = 16.sp),
                                        color = if (isSelected) palette.onAccentContainer else palette.onSurface
                                    )
                                }
                            }
                        }
                    }
                }

                // Primary Metrics Row
                val distKm = selectedRoute.totalDistanceMeters / 1000.0
                val distText = if (uiState.useMetricUnits) {
                    String.format(Locale.US, "%.1f km", distKm)
                } else {
                    String.format(Locale.US, "%.1f mi", distKm * 0.621371)
                }
                val durationHrs = selectedRoute.expectedDurationSeconds / 3600
                val durationMins = (selectedRoute.expectedDurationSeconds % 3600) / 60
                val timeText = if (durationHrs > 0) {
                    "${durationHrs}h ${durationMins}m"
                } else {
                    "${durationMins}m"
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Road distance",
                            style = MaterialTheme.typography.labelLarge,
                            color = palette.mutedText
                        )
                        Text(
                            text = distText,
                            style = MotoLogTelemetryTypography.statValue.copy(fontSize = 22.sp),
                            color = palette.accent
                        )
                    }

                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "Estimated time",
                            style = MaterialTheme.typography.labelLarge,
                            color = palette.mutedText
                        )
                        Text(
                            text = timeText,
                            style = MotoLogTelemetryTypography.statValue.copy(fontSize = 22.sp),
                            color = palette.onSurface
                        )
                    }
                }

                // Profile and Avoidances Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Profile Toggle
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.surfaceVariant)
                            .padding(3.dp)
                    ) {
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onSetTravelProfile(RouteProfile.MOTORCYCLE) },
                            color = if (uiState.travelProfile == RouteProfile.MOTORCYCLE) palette.accentContainer else Color.Transparent
                        ) {
                            Icon(
                                imageVector = Icons.Default.TwoWheeler,
                                contentDescription = "Motorcycle",
                                tint = if (uiState.travelProfile == RouteProfile.MOTORCYCLE) palette.onAccentContainer else palette.onSurface,
                                modifier = Modifier
                                    .padding(8.dp)
                                    .size(20.dp)
                            )
                        }
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onSetTravelProfile(RouteProfile.CAR) },
                            color = if (uiState.travelProfile == RouteProfile.CAR) palette.accentContainer else Color.Transparent
                        ) {
                            Icon(
                                imageVector = Icons.Default.DirectionsCar,
                                contentDescription = "Car",
                                tint = if (uiState.travelProfile == RouteProfile.CAR) palette.onAccentContainer else palette.onSurface,
                                modifier = Modifier
                                    .padding(8.dp)
                                    .size(20.dp)
                            )
                        }
                    }

                    // Avoidance Chips
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AvoidanceChip(
                            label = "Tolls",
                            isSelected = uiState.avoidances.contains(RouteAvoidance.TOLLS),
                            palette = palette,
                            onClick = { onToggleAvoidance(RouteAvoidance.TOLLS) }
                        )
                        AvoidanceChip(
                            label = "Highways",
                            isSelected = uiState.avoidances.contains(RouteAvoidance.HIGHWAYS),
                            palette = palette,
                            onClick = { onToggleAvoidance(RouteAvoidance.HIGHWAYS) }
                        )
                    }
                }

                // GLOVE-FRIENDLY START NAVIGATION BUTTON (>= 56dp height)
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onStartNavigation()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = palette.onAccent
                    )
                ) {
                    Icon(
                        imageVector = Icons.Default.Navigation,
                        contentDescription = "Start Navigation",
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Start navigation",
                        style = MotoLogTelemetryTypography.midRideAction
                    )
                }
            }
        }
    }
}

@Composable
private fun AvoidanceChip(
    label: String,
    isSelected: Boolean,
    palette: ThemeColors,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable { onClick() },
        shape = RoundedCornerShape(10.dp),
        color = if (isSelected) palette.accentContainer else palette.surfaceVariant
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 12.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = if (isSelected) palette.onAccentContainer else palette.mutedText
            )
        }
    }
}

@Composable
private fun RoutePreviewMapView(
    currentLocation: LocationPoint?,
    selectedRoute: PlannedRoute?,
    destination: Destination?,
    mapStyleProvider: MapStyleProvider?,
    isDarkMap: Boolean,
    palette: ThemeColors,
    modifier: Modifier = Modifier
) {
    val isNativeSupported = remember { MapSupport.isNativeSupported }
    if (!isNativeSupported || mapStyleProvider == null) {
        Box(
            modifier = modifier
                .background(palette.surface)
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Map preview unavailable on this device architecture",
                color = palette.mutedText,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center
            )
        }
        return
    }

    val styleUrl = mapStyleProvider.getStyleUrl(isDarkTheme = isDarkMap)
    val startLat = currentLocation?.latitude ?: destination?.latitude ?: 0.0
    val startLon = currentLocation?.longitude ?: destination?.longitude ?: 0.0

    val initialCamera = remember {
        CameraPosition(
            bearing = 0.0,
            target = Position(startLon, startLat),
            tilt = 0.0,
            zoom = 12.0
        )
    }

    val mapState = rememberMapState(
        baseStyle = BaseStyle.Uri(styleUrl),
        initialCameraPosition = initialCamera
    ) {
        // Planned Route Line
        val routeGeoJson = remember(selectedRoute) {
            if (selectedRoute != null && selectedRoute.geometry.size >= 2) {
                lineStringJson(selectedRoute.geometry.map { it.latitude to it.longitude })
            } else {
                EMPTY_GEOJSON
            }
        }
        val routeSource = rememberGeoJsonSource(GeoJsonData.JsonString(routeGeoJson))
        LineLayer(
            id = "preview-route-line",
            source = routeSource,
            color = const(palette.accent),
            width = const(5.dp)
        )

        // Start point puck
        val startGeoJson = remember(currentLocation) {
            if (currentLocation != null) {
                pointJson(currentLocation.latitude, currentLocation.longitude)
            } else {
                EMPTY_GEOJSON
            }
        }
        val startSource = rememberGeoJsonSource(GeoJsonData.JsonString(startGeoJson))
        CircleLayer(
            id = "preview-start-point",
            source = startSource,
            color = const(palette.gpsGood),
            radius = const(7.dp),
            strokeColor = const(palette.surface),
            strokeWidth = const(2.dp)
        )

        // Destination point puck
        val endGeoJson = remember(destination) {
            if (destination != null) {
                pointJson(destination.latitude, destination.longitude)
            } else {
                EMPTY_GEOJSON
            }
        }
        val endSource = rememberGeoJsonSource(GeoJsonData.JsonString(endGeoJson))
        CircleLayer(
            id = "preview-end-point",
            source = endSource,
            color = const(palette.gpsError),
            radius = const(8.dp),
            strokeColor = const(palette.surface),
            strokeWidth = const(2.dp)
        )
    }

    // Auto-fit camera to route bounding box
    LaunchedEffect(selectedRoute) {
        val geom = selectedRoute?.geometry
        if (!geom.isNullOrEmpty()) {
            try {
                val minLon = geom.minOf { it.longitude }
                val minLat = geom.minOf { it.latitude }
                val maxLon = geom.maxOf { it.longitude }
                val maxLat = geom.maxOf { it.latitude }
                val delta = 0.003
                val adjMinLon = if (minLon == maxLon) minLon - delta else minLon
                val adjMaxLon = if (minLon == maxLon) maxLon + delta else maxLon
                val adjMinLat = if (minLat == maxLat) minLat - delta else minLat
                val adjMaxLat = if (minLat == maxLat) maxLat + delta else maxLat

                mapState.animateCameraToBounds(
                    boundingBox = BoundingBox(
                        west = adjMinLon,
                        south = adjMinLat,
                        east = adjMaxLon,
                        north = adjMaxLat
                    ),
                    padding = PaddingValues(56.dp),
                    animation = CameraAnimation.Ease(duration = 600.milliseconds)
                )
            } catch (e: Exception) {
                if (e is CancellationException) throw e
            }
        }
    }

    val uiOptions = remember {
        MapUiOptions {
            renderMode = AndroidRenderMode.Texture
        }
    }

    MaplibreMap(
        state = mapState,
        uiOptions = uiOptions,
        modifier = modifier
    )
}

@Composable
private fun MapPinPickerView(
    currentLocation: LocationPoint?,
    mapStyleProvider: MapStyleProvider?,
    isDarkMap: Boolean,
    palette: ThemeColors,
    isReverseGeocoding: Boolean,
    onConfirmLocation: (Double, Double) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isNativeSupported = remember { MapSupport.isNativeSupported }
    if (!isNativeSupported || mapStyleProvider == null) {
        Box(
            modifier = modifier
                .background(palette.surface)
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Interactive map pin selection requires native OpenGL",
                color = palette.mutedText,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center
            )
        }
        return
    }

    val styleUrl = mapStyleProvider.getStyleUrl(isDarkTheme = isDarkMap)
    val startLat = currentLocation?.latitude ?: 20.5937 // Fallback center
    val startLon = currentLocation?.longitude ?: 78.9629

    val initialCamera = remember {
        CameraPosition(
            bearing = 0.0,
            target = Position(startLon, startLat),
            tilt = 0.0,
            zoom = 15.0
        )
    }

    val mapState = rememberMapState(
        baseStyle = BaseStyle.Uri(styleUrl),
        initialCameraPosition = initialCamera
    )

    val coroutineScope = rememberCoroutineScope()
    val uiOptions = remember {
        MapUiOptions {
            renderMode = AndroidRenderMode.Texture
        }
    }

    Box(modifier = modifier) {
        MaplibreMap(
            state = mapState,
            uiOptions = uiOptions,
            modifier = Modifier.fillMaxSize()
        )

        // Center Target Crosshair / Pin (Fixed at map viewport center)
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(bottom = 24.dp), // offset slightly so tip of pin lands on exact center
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Place,
                contentDescription = "Target Location",
                tint = palette.accent,
                modifier = Modifier.size(48.dp)
            )
        }

        // Zoom In / Out floating controls
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FloatingMapControlButton(
                icon = Icons.Default.Add,
                contentDescription = "Zoom In",
                palette = palette,
                onClick = {
                    coroutineScope.launch {
                        mapState.animateCameraPosition(
                            CameraPosition(
                                bearing = mapState.cameraPosition.bearing,
                                target = mapState.cameraPosition.target,
                                tilt = mapState.cameraPosition.tilt,
                                zoom = (mapState.cameraPosition.zoom + 1.0).coerceAtMost(20.0)
                            ),
                            CameraAnimation.Ease(200.milliseconds)
                        )
                    }
                }
            )
            FloatingMapControlButton(
                icon = Icons.Default.Remove,
                contentDescription = "Zoom Out",
                palette = palette,
                onClick = {
                    coroutineScope.launch {
                        mapState.animateCameraPosition(
                            CameraPosition(
                                bearing = mapState.cameraPosition.bearing,
                                target = mapState.cameraPosition.target,
                                tilt = mapState.cameraPosition.tilt,
                                zoom = (mapState.cameraPosition.zoom - 1.0).coerceAtLeast(1.0)
                            ),
                            CameraAnimation.Ease(200.milliseconds)
                        )
                    }
                }
            )
        }

        // Bottom Action Card
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(14.dp)
                .clip(RoundedCornerShape(16.dp)),
            shape = RoundedCornerShape(16.dp),
            color = palette.surface,
            shadowElevation = 4.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Pan map to align pin with your destination",
                    color = palette.mutedText,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = {
                        val target = mapState.cameraPosition.target
                        onConfirmLocation(target.latitude, target.longitude)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = palette.onAccent
                    ),
                    enabled = !isReverseGeocoding
                ) {
                    if (isReverseGeocoding) {
                        CircularProgressIndicator(
                            color = palette.onAccent,
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Finding address...", style = MotoLogTelemetryTypography.midRideAction)
                    } else {
                        Icon(imageVector = Icons.Default.Check, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Set destination",
                            style = MotoLogTelemetryTypography.midRideAction
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatingMapControlButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    palette: ThemeColors,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable { onClick() },
        shape = CircleShape,
        color = palette.surface,
        shadowElevation = 3.dp
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = palette.accent,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
private fun DestinationSetupAndErrorBanner(
    isApiKeyMissing: Boolean,
    showApiKeyInput: Boolean,
    errorMessage: String?,
    palette: ThemeColors,
    onExpandApiKeyInput: () -> Unit,
    onSaveApiKey: (String) -> Unit,
    onSwitchToKeylessMode: () -> Unit,
    onDismissApiKeyInput: () -> Unit,
    modifier: Modifier = Modifier
) {
    when {
        showApiKeyInput -> {
            ApiKeyPromptCard(
                palette = palette,
                onSaveKey = onSaveApiKey,
                onSwitchToKeylessMode = onSwitchToKeylessMode,
                onDismiss = onDismissApiKeyInput,
                modifier = modifier
            )
        }
        isApiKeyMissing -> {
            Surface(
                modifier = modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onExpandApiKeyInput),
                shape = RoundedCornerShape(10.dp),
                color = palette.surfaceVariant
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Key,
                            contentDescription = null,
                            tint = palette.gpsWarning,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Routing API key not set",
                            color = palette.onSurface,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                    Text(
                        text = "Configure",
                        color = palette.accent,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        errorMessage != null -> {
            ErrorMessageCard(
                message = errorMessage,
                palette = palette,
                onConfigureApiKey = onExpandApiKeyInput,
                onSwitchToKeylessMode = onSwitchToKeylessMode,
                modifier = modifier
            )
        }
    }
}

@Composable
private fun ApiKeyPromptCard(
    palette: ThemeColors,
    onSaveKey: (String) -> Unit,
    onSwitchToKeylessMode: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    var apiKeyText by remember { mutableStateOf("") }

    Surface(
        modifier = modifier.clip(RoundedCornerShape(12.dp)),
        shape = RoundedCornerShape(12.dp),
        color = palette.surface,
        shadowElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Key,
                    contentDescription = null,
                    tint = palette.gpsWarning,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "GraphHopper API key required",
                    color = palette.onSurface,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Dismiss",
                        tint = palette.mutedText,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Text(
                text = "GraphHopper Cloud requires an API key from graphhopper.com. Alternatively, switch to Keyless Mode to use free OpenStreetMap search & routing with zero configuration:",
                color = palette.mutedText,
                style = MaterialTheme.typography.bodySmall
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = apiKeyText,
                    onValueChange = { apiKeyText = it },
                    placeholder = { Text("Paste API key here...", style = MaterialTheme.typography.bodyMedium) },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = palette.accent,
                        unfocusedBorderColor = palette.surfaceVariant,
                        focusedTextColor = palette.onSurface,
                        unfocusedTextColor = palette.onSurface
                    )
                )

                Button(
                    onClick = { if (apiKeyText.isNotBlank()) onSaveKey(apiKeyText.trim()) },
                    enabled = apiKeyText.isNotBlank(),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = palette.onAccent
                    )
                ) {
                    Text("Save", fontWeight = FontWeight.Bold)
                }
            }

            Button(
                onClick = onSwitchToKeylessMode,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.gpsGood.copy(alpha = 0.16f),
                    contentColor = palette.gpsGood
                )
            ) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = palette.gpsGood,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Switch to Keyless Mode (OpenStreetMap)",
                    color = palette.gpsGood,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun ErrorMessageCard(
    message: String,
    palette: ThemeColors,
    onConfigureApiKey: () -> Unit,
    onSwitchToKeylessMode: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.clip(RoundedCornerShape(10.dp)),
        shape = RoundedCornerShape(10.dp),
        color = palette.gpsError.copy(alpha = 0.12f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = palette.gpsError,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = message,
                    color = palette.onSurface,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onConfigureApiKey) {
                    Text("Enter API key", color = palette.accent, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                }
                if (onSwitchToKeylessMode != null) {
                    Spacer(Modifier.width(6.dp))
                    TextButton(onClick = onSwitchToKeylessMode) {
                        Text("Use Keyless OSM", color = palette.gpsGood, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

private const val EMPTY_GEOJSON = "{\"type\":\"FeatureCollection\",\"features\":[]}"

private fun lineStringJson(points: List<Pair<Double, Double>>): String =
    "{\"type\":\"Feature\",\"properties\":{},\"geometry\":{\"type\":\"LineString\",\"coordinates\":[${points.joinToString { "[${it.second},${it.first}]" }}]}}"

private fun pointJson(latitude: Double, longitude: Double): String =
    "{\"type\":\"Feature\",\"properties\":{},\"geometry\":{\"type\":\"Point\",\"coordinates\":[${longitude},${latitude}]}}"
