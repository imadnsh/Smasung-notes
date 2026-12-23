package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.samNotesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "samnotes_preferences"
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DEFAULT_DIR = stringPreferencesKey("default_dir")
        val APP_LANGUAGE = stringPreferencesKey("app_language")
        val IS_GRID_VIEW = booleanPreferencesKey("is_grid_view")
        val SORT_ORDER = stringPreferencesKey("sort_order")
        val AI_FAST_MODE = booleanPreferencesKey("ai_fast_mode")
        val PDF_READING_MODE = stringPreferencesKey("pdf_reading_mode")
        val PDF_VISUAL_DEFAULT_MIGRATED = booleanPreferencesKey("pdf_visual_default_migrated_v2")
    }

    val prefsFlow: Flow<SamNotesPrefs> = context.samNotesDataStore.data.map { prefs ->
        val migrated = prefs[Keys.PDF_VISUAL_DEFAULT_MIGRATED] ?: false
        val resolvedPdfMode = if (!migrated) {
            PdfReadingMode.VISION_OCR
        } else {
            prefs[Keys.PDF_READING_MODE]?.let { raw ->
                PdfReadingMode.entries.firstOrNull { it.name == raw }
            } ?: PdfReadingMode.VISION_OCR
        }
        SamNotesPrefs(
            themeMode = prefs[Keys.THEME_MODE]?.let { raw ->
                AppThemeMode.entries.firstOrNull { it.name == raw }
            } ?: AppThemeMode.DARK,
            defaultDirection = prefs[Keys.DEFAULT_DIR]?.let { raw ->
                TextDirPreference.entries.firstOrNull { it.name == raw }
            } ?: TextDirPreference.RTL,
            appLanguage = prefs[Keys.APP_LANGUAGE]?.let { raw ->
                AppLanguage.entries.firstOrNull { it.name == raw }
            } ?: AppLanguage.ARABIC,
            isGridView = prefs[Keys.IS_GRID_VIEW] ?: true,
            sortOrder = prefs[Keys.SORT_ORDER]?.let { raw ->
                NoteSortOrder.entries.firstOrNull { it.name == raw }
            } ?: NoteSortOrder.NEWEST,
            aiFastMode = prefs[Keys.AI_FAST_MODE] ?: true,
            pdfReadingMode = resolvedPdfMode
        )
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.samNotesDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDefaultDirection(dir: TextDirPreference) {
        context.samNotesDataStore.edit { it[Keys.DEFAULT_DIR] = dir.name }
    }

    suspend fun setAppLanguage(language: AppLanguage) {
        context.samNotesDataStore.edit { it[Keys.APP_LANGUAGE] = language.name }
    }

    suspend fun setGridView(isGrid: Boolean) {
        context.samNotesDataStore.edit { it[Keys.IS_GRID_VIEW] = isGrid }
    }

    suspend fun setSortOrder(order: NoteSortOrder) {
        context.samNotesDataStore.edit { it[Keys.SORT_ORDER] = order.name }
    }

    suspend fun setAiFastMode(fast: Boolean) {
        context.samNotesDataStore.edit { it[Keys.AI_FAST_MODE] = fast }
    }

    suspend fun setPdfReadingMode(mode: PdfReadingMode) {
        context.samNotesDataStore.edit {
            it[Keys.PDF_VISUAL_DEFAULT_MIGRATED] = true
            it[Keys.PDF_READING_MODE] = mode.name
        }
    }
}
