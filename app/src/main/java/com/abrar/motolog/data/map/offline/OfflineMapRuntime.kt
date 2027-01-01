package com.abrar.motolog.data.map.offline

import android.content.Context
import android.util.Log
import kotlinx.io.files.Path
import org.maplibre.compose.map.DefaultMapRuntime
import org.maplibre.compose.map.MapRuntimeOptions
import java.io.File

/**
 * Sets up the one MapLibre runtime every map in the app shares, before any map exists.
 *
 * Its database holds both the normal tile cache and the downloaded areas, so a map falls back to
 * downloaded tiles by itself when there is no internet. The file lives in app storage rather than
 * the cache folder, which Android may empty when space runs low.
 */
object OfflineMapRuntime {
    private const val TAG = "OfflineMapRuntime"
    private const val PREFS = "offline_maps"
    private const val KEY_HAS_AREAS = "has_areas"
    const val DATABASE_NAME = "maplibre-maps.db"

    @Volatile
    private var areasPresent = false

    /** True once the rider has any downloaded area; the engine then keeps the tile index fixed. */
    fun hasAreas(): Boolean = areasPresent

    /** Returns false if a map runtime was already running, which then keeps the library defaults. */
    fun configure(context: Context): Boolean {
        val app = context.applicationContext
        areasPresent = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_HAS_AREAS, false)
        try {
            DefaultMapRuntime.configure(
                MapRuntimeOptions(
                    cacheFile = Path(File(app.filesDir, DATABASE_NAME).absolutePath),
                    resourceProvider = OfflineMapResourceProvider(pinTileIndex = { areasPresent })
                )
            )
            return true
        } catch (e: Exception) {
            Log.w(TAG, "Map runtime was already running; offline maps use its defaults", e)
            return false
        }
    }

    fun setHasAreas(context: Context, value: Boolean) {
        if (areasPresent == value) return
        areasPresent = value
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_HAS_AREAS, value).apply()
    }

    /**
     * Deletes the library's default cache file, a plain tile cache that [DATABASE_NAME] replaces.
     * Only call after [configure] returned true, so the file is not in use.
     */
    fun removeOldCache(context: Context) {
        val dir = context.applicationContext.cacheDir
        listOf("maplibre-cache.db", "maplibre-cache.db-wal", "maplibre-cache.db-shm", "maplibre-cache.db-journal")
            .forEach { File(dir, it).delete() }
    }
}
