package com.abrar.motolog.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.Button
import androidx.glance.ButtonDefaults
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.abrar.motolog.MainActivity
import com.abrar.motolog.service.RideNotificationManager
import com.abrar.motolog.shared.domain.repository.TrackingSessionState

/**
 * MotoLog home-screen widget. Idle: this week's riding, the last ride and Start ride.
 * Recording: distance, moving time, speed and Stop (plus Pause/Resume when wide enough).
 */
class MotoLogWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(setOf(SMALL, WIDE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val store = WidgetEntryPoint.get(context).widgetModelStore()
        try {
            store.refresh()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.w("MotoLogWidget", "Could not load widget data", e)
        }
        provideContent {
            val model by store.model.collectAsState()
            GlanceTheme {
                WidgetContent(model ?: PLACEHOLDER)
            }
        }
    }

    companion object {
        val SMALL = DpSize(110.dp, 110.dp)
        val WIDE = DpSize(250.dp, 110.dp)

        private val PLACEHOLDER = WidgetModel.Idle(
            weekDistance = "",
            weekSummary = "This week",
            lastRideName = null,
            lastRideDetail = null
        )
    }
}

class MotoLogWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MotoLogWidget()
}

// --- Actions ---------------------------------------------------------------------------------

private fun openAppIntent(context: Context): Intent =
    Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        data = Uri.parse("motolog-widget://open")
    }

/**
 * Android 14 will not let a widget click start a location foreground service on its own, so
 * Start opens the app, which starts the ride (MainActivity handles EXTRA_START_RIDE).
 */
private fun startRideIntent(context: Context): Intent =
    Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        data = Uri.parse("motolog-widget://start")
        putExtra(RideNotificationManager.EXTRA_START_RIDE, true)
    }

/** Shared body of the ride controls: act only when a ride is running, then redraw. */
private suspend fun rideControl(context: Context, command: (com.abrar.motolog.domain.repository.TrackingRepository) -> Unit) {
    val entryPoint = WidgetEntryPoint.get(context)
    val repository = entryPoint.trackingRepository()
    val state = repository.sessionState.value
    if (state is TrackingSessionState.Tracking || state is TrackingSessionState.WaitingForGps) {
        try {
            command(repository)
        } catch (e: Exception) {
            Log.w("MotoLogWidget", "Ride control from the widget failed", e)
        }
    }
    // Also fixes a widget left showing a ride that is no longer running.
    entryPoint.widgetUpdater().pushNow()
}

class StopRideAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) =
        rideControl(context) { it.stopTracking() }
}

class PauseRideAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) =
        rideControl(context) { it.pauseTracking() }
}

class ResumeRideAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) =
        rideControl(context) { it.resumeTracking() }
}

// --- Layout ----------------------------------------------------------------------------------

@Composable
private fun WidgetContent(model: WidgetModel) {
    val context = LocalContext.current
    val wide = LocalSize.current.width >= MotoLogWidget.WIDE.width
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(20.dp)
            .background(GlanceTheme.colors.widgetBackground)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .clickable(actionStartActivity(openAppIntent(context)))
    ) {
        when (model) {
            is WidgetModel.Idle -> IdleContent(model, wide, actionStartActivity(startRideIntent(context)))
            is WidgetModel.Recording -> RecordingContent(model, wide)
        }
    }
}

@Composable
private fun Label(text: String, primary: Boolean = false) {
    Text(
        text = text,
        maxLines = 1,
        style = TextStyle(
            color = if (primary) GlanceTheme.colors.primary else GlanceTheme.colors.onSurfaceVariant,
            fontSize = 12.sp,
            fontWeight = if (primary) FontWeight.Medium else FontWeight.Normal
        )
    )
}

@Composable
private fun BigNumber(text: String) {
    Text(
        text = text,
        maxLines = 1,
        style = TextStyle(
            color = GlanceTheme.colors.onSurface,
            fontSize = 24.sp,
            fontWeight = FontWeight.Medium
        )
    )
}

@Composable
private fun BodyText(text: String, medium: Boolean = false) {
    Text(
        text = text,
        maxLines = 1,
        style = TextStyle(
            color = GlanceTheme.colors.onSurface,
            fontSize = 13.sp,
            fontWeight = if (medium) FontWeight.Medium else FontWeight.Normal
        )
    )
}

@Composable
private fun ColumnScope.IdleContent(model: WidgetModel.Idle, wide: Boolean, startRide: Action) {
    Row(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
        Column(modifier = GlanceModifier.defaultWeight()) {
            Text(
                text = "MotoLog",
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
            )
            if (model.weekDistance.isNotEmpty()) BigNumber(model.weekDistance)
            Label(model.weekSummary)
        }
        if (wide && model.lastRideName != null && model.lastRideDetail != null) {
            Spacer(GlanceModifier.width(12.dp))
            Column(modifier = GlanceModifier.defaultWeight()) {
                Label("Last ride")
                BodyText(model.lastRideName, medium = true)
                Label(model.lastRideDetail)
            }
        }
    }
    Spacer(GlanceModifier.height(8.dp))
    Button(
        text = "Start ride",
        onClick = startRide,
        modifier = GlanceModifier.fillMaxWidth()
    )
}

@Composable
private fun ColumnScope.RecordingContent(model: WidgetModel.Recording, wide: Boolean) {
    Column(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
        Label(model.status, primary = true)
        BigNumber(model.distance)
        if (wide) {
            Row(modifier = GlanceModifier.fillMaxWidth()) {
                Column(modifier = GlanceModifier.defaultWeight()) {
                    Label("Moving time")
                    BodyText(model.movingTime, medium = true)
                }
                Column(modifier = GlanceModifier.defaultWeight()) {
                    Label("Speed")
                    BodyText(model.speed, medium = true)
                }
            }
        } else {
            Label("${model.movingTime} · ${model.speed}")
        }
    }
    Spacer(GlanceModifier.height(8.dp))
    if (wide && model.canPause) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                text = if (model.isManuallyPaused) "Resume" else "Pause",
                onClick = if (model.isManuallyPaused) {
                    actionRunCallback<ResumeRideAction>()
                } else {
                    actionRunCallback<PauseRideAction>()
                },
                colors = ButtonDefaults.buttonColors(
                    backgroundColor = GlanceTheme.colors.secondaryContainer,
                    contentColor = GlanceTheme.colors.onSecondaryContainer
                ),
                modifier = GlanceModifier.defaultWeight()
            )
            Spacer(GlanceModifier.width(8.dp))
            StopButton(GlanceModifier.defaultWeight())
        }
    } else {
        StopButton(GlanceModifier.fillMaxWidth())
    }
}

@Composable
private fun StopButton(modifier: GlanceModifier) {
    Button(
        text = "Stop ride",
        onClick = actionRunCallback<StopRideAction>(),
        colors = ButtonDefaults.buttonColors(
            backgroundColor = GlanceTheme.colors.error,
            contentColor = GlanceTheme.colors.onError
        ),
        modifier = modifier
    )
}
