package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "droidlibre_prefs")

data class UserPreferences(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val dynamicColor: Boolean = false,
    val lastTcpHost: String = "",
    val lastTcpPort: Int = 5555,
    val terminalFontSp: Int = 12,
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val LAST_TCP_HOST = stringPreferencesKey("last_tcp_host")
        val LAST_TCP_PORT = intPreferencesKey("last_tcp_port")
        val TERMINAL_FONT_SP = intPreferencesKey("terminal_font_sp")
    }

    val preferences: Flow<UserPreferences> = context.dataStore.data.map { prefs ->
        val mode = prefs[Keys.THEME_MODE]?.let { name ->
            ThemeMode.entries.firstOrNull { it.name == name }
        } ?: ThemeMode.DARK
        UserPreferences(
            themeMode = mode,
            dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: false,
            lastTcpHost = prefs[Keys.LAST_TCP_HOST] ?: "",
            lastTcpPort = prefs[Keys.LAST_TCP_PORT] ?: 5555,
            terminalFontSp = (prefs[Keys.TERMINAL_FONT_SP] ?: 12).coerceIn(10, 18),
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun saveLastTcpTarget(host: String, port: Int) {
        context.dataStore.edit {
            it[Keys.LAST_TCP_HOST] = host
            it[Keys.LAST_TCP_PORT] = port
        }
    }

    suspend fun setTerminalFontSp(sizeSp: Int) {
        context.dataStore.edit { it[Keys.TERMINAL_FONT_SP] = sizeSp.coerceIn(10, 18) }
    }
}
