package com.abrar.motolog.di

import android.content.Context
import android.os.Build
import com.abrar.motolog.data.routeinfo.BikeRangeSource
import com.abrar.motolog.data.routeinfo.GarageBikeRangeSource
import com.abrar.motolog.domain.repository.GarageRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Named

/** Wiring for fuel and weather along a route. */
@Module
@InstallIn(SingletonComponent::class)
object RouteInfoModule {
    const val USER_AGENT = "routeInfoUserAgent"

    /** "MotoLog/2.1.0 (Android)": the public services ask apps to say who they are. */
    @Provides
    @Named(USER_AGENT)
    fun provideUserAgent(@ApplicationContext context: Context): String {
        val version = runCatching {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(context.packageName, android.content.pm.PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, 0)
            }
            info.versionName
        }.getOrNull() ?: "dev"
        return "MotoLog/$version (Android)"
    }

    @Provides
    fun provideBikeRangeSource(garage: GarageRepository): BikeRangeSource = GarageBikeRangeSource(garage)
}
