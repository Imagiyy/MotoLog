package com.abrar.motolog.ui.navigation

import androidx.compose.foundation.layout.WindowInsetsSides

import androidx.compose.foundation.layout.only

import androidx.compose.foundation.layout.safeDrawing

import androidx.compose.foundation.layout.windowInsetsPadding

import androidx.compose.foundation.layout.fillMaxHeight

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.abrar.motolog.ui.history.HistoryScreen
import com.abrar.motolog.ui.live.LiveScreen
import kotlinx.serialization.Serializable

// ============================================================
// Type-safe navigation routes
// ============================================================

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TwoWheeler
import androidx.compose.ui.unit.dp
import com.abrar.motolog.ui.garage.GarageScreen
import com.abrar.motolog.ui.garage.detail.BikeDetailScreen
import com.abrar.motolog.ui.settings.SettingsScreen

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

@Serializable
data object LiveRoute

@Serializable
data object GarageRoute

@Serializable
data object HistoryRoute

@Serializable
data object SettingsRoute

@Serializable
data class BikeDetailRoute(val bikeId: Long)

@Serializable
data class RideDetailRoute(val rideId: Long)

@Serializable
data object DestinationRoute

@Serializable
data object DocumentsRoute

@Serializable
data class DocumentDetailRoute(val documentId: Long)

/** Add (documentId 0, optionally for [bikeId]) or edit a document. */
@Serializable
data class DocumentEditRoute(val documentId: Long = 0L, val bikeId: Long = -1L)

@Serializable
data object StatsRoute

sealed interface NavIntentEvent {
    data class NavigateToBike(val bikeId: Long) : NavIntentEvent
    data object RequestStopRide : NavIntentEvent
    data class NavigateToDocument(val documentId: Long) : NavIntentEvent
}

/**
 * Bottom navigation destinations for MotoLog.
 */
enum class TopLevelDestination(
    val label: String,
    val icon: ImageVector,
    val route: Any
) {
    LIVE("Live", Icons.Default.Speed, LiveRoute),
    GARAGE("Garage", Icons.Default.TwoWheeler, GarageRoute),
    HISTORY("Rides", Icons.Default.History, HistoryRoute),
    SETTINGS("Settings", Icons.Default.Settings, SettingsRoute)
}

/**
 * Main navigation graph with bottom navigation bar.
 */
