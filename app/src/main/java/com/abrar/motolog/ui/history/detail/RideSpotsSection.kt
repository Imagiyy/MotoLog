package com.abrar.motolog.ui.history.detail

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.abrar.motolog.data.local.entity.RideSpotEntity
import com.abrar.motolog.data.repository.SpotRepositoryImpl
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Loads a photo bitmap no larger than the given size (off the main thread). */
typealias PhotoLoader = suspend (fileName: String, maxSidePx: Int) -> Bitmap?

/** Callbacks for the spots and photos part of the ride page. */
class RideSpotActions(
    val onAddPhotos: () -> Unit,
    val onOpenPhoto: (spotId: Long) -> Unit,
    val onEditNote: (RideSpotEntity) -> Unit,
    val onDelete: (RideSpotEntity) -> Unit,
    /** Null when the destination flow is not available. */
    val onUseAsDestination: ((RideSpotEntity) -> Unit)?
)

private const val THUMB_PX = 320
private const val FULL_PX = 2048

/**
 * Spots and photos for the ride page: a header with "Add photos", a thumbnail strip and
 * the list of marked spots.
 */
internal fun LazyListScope.rideSpotsSection(
    spots: List<RideSpotEntity>,
    isAddingPhotos: Boolean,
    loadPhoto: PhotoLoader,
    actions: RideSpotActions
) {
    val photos = spots.filter { it.isPhoto }
    val marked = spots.filterNot { it.isPhoto }

    item(contentType = "spots_header") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Spots and photos",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (isAddingPhotos) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Adding photos",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                TextButton(onClick = actions.onAddPhotos) {
                    Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add photos")
                }
            }
        }
        if (spots.isEmpty()) {
            Text(
                text = "Tap Mark spot during a ride to save a place. Photos you add show up on the map.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    if (photos.isNotEmpty()) {
        item(contentType = "photo_strip") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(photos, key = { it.id }) { photo ->
                    PhotoThumbnail(
                        spot = photo,
                        loadPhoto = loadPhoto,
                        modifier = Modifier
                            .size(96.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { actions.onOpenPhoto(photo.id) }
                    )
                }
            }
        }
    }

    if (marked.isNotEmpty()) {
        item(contentType = "spot_list") {
            Column {
                marked.forEachIndexed { index, spot ->
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SpotRow(spot = spot, actions = actions)
                }
            }
        }
    }
}

@Composable
private fun SpotRow(spot: RideSpotEntity, actions: RideSpotActions) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable { actions.onEditNote(spot) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Default.Place,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = formatSpotTime(spot.timestampMs),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = spot.note.ifBlank { "Add a note" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(Icons.Default.MoreVert, contentDescription = "Spot options")
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(if (spot.note.isBlank()) "Add note" else "Edit note") },
                    leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        actions.onEditNote(spot)
                    }
                )
                val navigate = actions.onUseAsDestination
                if (navigate != null && spot.hasLocation) {
                    DropdownMenuItem(
                        text = { Text("Navigate here") },
                        leadingIcon = { Icon(Icons.Default.Directions, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            navigate(spot)
                        }
                    )
                }
                DropdownMenuItem(
                    text = { Text("Delete") },
                    leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        actions.onDelete(spot)
                    }
                )
            }
        }
    }
}

@Composable
private fun PhotoThumbnail(
    spot: RideSpotEntity,
    loadPhoto: PhotoLoader,
    modifier: Modifier = Modifier,
    maxSidePx: Int = THUMB_PX,
    contentScale: ContentScale = ContentScale.Crop
) {
    val fileName = spot.photoPath ?: return
    val bitmap by produceState<Bitmap?>(initialValue = null, fileName, maxSidePx) {
        value = loadPhoto(fileName, maxSidePx)
    }
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        val image = bitmap
        if (image != null) {
            Image(
                bitmap = image.asImageBitmap(),
                contentDescription = spot.note.ifBlank { "Ride photo" },
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.Default.Image,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Full-screen photo viewer; swipe between the ride's photos. */
@Composable
internal fun PhotoViewerDialog(
    photos: List<RideSpotEntity>,
    startPhotoId: Long,
    loadPhoto: PhotoLoader,
    onEditNote: (RideSpotEntity) -> Unit,
    onDelete: (RideSpotEntity) -> Unit,
    onDismiss: () -> Unit
) {
    if (photos.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    val startIndex = photos.indexOfFirst { it.id == startPhotoId }.coerceAtLeast(0)
    val pagerState = rememberPagerState(initialPage = startIndex) { photos.size }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
                PhotoThumbnail(
                    spot = photos[page],
                    loadPhoto = loadPhoto,
                    maxSidePx = FULL_PX,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                )
            }
            val current = photos.getOrNull(pagerState.currentPage)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                }
                Spacer(Modifier.weight(1f))
                if (current != null) {
                    IconButton(onClick = { onEditNote(current) }) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit note", tint = Color.White)
                    }
                    IconButton(onClick = { onDelete(current) }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete photo", tint = Color.White)
                    }
                }
            }
            if (current != null) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.55f))
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = formatSpotTime(current.timestampMs),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White
                        )
                        if (!current.hasLocation) {
                            Spacer(Modifier.width(12.dp))
                            Icon(
                                Icons.Default.LocationOff,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.7f),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Not on the map",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.7f)
                            )
                        }
                    }
                    if (current.note.isNotBlank()) {
                        Text(
                            text = current.note,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun SpotNoteDialog(
    spot: RideSpotEntity,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by rememberSaveable(spot.id) { mutableStateOf(spot.note) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (spot.isPhoto) "Photo note" else "Spot note") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { if (it.length <= SpotRepositoryImpl.MAX_NOTE_LENGTH) text = it },
                placeholder = { Text("For example: nice view, fuel, coffee stop") },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(text) }) { Text("Save", fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
internal fun DeleteSpotDialog(
    spot: RideSpotEntity,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (spot.isPhoto) "Delete this photo?" else "Delete this spot?") },
        text = {
            Text(
                if (spot.isPhoto) "The photo is removed from this ride. The original in your gallery stays."
                else "The spot is removed from this ride."
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("Delete", fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private val SPOT_TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)

internal fun formatSpotTime(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    SPOT_TIME_FORMAT.format(Instant.ofEpochMilli(epochMs).atZone(zone))
