package com.innova.drive.core.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import com.innova.drive.core.common.IoDispatcher
import com.innova.drive.core.model.SecretStore
import com.innova.drive.core.model.SettingsRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob

@Qualifier @Retention(AnnotationRetention.BINARY) annotation class SettingsDataStore
@Qualifier @Retention(AnnotationRetention.BINARY) annotation class SecretsDataStore

@Module
@InstallIn(SingletonComponent::class)
abstract class SettingsModule {
    @Binds @Singleton abstract fun settingsRepository(impl: SettingsRepositoryImpl): SettingsRepository
    @Binds @Singleton abstract fun secretStore(impl: SecretStoreImpl): SecretStore
    @Binds abstract fun secretCipher(impl: KeystoreSecretCipher): SecretCipher

    companion object {
        const val SETTINGS_FILE = "innova_settings"
        const val SECRETS_FILE = "innova_secrets"

        @Provides @Singleton @SettingsDataStore
        fun settingsDataStore(@ApplicationContext context: Context, @IoDispatcher io: CoroutineDispatcher): DataStore<Preferences> =
            PreferenceDataStoreFactory.create(
                corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
                scope = CoroutineScope(io + SupervisorJob()),
                produceFile = { context.preferencesDataStoreFile(SETTINGS_FILE) },
            )

        @Provides @Singleton @SecretsDataStore
        fun secretsDataStore(@ApplicationContext context: Context, @IoDispatcher io: CoroutineDispatcher): DataStore<Preferences> =
            PreferenceDataStoreFactory.create(
                corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
                scope = CoroutineScope(io + SupervisorJob()),
                produceFile = { context.preferencesDataStoreFile(SECRETS_FILE) },
            )
    }
}