@Composable
fun MotoLogNavGraph(
    navEvent: NavIntentEvent? = null,
    onNavEventConsumed: () -> Unit = {},
    isRideActive: Boolean = false
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    androidx.compose.runtime.LaunchedEffect(navEvent) {
        when (val event = navEvent) {
            is NavIntentEvent.NavigateToBike -> {
                navController.navigate(BikeDetailRoute(event.bikeId)) {
                    launchSingleTop = true
                }
                onNavEventConsumed()
            }
            is NavIntentEvent.NavigateToDocument -> {
                navController.navigate(DocumentDetailRoute(event.documentId)) {
                    launchSingleTop = true
                }
                onNavEventConsumed()
            }
            is NavIntentEvent.RequestStopRide -> {
                navController.navigate(LiveRoute) {
                    popUpTo(navController.graph.findStartDestination().id) {
                        saveState = true
                    }
                    launchSingleTop = true
                }
                onNavEventConsumed()
            }
            null -> {}
        }
    }

    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val isLandscape = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val isLiveScreen = currentDestination?.hasRoute(LiveRoute::class) == true
    val isTopLevel = currentDestination?.let { dest ->
        TopLevelDestination.entries.any { dest.hasRoute(it.route::class) }
    } == true
    // Tabs stay reachable in both orientations, except on the live screen mid-ride (the ride
    // screen needs the room). Landscape gets a side rail so the tabs don't eat screen height.
    val showTabs = isTopLevel && !(isLiveScreen && isRideActive)
    val showBottomBar = showTabs && !isLandscape
    val showRail = showTabs && isLandscape
    val hapticFeedback = LocalHapticFeedback.current

    val onTabClick: (TopLevelDestination) -> Unit = { destination ->
        if (currentDestination?.hasRoute(destination.route::class) != true) {
            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
            if (destination.route == LiveRoute) {
                val popped = navController.popBackStack(LiveRoute, inclusive = false, saveState = true)
                if (!popped) {
                    navController.navigate(LiveRoute) {
                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                }
            } else {
                navController.navigate(destination.route) {
                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface
                ) {
                    TopLevelDestination.entries.forEach { destination ->
                        NavigationBarItem(
                            icon = { Icon(imageVector = destination.icon, contentDescription = destination.label) },
                            label = { Text(destination.label) },
                            selected = currentDestination.hasRoute(destination.route::class),
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            onClick = { onTabClick(destination) }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
      androidx.compose.foundation.layout.Row(modifier = Modifier.fillMaxSize()) {
        if (showRail) {
            androidx.compose.material3.NavigationRail(
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .fillMaxHeight()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical))
            ) {
                androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                TopLevelDestination.entries.forEach { destination ->
                    androidx.compose.material3.NavigationRailItem(
                        icon = { Icon(imageVector = destination.icon, contentDescription = destination.label) },
                        label = { Text(destination.label) },
                        selected = currentDestination.hasRoute(destination.route::class),
                        colors = androidx.compose.material3.NavigationRailItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        onClick = { onTabClick(destination) }
                    )
                }
                androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
            }
        }
        val navHostModifier = if (showBottomBar) {
            Modifier.weight(1f).padding(bottom = innerPadding.calculateBottomPadding())
        } else {
            Modifier.weight(1f).navigationBarsPadding()
        }
        NavHost(
            navController = navController,
            startDestination = LiveRoute,
            modifier = navHostModifier,
            enterTransition = { EnterTransition.None },
            exitTransition = { ExitTransition.None },
            popEnterTransition = { EnterTransition.None },
            popExitTransition = { ExitTransition.None }
        ) {
            composable<LiveRoute> {
                LiveScreen(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding(),
                    onNavigateToSettings = {
                        navController.navigate(SettingsRoute) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onNavigateToGarage = {
                        navController.navigate(GarageRoute) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onNavigateToDestination = {
                        navController.navigate(DestinationRoute)
                    },
                    onNavigateToRideDetail = { rideId ->
                        navController.navigate(RideDetailRoute(rideId))
                    }
                )
            }
            composable<GarageRoute> {
                GarageScreen(
                    onNavigateToBikeDetail = { bikeId ->
                        navController.navigate(BikeDetailRoute(bikeId))
                    },
                    onNavigateToDocuments = {
                        navController.navigate(DocumentsRoute)
                    }
                )
            }
            composable<HistoryRoute> {
                HistoryScreen(
                    onNavigateToRideDetail = { rideId ->
                        navController.navigate(RideDetailRoute(rideId))
                    },
                    onNavigateToStats = {
                        navController.navigate(StatsRoute) { launchSingleTop = true }
                    }
                )
            }
            composable<StatsRoute>(
                enterTransition = {
                    slideIntoContainer(
                        towards = AnimatedContentTransitionScope.SlideDirection.Start,
                        animationSpec = tween(250)
                    )
                },
                exitTransition = {
                    slideOutOfContainer(
                        towards = AnimatedContentTransitionScope.SlideDirection.Start,
                        animationSpec = tween(250)
                    )
                },
                popEnterTransition = {
                    slideIntoContainer(
                        towards = AnimatedContentTransitionScope.SlideDirection.End,
                        animationSpec = tween(250)
                    )
                },
                popExitTransition = {
                    slideOutOfContainer(
                        towards = AnimatedContentTransitionScope.SlideDirection.End,
                        animationSpec = tween(250)
                    )
                }
            ) {
                com.abrar.motolog.ui.stats.StatsScreen(
                    onNavigateBack = {
                        navController.popBackStack()
                    },
                    onNavigateToRideDetail = { rideId ->
                        navController.navigate(RideDetailRoute(rideId))
                    }
                )
            }
            composable<SettingsRoute> {
                SettingsScreen(
                    onNavigateBack = {
                        navController.popBackStack()
                    }
                )
            }
            composable<BikeDetailRoute>(
                enterTransition = {
                    slideIntoContainer(
                        towards = AnimatedContentTransitionScope.SlideDirection.Start,
                        animationSpec = tween(250)
                    )
                },
                exitTransition = {
                    slideOutOfContainer(
                        towards = AnimatedContentTransitionScope.SlideDirection.Start,
                        animationSpec = tween(250)
                    )
                },
                popEnterTransition = {
                    slideIntoContainer(
                        towards = AnimatedContentTransitionScope.SlideDirection.End,
                        animationSpec = tween(250)
                    )
                },
                popExitTransition = {
                    slideOutOfContainer(
                        towards = AnimatedContentTransitionScope.SlideDirection.End,
                        animationSpec = tween(250)
                    )
                }
            ) {
                BikeDetailScreen(
                    onNavigateBack = {
                        navController.popBackStack()
                    },
                    onOpenDocument = { documentId ->
                        navController.navigate(DocumentDetailRoute(documentId))
                    },
                    onAddDocument = { bikeId ->
                        navController.navigate(DocumentEditRoute(bikeId = bikeId))
                    }
                )
            }
            composable<RideDetailRoute>(
                enterTransition = {
                    slideIntoContainer(
                        towards = AnimatedContentTransitionScope.SlideDirection.Start,
                        animationSpec = tween(250)
                    )
                },
                exitTransition = {
                    slideOutOfContainer(
                        towards = AnimatedContentTransitionScope.SlideDirection.Start,
                        animationSpec = tween(250)
                    )
                },
                popEnterTransition = {
                    slideIntoContainer(
                        towards = AnimatedContentTransitionScope.SlideDirection.End,
                        animationSpec = tween(250)
                    )
                },
                popExitTransition = {
                    slideOutOfContainer(
                        towards = AnimatedContentTransitionScope.SlideDirection.End,
                        animationSpec = tween(250)
                    )
                }
            ) {
                com.abrar.motolog.ui.history.detail.RideDetailScreen(
                    onNavigateBack = {
                        navController.popBackStack()
                    },
                    onOpenDestinations = { navController.navigate(DestinationRoute) }
                )
            }
            composable<DocumentsRoute>(
                enterTransition = { slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(250)) },
                exitTransition = { slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(250)) },
                popEnterTransition = { slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(250)) },
                popExitTransition = { slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(250)) }
            ) {
                com.abrar.motolog.ui.documents.DocumentsScreen(
                    onNavigateBack = { navController.popBackStack() },
                    onOpenDocument = { id -> navController.navigate(DocumentDetailRoute(id)) },
                    onAddDocument = { navController.navigate(DocumentEditRoute()) }
                )
            }
            composable<DocumentDetailRoute>(
                enterTransition = { slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(250)) },
                exitTransition = { slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(250)) },
                popEnterTransition = { slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(250)) },
                popExitTransition = { slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(250)) }
            ) {
                com.abrar.motolog.ui.documents.DocumentDetailScreen(
                    onNavigateBack = { navController.popBackStack() },
                    onEdit = { id -> navController.navigate(DocumentEditRoute(documentId = id)) }
                )
            }
            composable<DocumentEditRoute>(
                enterTransition = { slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Up, tween(250)) },
                popExitTransition = { slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Down, tween(250)) }
            ) {
                com.abrar.motolog.ui.documents.DocumentEditScreen(
                    onNavigateBack = { navController.popBackStack() },
                    onSaved = { navController.popBackStack() }
                )
            }
                        composable<DestinationRoute>(
                enterTransition = {
                    slideIntoContainer(
                        towards = AnimatedContentTransitionScope.SlideDirection.Start,
                        animationSpec = tween(250)
                    )
                },
                exitTransition = {
                    slideOutOfContainer(
                        towards = AnimatedContentTransitionScope.SlideDirection.Start,
                        animationSpec = tween(250)
                    )
                },
                popEnterTransition = {
                    slideIntoContainer(
                        towards = AnimatedContentTransitionScope.SlideDirection.End,
                        animationSpec = tween(250)
                    )
                },
                popExitTransition = {
                    slideOutOfContainer(
                        towards = AnimatedContentTransitionScope.SlideDirection.End,
                        animationSpec = tween(250)
                    )
                }
            ) {
                com.abrar.motolog.ui.destination.DestinationScreen(
                    onNavigateBack = {
                        navController.popBackStack()
                    },
                    onNavigationStarted = {
                        val popped = navController.popBackStack(LiveRoute, inclusive = false)
                        if (!popped) {
                            navController.navigate(LiveRoute) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                            }
                        }
                    }
                )
            }
        }
      }
    }
}
