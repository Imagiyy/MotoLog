package com.abrar.motolog.ui.live.retro

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abrar.motolog.shared.domain.model.ManeuverType
import com.abrar.motolog.ui.navigation.CameraFollowMode
import com.abrar.motolog.ui.navigation.NavigationUiState
import com.abrar.motolog.ui.theme.MotoLogTelemetryTypography
import com.abrar.motolog.ui.theme.TABULAR_NUMERIC_FEATURE
import com.abrar.motolog.ui.theme.ThemeColors

/*
 * Minimal navigation HUD modelled on Google Maps: one turn banner at the top, small round buttons on
 * the map edge, and a one-line ETA bar at the bottom that expands for ride stats and controls.
 * Everything else stays off the map.
 */

/**
 * "Skip the next stop" from the banner's turn list and the ETA bar. Provided once by the live
 * screen, so the several map layouts between it and the HUD need no extra parameter.
 */
internal val LocalSkipNextStop = staticCompositionLocalOf<() -> Unit> { {} }

/** Turn banner background (Google-Maps-like dark green, white text passes AAA). */
internal val NavBannerColor = Color(0xFF0B6A44)

/** Darker strip under the banner for "Then" and status lines. */
internal val NavBannerSecondaryColor = Color(0xFF07502F)

/** ETA (minutes remaining) accent. */
internal val NavEtaColor = Color(0xFF1E8E3E)

/**
 * Top turn banner: arrow, distance to the maneuver and one instruction line. A status strip
 * (rerouting, off route, GPS lost, reroute failed) or a short "Then" hint hangs underneath.
 */
