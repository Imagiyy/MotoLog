package com.abrar.motolog.di

import com.abrar.motolog.data.map.offline.AndroidDeviceConditions
import com.abrar.motolog.data.map.offline.DeviceConditions
import com.abrar.motolog.data.map.offline.MapLibreOfflineMapStore
import com.abrar.motolog.data.map.offline.OfflineMapStore
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Downloaded map areas. */
@Module
@InstallIn(SingletonComponent::class)
abstract class OfflineMapModule {

    @Binds
    @Singleton
    abstract fun bindOfflineMapStore(impl: MapLibreOfflineMapStore): OfflineMapStore

    @Binds
    @Singleton
    abstract fun bindDeviceConditions(impl: AndroidDeviceConditions): DeviceConditions
}
