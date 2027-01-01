package com.abrar.motolog.ui.settings

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Spacer
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale

/**
 * Offline road data for the on-phone router: what is downloaded, and downloads for the area the
 * phone is in and the areas around it. Each file covers a 5° x 5° square (about 550 km).
 */
@Composable
fun RoadDataSection(viewModel: SettingsViewModel) {
    val installed by viewModel.roadDataAreas.collectAsStateWithLifecycle()
    val downloads by viewModel.roadDataDownloads.collectAsStateWithLifecycle()
    val errors by viewModel.roadDataErrors.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val suggestions = remember(installed) { viewModel.suggestedRoadDataAreas() }
    val installedNames = installed.map { it.name }.toSet()

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: ""
            viewModel.importRoadData(uri, name)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = "Road data",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold
        )
        if (installed.isEmpty()) {
            Text(
                text = "Nothing downloaded yet. Get your area once; after that routes work without internet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        installed.forEach { area ->
            AreaRow(
                title = area.name,
                subtitle = "${describe(area.name)} · ${formatSize(area.sizeBytes)}",
                trailing = {
                    IconButton(onClick = { viewModel.deleteRoadData(area.name) }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete ${area.name}")
                    }
                }
            )
        }

        val toOffer = suggestions.filterNot { it in installedNames }
        if (toOffer.isNotEmpty()) {
            Text(
                text = if (installed.isEmpty()) "Near you" else "Areas around you",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        toOffer.forEachIndexed { index, name ->
            val progress = downloads[name]
            AreaRow(
                title = if (index == 0 && suggestions.firstOrNull() == name) "$name (you are here)" else name,
                subtitle = describe(name),
                error = errors[name],
                trailing = {
                    if (progress != null) {
                        CircularProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 3.dp
                        )
                    } else {
                        IconButton(onClick = { viewModel.downloadRoadData(name) }) {
                            Icon(Icons.Default.Download, contentDescription = "Download $name")
                        }
                    }
                }
            )
        }
        if (suggestions.isEmpty()) {
            Text(
                text = "Turn on location to see the road data for your area.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        TextButton(onClick = { picker.launch(arrayOf("*/*")) }) {
            Text("Add a road data file (.rd5)")
        }
    }
}

@Composable
private fun AreaRow(title: String, subtitle: String, error: String? = null, trailing: @Composable () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (error != null) {
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        trailing()
    }
}

/** "E75_N10" -> "10–15°N, 75–80°E". */
internal fun describe(area: String): String {
    val m = Regex("([EW])(\\d+)_([NS])(\\d+)").matchEntire(area) ?: return area
    val (ew, lon, ns, lat) = m.destructured
    val lo = lon.toInt()
    val la = lat.toInt()
    val latText = if (ns == "N") "$la–${la + 5}°N" else "${la - 5}–$la°S"
    val lonText = if (ew == "E") "$lo–${lo + 5}°E" else "${lo - 5}–$lo°W"
    return "$latText, $lonText"
}

private fun formatSize(bytes: Long): String =
    if (bytes >= 1_000_000) String.format(Locale.US, "%.0f MB", bytes / 1_000_000.0)
    else String.format(Locale.US, "%.0f KB", bytes / 1_000.0)
