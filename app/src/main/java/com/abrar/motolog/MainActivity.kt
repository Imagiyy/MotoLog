package com.abrar.motolog

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.abrar.motolog.data.settings.SettingsRepository
import com.abrar.motolog.domain.repository.TrackingRepository
import com.abrar.motolog.shared.domain.repository.TrackingSessionState
import com.abrar.motolog.ui.navigation.MotoLogNavGraph
import com.abrar.motolog.ui.navigation.NavIntentEvent
import com.abrar.motolog.ui.startup.StartupLoadingPolicy
import com.abrar.motolog.ui.startup.StartupLoadingScreen
import com.abrar.motolog.ui.theme.MotoLogTheme
import com.abrar.motolog.ui.theme.ThemeMode
import com.abrar.motolog.ui.theme.motoColors
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Single activity for MotoLog.
 * Hydrates persisted DataStore theme preferences behind a branded loading screen
 * so cold start transitions smoothly without unstyled flashes or duplicate recompositions.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var settingsRepository: SettingsRepository

    @Inject
    lateinit var trackingRepository: TrackingRepository

    private val navEventChannel = Channel<NavIntentEvent>(Channel.BUFFERED)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (LaunchIntentPolicy.shouldHandleOnCreate(
                isRecreated = savedInstanceState != null,
                intentFlags = intent?.flags ?: 0
            )
        ) {
            handleIntent(intent)
        }
        if (savedInstanceState == null) {
            clearStaleBikeSelection()
        }
        setContent {
            val themeConfigOrNull by settingsRepository.dashboardThemeConfig
                .collectAsStateWithLifecycle(initialValue = null)
            val appStartupFlow = remember(application) {
                (application as? MotoLogApp)?.isStartupReady ?: flowOf(true)
            }
            val appStartupReady by appStartupFlow.collectAsStateWithLifecycle(
                initialValue = (application as? MotoLogApp)?.isStartupReady?.value ?: true
            )
            var activeNavEvent by remember { androidx.compose.runtime.mutableStateOf<NavIntentEvent?>(null) }
            LaunchedEffect(activeNavEvent) {
                if (activeNavEvent == null) {
                    activeNavEvent = navEventChannel.receive()
                }
            }

            var minSplashElapsed by rememberSaveable { mutableStateOf(false) }
            val splashStartElapsedMs = rememberSaveable { SystemClock.elapsedRealtime() }
            LaunchedEffect(minSplashElapsed) {
                if (!minSplashElapsed) {
                    val remainingMs = StartupLoadingPolicy.remainingMinDisplayMs(
                        startedElapsedMs = splashStartElapsedMs,
                        nowElapsedMs = SystemClock.elapsedRealtime()
                    )
                    if (remainingMs > 0L) {
                        delay(remainingMs)
                    }
                    minSplashElapsed = true
                }
            }

            val isStartupReady = appStartupReady && themeConfigOrNull != null
            val showLoadingOverlay = StartupLoadingPolicy.shouldShowLoadingOverlay(
                isMinDurationElapsed = minSplashElapsed,
                isStartupReady = isStartupReady
            )
            val sessionState by trackingRepository.sessionState
                .collectAsStateWithLifecycle(initialValue = TrackingSessionState.Idle)
            val isRideActive = sessionState is TrackingSessionState.WaitingForGps ||
                sessionState is TrackingSessionState.Tracking

            // The app follows the phone's dark/light setting; there is no theme option.
            MotoLogTheme(
                themeMode = if (isSystemInDarkTheme()) ThemeMode.SUMI_SHU else ThemeMode.WASHI
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (isStartupReady) {
                        MotoLogNavGraph(
                            navEvent = activeNavEvent,
                            onNavEventConsumed = { activeNavEvent = null },
                            isRideActive = isRideActive
                        )
                    }

                    AnimatedVisibility(
                        visible = showLoadingOverlay,
                        exit = fadeOut(animationSpec = tween(durationMillis = 240))
                    ) {
                        StartupLoadingScreen(
                            themeColors = MaterialTheme.motoColors
                        )
                    }
                }
            }
        }
    }

    /**
     * A cloud restore or reinstall can bring back a current_bike_id whose bike no longer
     * exists. Clear it once startup work (including pending restore recovery) has finished,
     * so it cannot race a restore that is about to write a valid selection.
     */
    private fun clearStaleBikeSelection() {
        val startupReady = (application as? MotoLogApp)?.isStartupReady
        lifecycleScope.launch {
            try {
                startupReady?.first { it }
                settingsRepository.clearStaleCurrentBikeId()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("MainActivity", "Could not validate the selected bike", e)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        val bikeId = intent.getLongExtra("EXTRA_NAV_BIKE_ID", -1L)
        val documentId = intent.getLongExtra(com.abrar.motolog.service.DocumentReminderManager.EXTRA_NAV_DOCUMENT_ID, -1L)
        val requestStop = intent.getBooleanExtra("EXTRA_REQUEST_STOP", false)
        if (intent.getBooleanExtra(com.abrar.motolog.service.RideNotificationManager.EXTRA_START_RIDE, false)) {
            // Auto start prompt: the rider tapped "Start ride".
            intent.removeExtra(com.abrar.motolog.service.RideNotificationManager.EXTRA_START_RIDE)
            val state = trackingRepository.sessionState.value
            if (state is com.abrar.motolog.shared.domain.repository.TrackingSessionState.Idle ||
                state is com.abrar.motolog.shared.domain.repository.TrackingSessionState.Stopped
            ) {
                trackingRepository.startTracking()
            }
        }
        when {
            bikeId > 0L -> navEventChannel.trySend(NavIntentEvent.NavigateToBike(bikeId))
            documentId > 0L -> navEventChannel.trySend(NavIntentEvent.NavigateToDocument(documentId))
            requestStop -> navEventChannel.trySend(NavIntentEvent.RequestStopRide)
        }
    }
}

/**
 * Decides whether the launch intent seen in onCreate should be acted on.
 *
 * On recreation (rotation, process death) the activity still holds the intent it was first
 * started with, and relaunching from Recents replays the original extras. Handling those again
 * would re-fire notification actions such as "stop ride" or "open bike".
 */
internal object LaunchIntentPolicy {
    fun shouldHandleOnCreate(isRecreated: Boolean, intentFlags: Int): Boolean {
        if (isRecreated) return false
        return intentFlags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0
    }
}
