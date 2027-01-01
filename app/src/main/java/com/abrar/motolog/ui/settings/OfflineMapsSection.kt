package com.abrar.motolog.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.abrar.motolog.data.map.offline.OfflineArea
import com.abrar.motolog.data.map.offline.OfflineAreaStatus
import com.abrar.motolog.data.map.offline.OfflineMapMath

/**
 * Settings → Offline maps: the downloaded areas and the areas on offer. Maps then show in places
 * with weak or no signal. Separate from the road data the router uses.
 */
@Composable
fun OfflineMapsSection(
    snackbarHostState: SnackbarHostState,
    viewModel: OfflineMapsViewModel = hiltViewModel()
) {
    val areas by viewModel.areas.collectAsStateWithLifecycle()
    val offers by viewModel.offers.collectAsStateWithLifecycle()
    val pending by viewModel.pending.collectAsStateWithLifecycle()
    var toDelete by remember { mutableStateOf<OfflineArea?>(null) }

    LaunchedEffect(Unit) { viewModel.refreshLocation() }
    LaunchedEffect(Unit) {
        viewModel.messages.collect { snackbarHostState.showSnackbar(it) }
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Download the map for places with weak or no signal. The map then shows there without internet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!viewModel.isSupported) {
                Text(
                    text = "Maps cannot run on this phone, so there is nothing to download.",
                    style = MaterialTheme.typography.bodyMedium
                )
                return@Column
            }

            Text(text = "Downloaded", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            if (areas.isEmpty()) {
                Text(
                    text = "Nothing downloaded yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            areas.forEach { area ->
                DownloadedAreaRow(
                    area = area,
                    onPause = { viewModel.pause(area.id) },
                    onResume = { viewModel.resume(area.id) },
                    onDelete = { toDelete = area }
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            Text(text = "Download an area", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            if (offers.none { it.key == OfflineMapsViewModel.KEY_AROUND_ME }) {
                Text(
                    text = "Turn on location to download the area around you.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            offers.forEach { offer ->
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = offer.title, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = "${offer.subtitle} · ${OfflineMapMath.formatEstimate(offer.estimateBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    if (offer.alreadyDownloaded) {
                        Text(
                            text = "Downloaded",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        IconButton(onClick = { viewModel.choose(offer) }) {
                            Icon(Icons.Default.Download, contentDescription = "Download ${offer.title}")
                        }
                    }
                }
            }
            Text(
                text = "Sizes are rough estimates. Downloads carry on while you use the app; if the app is closed, they continue the next time you open it.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    pending?.let { p ->
        AlertDialog(
            onDismissRequest = { viewModel.cancelDownload() },
            title = { Text("Download ${p.offer.title}?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("This is ${OfflineMapMath.formatEstimate(p.offer.estimateBytes)}. The size is only an estimate.")
                    if (p.onMobileData) {
                        Text(
                            text = "You are on mobile data. This can use a lot of your data plan; Wi-Fi is better for big areas.",
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { viewModel.confirmDownload() }) { Text("Download") } },
            dismissButton = { TextButton(onClick = { viewModel.cancelDownload() }) { Text("Cancel") } }
        )
    }

    toDelete?.let { area ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Delete ${area.name}?") },
            text = { Text("The map for this area will need internet again.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.delete(area.id)
                    toDelete = null
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun DownloadedAreaRow(area: OfflineArea, onPause: () -> Unit, onResume: () -> Unit, onDelete: () -> Unit) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = area.name, style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = describeArea(area),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                area.problem?.let {
                    Text(text = it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
            Spacer(Modifier.width(8.dp))
            when (area.status) {
                OfflineAreaStatus.Downloading, OfflineAreaStatus.Problem ->
                    IconButton(onClick = onPause) { Icon(Icons.Default.Pause, contentDescription = "Pause ${area.name}") }
                OfflineAreaStatus.Paused ->
                    IconButton(onClick = onResume) { Icon(Icons.Default.PlayArrow, contentDescription = "Resume ${area.name}") }
                else -> Unit
            }
            IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, contentDescription = "Delete ${area.name}") }
        }
        if (area.status == OfflineAreaStatus.Downloading) {
            val fraction = area.fraction
            if (fraction != null) {
                LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

/** "Ready · 512 MB", "Downloading 42% · 120 MB", "Paused at 42% · 120 MB". */
internal fun describeArea(area: OfflineArea): String {
    val size = OfflineMapMath.formatSize(area.downloadedBytes)
    val percent = area.fraction?.let { " ${(it * 100).toInt()}%" } ?: ""
    return when (area.status) {
        OfflineAreaStatus.Checking -> "Checking…"
        OfflineAreaStatus.Complete -> "Ready · $size"
        OfflineAreaStatus.Downloading -> "Downloading$percent · $size"
        OfflineAreaStatus.Paused -> (if (percent.isEmpty()) "Paused" else "Paused at$percent") + " · $size"
        OfflineAreaStatus.Problem -> "Downloading$percent · $size"
        OfflineAreaStatus.TooBig -> "Stopped · $size"
    }
}
