package com.abrar.motolog.ui.live.retro

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abrar.motolog.ui.theme.ThemeColors

/**
 * Compact, opaque mid-ride banner for a location problem reported by the tracking service
 * (location switched off, Battery Saver turning GPS off). It is placed inside the layout's
 * column / side panel by the caller, never as a floating overlay, so it cannot cover other HUD cards.
 */
@Composable
internal fun LocationIssueBanner(
    message: String,
    isBlocking: Boolean,
    themeColors: ThemeColors,
    modifier: Modifier = Modifier
) {
    val tint = if (isBlocking) themeColors.gpsError else themeColors.gpsWarning
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .testTag(LiveMapTestTags.LOCATION_BANNER),
        shape = RoundedCornerShape(14.dp),
        color = themeColors.surface,
        shadowElevation = 2.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.LocationOff,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = message,
                color = themeColors.onSurface,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

/** Banner content for the live screen: message plus whether the issue stops recording. */
data class LiveStatusBanner(val message: String, val isBlocking: Boolean)
