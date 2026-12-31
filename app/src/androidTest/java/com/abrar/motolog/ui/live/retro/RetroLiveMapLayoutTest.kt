package com.abrar.motolog.ui.live.retro

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.abrar.motolog.ui.navigation.NavigationUiState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Layout regression tests for the live-map HUD: in landscape with navigation the cards must
 * sit side by side with the map (no stacking), and in portrait the bottom HUD must stay below
 * the turn card instead of growing over it.
 */
@RunWith(AndroidJUnit4::class)
class RetroLiveMapLayoutTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun setContent(
        width: Dp,
        height: Dp,
        navState: NavigationUiState.Navigating?,
        statusBanner: LiveStatusBanner? = null
    ) {
        composeRule.setContent {
            Box(modifier = Modifier.size(width, height)) {
                RetroLiveMapLayoutPreviewContent(navState = navState, statusBanner = statusBanner)
            }
        }
        composeRule.waitForIdle()
    }

    private fun bounds(tag: String): DpRect =
        composeRule.onNodeWithTag(tag, useUnmergedTree = true).getUnclippedBoundsInRoot()

    private fun DpRect.overlaps(other: DpRect): Boolean =
        Rect(left.value, top.value, right.value, bottom.value)
            .overlaps(Rect(other.left.value, other.top.value, other.right.value, other.bottom.value))

    private fun DpRect.contains(other: DpRect): Boolean =
        other.left >= left - 0.5.dp && other.right <= right + 0.5.dp &&
            other.top >= top - 0.5.dp && other.bottom <= bottom + 0.5.dp

    @Test
    fun landscapeNavigation_sidePanelAndMapDoNotOverlap() {
        setContent(800.dp, 360.dp, previewNavigatingState())

        val panel = bounds(LiveMapTestTags.SIDE_PANEL)
        val map = bounds(LiveMapTestTags.MAP_PANE)
        assertFalse("side panel overlaps map pane", panel.overlaps(map))
        assertTrue("turn card outside side panel", panel.contains(bounds(LiveMapTestTags.TURN_CARD)))

        val controls = bounds(LiveMapTestTags.SPEED_CONTROLS)
        assertTrue("speed/controls clipped by screen", controls.bottom <= 360.dp + 0.5.dp)
        assertTrue("speed/controls outside side panel", panel.contains(controls))

        assertTrue("attribution not on the map pane", map.contains(bounds(LiveMapTestTags.ATTRIBUTION)))
        composeRule.onNodeWithText("© OpenMapTiles © OpenStreetMap contributors").assertIsDisplayed()
        // Route pill duplicates the nav summary and must be hidden while navigating.
        composeRule.onNodeWithText("Route").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("End route").assertExists()
    }

    @Test
    fun smallLandscapeNavigation_speedControlsStayOnScreen() {
        setContent(640.dp, 320.dp, previewNavigatingState())

        val controls = bounds(LiveMapTestTags.SPEED_CONTROLS)
        assertTrue(controls.bottom <= 320.dp + 0.5.dp)
        assertFalse(bounds(LiveMapTestTags.SIDE_PANEL).overlaps(bounds(LiveMapTestTags.MAP_PANE)))
        composeRule.onNodeWithText("Hold stop").assertIsDisplayed()
    }

    @Test
    fun portraitNavigation_isMinimalByDefault() {
        setContent(411.dp, 891.dp, previewNavigatingState())

        // Collapsed: banner + ETA bar only; stats and Remaining/ETA cards are gone.
        val turnCard = bounds(LiveMapTestTags.TURN_CARD)
        val bottomHud = bounds(LiveMapTestTags.BOTTOM_HUD)
        val covered = (turnCard.bottom - turnCard.top) + (bottomHud.bottom - bottomHud.top)
        assertTrue("nav HUD covers too much of the map: $covered", covered < 891.dp * 0.45f)
        composeRule.onNodeWithText("Hold stop").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("End route").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Show ride details").assertIsDisplayed()
    }

    @Test
    fun portraitSmallPhoneNavigation_bottomHudStaysBelowTurnCard() {
        setContent(360.dp, 600.dp, previewNavigatingState())

        val turnCard = bounds(LiveMapTestTags.TURN_CARD)
        val bottomHud = bounds(LiveMapTestTags.BOTTOM_HUD)
        assertTrue("bottom HUD drawn over turn card", bottomHud.top >= turnCard.bottom)
        assertTrue("bottom HUD clipped", bottomHud.bottom <= 600.dp + 0.5.dp)
    }

    @Test
    fun landscapeWithoutNavigation_usesSidePanel() {
        setContent(800.dp, 360.dp, null)

        assertFalse(bounds(LiveMapTestTags.SIDE_PANEL).overlaps(bounds(LiveMapTestTags.MAP_PANE)))
        composeRule.onNodeWithText("Route").assertIsDisplayed()
    }

    @Test
    fun landscapeLocationBanner_staysInSidePanelAboveControls() {
        setContent(640.dp, 360.dp, previewNavigatingState(), previewLocationBanner)

        val panel = bounds(LiveMapTestTags.SIDE_PANEL)
        val banner = bounds(LiveMapTestTags.LOCATION_BANNER)
        val controls = bounds(LiveMapTestTags.SPEED_CONTROLS)
        assertTrue("banner outside side panel", panel.contains(banner))
        assertFalse("banner overlaps map pane", banner.overlaps(bounds(LiveMapTestTags.MAP_PANE)))
        assertFalse("banner overlaps speed/controls", banner.overlaps(controls))
        assertTrue("speed/controls clipped by screen", controls.bottom <= 360.dp + 0.5.dp)
    }

    @Test
    fun portraitLocationBanner_sitsBetweenTurnCardAndBottomHud() {
        setContent(360.dp, 640.dp, previewNavigatingState(), previewLocationBanner)

        val banner = bounds(LiveMapTestTags.LOCATION_BANNER)
        val turnCard = bounds(LiveMapTestTags.TURN_CARD)
        val bottomHud = bounds(LiveMapTestTags.BOTTOM_HUD)
        assertTrue("banner overlaps turn card", banner.top >= turnCard.bottom)
        assertTrue("bottom HUD drawn over banner", bottomHud.top >= banner.bottom)
        assertTrue("bottom HUD clipped", bottomHud.bottom <= 640.dp + 0.5.dp)
    }
}
