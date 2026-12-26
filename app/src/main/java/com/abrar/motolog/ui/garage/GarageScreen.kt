package com.abrar.motolog.ui.garage

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.TwoWheeler
import androidx.compose.material.icons.filled.Warning
import com.abrar.motolog.shared.domain.model.FuelUnit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.abrar.motolog.ui.theme.motoColors
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.abrar.motolog.data.local.entity.BikeEntity
import com.abrar.motolog.domain.repository.BikeDataCounts
import com.abrar.motolog.shared.domain.engine.UnitConverter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GarageScreen(
    onNavigateToBikeDetail: (Long) -> Unit,
    onNavigateBack: (() -> Unit)? = null,
    viewModel: GarageViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var archivedExpanded by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text("Garage", fontWeight = FontWeight.Bold)
                },
                navigationIcon = {
                    if (onNavigateBack != null) {
                        IconButton(onClick = onNavigateBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Navigate back"
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { viewModel.openAddBikeDialog() },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ) {
                Icon(Icons.Default.Add, contentDescription = "Add Motorcycle")
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when {
                uiState.isLoading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                uiState.bikes.isEmpty() && uiState.archivedBikes.isEmpty() -> {
                    EmptyGarageView(
                        onAddBike = { viewModel.openAddBikeDialog() },
                        modifier = Modifier.fillMaxSize()
                    )
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(uiState.bikes, key = { it.bike.id }) { item ->
                            BikeCard(
                                item = item,
                                useMetricUnits = uiState.useMetricUnits,
                                fuelUnit = uiState.fuelUnit,
                                currencySymbol = uiState.currencySymbol,
                                onClick = { onNavigateToBikeDetail(item.bike.id) },
                                onSelectAsActive = { viewModel.selectCurrentBike(item.bike.id) },
                                onClearActive = { viewModel.clearCurrentBike() },
                                onDeleteOrArchive = { viewModel.requestArchiveOrDelete(item.bike) }
                            )
                        }
                        if (uiState.bikes.isEmpty()) {
                            item(key = "no_active_bikes") {
                                EmptyGarageView(onAddBike = { viewModel.openAddBikeDialog() })
                            }
                        }
                        if (uiState.archivedBikes.isNotEmpty()) {
                            item(key = "archived_header") {
                                ArchivedBikesHeader(
                                    count = uiState.archivedBikes.size,
                                    expanded = archivedExpanded,
                                    onToggle = { archivedExpanded = !archivedExpanded }
                                )
                            }
                            if (archivedExpanded) {
                                items(uiState.archivedBikes, key = { "archived_${it.id}" }) { bike ->
                                    ArchivedBikeRow(
                                        bike = bike,
                                        onRestore = { viewModel.restoreBike(bike.id) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (uiState.isAddBikeDialogOpen) {
        AddBikeDialog(
            useMetricUnits = uiState.useMetricUnits,
            onDismiss = { viewModel.dismissAddBikeDialog() },
            onConfirm = { name, makeModel, initialOdo, registrationNumber ->
                viewModel.addBike(name, makeModel, initialOdo, registrationNumber)
            }
        )
    }

    uiState.bikeToArchiveOrDelete?.let { bike ->
        ArchiveOrDeleteDialog(
            bike = bike,
            counts = uiState.bikeDataCounts,
            onDismiss = { viewModel.dismissArchiveOrDeleteDialog() },
            onConfirm = { viewModel.confirmArchiveOrDelete() }
        )
    }
}

@Composable
private fun BikeCard(
    item: BikeListItem,
    useMetricUnits: Boolean,
    fuelUnit: FuelUnit,
    currencySymbol: String,
    onClick: () -> Unit,
    onSelectAsActive: () -> Unit,
    onClearActive: () -> Unit,
    onDeleteOrArchive: () -> Unit,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = if (item.isCurrentBike) {
                MaterialTheme.colorScheme.surfaceVariant
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.TwoWheeler,
                        contentDescription = null,
                        tint = if (item.isCurrentBike) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = item.bike.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        if (item.bike.makeModel.isNotBlank()) {
                            Text(
                                text = item.bike.makeModel,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (item.bike.registrationNumber.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            RegistrationPlateBadge(registrationNumber = item.bike.registrationNumber)
                        }
                    }
                }

                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Options")
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        if (item.isCurrentBike) {
                            DropdownMenuItem(
                                text = { Text("Remove as Active Bike") },
                                onClick = {
                                    menuExpanded = false
                                    onClearActive()
                                },
                                leadingIcon = { Icon(Icons.Default.StarBorder, contentDescription = null) }
                            )
                        } else {
                            DropdownMenuItem(
                                text = { Text("Set as Active Bike") },
                                onClick = {
                                    menuExpanded = false
                                    onSelectAsActive()
                                },
                                leadingIcon = { Icon(Icons.Default.Star, contentDescription = null) }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Archive / Delete") },
                            onClick = {
                                menuExpanded = false
                                onDeleteOrArchive()
                            },
                            leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column {
                    Text(
                        text = "ODOMETER",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val userOdo = UnitConverter.kmToUserDistance(item.currentOdometerKm, useMetricUnits)
                    val unitStr = UnitConverter.distanceUnit(useMetricUnits)
                    Text(
                        text = String.format(Locale.US, "%,.1f %s", userOdo, unitStr),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold
                    )
                    val unloggedKm = item.bike.odometerOffsetKm
                    val userUnlogged = UnitConverter.kmToUserDistance(unloggedKm, useMetricUnits)
                    if (userUnlogged > 0.05) {
                        Text(
                            text = "+${String.format(Locale.US, "%,.1f", userUnlogged)} $unitStr unlogged",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                if (item.isCurrentBike) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clickable(onClick = onClearActive)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "ACTIVE BIKE",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimary,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Remove active bike",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                } else {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clickable(onClick = onSelectAsActive)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.StarBorder,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "SET ACTIVE",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Mileage summary (Distance/Litre & Distance/Rupees)
            BikeMileageSection(
                item = item,
                useMetricUnits = useMetricUnits,
                fuelUnit = fuelUnit,
                currencySymbol = currencySymbol
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Maintenance badge summary
            MaintenanceSummaryBadge(item = item)
        }
    }
}

@Composable
private fun BikeMileageSection(
    item: BikeListItem,
    useMetricUnits: Boolean,
    fuelUnit: FuelUnit,
    currencySymbol: String,
    modifier: Modifier = Modifier
) {
    val stats = item.fuelStats
    val avgKml = stats.averageKmPerLitre
    val avgKmPerCost = stats.averageKmPerCost
    val avgCostPerKm = stats.averageCostPerKm

    if (avgKml != null) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f),
            shape = RoundedCornerShape(10.dp),
            modifier = modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.LocalGasStation,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "MILEAGE",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = UnitConverter.formatFuelEconomy(avgKml, fuelUnit),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                if (avgKmPerCost != null) {
                    val symbol = currencySymbol.trim().ifEmpty { "$" }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "DISTANCE / $symbol",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = UnitConverter.formatDistancePerCost(avgKmPerCost, useMetricUnits, symbol),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (avgCostPerKm != null) {
                            Text(
                                text = UnitConverter.formatCostPerDistance(avgCostPerKm, useMetricUnits, symbol),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    } else if (item.fuelLogsCount == 1) {
        val symbol = currencySymbol.trim().ifEmpty { "$" }
        val tankProgressKm = if (item.latestFuelLogOdometerKm != null && item.currentOdometerKm > item.latestFuelLogOdometerKm) {
            item.currentOdometerKm - item.latestFuelLogOdometerKm
        } else 0.0
        val distUnit = UnitConverter.distanceUnit(useMetricUnits)
        val progressText = if (tankProgressKm > 0.0) {
            val userProgress = UnitConverter.kmToUserDistance(tankProgressKm, useMetricUnits)
            "+${String.format(Locale.US, "%.1f", userProgress)} $distUnit on tank • "
        } else ""

        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(8.dp),
            modifier = modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.LocalGasStation,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "1 fuel log • ${progressText}Log next fill to compute mileage (${fuelUnit.unitLabel}) & distance/$symbol",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun MaintenanceSummaryBadge(item: BikeListItem) {
    val themeColors = MaterialTheme.motoColors
    val overdue = item.overdueCount
    val dueSoon = item.dueSoonCount

    val (bg, fg, label, icon) = when {
        overdue > 0 -> Quadruple(
            themeColors.gpsError.copy(alpha = 0.16f),
            themeColors.gpsError,
            "$overdue Service Overdue",
            Icons.Default.Warning
        )
        dueSoon > 0 -> Quadruple(
            themeColors.gpsWarning.copy(alpha = 0.18f),
            themeColors.gpsWarning,
            "$dueSoon Service Due Soon",
            Icons.Default.Build
        )
        item.maintenanceEvaluations.isNotEmpty() -> Quadruple(
            themeColors.gpsGood.copy(alpha = 0.16f),
            themeColors.gpsGood,
            "All Services OK",
            Icons.Default.CheckCircle
        )
        else -> Quadruple(
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
            "No service schedule configured",
            Icons.Default.Build
        )
    }

    Surface(
        color = bg,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
private fun EmptyGarageView(
    onAddBike: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.TwoWheeler,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(72.dp)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "Your Garage is Empty",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Add your motorcycle to track odometer, service maintenance reminders, and fuel mileage.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        Spacer(modifier = Modifier.height(24.dp))
        TextButton(onClick = onAddBike) {
            Text("Add Motorcycle")
        }
    }
}

@Composable
private fun AddBikeDialog(
    useMetricUnits: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (name: String, makeModel: String, initialOdometerKm: Double, registrationNumber: String) -> Unit
) {
    var name by rememberSaveable { mutableStateOf("") }
    var makeModel by rememberSaveable { mutableStateOf("") }
    var registrationNumber by rememberSaveable { mutableStateOf("") }
    var initialOdoText by rememberSaveable { mutableStateOf("0") }

    val isNameValid = name.isNotBlank()
    val initialOdo = initialOdoText.toDoubleOrNull()?.takeIf { it.isFinite() }
    val isOdoValid = initialOdo != null && initialOdo >= 0.0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Motorcycle") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Quick Catalog Search & Brand browser
                MotorcycleCatalogSelector(
                    onSelectMotorcycle = { _, model, fullName ->
                        makeModel = fullName
                        if (name.isBlank() || name == makeModel) {
                            name = fullName
                        }
                    }
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = "BIKE CONFIGURATION",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Bold
                )

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Bike Name (e.g. Daily Commuter)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = makeModel,
                    onValueChange = { makeModel = it },
                    label = { Text("Make & Model (e.g. Honda CB300R)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Column {
                    OutlinedTextField(
                        value = registrationNumber,
                        onValueChange = { registrationNumber = it.uppercase() },
                        label = { Text("Registration / Plate (optional)") },
                        placeholder = { Text("e.g. KA-01-AB-1234") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (registrationNumber.isNotBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Plate preview: ",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            RegistrationPlateBadge(registrationNumber = registrationNumber)
                        }
                    }
                }

                val unitLabel = UnitConverter.distanceUnit(useMetricUnits)
                OutlinedTextField(
                    value = initialOdoText,
                    onValueChange = { initialOdoText = it },
                    label = { Text("Current Odometer Reading ($unitLabel)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (isNameValid && isOdoValid) {
                        val odoKm = UnitConverter.userDistanceToKm(initialOdo, useMetricUnits)
                        onConfirm(name, makeModel, odoKm, registrationNumber)
                    }
                },
                enabled = isNameValid && isOdoValid
            ) {
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun ArchivedBikesHeader(
    count: Int,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onToggle)
            .padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Default.Archive,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "Archived bikes ($count)",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Icon(
            imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
            contentDescription = if (expanded) "Hide archived bikes" else "Show archived bikes",
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ArchivedBikeRow(
    bike: BikeEntity,
    onRestore: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = bike.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                if (bike.makeModel.isNotBlank()) {
                    Text(
                        text = bike.makeModel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            TextButton(onClick = onRestore) {
                Icon(Icons.Default.Unarchive, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Restore")
            }
        }
    }
}

/** Human-readable list of the history that archiving keeps, e.g. "3 rides and 5 fuel logs". */
internal fun describeBikeData(counts: BikeDataCounts): String {
    fun plural(n: Int, one: String, many: String) = if (n == 1) "1 $one" else "$n $many"
    val parts = buildList {
        if (counts.rides > 0) add(plural(counts.rides, "ride", "rides"))
        if (counts.fuelLogs > 0) add(plural(counts.fuelLogs, "fuel log", "fuel logs"))
        if (counts.maintenanceItems > 0) add(plural(counts.maintenanceItems, "service schedule", "service schedules"))
        if (counts.mileageCycles > 0) add(plural(counts.mileageCycles, "mileage cycle", "mileage cycles"))
    }
    return when (parts.size) {
        0 -> "no history"
        1 -> parts[0]
        else -> parts.dropLast(1).joinToString(", ") + " and " + parts.last()
    }
}

@Composable
private fun ArchiveOrDeleteDialog(
    bike: BikeEntity,
    counts: BikeDataCounts?,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    // Unknown counts are treated as "has data" so we never offer a destructive delete blindly.
    val archive = counts?.requiresArchive ?: true
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (archive) "Archive Motorcycle" else "Delete Motorcycle")
        },
        text = {
            Text(
                if (archive && counts != null) {
                    "${bike.name} has ${describeBikeData(counts)}. Archiving hides it from the garage and bike selection but keeps all of this. You can restore it from Archived bikes."
                } else if (archive) {
                    "Archiving hides ${bike.name} from the garage and bike selection but keeps its history. You can restore it from Archived bikes."
                } else {
                    "Delete ${bike.name}? It has no rides, fuel logs, service schedules or mileage cycles. This cannot be undone."
                }
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(if (archive) "Archive" else "Delete")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
