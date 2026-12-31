package com.abrar.motolog.ui.live.retro

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.abrar.motolog.ui.theme.ThemeColors

/** Which edge the landscape info panel sits on. */
enum class PanelSide { LEFT, RIGHT }

/**
 * Rider's landscape panel layout: side, width (fraction of screen width, null = automatic) and
 * whether it is locked against accidental drags. Kept in SharedPreferences so it survives restarts.
 */
@Stable
class LandscapePanelPrefs internal constructor(private val prefs: android.content.SharedPreferences?) {
    var side by mutableStateOf(
        if (prefs?.getString(KEY_SIDE, null) == PanelSide.RIGHT.name) PanelSide.RIGHT else PanelSide.LEFT
    )
        private set
    var widthFraction by mutableStateOf(prefs?.getFloat(KEY_WIDTH, -1f)?.takeIf { it > 0f })
        private set
    var locked by mutableStateOf(prefs?.getBoolean(KEY_LOCKED, false) ?: false)
        private set

    fun swapSide() {
        side = if (side == PanelSide.LEFT) PanelSide.RIGHT else PanelSide.LEFT
        prefs?.edit()?.putString(KEY_SIDE, side.name)?.apply()
    }

    fun toggleLocked() {
        locked = !locked
        prefs?.edit()?.putBoolean(KEY_LOCKED, locked)?.apply()
    }

    /** Live width while dragging; [persistWidth] stores it when the drag ends. */
    fun setWidthFraction(fraction: Float) {
        widthFraction = fraction.coerceIn(MIN_FRACTION, MAX_FRACTION)
    }

    fun persistWidth() {
        widthFraction?.let { prefs?.edit()?.putFloat(KEY_WIDTH, it)?.apply() }
    }

    /** Panel width for a screen [totalWidth] wide, falling back to [default] when never resized. */
    fun panelWidth(totalWidth: Dp, default: Dp): Dp {
        val fraction = widthFraction ?: return default
        return (totalWidth * fraction).coerceIn(PANEL_MIN_WIDTH, totalWidth * MAX_FRACTION)
    }

    companion object {
        private const val FILE = "live_map_landscape_panel"
        private const val KEY_SIDE = "side"
        private const val KEY_WIDTH = "width_fraction"
        private const val KEY_LOCKED = "locked"
        const val MIN_FRACTION = 0.22f
        const val MAX_FRACTION = 0.6f
        val PANEL_MIN_WIDTH = 220.dp

        fun from(context: Context): LandscapePanelPrefs =
            LandscapePanelPrefs(context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE))
    }
}

@Composable
fun rememberLandscapePanelPrefs(): LandscapePanelPrefs {
    val context = LocalContext.current
    return remember { LandscapePanelPrefs.from(context) }
}

/**
 * Grab handle sitting on the panel's map-facing edge (half over the panel's outer padding, half over
 * the map): drag it sideways to resize the panel. A small capsule on the edge holds the lock and
 * swap-side buttons; locked, only the lock button remains and the edge cannot be dragged.
 */
@Composable
internal fun LandscapePanelEdgeHandle(
    prefs: LandscapePanelPrefs,
    currentPanelWidth: Dp,
    totalWidth: Dp,
    themeColors: ThemeColors,
    modifier: Modifier = Modifier
) {
    val latestWidth by rememberUpdatedState(currentPanelWidth)
    val latestTotal by rememberUpdatedState(totalWidth)
    val onLeft = prefs.side == PanelSide.LEFT
    Box(
        modifier = modifier
            .width(EDGE_TOUCH_WIDTH)
            .fillMaxHeight()
            .then(
                if (prefs.locked) Modifier else Modifier.pointerInput(prefs.side) {
                    detectHorizontalDragGestures(
                        onDragEnd = { prefs.persistWidth() },
                        onDragCancel = { prefs.persistWidth() }
                    ) { change, dragAmount ->
                        change.consume()
                        val deltaDp = (dragAmount / density).dp
                        val signed = if (prefs.side == PanelSide.LEFT) deltaDp else -deltaDp
                        val start = prefs.widthFraction?.let { latestTotal * it } ?: latestWidth
                        prefs.setWidthFraction((start + signed) / latestTotal)
                    }
                }
            )
            .testTag(LiveMapTestTags.PANEL_HANDLE)
    ) {
        // The edge line, exactly on the panel/map boundary.
        Spacer(
            modifier = Modifier
                .align(if (onLeft) Alignment.CenterStart else Alignment.CenterEnd)
                .padding(start = if (onLeft) EDGE_PANEL_OVERLAP - 1.dp else 0.dp, end = if (onLeft) 0.dp else EDGE_PANEL_OVERLAP - 1.dp)
                .width(2.dp)
                .fillMaxHeight()
                .background(themeColors.surfaceVariant)
        )
        // Capsule hangs off the edge on the map side, so it never covers panel cards.
        Column(
            modifier = Modifier
                .align(if (onLeft) Alignment.CenterEnd else Alignment.CenterStart)
                .width(EDGE_CAPSULE_WIDTH)
                .clip(
                    if (onLeft) RoundedCornerShape(topEnd = 12.dp, bottomEnd = 12.dp)
                    else RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp)
                )
                .background(themeColors.surface)
                .padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            EdgeButton(onClick = prefs::toggleLocked, tag = LiveMapTestTags.PANEL_LOCK) {
                Icon(
                    imageVector = if (prefs.locked) Icons.Default.Lock else Icons.Default.LockOpen,
                    contentDescription = if (prefs.locked) "Unlock panel layout" else "Lock panel layout",
                    tint = if (prefs.locked) themeColors.accent else themeColors.mutedText,
                    modifier = Modifier.size(18.dp)
                )
            }
            if (!prefs.locked) {
                // Grip: shows the edge can be dragged.
                Column(
                    modifier = Modifier.padding(vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    repeat(3) {
                        Spacer(
                            modifier = Modifier
                                .size(width = 14.dp, height = 2.dp)
                                .clip(RoundedCornerShape(1.dp))
                                .background(themeColors.mutedText)
                        )
                    }
                }
                EdgeButton(onClick = prefs::swapSide, tag = LiveMapTestTags.PANEL_SWAP) {
                    Icon(
                        imageVector = Icons.Default.SwapHoriz,
                        contentDescription = if (prefs.side == PanelSide.LEFT) "Move panel to the right" else "Move panel to the left",
                        tint = themeColors.mutedText,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun EdgeButton(onClick: () -> Unit, tag: String, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .size(width = EDGE_CAPSULE_WIDTH, height = 40.dp)
            .clickable(onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) { content() }
}

/** Part of the touch strip over the panel: exactly the panel's outer padding, no card overlap. */
internal val EDGE_PANEL_OVERLAP = 10.dp
internal val EDGE_CAPSULE_WIDTH = 30.dp
/** Touch strip: the panel's outer padding plus the capsule on the map side. */
internal val EDGE_TOUCH_WIDTH = EDGE_PANEL_OVERLAP + EDGE_CAPSULE_WIDTH
