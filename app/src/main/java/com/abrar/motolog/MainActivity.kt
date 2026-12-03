package com.abrar.motolog

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.abrar.motolog.data.settings.DashboardThemeConfig
import com.abrar.motolog.data.settings.SettingsRepository
import com.abrar.motolog.domain.repository.TrackingRepository
import com.abrar.motolog.shared.domain.repository.TrackingSessionState
import com.abrar.motolog.ui.navigation.MotoLogNavGraph
import com.abrar.motolog.ui.navigation.NavIntentEvent
import com.abrar.motolog.ui.startup.StartupLoadingPolicy
import com.abrar.motolog.ui.startup.StartupLoadingScreen
import com.abrar.motolog.ui.theme.MotoLogTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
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
        handleIntent(intent)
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
            val resolvedTheme = themeConfigOrNull ?: DashboardThemeConfig()
            val showLoadingOverlay = StartupLoadingPolicy.shouldShowLoadingOverlay(
                isMinDurationElapsed = minSplashElapsed,
                isStartupReady = isStartupReady
            )
            val sessionState by trackingRepository.sessionState
                .collectAsStateWithLifecycle(initialValue = TrackingSessionState.Idle)
            val isRideActive = sessionState is TrackingSessionState.WaitingForGps ||
                sessionState is TrackingSessionState.Tracking

            MotoLogTheme(
                textColor = Color(resolvedTheme.textColor),
                backgroundColor = Color(resolvedTheme.backgroundColor),
                accentColor = Color(resolvedTheme.accentColor),
                componentColor = Color(resolvedTheme.componentColor)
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
                            accentColor = Color(resolvedTheme.accentColor),
                            backgroundColor = Color(resolvedTheme.backgroundColor),
                            textColor = Color(resolvedTheme.textColor)
                        )
                    }
                }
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
        val requestStop = intent.getBooleanExtra("EXTRA_REQUEST_STOP", false)
        when {
            bikeId > 0L -> navEventChannel.trySend(NavIntentEvent.NavigateToBike(bikeId))
            requestStop -> navEventChannel.trySend(NavIntentEvent.RequestStopRide)
        }
    }
}
