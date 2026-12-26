package com.abrar.motolog.service

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pure bookkeeping deciding when audio focus is requested and released.
 *
 * Focus is requested when the first utterance is queued and released only when every queued utterance
 * has finished (onDone), been stopped (onStop, including those flushed by QUEUE_FLUSH or stop()), or
 * failed (onError). Callbacks for unknown ids (already flushed) are ignored.
 */
class UtteranceFocusTracker {
    private val pending = LinkedHashSet<String>()

    /** @return true if audio focus must be requested now (nothing was pending before). */
    @Synchronized
    fun onEnqueue(utteranceId: String, flush: Boolean): Boolean {
        val hadPending = pending.isNotEmpty()
        if (flush) pending.clear()
        pending.add(utteranceId)
        return !hadPending
    }

    /** @return true if audio focus must be released now (this was the last pending utterance). */
    @Synchronized
    fun onFinished(utteranceId: String?): Boolean {
        if (utteranceId == null || !pending.remove(utteranceId)) return false
        return pending.isEmpty()
    }

    /** stop() on the engine: everything is dropped. @return true if focus was held. */
    @Synchronized
    fun onStopAll(): Boolean {
        val had = pending.isNotEmpty()
        pending.clear()
        return had
    }

    @Synchronized
    fun pendingCount(): Int = pending.size

    @Synchronized
    fun isPending(utteranceId: String): Boolean = utteranceId in pending
}

/** Who is speaking; only used for utterance ids and logging. */
enum class SpeechSource(val prefix: String) { HELMET("helmet"), NAVIGATION("nav") }

/**
 * The single Text-To-Speech engine and audio-focus owner shared by [HelmetVoiceAnnouncer] and
 * [NavigationVoiceAnnouncer], so the two never talk over each other and music/intercom audio is ducked
 * (AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK, USAGE_ASSISTANCE_NAVIGATION_GUIDANCE) for exactly as long as
 * something is queued.
 */
@Singleton
class SpeechCoordinator @Inject constructor(
    @ApplicationContext private val context: Context
) : TextToSpeech.OnInitListener {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var tts: TextToSpeech? = null
    private val isReady = AtomicBoolean(false)
    private val tracker = UtteranceFocusTracker()
    private val focusLock = Any()
    private var focusRequest: AudioFocusRequest? = null
    private var focusHeld = false
    private val idCounter = AtomicLong(0)
    private val waiters = ConcurrentHashMap<String, CompletableDeferred<Unit>>()
    private val mainHandler = Handler(Looper.getMainLooper())

    /** If the engine never reports completion (engine crash), release focus anyway so music is not ducked forever. */
    private val focusWatchdog = Runnable {
        if (tracker.onStopAll()) abandonFocus()
        completeAllWaiters()
    }

    private val speechAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    init {
        tts = try {
            TextToSpeech(context, this)
        } catch (_: Exception) {
            null
        }
    }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        val engine = tts ?: return
        val result = engine.setLanguage(Locale.US)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) return
        engine.setAudioAttributes(speechAttributes)
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}

            override fun onDone(utteranceId: String?) = finished(utteranceId)

            override fun onStop(utteranceId: String?, interrupted: Boolean) = finished(utteranceId)

            @Deprecated("Deprecated in Java", ReplaceWith("onError(utteranceId, -1)"))
            override fun onError(utteranceId: String?) = finished(utteranceId)

            override fun onError(utteranceId: String?, errorCode: Int) = finished(utteranceId)
        })
        isReady.set(true)
    }

    val isInitialized: Boolean get() = isReady.get()

    /**
     * Queue [text]. [flush] drops everything queued (from either announcer) first.
     * @return the utterance id, or null if the engine is not ready or the text is blank.
     */
    fun speak(text: String, source: SpeechSource, flush: Boolean = false): String? {
        if (!isReady.get() || text.isBlank()) return null
        val engine = tts ?: return null
        val id = "motolog_${source.prefix}_${idCounter.incrementAndGet()}"
        if (flush) completeAllWaiters()
        if (tracker.onEnqueue(id, flush)) requestFocus()
        armWatchdog()
        val queued = try {
            engine.speak(text, if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, id)
        } catch (_: Exception) {
            TextToSpeech.ERROR
        }
        if (queued != TextToSpeech.SUCCESS) {
            finished(id)
            return null
        }
        return id
    }

    /**
     * Queue [text] and suspend until it has been spoken (or stopped / failed), at most [timeoutMs].
     * @return true if the utterance completed before the timeout.
     */
    suspend fun speakAndAwait(text: String, source: SpeechSource, timeoutMs: Long): Boolean {
        val waiter = CompletableDeferred<Unit>()
        // Register under a provisional key first so a very fast onDone is not missed.
        val id = synchronized(waiters) {
            val queuedId = speak(text, source) ?: return false
            if (tracker.isPending(queuedId)) waiters[queuedId] = waiter else waiter.complete(Unit)
            queuedId
        }
        val done = withTimeoutOrNull(timeoutMs) { waiter.await() } != null
        waiters.remove(id)
        return done
    }

    /** Stop all speech (both announcers) and release focus. */
    fun stopAll() {
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        if (tracker.onStopAll()) abandonFocus()
        completeAllWaiters()
        mainHandler.removeCallbacks(focusWatchdog)
    }

    private fun finished(utteranceId: String?) {
        if (utteranceId != null) {
            synchronized(waiters) { waiters.remove(utteranceId) }?.complete(Unit)
        }
        if (tracker.onFinished(utteranceId)) {
            mainHandler.removeCallbacks(focusWatchdog)
            abandonFocus()
        } else if (tracker.pendingCount() > 0) {
            armWatchdog()
        }
    }

    private fun completeAllWaiters() {
        val all = synchronized(waiters) { waiters.values.toList().also { waiters.clear() } }
        all.forEach { it.complete(Unit) }
    }

    private fun armWatchdog() {
        mainHandler.removeCallbacks(focusWatchdog)
        mainHandler.postDelayed(focusWatchdog, WATCHDOG_MS)
    }

    private fun requestFocus() {
        synchronized(focusLock) {
            val am = audioManager ?: return
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val request = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                        .setAudioAttributes(speechAttributes)
                        .setAcceptsDelayedFocusGain(false)
                        .setOnAudioFocusChangeListener { /* ducking is handled by the platform */ }
                        .build()
                        .also { focusRequest = it }
                    am.requestAudioFocus(request)
                } else {
                    @Suppress("DEPRECATION")
                    am.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                }
                focusHeld = true
            } catch (_: Exception) {
            }
        }
    }

    private fun abandonFocus() {
        synchronized(focusLock) {
            if (!focusHeld) return
            val am = audioManager ?: return
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    focusRequest?.let { am.abandonAudioFocusRequest(it) }
                } else {
                    @Suppress("DEPRECATION")
                    am.abandonAudioFocus(null)
                }
            } catch (_: Exception) {
            }
            focusHeld = false
        }
    }

    fun shutdown() {
        stopAll()
        try {
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
        isReady.set(false)
    }

    private companion object {
        const val WATCHDOG_MS = 45_000L
    }
}
