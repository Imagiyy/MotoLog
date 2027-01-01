package com.abrar.motolog.di

import android.content.Context
import androidx.room.Room
import com.abrar.motolog.data.local.MotoLogDatabase
import com.abrar.motolog.data.local.dao.BikeDao
import com.abrar.motolog.data.local.dao.FuelLogDao
import com.abrar.motolog.data.local.dao.MaintenanceDao
import com.abrar.motolog.data.local.dao.RideDao
import com.abrar.motolog.data.local.dao.RidePointDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Hilt module providing the Room database and DAO instances.
 * Scoped to SingletonComponent for app-wide lifecycle.
 */
@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(
        @ApplicationContext context: Context
    ): MotoLogDatabase {
        return Room.databaseBuilder(
            context,
            MotoLogDatabase::class.java,
            "motolog.db"
        )
            .addMigrations(
                MotoLogDatabase.MIGRATION_1_2,
                MotoLogDatabase.MIGRATION_2_3,
                MotoLogDatabase.MIGRATION_3_4,
                MotoLogDatabase.MIGRATION_4_5,
                MotoLogDatabase.MIGRATION_5_6,
                MotoLogDatabase.MIGRATION_6_7,
                MotoLogDatabase.MIGRATION_7_8,
                MotoLogDatabase.MIGRATION_8_9,
                MotoLogDatabase.MIGRATION_9_10,
                MotoLogDatabase.MIGRATION_10_11,
                MotoLogDatabase.MIGRATION_11_12,
                MotoLogDatabase.MIGRATION_12_13
            )
            .build()
    }

    @Provides
    fun provideBikeDao(database: MotoLogDatabase): BikeDao = database.bikeDao()

    @Provides
    fun provideRideDao(database: MotoLogDatabase): RideDao = database.rideDao()

    @Provides
    fun provideRidePointDao(database: MotoLogDatabase): RidePointDao = database.ridePointDao()

    @Provides
    fun provideMaintenanceDao(database: MotoLogDatabase): MaintenanceDao = database.maintenanceDao()

    @Provides
    fun provideFuelLogDao(database: MotoLogDatabase): FuelLogDao = database.fuelLogDao()

    @Provides
    fun provideMileageCycleDao(database: MotoLogDatabase): com.abrar.motolog.data.local.dao.MileageCycleDao = database.mileageCycleDao()

    @Provides
    fun provideSavedDestinationDao(database: MotoLogDatabase): com.abrar.motolog.data.local.dao.SavedDestinationDao = database.savedDestinationDao()

    @Provides
    fun provideNavigationSessionDao(database: MotoLogDatabase): com.abrar.motolog.data.local.dao.NavigationSessionDao = database.navigationSessionDao()

    @Provides
    fun provideRestoreJournalDao(database: MotoLogDatabase): com.abrar.motolog.data.local.dao.RestoreJournalDao =
        database.restoreJournalDao()

    @Provides
    fun provideDocumentDao(database: MotoLogDatabase): com.abrar.motolog.data.local.dao.DocumentDao =
        database.documentDao()

    @Provides
    fun provideRideQueryDao(database: MotoLogDatabase): com.abrar.motolog.data.local.dao.RideQueryDao =
        database.rideQueryDao()

    @Provides
    fun provideWidgetDao(database: MotoLogDatabase): com.abrar.motolog.data.local.dao.WidgetDao =
        database.widgetDao()

    @Provides
    fun provideRideSpotDao(database: MotoLogDatabase): com.abrar.motolog.data.local.dao.RideSpotDao =
        database.rideSpotDao()
}
