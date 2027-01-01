package com.abrar.motolog.widget

import com.abrar.motolog.shared.domain.model.PauseState
import com.abrar.motolog.shared.domain.model.RideStats
import com.abrar.motolog.shared.domain.repository.TrackingSessionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetPhaseTest {

    @Test
    fun `phases map from session state`() {
        assertEquals(WidgetPhase.IDLE, WidgetPhase.of(TrackingSessionState.Idle))
        assertEquals(WidgetPhase.IDLE, WidgetPhase.of(TrackingSessionState.Stopped()))
        assertEquals(WidgetPhase.WAITING_FOR_GPS, WidgetPhase.of(TrackingSessionState.WaitingForGps()))
        assertEquals(WidgetPhase.RECORDING, WidgetPhase.of(TrackingSessionState.Tracking(rideId = 1L)))
        assertEquals(
            WidgetPhase.AUTO_PAUSED,
            WidgetPhase.of(TrackingSessionState.Tracking(rideId = 1L, pauseState = PauseState.AUTO_PAUSED))
        )
        assertEquals(
            WidgetPhase.PAUSED,
            WidgetPhase.of(TrackingSessionState.Tracking(rideId = 1L, pauseState = PauseState.MANUALLY_PAUSED))
        )
    }

    @Test
    fun `live stats changing does not change the phase`() {
        val a = TrackingSessionState.Tracking(rideId = 1L, stats = RideStats(totalDistanceMeters = 10.0))
        val b = TrackingSessionState.Tracking(rideId = 1L, stats = RideStats(totalDistanceMeters = 900.0))
        assertEquals(WidgetPhase.of(a), WidgetPhase.of(b))
    }

    @Test
    fun `only a moving ride needs periodic redraws`() {
        assertTrue(WidgetPhase.RECORDING.needsTicks)
        WidgetPhase.entries.filter { it != WidgetPhase.RECORDING }.forEach { assertFalse(it.needsTicks) }
    }
}
