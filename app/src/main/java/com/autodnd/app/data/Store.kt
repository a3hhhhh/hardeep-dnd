package com.autodnd.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Single Preferences DataStore instance for the whole process
 * (creating a second instance for the same file throws IllegalStateException,
 * so receivers/workers MUST go through this repository).
 */
class TimetableRepository(private val dataStore: DataStore<Preferences>) {

    private val json = Json { ignoreUnknownKeys = true }
    private val key = stringPreferencesKey("app_state_json")

    val state: Flow<AppState> = dataStore.data.map { prefs ->
        prefs[key]?.let {
            runCatching { json.decodeFromString<AppState>(it) }.getOrNull()
        } ?: AppState()
    }

    suspend fun current(): AppState = state.first()

    suspend fun update(transform: (AppState) -> AppState) {
        dataStore.edit { prefs ->
            prefs[key] = json.encodeToString(transform(currentLocked(prefs)))
        }
    }

    private fun currentLocked(prefs: Preferences): AppState =
        prefs[key]?.let {
            runCatching { json.decodeFromString<AppState>(it) }.getOrNull()
        } ?: AppState()

    companion object {
        @Volatile
        private var instance: TimetableRepository? = null

        fun get(context: Context): TimetableRepository =
            instance ?: synchronized(this) {
                instance ?: TimetableRepository(
                    PreferenceDataStoreFactory.create(
                        produceFile = { File(context.applicationContext.filesDir, "autodnd.preferences_pb") }
                    )
                ).also { instance = it }
            }
    }
}
