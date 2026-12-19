package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.i18n.AppLanguage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.homestayPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "homestay_ui_prefs"
)

class LanguagePreferences(private val context: Context) {
    private val languageKey = stringPreferencesKey("ui_language")

    val languageFlow: Flow<AppLanguage> = context.applicationContext.homestayPrefsDataStore.data
        .map { prefs -> AppLanguage.fromCode(prefs[languageKey]) }

    suspend fun setLanguage(language: AppLanguage) {
        context.applicationContext.homestayPrefsDataStore.edit { prefs ->
            prefs[languageKey] = language.code
        }
    }
}
