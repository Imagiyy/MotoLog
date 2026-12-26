package com.abrar.motolog.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Turn guidance shown in the ride notification.
 */
data class RideGuidance(
    val destinationName: String,
    /** Ready-to-render banner text from NavigationUiState.Navigating.primaryInstructionText. */
    val instructionText: String,
    val remainingDistanceMeters: Double?
)

/**
 * Hands the navigation banner to [TrackingService] for its notification. Navigation state lives in a
 * ViewModel the service cannot see, so LiveViewModel publishes it here (see
 * LiveViewModel.bindNavigationGuidance).
 */
@Singleton
class RideGuidanceBridge @Inject constructor() {
    private val _guidance = MutableStateFlow<RideGuidance?>(null)
    val guidance: StateFlow<RideGuidance?> = _guidance.asStateFlow()

    fun publish(guidance: RideGuidance?) {
        _guidance.value = guidance
    }
}
