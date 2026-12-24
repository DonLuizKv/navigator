package com.luizk.navigator.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** SISTEMA sigue el modo del teléfono: Noche en oscuro, Papel en claro. */
enum class ThemeMode { SISTEMA, NOCHE, PAPEL }

private val Context.dataStore by preferencesDataStore(name = "ajustes")

class SettingsRepository(private val context: Context) {

    private val themeKey = stringPreferencesKey("tema")

    val themeMode: Flow<ThemeMode> = context.dataStore.data.map { prefs ->
        prefs[themeKey]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SISTEMA
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[themeKey] = mode.name }
    }
}