@Composable
internal fun NavManeuverBanner(
    navState: NavigationUiState.Navigating,
    isMetric: Boolean,
    onManualReroute: () -> Unit,
    onDismissRerouteError: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onSkipStop: () -> Unit = LocalSkipNextStop.current
) {
    var showSteps by rememberSaveable { mutableStateOf(false) }
    // The turn list also holds "Skip stop", so it opens whenever a stop is ahead.
    val hasStepList = navState.upcomingSteps.size > 1 || navState.nextStop != null
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp)),
        color = NavBannerColor,
        shadowElevation = 4.dp
    ) {
        Column {
            Row(
                modifier = Modifier
                    .clickable(enabled = hasStepList) { showSteps = !showSteps }
                    .padding(horizontal = 14.dp, vertical = if (compact) 10.dp else 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ManeuverIcon(
                    maneuverType = navState.currentInstruction?.maneuverType ?: ManeuverType.CONTINUE,
                    tint = Color.White,
                    modifier = Modifier.size(if (compact) 38.dp else 44.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = CockpitUtils.formatDistance(navState.distanceToNextManeuverMeters, isMetric),
                        color = Color.White,
                        style = MotoLogTelemetryTypography.distanceHero.copy(
                            fontSize = if (compact) 24.sp else 28.sp,
                            lineHeight = if (compact) 28.sp else 32.sp
                        ),
                        maxLines = 1
                    )
                    Text(
                        text = bannerInstructionText(navState),
                        color = Color.White,
                        style = MotoLogTelemetryTypography.midRideStatus.copy(fontSize = if (compact) 16.sp else 18.sp),
                        maxLines = if (compact) 1 else 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            val status = navStatusLine(navState)
            if (status != null) {
                BannerStrip {
                    if (status.showSpinner) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = Color.White
                        )
                    }
                    Text(
                        text = status.text,
                        color = Color.White,
                        style = MotoLogTelemetryTypography.midRideLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    status.action?.let { action ->
                        StripButton(
                            label = action,
                            onClick = onManualReroute
                        )
                    }
                    if (navState.rerouteErrorMessage != null) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .clickable { onDismissRerouteError() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            } else {
                // "Then": the turn after the one in the banner, with how far after it comes.
                val steps = navState.upcomingSteps
                val next = navState.nextInstruction
                val thenGap = if (navState.isContinueStretch) {
                    steps.firstOrNull()?.distanceFromRiderMeters
                } else if (steps.size >= 2) {
                    steps[1].distanceFromRiderMeters - steps[0].distanceFromRiderMeters
                } else {
                    null
                }
                if (next != null && next.maneuverType != ManeuverType.DEPART) {
                    BannerStrip(onClick = if (hasStepList) ({ showSteps = !showSteps }) else null) {
                        Text(
                            text = "Then",
                            color = Color.White,
                            style = MotoLogTelemetryTypography.midRideLabel
                        )
                        ManeuverIcon(
                            maneuverType = next.maneuverType,
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            // During a long "Continue" stretch the banner already shows the distance
                            // to this turn, so the strip names the turn itself instead.
                            text = if (navState.isContinueStretch) {
                                next.instructionText.ifBlank { next.streetName.orEmpty() }
                            } else {
                                listOfNotNull(
                                    thenGap?.let { "in ${CockpitUtils.formatDistance(it, isMetric)}" },
                                    next.streetName?.takeIf { it.isNotBlank() } ?: next.instructionText.takeIf { it.isNotBlank() }
                                ).joinToString(" · ")
                            },
                            color = Color.White.copy(alpha = 0.92f),
                            style = MotoLogTelemetryTypography.midRideLabel,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (hasStepList) {
                            Icon(
                                imageVector = if (showSteps) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                contentDescription = if (showSteps) "Hide turn list" else "Show all turns",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = showSteps && hasStepList,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column {
                    navState.nextStop?.let { stop ->
                        BannerStrip {
                            Icon(Icons.Default.Place, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                            Text(
                                text = "Next: ${stop.label} · ${stop.name}",
                                color = Color.White,
                                style = MotoLogTelemetryTypography.midRideLabel,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            StripButton(label = "Skip stop", onClick = onSkipStop)
                        }
                    }
                    if (navState.upcomingSteps.size > 1) {
                        NavStepList(steps = navState.upcomingSteps, isMetric = isMetric, compact = compact)
                    }
                }
            }
        }
    }
}

private data class NavStatusLine(val text: String, val action: String? = null, val showSpinner: Boolean = false)

private fun navStatusLine(navState: NavigationUiState.Navigating): NavStatusLine? = when {
    navState.rerouteErrorMessage != null -> NavStatusLine("Couldn't reroute", action = "Retry")
    navState.isRerouting -> NavStatusLine("Rerouting…", showSpinner = true)
    navState.isOffRouteWarning -> NavStatusLine("Off route", action = "Reroute")
    navState.isGpsLost -> NavStatusLine("GPS signal lost")
    navState.stopReachedMessage != null -> NavStatusLine(navState.stopReachedMessage)
    else -> null
}

/** Full list of upcoming turns: arrow, instruction and distance from the rider for each. */
@Composable
private fun NavStepList(steps: List<com.abrar.motolog.ui.navigation.UpcomingStep>, isMetric: Boolean, compact: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(NavBannerSecondaryColor)
            .heightIn(max = if (compact) 180.dp else 300.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        steps.forEach { step ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ManeuverIcon(maneuverType = step.instruction.maneuverType, tint = Color.White, modifier = Modifier.size(24.dp))
                Text(
                    text = step.instruction.instructionText.ifBlank { step.instruction.streetName ?: "Continue" },
                    color = Color.White,
                    style = MotoLogTelemetryTypography.midRideLabel,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = CockpitUtils.formatDistance(step.distanceFromRiderMeters, isMetric),
                    color = Color.White,
                    style = MotoLogTelemetryTypography.midRideStatus.copy(fontFeatureSettings = TABULAR_NUMERIC_FEATURE)
                )
            }
        }
    }
}

@Composable
private fun BannerStrip(
    onClick: (() -> Unit)? = null,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .background(NavBannerSecondaryColor)
            .heightIn(min = 40.dp)
            .padding(horizontal = 14.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content
    )
}

@Composable
private fun StripButton(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Color.White.copy(alpha = 0.18f))
            .clickable { onClick() }
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = label, color = Color.White, style = MotoLogTelemetryTypography.midRideAction)
    }
}

/**
 * Bottom ETA bar: End (X) · time left, distance and arrival time · expand. Expanded, it shows the
 * destination, the map orientation switch and [expandedContent] (ride stats with Pause / Stop).
 */
@Composable
internal fun NavEtaBar(
    navState: NavigationUiState.Navigating,
    isMetric: Boolean,
    themeColors: ThemeColors,
    isExpanded: Boolean,
    onToggleExpanded: () -> Unit,
    onEndNavigation: () -> Unit,
    onToggleCameraMode: () -> Unit,
    modifier: Modifier = Modifier,
    onSkipStop: () -> Unit = LocalSkipNextStop.current,
    expandedContent: @Composable () -> Unit = {}
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp)),
        color = themeColors.surface,
        shadowElevation = 4.dp
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                NavRoundButton(
                    icon = Icons.Default.Close,
                    contentDescription = "End route",
                    onClick = onEndNavigation,
                    themeColors = themeColors,
                    container = themeColors.surfaceVariant
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onToggleExpanded() }
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Total still to go: time (green) and distance, then the arrival clock time.
                    // Too narrow for both on one line (slim landscape panel): distance joins line 2.
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        val oneLine = maxWidth >= ETA_ONE_LINE_MIN_WIDTH
                        val distanceText = CockpitUtils.formatDistance(navState.remainingDistanceMeters, isMetric)
                        val arriveText = "Arrive ${CockpitUtils.formatEta(navState.etaTimestampEpochMs)}"
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = formatMinutesLeft(navState.remainingDurationSeconds),
                                    color = NavEtaColor,
                                    style = MotoLogTelemetryTypography.statValue,
                                    maxLines = 1
                                )
                                if (oneLine) {
                                    Text(
                                        text = distanceText,
                                        color = themeColors.onSurface,
                                        style = MotoLogTelemetryTypography.statValue,
                                        maxLines = 1
                                    )
                                }
                            }
                            Text(
                                text = if (oneLine) arriveText else "$distanceText · $arriveText",
                                color = if (oneLine) themeColors.mutedText else themeColors.onSurface,
                                style = MotoLogTelemetryTypography.midRideLabel.copy(fontFeatureSettings = TABULAR_NUMERIC_FEATURE),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            nextStopLine(navState, isMetric)?.let { line ->
                                Text(
                                    text = line,
                                    color = themeColors.onSurface,
                                    style = MotoLogTelemetryTypography.midRideLabel.copy(fontFeatureSettings = TABULAR_NUMERIC_FEATURE),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                NavRoundButton(
                    icon = if (isExpanded) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowUp,
                    contentDescription = if (isExpanded) "Hide ride details" else "Show ride details",
                    onClick = onToggleExpanded,
                    themeColors = themeColors,
                    container = themeColors.surfaceVariant
                )
            }

            AnimatedVisibility(
                visible = isExpanded,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(
                    modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Place,
                            contentDescription = null,
                            tint = NavDestinationColor,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = navState.destinationName,
                            color = themeColors.onSurface,
                            style = MotoLogTelemetryTypography.midRideLabel,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Surface(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .clickable { onToggleCameraMode() },
                            color = themeColors.surfaceVariant
                        ) {
                            Row(
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Default.Explore, contentDescription = null, tint = themeColors.accent, modifier = Modifier.size(18.dp))
                                Text(
                                    text = if (navState.cameraFollowMode == CameraFollowMode.FOLLOW_NORTH_UP) "North-up" else "Head-up",
                                    color = themeColors.onSurface,
                                    style = MotoLogTelemetryTypography.midRideAction
                                )
                            }
                        }
                    }
                    navState.nextStop?.let { stop ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .clickable { onSkipStop() },
                            color = themeColors.surfaceVariant
                        ) {
                            Row(
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.Place, contentDescription = null, tint = themeColors.accent, modifier = Modifier.size(18.dp))
                                Text(
                                    text = "Skip ${stop.label} · ${stop.name}",
                                    color = themeColors.onSurface,
                                    style = MotoLogTelemetryTypography.midRideAction,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    expandedContent()
                }
            }
        }
    }
}

/** "Stop 1 of 3 · 12 km · 18 min" for the ETA bar, or null without a stop ahead. */
internal fun nextStopLine(navState: NavigationUiState.Navigating, isMetric: Boolean): String? {
    val stop = navState.nextStop ?: return null
    return listOfNotNull(
        "${stop.label} of ${navState.totalStops}",
        navState.distanceToNextStopMeters?.let { CockpitUtils.formatDistance(it, isMetric) },
        navState.durationToNextStopSeconds?.let { formatMinutesLeft(it) }
    ).joinToString(" · ")
}

internal fun formatMinutesLeft(seconds: Long): String {
    val minutes = ((seconds + 30) / 60).coerceAtLeast(0)
    return when {
        minutes < 1 -> "< 1 min"
        minutes >= 60 -> "${minutes / 60} h ${minutes % 60} min"
        else -> "$minutes min"
    }
}

/** Small round map button (mute, cockpit, compass). [GLOVE_TARGET] sized for gloves. */
@Composable
internal fun NavRoundButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    themeColors: ThemeColors,
    modifier: Modifier = Modifier,
    container: Color = themeColors.surface,
    tint: Color = themeColors.onSurface,
    size: Dp = GLOVE_TARGET
) {
    Surface(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .clickable { onClick() },
        color = container,
        shadowElevation = 3.dp
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(imageVector = icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(24.dp))
        }
    }
}

/** Right-edge map buttons while navigating: voice on/off and switch to the cockpit view. */
@Composable
internal fun NavMapSideButtons(
    navState: NavigationUiState.Navigating,
    themeColors: ThemeColors,
    onToggleMute: () -> Unit,
    onSwitchToCockpit: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        NavRoundButton(
            icon = if (navState.isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
            contentDescription = if (navState.isMuted) "Unmute voice guidance" else "Mute voice guidance",
            onClick = onToggleMute,
            themeColors = themeColors,
            tint = if (navState.isMuted) themeColors.gpsWarning else themeColors.onSurface
        )
        NavRoundButton(
            icon = Icons.Default.Speed,
            contentDescription = "Switch to Cockpit",
            onClick = onSwitchToCockpit,
            themeColors = themeColors
        )
    }
}

/** Speed bubble shown bottom-left on the map while navigating (red during a speed alert). */
@Composable
internal fun NavSpeedBubble(
    speedKmh: Double,
    isMetric: Boolean,
    isSpeedAlert: Boolean,
    themeColors: ThemeColors,
    modifier: Modifier = Modifier
) {
    val value = (if (isMetric) speedKmh else speedKmh * 0.621371).toInt().coerceAtLeast(0)
    val unit = if (isMetric) "km/h" else "mph"
    Surface(
        modifier = modifier
            .size(68.dp)
            .semantics { contentDescription = "Speed $value $unit" },
        shape = CircleShape,
        color = if (isSpeedAlert) themeColors.gpsError else themeColors.surface,
        shadowElevation = 4.dp
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = value.toString(),
                color = if (isSpeedAlert) Color.White else themeColors.onSurface,
                style = MotoLogTelemetryTypography.statValue.copy(fontSize = 24.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold)
            )
            Text(
                text = unit,
                color = if (isSpeedAlert) Color.White else themeColors.mutedText,
                style = MotoLogTelemetryTypography.midRideLabel.copy(fontSize = 11.sp, lineHeight = 12.sp)
            )
        }
    }
}

/** "Re-centre" pill shown after the rider pans the map away, like Google Maps. */
@Composable
internal fun NavRecenterPill(
    onClick: () -> Unit,
    themeColors: ThemeColors,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .heightIn(min = GLOVE_TARGET)
            .clip(RoundedCornerShape(28.dp))
            .clickable { onClick() },
        color = themeColors.surface,
        shadowElevation = 4.dp
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = GLOVE_TARGET)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Default.Navigation, contentDescription = null, tint = NavRouteColor, modifier = Modifier.size(20.dp))
            Text(text = "Re-centre", color = NavRouteColor, style = MotoLogTelemetryTypography.midRideAction)
        }
    }
}

/** Middle of the ETA bar needs this much room to show "41 min  40.9 km" on one line. */
private val ETA_ONE_LINE_MIN_WIDTH = 200.dp
