package com.abrar.motolog.ui.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.abrar.motolog.service.autostart.AutoStartManager
import com.abrar.motolog.shared.domain.engine.AutoStopPolicy

/**
 * Auto start (motion detection starts the ride, or offers to) and auto stop (the ride is saved
 * after the bike stood still for a while).
 */
@Composable
fun AutoStartStopCard(
    autoStartEnabled: Boolean,
    autoStopEnabled: Boolean,
    autoStopMinutes: Int,
    onAutoStartChange: (Boolean) -> Unit,
    onAutoStopChange: (Boolean) -> Unit,
    onAutoStopMinutesChange: (Int) -> Unit
) {
    val context = LocalContext.current
    // Re-read after returning from Android's settings page.
    var permissionCheck by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { permissionCheck++ }
    val hasBackground = remember(permissionCheck) { AutoStartManager.hasBackgroundLocation(context) }
    var motionDenied by remember { mutableStateOf(false) }

    val motionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        motionDenied = !granted
        if (granted) onAutoStartChange(true)
    }
    val backgroundLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        permissionCheck++
    }
    // Permission was revoked in Android settings: reflect it.
    LaunchedEffect(autoStartEnabled, permissionCheck) {
        if (autoStartEnabled && !AutoStartManager.hasMotionPermission(context)) onAutoStartChange(false)
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            SwitchRow(
                icon = Icons.Default.PlayCircleOutline,
                title = "Start rides automatically",
                body = when {
                    !autoStartEnabled -> "Your phone notices when you set off and starts recording."
                    hasBackground -> "On. Recording starts by itself when your phone notices you riding."
                    else -> "On. When you set off you'll get a notification to start recording with one tap."
                },
                checked = autoStartEnabled,
                onCheckedChange = { on ->
                    if (!on) {
                        onAutoStartChange(false)
                    } else {
                        val permission = AutoStartManager.MOTION_PERMISSION
                        if (permission == null || AutoStartManager.hasMotionPermission(context)) {
                            onAutoStartChange(true)
                        } else {
                            motionLauncher.launch(permission)
                        }
                    }
                }
            )
            if (motionDenied) {
                Text(
                    text = "MotoLog needs the Physical activity permission to notice when you ride.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(start = 36.dp, top = 6.dp)
                )
            }
            if (autoStartEnabled && !hasBackground && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Text(
                    text = "To start without tapping, set Location to \"Allow all the time\". " +
                        "Android only lets a recording start in the background with it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 36.dp, top = 6.dp)
                )
                TextButton(
                    onClick = { backgroundLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) },
                    modifier = Modifier.padding(start = 24.dp)
                ) { Text("Allow all the time") }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

            SwitchRow(
                icon = Icons.Default.StopCircle,
                title = "Save ride when parked",
                body = "If the bike hasn't moved for $autoStopMinutes min, the ride is saved. " +
                    "The parked time isn't counted. A manual pause never ends the ride.",
                checked = autoStopEnabled,
                onCheckedChange = onAutoStopChange
            )
            if (autoStopEnabled) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                ) {
                    AutoStopPolicy.STOP_AFTER_MINUTES_OPTIONS.forEach { minutes ->
                        FilterChip(
                            selected = minutes == autoStopMinutes,
                            onClick = { onAutoStopMinutesChange(minutes) },
                            label = { Text("$minutes min", maxLines = 1, softWrap = false) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(
    icon: ImageVector,
    title: String,
    body: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(4.dp))
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
