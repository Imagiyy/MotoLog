package com.abrar.motolog.service

import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Voice Announcer for motorcycle riders using Bluetooth helmet communicators (e.g. Sena, Cardo).
 *
 * Speaks ride status (start, pause, resume, speed warning, ride summary) through the shared
 * [SpeechCoordinator], which owns the single TTS engine and requests transient ducking audio focus so
 * announcements are audible over intercom music and never overlap navigation prompts.
 */
@Singleton
class HelmetVoiceAnnouncer @Inject constructor(
    private val speech: SpeechCoordinator
) {

    @Volatile
    private var isEnabled = false

    fun setEnabled(enabled: Boolean) {
        this.isEnabled = enabled
    }

    fun speak(text: String) {
        if (!isEnabled) return
        speech.speak(text, SpeechSource.HELMET)
    }

    fun announceRideStarted() {
        speak("Ride tracking started. Ride safe.")
    }

    fun announceRideResumedAfterInterruption() {
        speak("Ride recording resumed.")
    }

    fun announcePaused() {
        speak("Ride paused.")
    }

    fun announceResumed() {
        speak("Resuming ride.")
    }

    /**
     * Queued (not flushed): flushing would cut off a turn instruction from the navigation announcer,
     * which shares the same engine.
     */
    fun announceSpeedWarning() {
        speak("Speed limit exceeded.")
    }

    fun rideCompletedMessage(distanceKm: Double, avgSpeedKmh: Double, isMetric: Boolean): String {
        val distUnit = if (isMetric) "kilometers" else "miles"
        val distVal = if (isMetric) distanceKm else distanceKm * 0.621371
        val spdUnit = if (isMetric) "kilometers per hour" else "miles per hour"
        val spdVal = if (isMetric) avgSpeedKmh else avgSpeedKmh * 0.621371
        return String.format(
            Locale.US,
            "Ride completed. Distance %.1f %s. Average speed %.0f %s.",
            distVal,
            distUnit,
            spdVal,
            spdUnit
        )
    }

    fun announceRideCompleted(distanceKm: Double, avgSpeedKmh: Double, isMetric: Boolean) {
        speak(rideCompletedMessage(distanceKm, avgSpeedKmh, isMetric))
    }

    /**
     * Speaks the ride summary and suspends until it has been spoken (or [timeoutMs] passes), so the
     * service can stop itself without cutting the summary off. Returns immediately when disabled.
     */
    suspend fun announceRideCompletedAndAwait(
        distanceKm: Double,
        avgSpeedKmh: Double,
        isMetric: Boolean,
        timeoutMs: Long
    ): Boolean {
        if (!isEnabled) return true
        return speech.speakAndAwait(rideCompletedMessage(distanceKm, avgSpeedKmh, isMetric), SpeechSource.HELMET, timeoutMs)
    }

    /** Stops all queued speech (shared engine). Not called on a normal ride stop. */
    fun stop() {
        speech.stopAll()
    }
}
