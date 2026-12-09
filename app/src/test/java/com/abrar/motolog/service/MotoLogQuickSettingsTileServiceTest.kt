package com.abrar.motolog.service

import android.service.quicksettings.Tile
import com.abrar.motolog.shared.domain.model.PauseState
import com.abrar.motolog.shared.domain.model.RideStats
import com.abrar.motolog.shared.domain.repository.TrackingSessionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MotoLogQuickSettingsTileServiceTest {

    @Test
    fun idleState_showsInactiveAndOpensApp() {
        val presentation = resolveQuickSettingsTilePresentation(
            sessionState = TrackingSessionState.Idle,
            isMetric = true
        )

        assertEquals(Tile.STATE_INACTIVE, presentation.state)
        assertEquals(QuickSettingsTileAction.OPEN_APP, presentation.action)
        assertEquals("MotoLog", presentation.label)
        assertTrue(presentation.subtitle.contains("start", ignoreCase = true))
    }

    @Test
    fun waitingForGpsState_showsActiveWithAccuracyAndOpensApp() {
        val presentation = resolveQuickSettingsTilePresentation(
            sessionState = TrackingSessionState.WaitingForGps(accuracyMeters = 18f),
            isMetric = true
        )

        assertEquals(Tile.STATE_ACTIVE, presentation.state)
        assertEquals(QuickSettingsTileAction.OPEN_APP, presentation.action)
        assertEquals("Waiting GPS", presentation.label)
        assertTrue(presentation.subtitle.contains("18 m"))
    }

    @Test
    fun activeRecordingState_showsSpeedDistanceAndTogglesPause() {
        val presentation = resolveQuickSettingsTilePresentation(
            sessionState = TrackingSessionState.Tracking(
                rideId = 1L,
                pauseState = PauseState.RECORDING,
                stats = RideStats(
                    totalDistanceMeters = 12_400.0,
                    currentSpeedKmh = 64.0
                )
            ),
            isMetric = true
        )

        assertEquals(Tile.STATE_ACTIVE, presentation.state)
        assertEquals(QuickSettingsTileAction.PAUSE_TRACKING, presentation.action)
        assertEquals("Recording", presentation.label)
        assertTrue(presentation.subtitle.contains("64 km/h"))
        assertTrue(presentation.subtitle.contains("12.4 km"))
    }

    @Test
    fun manuallyPausedState_showsInactiveAndTogglesResume() {
        val presentation = resolveQuickSettingsTilePresentation(
            sessionState = TrackingSessionState.Tracking(
                rideId = 1L,
                pauseState = PauseState.MANUALLY_PAUSED,
                stats = RideStats(totalDistanceMeters = 8_046.72)
            ),
            isMetric = false
        )

        assertEquals(Tile.STATE_INACTIVE, presentation.state)
        assertEquals(QuickSettingsTileAction.RESUME_TRACKING, presentation.action)
        assertEquals("Ride Paused", presentation.label)
        assertTrue(presentation.subtitle.contains("5.0 mi"))
    }

    @Test
    fun autoPausedAndGpsLostStates_areDistinctlyLabeled() {
        val autoPaused = resolveQuickSettingsTilePresentation(
            sessionState = TrackingSessionState.Tracking(
                rideId = 1L,
                pauseState = PauseState.AUTO_PAUSED,
                stats = RideStats(totalDistanceMeters = 3_000.0)
            ),
            isMetric = true
        )
        assertEquals("Auto-Paused", autoPaused.label)
        assertEquals(QuickSettingsTileAction.PAUSE_TRACKING, autoPaused.action)

        val gpsLost = resolveQuickSettingsTilePresentation(
            sessionState = TrackingSessionState.Tracking(
                rideId = 1L,
                pauseState = PauseState.RECORDING,
                isGpsLost = true,
                stats = RideStats(totalDistanceMeters = 3_000.0)
            ),
            isMetric = true
        )
        assertEquals("GPS Lost", gpsLost.label)
        assertTrue(gpsLost.subtitle.contains("GPS lost"))
    }
}

