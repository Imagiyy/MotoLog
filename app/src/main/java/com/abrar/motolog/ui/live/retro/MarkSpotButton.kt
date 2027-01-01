package com.abrar.motolog.ui.live.retro

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.abrar.motolog.ui.theme.MotoLogTelemetryTypography
import com.abrar.motolog.ui.theme.ThemeColors

/**
 * One tap saves where the rider is now. Big enough for gloves; [showLabel] false gives an
 * icon-only square for tight bars.
 */
@Composable
internal fun MarkSpotButton(
    onClick: () -> Unit,
    themeColors: ThemeColors,
    modifier: Modifier = Modifier,
    showLabel: Boolean = true,
    minHeight: Dp = GLOVE_TARGET,
    shadow: Dp = 2.dp
) {
    Surface(
        onClick = onClick,
        modifier = modifier
            .heightIn(min = minHeight)
            .widthIn(min = minHeight)
            .semantics {
                contentDescription = "Mark spot"
                role = Role.Button
            }
            .testTag(MARK_SPOT_TEST_TAG),
        shape = RoundedCornerShape(28.dp),
        color = themeColors.surface,
        shadowElevation = shadow
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = minHeight)
                .padding(horizontal = if (showLabel) 18.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
        ) {
            Icon(
                imageVector = Icons.Default.AddLocationAlt,
                contentDescription = null,
                tint = themeColors.accent,
                modifier = Modifier.size(24.dp)
            )
            if (showLabel) {
                Text(
                    text = "Mark spot",
                    color = themeColors.onSurface,
                    style = MotoLogTelemetryTypography.midRideAction,
                    maxLines = 1
                )
            }
        }
    }
}

internal const val MARK_SPOT_TEST_TAG = "live_mark_spot"
