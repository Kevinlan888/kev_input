package com.kevinput.ime.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.kevinput.ime.input.KeyMapConfig
import com.kevinput.ime.input.ToggleShortcut
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.kevInputDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "kev_input_settings"
)

class SettingsRepository(
    private val dataStore: DataStore<Preferences>
) {
    val settingsFlow: Flow<ImeSettings> = dataStore.data
        .catch { e ->
            if (e is IOException) emit(emptyPreferences()) else throw e
        }
        .map { prefs ->
            val rawSchema = prefs[KEY_SCHEMA_ID] ?: ImeSettings.DEFAULT_SCHEMA_ID
            val schemaId = if (ImeSettings.isSupportedSchema(rawSchema)) {
                rawSchema
            } else {
                ImeSettings.DEFAULT_SCHEMA_ID
            }

            val toggleShortcut = prefs[KEY_TOGGLE_SHORTCUT]
                ?.let { runCatching { ToggleShortcut.valueOf(it) }.getOrNull() }
                ?: ToggleShortcut.SHIFT_SPACE

            val themeMode = prefs[KEY_THEME_MODE]
                ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.SYSTEM

            val customMap = prefs[KEY_CUSTOM_ALT_KEY_MAP]
                ?.let { KeyMapConfig.deserializeOverrides(it) }
                ?: emptyMap()

            ImeSettings(
                schemaId = schemaId,
                quickSelectCount = (prefs[KEY_QUICK_SELECT_COUNT] ?: ImeSettings.DEFAULT_QUICK_SELECT_COUNT)
                    .coerceIn(ImeSettings.MIN_QUICK_SELECT_COUNT, ImeSettings.MAX_QUICK_SELECT_COUNT),
                useEnglishPunctuationInZh = prefs[KEY_USE_ENGLISH_PUNCT_IN_ZH] ?: false,
                englishCandidatesEnabled = prefs[KEY_ENGLISH_CANDIDATES_ENABLED] ?: true,
                toggleShortcut = toggleShortcut,
                altDoubleTapThresholdMs = (prefs[KEY_ALT_DOUBLE_TAP_MS] ?: ImeSettings.DEFAULT_ALT_DOUBLE_TAP_MS)
                    .coerceIn(ImeSettings.MIN_ALT_DOUBLE_TAP_MS, ImeSettings.MAX_ALT_DOUBLE_TAP_MS),
                longPressLetterSelect = prefs[KEY_LONG_PRESS_LETTER_SELECT] ?: true,
                longPressShiftToggleLanguage = prefs[KEY_LONG_PRESS_SHIFT_TOGGLE_LANG] ?: true,
                customAltKeyMap = customMap,
                barHeightDp = (prefs[KEY_BAR_HEIGHT_DP] ?: ImeSettings.DEFAULT_BAR_HEIGHT_DP)
                    .coerceIn(ImeSettings.MIN_BAR_HEIGHT_DP, ImeSettings.MAX_BAR_HEIGHT_DP),
                candidateFontSizeSp = (prefs[KEY_CANDIDATE_FONT_SIZE_SP] ?: ImeSettings.DEFAULT_CANDIDATE_FONT_SIZE_SP)
                    .coerceIn(ImeSettings.MIN_FONT_SIZE_SP, ImeSettings.MAX_FONT_SIZE_SP),
                themeMode = themeMode,
                debugKeyEvent = prefs[KEY_DEBUG_KEY_EVENT] ?: false
            )
        }

    suspend fun setSchemaId(schemaId: String) {
        dataStore.edit { it[KEY_SCHEMA_ID] = schemaId }
    }

    suspend fun setQuickSelectCount(count: Int) {
        dataStore.edit {
            it[KEY_QUICK_SELECT_COUNT] = count.coerceIn(
                ImeSettings.MIN_QUICK_SELECT_COUNT,
                ImeSettings.MAX_QUICK_SELECT_COUNT
            )
        }
    }

    suspend fun setUseEnglishPunctuationInZh(enabled: Boolean) {
        dataStore.edit { it[KEY_USE_ENGLISH_PUNCT_IN_ZH] = enabled }
    }

    suspend fun setEnglishCandidatesEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_ENGLISH_CANDIDATES_ENABLED] = enabled }
    }

    suspend fun setToggleShortcut(shortcut: ToggleShortcut) {
        dataStore.edit { it[KEY_TOGGLE_SHORTCUT] = shortcut.name }
    }

    suspend fun setAltDoubleTapThresholdMs(ms: Int) {
        dataStore.edit {
            it[KEY_ALT_DOUBLE_TAP_MS] = ms.coerceIn(
                ImeSettings.MIN_ALT_DOUBLE_TAP_MS,
                ImeSettings.MAX_ALT_DOUBLE_TAP_MS
            )
        }
    }

    suspend fun setLongPressLetterSelect(enabled: Boolean) {
        dataStore.edit { it[KEY_LONG_PRESS_LETTER_SELECT] = enabled }
    }

    suspend fun setLongPressShiftToggleLanguage(enabled: Boolean) {
        dataStore.edit { it[KEY_LONG_PRESS_SHIFT_TOGGLE_LANG] = enabled }
    }

    suspend fun setCustomAltKeyMap(overrides: Map<Int, String>) {
        dataStore.edit {
            it[KEY_CUSTOM_ALT_KEY_MAP] = KeyMapConfig.serializeOverrides(overrides)
        }
    }

    suspend fun resetAltKeyMap() {
        dataStore.edit { it.remove(KEY_CUSTOM_ALT_KEY_MAP) }
    }

    suspend fun setBarHeightDp(dp: Int) {
        dataStore.edit {
            it[KEY_BAR_HEIGHT_DP] = dp.coerceIn(
                ImeSettings.MIN_BAR_HEIGHT_DP,
                ImeSettings.MAX_BAR_HEIGHT_DP
            )
        }
    }

    suspend fun setCandidateFontSizeSp(sp: Int) {
        dataStore.edit {
            it[KEY_CANDIDATE_FONT_SIZE_SP] = sp.coerceIn(
                ImeSettings.MIN_FONT_SIZE_SP,
                ImeSettings.MAX_FONT_SIZE_SP
            )
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[KEY_THEME_MODE] = mode.name }
    }

    suspend fun setDebugKeyEvent(enabled: Boolean) {
        dataStore.edit { it[KEY_DEBUG_KEY_EVENT] = enabled }
    }

    companion object {
        private val KEY_SCHEMA_ID = stringPreferencesKey("schema_id")
        private val KEY_QUICK_SELECT_COUNT = intPreferencesKey("quick_select_count")
        private val KEY_USE_ENGLISH_PUNCT_IN_ZH = booleanPreferencesKey("use_english_punct_in_zh")
        private val KEY_ENGLISH_CANDIDATES_ENABLED = booleanPreferencesKey("english_candidates_enabled")
        private val KEY_TOGGLE_SHORTCUT = stringPreferencesKey("toggle_shortcut")
        private val KEY_ALT_DOUBLE_TAP_MS = intPreferencesKey("alt_double_tap_ms")
        private val KEY_LONG_PRESS_LETTER_SELECT = booleanPreferencesKey("long_press_letter_select")
        private val KEY_LONG_PRESS_SHIFT_TOGGLE_LANG = booleanPreferencesKey("long_press_shift_toggle_lang")
        private val KEY_CUSTOM_ALT_KEY_MAP = stringPreferencesKey("custom_alt_key_map")
        private val KEY_BAR_HEIGHT_DP = intPreferencesKey("bar_height_dp")
        private val KEY_CANDIDATE_FONT_SIZE_SP = intPreferencesKey("candidate_font_size_sp")
        private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        private val KEY_DEBUG_KEY_EVENT = booleanPreferencesKey("debug_key_event")

        @Volatile
        private var instance: SettingsRepository? = null

        fun from(context: Context): SettingsRepository {
            return instance ?: synchronized(this) {
                instance ?: SettingsRepository(context.applicationContext.kevInputDataStore)
                    .also { instance = it }
            }
        }
    }
}
