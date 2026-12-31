package com.abrar.motolog.ui.live.retro

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** Navigation route line: a saturated blue that reads on light and dark map styles. */
internal val NavRouteColor = Color(0xFF3B82F6)

/** Darker outline under the route line so it stands out from roads of similar colour. */
internal val NavRouteCasingColor = Color(0xFF1D4ED8)

/** Destination pin. */
internal val NavDestinationColor = Color(0xFFE53935)

/** Camera pitch while navigating head-up (Google Maps uses a similar 3D tilt). */
internal const val NAV_TILT_DEGREES = 50.0

/** Camera pitch while following a ride head-up without a route. */
internal const val RIDE_TILT_DEGREES = 35.0

/** Share of the visible map height added as top padding in head-up navigation: puts the marker low. */
internal const val NAV_LOOK_AHEAD_FRACTION = 0.38f

/** Rider heading arrow (points up, i.e. north before rotation): blue chevron with a white border. */
internal val NavigationArrowIcon: ImageVector = ImageVector.Builder(
    name = "NavigationArrow",
    defaultWidth = 34.dp,
    defaultHeight = 34.dp,
    viewportWidth = 34f,
    viewportHeight = 34f
).apply {
    path(
        fill = SolidColor(NavRouteColor),
        stroke = SolidColor(Color.White),
        strokeLineWidth = 2.5f,
        strokeLineJoin = StrokeJoin.Round
    ) {
        moveTo(17f, 3f)
        lineTo(29f, 30f)
        lineTo(17f, 24f)
        lineTo(5f, 30f)
        close()
    }
}.build()

/** Duration of the eased fly-back when the rider taps Re-centre. */
internal const val RECENTER_ANIMATION_MS = 700L

/** How long the full OpenStreetMap credit stays visible before folding into the (i) chip. */
internal const val ATTRIBUTION_VISIBLE_MS = 6_000L
