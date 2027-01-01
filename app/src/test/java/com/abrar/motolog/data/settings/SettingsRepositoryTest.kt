package com.abrar.motolog.data.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import com.abrar.motolog.shared.domain.model.RoutingMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    private lateinit var repository: SettingsRepository

    private lateinit var testDataStore: androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences>

    @Before
    fun setUp() {
        testDataStore = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { tempFolder.newFile("test_settings.preferences_pb") }
        )
        repository = SettingsRepository(testDataStore)
    }

    @Test
    fun defaultRoutingSettings_matchExpectedDefaults() = runTest(testDispatcher) {
        assertEquals(RoutingMode.ONLINE_WITH_PHONE_BACKUP, repository.routingMode.first())
        assertTrue(repository.nearbySearchEnabled.first())
        assertEquals(50, repository.initialSearchRadiusKm.first())
        assertTrue(repository.globalSearchFallback.first())
        assertFalse(repository.routingAvoidTolls.first())
        assertFalse(repository.routingAvoidFerries.first())
        assertFalse(repository.routingAvoidHighways.first())
        assertFalse(repository.routingAvoidUnpaved.first())
    }

    @Test
    fun setRoutingMode_persistsCorrectly() = runTest(testDispatcher) {
        repository.setRoutingMode(RoutingMode.ON_PHONE_ONLY)
        assertEquals(RoutingMode.ON_PHONE_ONLY, repository.routingMode.first())

        repository.setRoutingMode(RoutingMode.ONLINE_WITH_PHONE_BACKUP)
        assertEquals(RoutingMode.ONLINE_WITH_PHONE_BACKUP, repository.routingMode.first())
    }

    @Test
    fun oldGraphHopperModesReadAsTheDefault() {
        assertEquals(RoutingMode.ONLINE_WITH_PHONE_BACKUP, RoutingMode.fromStored("GRAPH_HOPPER_CLOUD"))
        assertEquals(RoutingMode.ONLINE_WITH_PHONE_BACKUP, RoutingMode.fromStored("KEYLESS_GRAPH_HOPPER"))
        assertEquals(RoutingMode.ONLINE_WITH_PHONE_BACKUP, RoutingMode.fromStored(null))
        assertEquals(RoutingMode.ONLINE_WITH_PHONE_BACKUP, RoutingMode.fromStored("ON_PHONE_WITH_ONLINE_BACKUP"))
        assertEquals(RoutingMode.ON_PHONE_ONLY, RoutingMode.fromStored("ON_PHONE_ONLY"))
    }

    @Test
    fun removeRetiredRoutingSettings_deletesTheOldApiKey() = runTest(testDispatcher) {
        val key = androidx.datastore.preferences.core.stringPreferencesKey("routing_api_key")
        val url = androidx.datastore.preferences.core.stringPreferencesKey("routing_self_hosted_url")
        testDataStore.edit { it[key] = "secret"; it[url] = "http://localhost:8989" }

        repository.removeRetiredRoutingSettings()

        val prefs = testDataStore.data.first()
        assertEquals(null, prefs[key])
        assertEquals(null, prefs[url])
    }

    @Test
    fun searchRadiusAndAvoidances_persistCorrectly() = runTest(testDispatcher) {
        repository.setNearbySearchEnabled(false)
        assertFalse(repository.nearbySearchEnabled.first())

        repository.setInitialSearchRadiusKm(25)
        assertEquals(25, repository.initialSearchRadiusKm.first())

        // Clamping check: below 5 clamped to 5, above 500 clamped to 500
        repository.setInitialSearchRadiusKm(2)
        assertEquals(5, repository.initialSearchRadiusKm.first())

        repository.setInitialSearchRadiusKm(1000)
        assertEquals(500, repository.initialSearchRadiusKm.first())

        repository.setGlobalSearchFallback(false)
        assertFalse(repository.globalSearchFallback.first())

        repository.setRoutingAvoidTolls(true)
        assertTrue(repository.routingAvoidTolls.first())

        repository.setRoutingAvoidFerries(true)
        assertTrue(repository.routingAvoidFerries.first())

        repository.setRoutingAvoidHighways(true)
        assertTrue(repository.routingAvoidHighways.first())

        repository.setRoutingAvoidUnpaved(true)
        assertTrue(repository.routingAvoidUnpaved.first())
    }

    @Test
    fun dashboardThemeConfigAndCheckboxDefaults_persistCorrectly() = runTest(testDispatcher) {
        assertFalse(repository.resetMileageContinueOdoDefault.first())
        assertFalse(repository.resetMileageClearLogsDefault.first())
        assertFalse(repository.fuelFullTankDefault.first())
        assertTrue(repository.fuelSyncOdometerDefault.first())
        assertFalse(repository.gpxImportAddToOdoDefault.first())

        repository.setResetMileageDefaults(continueWithOdometer = true, clearLogs = true)
        assertTrue(repository.resetMileageContinueOdoDefault.first())
        assertTrue(repository.resetMileageClearLogsDefault.first())

        repository.setFuelDialogDefaults(isFullTank = true, syncOdometer = false)
        assertTrue(repository.fuelFullTankDefault.first())
        assertFalse(repository.fuelSyncOdometerDefault.first())

        repository.setGpxImportAddToOdoDefault(true)
        assertTrue(repository.gpxImportAddToOdoDefault.first())

        repository.setDashboardColors(
            textColor = 0xFFFFEE00L,
            backgroundColor = 0xFF000000L,
            accentColor = 0xFFFF1744L,
            componentColor = 0xFF141414L
        )
        val cfg = repository.dashboardThemeConfig.first()
        assertEquals(0xFFFFEE00L, cfg.textColor)
        assertEquals(0xFF000000L, cfg.backgroundColor)
        assertEquals(0xFFFF1744L, cfg.accentColor)
        assertEquals(0xFF141414L, cfg.componentColor)
    }
}
