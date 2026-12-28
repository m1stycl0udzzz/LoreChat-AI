package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.DefaultAccentHex
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.lorePrefs by preferencesDataStore(name = "lorechat_appearance")

data class AppearanceSettings(
    val darkTheme: Boolean = true,
    val accentHex: String = DefaultAccentHex,
    val immersionChatMode: Boolean = false,
)

class AppearancePrefs(private val context: Context) {
    private val keyDarkTheme = booleanPreferencesKey("dark_theme")
    private val keyAccentHex = stringPreferencesKey("accent_hex")
    private val keyImmersionMode = booleanPreferencesKey("immersion_chat_mode")

    val settings: Flow<AppearanceSettings> = context.lorePrefs.data.map { prefs ->
        AppearanceSettings(
            darkTheme = prefs[keyDarkTheme] ?: true,
            accentHex = prefs[keyAccentHex] ?: DefaultAccentHex,
            immersionChatMode = prefs[keyImmersionMode] ?: false,
        )
    }

    suspend fun updateDarkTheme(darkTheme: Boolean) {
        context.lorePrefs.edit { it[keyDarkTheme] = darkTheme }
    }

    suspend fun updateAccentHex(hex: String) {
        context.lorePrefs.edit { it[keyAccentHex] = hex }
    }

    suspend fun updateImmersionChatMode(enabled: Boolean) {
        context.lorePrefs.edit { it[keyImmersionMode] = enabled }
    }

    fun observeDraft(chatId: String): Flow<String> {
        val draftKey = stringPreferencesKey("draft_$chatId")
        return context.lorePrefs.data.map { prefs -> prefs[draftKey].orEmpty() }
    }

    suspend fun saveDraft(chatId: String, text: String) {
        val draftKey = stringPreferencesKey("draft_$chatId")
        context.lorePrefs.edit { prefs ->
            if (text.isBlank()) prefs.remove(draftKey)
            else prefs[draftKey] = text.take(4000)
        }
    }
}
