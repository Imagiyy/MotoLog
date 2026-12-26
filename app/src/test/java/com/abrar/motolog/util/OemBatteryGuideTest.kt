package com.abrar.motolog.util

import com.abrar.motolog.service.LocationIssue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OemBatteryGuideTest {

    private val pkg = "com.abrar.motolog"

    @Test
    fun xiaomiGetsAutostartThenPowerKeeperThenGenericFallbacks() {
        val c = OemBatteryGuide.candidatesFor("Xiaomi", "Redmi", pkg, "MotoLog")
        assertEquals("com.miui.securitycenter", c[0].packageName)
        assertEquals("com.miui.permcenter.autostart.AutoStartManagementActivity", c[0].className)
        assertEquals("com.miui.powerkeeper", c[1].packageName)
        assertEquals(pkg, c[1].extras["package_name"])
        assertTrue(c.last().isFallback)
        assertEquals(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, c.last().action)
    }

    @Test
    fun manufacturersMapToTheirSettingsPackages() {
        assertEquals("com.samsung.android.lool", OemBatteryGuide.candidatesFor("samsung", "samsung", pkg, "M")[0].packageName)
        assertEquals("com.huawei.systemmanager", OemBatteryGuide.candidatesFor("HUAWEI", "HONOR", pkg, "M")[0].packageName)
        assertEquals("com.coloros.safecenter", OemBatteryGuide.candidatesFor("OPPO", "realme", pkg, "M")[0].packageName)
        assertEquals("com.iqoo.secure", OemBatteryGuide.candidatesFor("vivo", "vivo", pkg, "M")[0].packageName)
        // Unknown OEM: only the generic battery-optimization list and app info.
        val generic = OemBatteryGuide.candidatesFor("Google", "google", pkg, "M")
        assertEquals(2, generic.size)
    }

    @Test
    fun onlyResolvableTargetsAreOfferedButFallbackAlwaysRemains() {
        val c = OemBatteryGuide.candidatesFor("Xiaomi", "Xiaomi", pkg, "MotoLog")
        val nothingResolves = OemBatteryGuide.selectResolvable(c) { false }
        assertEquals(1, nothingResolves.size)
        assertTrue(nothingResolves.single().isFallback)

        val onlyPowerKeeper = OemBatteryGuide.selectResolvable(c) { it.packageName == "com.miui.powerkeeper" }
        assertEquals(listOf("com.miui.powerkeeper", null), onlyPowerKeeper.map { it.packageName })
    }

    @Test
    fun duplicateLabelsCollapseToFirstResolvable() {
        val c = OemBatteryGuide.candidatesFor("samsung", "samsung", pkg, "M")
        val picked = OemBatteryGuide.selectResolvable(c) { it.packageName == "com.samsung.android.sm" || it.action != null }
        val samsung = picked.filter { it.label == "Samsung battery settings" }
        assertEquals(1, samsung.size)
        assertEquals("com.samsung.android.sm", samsung.single().packageName)
    }
}

class LocationIssueEvaluationTest {

    @Test
    fun locationOffOrGpsProviderOffIsDisabled() {
        assertEquals(LocationIssue.LOCATION_DISABLED, evaluateLocationIssue(false, true, false, 0))
        assertEquals(LocationIssue.LOCATION_DISABLED, evaluateLocationIssue(true, false, false, 0))
    }

    @Test
    fun batterySaverModesAreClassified() {
        assertEquals(LocationIssue.NONE, evaluateLocationIssue(true, true, false, LOCATION_MODE_GPS_DISABLED_WHEN_SCREEN_OFF))
        assertEquals(LocationIssue.NONE, evaluateLocationIssue(true, true, true, LOCATION_MODE_NO_CHANGE))
        assertEquals(LocationIssue.BATTERY_SAVER_GPS_OFF, evaluateLocationIssue(true, true, true, LOCATION_MODE_GPS_DISABLED_WHEN_SCREEN_OFF))
        assertEquals(LocationIssue.BATTERY_SAVER_GPS_OFF, evaluateLocationIssue(true, true, true, LOCATION_MODE_ALL_DISABLED_WHEN_SCREEN_OFF))
        assertEquals(LocationIssue.BATTERY_SAVER_THROTTLED, evaluateLocationIssue(true, true, true, LOCATION_MODE_FOREGROUND_ONLY))
        assertEquals(LocationIssue.BATTERY_SAVER_THROTTLED, evaluateLocationIssue(true, true, true, LOCATION_MODE_THROTTLE_REQUESTS_WHEN_SCREEN_OFF))
    }
}
