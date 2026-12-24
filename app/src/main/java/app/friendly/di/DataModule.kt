package app.friendly.di

import android.content.Context
import app.friendly.data.local.ConnectionSessionDao
import app.friendly.data.local.DeviceDao
import app.friendly.data.local.FriendlyDatabase
import app.friendly.data.local.UsageSampleDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataModule {
    @Provides @Singleton
    fun provideDatabase(@ApplicationContext context: Context): FriendlyDatabase =
        FriendlyDatabase.getInstance(context)

    @Provides fun provideDeviceDao(database: FriendlyDatabase): DeviceDao = database.deviceDao()
    @Provides fun provideSessionDao(database: FriendlyDatabase): ConnectionSessionDao = database.connectionSessionDao()
    @Provides fun provideUsageDao(database: FriendlyDatabase): UsageSampleDao = database.usageSampleDao()
}
