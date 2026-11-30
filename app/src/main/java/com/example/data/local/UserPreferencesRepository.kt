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
    private val githubRepoKey = stringPreferencesKey("github_repo_slug")

    val languageFlow: Flow<AppLanguage> = context.studioDataStore.data.map { prefs ->
        when (prefs[languageKey]) {
            AppLanguage.MY.name -> AppLanguage.MY
            else -> AppLanguage.EN
        }
    }

    val githubRepoFlow: Flow<String> = context.studioDataStore.data.map { prefs ->
        prefs[githubRepoKey].orEmpty()
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.studioDataStore.edit { prefs ->
            prefs[languageKey] = language.name
        }
    }

    suspend fun setGithubRepo(repoSlug: String) {
        context.studioDataStore.edit { prefs ->
            prefs[githubRepoKey] = repoSlug.trim()
        }
    }
}
