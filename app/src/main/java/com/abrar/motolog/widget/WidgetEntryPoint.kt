package com.abrar.motolog.widget

import android.content.Context
import com.abrar.motolog.domain.repository.TrackingRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

/** Hilt access for Glance classes, which Android creates without injection. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun widgetModelStore(): WidgetModelStore
    fun widgetUpdater(): WidgetUpdater
    fun trackingRepository(): TrackingRepository

    companion object {
        fun get(context: Context): WidgetEntryPoint =
            EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java)
    }
}
