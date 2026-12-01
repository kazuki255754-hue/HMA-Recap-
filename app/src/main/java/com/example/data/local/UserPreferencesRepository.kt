package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AppLanguage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.studioDataStore by preferencesDataStore(name = "hma_studio_prefs")

class UserPreferencesRepository(private val context: Context) {
    private val languageKey = stringPreferencesKey("app_language")
    private val geminiApiKeyPref = stringPreferencesKey("gemini_api_key")
    private val selectedVoiceIdKey = stringPreferencesKey("selected_voice_id")

    val languageFlow: Flow<AppLanguage> = context.studioDataStore.data.map { prefs ->
        when (prefs[languageKey]) {
            AppLanguage.MY.name -> AppLanguage.MY
            else -> AppLanguage.EN
        }
    }

    val geminiApiKeyFlow: Flow<String> = context.studioDataStore.data.map { prefs ->
        prefs[geminiApiKeyPref].orEmpty()
    }

    val selectedVoiceIdFlow: Flow<String> = context.studioDataStore.data.map { prefs ->
        prefs[selectedVoiceIdKey].orEmpty()
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.studioDataStore.edit { prefs ->
            prefs[languageKey] = language.name
        }
    }

    suspend fun setGeminiApiKey(apiKey: String) {
        context.studioDataStore.edit { prefs ->
            val trimmed = apiKey.trim()
            if (trimmed.isEmpty()) {
                prefs.remove(geminiApiKeyPref)
            } else {
                prefs[geminiApiKeyPref] = trimmed
            }
        }
    }

    suspend fun setSelectedVoiceId(voiceId: String) {
        context.studioDataStore.edit { prefs ->
            val trimmed = voiceId.trim()
            if (trimmed.isEmpty()) {
                prefs.remove(selectedVoiceIdKey)
            } else {
                prefs[selectedVoiceIdKey] = trimmed
            }
        }
    }
}
