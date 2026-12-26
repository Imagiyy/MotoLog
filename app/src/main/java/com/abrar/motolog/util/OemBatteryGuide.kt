package com.abrar.motolog.util

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * A platform-independent description of one settings screen to try.
 * Kept free of android.content.Intent so the selection logic is unit-testable on the JVM.
 */
data class BatteryGuideTarget(
    val label: String,
    val packageName: String? = null,
    val className: String? = null,
    val action: String? = null,
    /** Adds `package:<app>` as data (ACTION_APPLICATION_DETAILS_SETTINGS style). */
    val withPackageUri: Boolean = false,
    /** Extras as string pairs (MIUI power keeper wants package_name / package_label). */
    val extras: Map<String, String> = emptyMap(),
    /** True for the generic fallback that must always be offered even if resolution says no. */
    val isFallback: Boolean = false
)

/**
 * Builds deep links into OEM battery / autostart settings, which is where Xiaomi, Samsung, Huawei,
 * Oppo and Vivo let the rider exempt MotoLog from being killed mid-ride.
 *
 * Every candidate is resolved with PackageManager before it is offered; launching also tries the next
 * candidate if an OEM activity turns out not to be exported (SecurityException) on that ROM.
 */
object OemBatteryGuide {

    fun candidatesFor(manufacturer: String, brand: String, appPackage: String, appLabel: String): List<BatteryGuideTarget> {
        val maker = (manufacturer + " " + brand).lowercase()
        val list = mutableListOf<BatteryGuideTarget>()
        when {
            "xiaomi" in maker || "redmi" in maker || "poco" in maker -> {
                list += BatteryGuideTarget(
                    label = "Allow Autostart",
                    packageName = "com.miui.securitycenter",
                    className = "com.miui.permcenter.autostart.AutoStartManagementActivity"
                )
                list += BatteryGuideTarget(
                    label = "Battery saver: No restrictions",
                    packageName = "com.miui.powerkeeper",
                    className = "com.miui.powerkeeper.ui.HiddenAppsConfigActivity",
                    extras = mapOf("package_name" to appPackage, "package_label" to appLabel)
                )
            }
            "samsung" in maker -> {
                list += BatteryGuideTarget(
                    label = "Samsung battery settings",
                    packageName = "com.samsung.android.lool",
                    className = "com.samsung.android.sm.battery.ui.BatteryActivity"
                )
                list += BatteryGuideTarget(
                    label = "Samsung battery settings",
                    packageName = "com.samsung.android.sm",
                    className = "com.samsung.android.sm.battery.ui.BatteryActivity"
                )
            }
            "huawei" in maker || "honor" in maker -> {
                list += BatteryGuideTarget(
                    label = "App launch: Manage manually",
                    packageName = "com.huawei.systemmanager",
                    className = "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"
                )
                list += BatteryGuideTarget(
                    label = "Protected apps",
                    packageName = "com.huawei.systemmanager",
                    className = "com.huawei.systemmanager.optimize.process.ProtectActivity"
                )
            }
            "oppo" in maker || "realme" in maker || "oneplus" in maker -> {
                list += BatteryGuideTarget(
                    label = "Allow auto launch",
                    packageName = "com.coloros.safecenter",
                    className = "com.coloros.safecenter.permission.startup.StartupAppListActivity"
                )
                list += BatteryGuideTarget(
                    label = "Allow auto launch",
                    packageName = "com.oppo.safe",
                    className = "com.oppo.safe.permission.startup.StartupAppListActivity"
                )
            }
            "vivo" in maker || "iqoo" in maker -> {
                list += BatteryGuideTarget(
                    label = "Background power consumption",
                    packageName = "com.iqoo.secure",
                    className = "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"
                )
                list += BatteryGuideTarget(
                    label = "Allow auto start",
                    packageName = "com.vivo.permissionmanager",
                    className = "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"
                )
            }
        }
        list += BatteryGuideTarget(
            label = "Battery optimization",
            action = Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS
        )
        list += BatteryGuideTarget(
            label = "App info: Battery",
            action = Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            withPackageUri = true,
            isFallback = true
        )
        return list
    }

    /**
     * Keeps the candidates that resolve, and always keeps the final fallback so there is something to open.
     * Duplicate labels (two Samsung package names) collapse to the first that resolves.
     */
    fun selectResolvable(
        candidates: List<BatteryGuideTarget>,
        resolves: (BatteryGuideTarget) -> Boolean
    ): List<BatteryGuideTarget> {
        val seenLabels = HashSet<String>()
        val out = mutableListOf<BatteryGuideTarget>()
        for (c in candidates) {
            if (c.label in seenLabels) continue
            if (c.isFallback || resolves(c)) {
                seenLabels += c.label
                out += c
            }
        }
        return out
    }

    fun toIntent(target: BatteryGuideTarget, appPackage: String): Intent {
        val intent = if (target.action != null) Intent(target.action) else Intent()
        if (target.packageName != null && target.className != null) {
            intent.component = ComponentName(target.packageName, target.className)
        }
        if (target.withPackageUri) {
            intent.data = Uri.fromParts("package", appPackage, null)
        }
        target.extras.forEach { (k, v) -> intent.putExtra(k, v) }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return intent
    }
}

/**
 * Android-facing wrapper around [OemBatteryGuide], injected into LiveViewModel.
 */
@Singleton
class OemBatteryGuideLauncher @Inject constructor(
    @ApplicationContext private val context: Context
) {
    /** Resolved battery screens for this device, most specific first; the last one is always app info. */
    fun availableTargets(): List<BatteryGuideTarget> {
        val pm = context.packageManager
        val label = try {
            context.applicationInfo.loadLabel(pm).toString()
        } catch (_: Exception) {
            "MotoLog"
        }
        val candidates = OemBatteryGuide.candidatesFor(
            manufacturer = Build.MANUFACTURER.orEmpty(),
            brand = Build.BRAND.orEmpty(),
            appPackage = context.packageName,
            appLabel = label
        )
        return OemBatteryGuide.selectResolvable(candidates) { target ->
            val intent = OemBatteryGuide.toIntent(target, context.packageName)
            try {
                @Suppress("DEPRECATION")
                val info = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
                info?.activityInfo?.exported == true
            } catch (_: Exception) {
                false
            }
        }
    }

    fun isIgnoringBatteryOptimizations(): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
        return try {
            pm.isIgnoringBatteryOptimizations(context.packageName)
        } catch (_: Exception) {
            true
        }
    }

    /**
     * Opens [target], falling through the remaining targets if an OEM screen refuses to open.
     * Pass an Activity context when available so the settings screen joins the current task.
     * Returns true if some screen was opened.
     */
    fun launch(launchContext: Context, target: BatteryGuideTarget? = null): Boolean {
        val all = availableTargets()
        val ordered = if (target == null) all else listOf(target) + all.filter { it != target }
        for (t in ordered) {
            val intent = OemBatteryGuide.toIntent(t, context.packageName)
            try {
                launchContext.startActivity(intent)
                return true
            } catch (_: ActivityNotFoundException) {
            } catch (_: SecurityException) {
            } catch (_: Exception) {
            }
        }
        return false
    }
}
