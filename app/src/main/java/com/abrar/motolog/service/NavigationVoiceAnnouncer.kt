package com.abrar.motolog.service

import com.abrar.motolog.shared.domain.voice.VoiceAnnouncer
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Text-To-Speech voice announcer for turn-by-turn navigation guidance.
 *
 * Speaks through the shared [SpeechCoordinator] (one TTS engine for the whole app), which holds
 * AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK with USAGE_ASSISTANCE_NAVIGATION_GUIDANCE from the first queued
 * utterance until the last one finishes, is stopped, or fails. Helmet ride announcements share the
 * same queue, so the two never talk over each other.
 */
@Singleton
class NavigationVoiceAnnouncer @Inject constructor(
    private val speech: SpeechCoordinator
) : VoiceAnnouncer {

    @Volatile
    private var isMuted = false

    @Volatile
    private var isGloballyEnabled = true

    /** Set global preference from Settings DataStore. */
    override fun setGloballyEnabled(enabled: Boolean) {
        this.isGloballyEnabled = enabled
        if (!enabled) stop()
    }

    /** Toggle or set active session mute status. */
    override fun setMuted(muted: Boolean) {
        this.isMuted = muted
        if (muted) stop()
    }

    override fun isMuted(): Boolean = isMuted

    /**
     * Speak a navigation announcement.
     *
     * @param isUrgent If true, flushes any queued speech and speaks immediately.
     */
    override fun speak(text: String, isUrgent: Boolean) {
        if (isMuted || !isGloballyEnabled || text.isBlank()) return
        speech.speak(text, SpeechSource.NAVIGATION, flush = isUrgent)
    }

    /** Stop speech synthesis and release audio focus. */
    override fun stop() {
        speech.stopAll()
    }

    /**
     * The engine is shared with the helmet announcer and lives for the whole process, so this only
     * stops speech; it does not shut the engine down.
     */
    override fun shutdown() {
        stop()
    }
}
