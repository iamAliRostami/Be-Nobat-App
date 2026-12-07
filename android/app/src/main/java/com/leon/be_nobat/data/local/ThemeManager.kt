package com.leon.be_nobat.data.local

import androidx.appcompat.app.AppCompatDelegate
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import androidx.datastore.preferences.core.emptyPreferences
import java.io.IOException

data class StartupAppearance(
    val themeMode: Int = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
    val language: String = "fa",
)

class ThemeManager(private val dataStore: DataStore<Preferences>)  {
    companion object {
        private const val NAME = "theme_mode"
        private val KEY_THEME_MODE = intPreferencesKey(NAME)
        private val KEY_LANGUAGE = stringPreferencesKey("app_language")
    }

    val themeMode: Flow<Int> = dataStore.data.map { preferences ->
        preferences[KEY_THEME_MODE] ?: AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
    }

    val language: Flow<String?> = dataStore.data.map { preferences ->
        preferences[KEY_LANGUAGE]
    }

    /** Read one consistent snapshot; an unreadable preferences file must not trap startup. */
    suspend fun readStartupAppearance(): StartupAppearance {
        val preferences = try {
            dataStore.data.first()
        } catch (_: IOException) {
            emptyPreferences()
        }
        return StartupAppearance(
            themeMode = preferences[KEY_THEME_MODE] ?: AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
            language = preferences[KEY_LANGUAGE]?.takeIf { it.isNotBlank() } ?: "fa",
        )
    }

    suspend fun save(mode: Int) {
        dataStore.edit { preferences ->
            preferences[KEY_THEME_MODE] = mode
        }
    }

    suspend fun saveLanguage(tag: String) {
        dataStore.edit { preferences ->
            preferences[KEY_LANGUAGE] = tag
        }
    }

    suspend fun clearTheme() {
        dataStore.edit { preferences ->
            preferences.remove(KEY_THEME_MODE)
        }
    }
}