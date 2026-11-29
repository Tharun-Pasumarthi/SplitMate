package com.splitmate.app.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import com.splitmate.app.data.integration.DefaultWhatsAppLauncher
import com.splitmate.app.data.integration.WhatsAppLauncher
import com.splitmate.app.data.local.SplitMateDao
import com.splitmate.app.data.local.SplitMateDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

private val Context.userPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "splitmate_preferences"
)

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): SplitMateDatabase {
        return Room.databaseBuilder(
            context,
            SplitMateDatabase::class.java,
            "splitmate.db"
        )
            .addMigrations(
                SplitMateDatabase.MIGRATION_1_2,
                SplitMateDatabase.MIGRATION_2_3,
                SplitMateDatabase.MIGRATION_3_4
            )
            .build()
    }

    @Provides
    fun provideSplitMateDao(database: SplitMateDatabase): SplitMateDao {
        return database.splitMateDao()
    }

    @Provides
    @Singleton
    fun providePreferencesDataStore(
        @ApplicationContext context: Context
    ): DataStore<Preferences> {
        return context.userPreferencesDataStore
    }

    @Provides
    @Singleton
    fun provideWhatsAppLauncher(): WhatsAppLauncher {
        return DefaultWhatsAppLauncher()
    }
}
