package com.kevinput.ime.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.kevinput.ime.input.KeyCodes
import com.kevinput.ime.input.ToggleShortcut
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SettingsRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun defaultSettingsMatchSpecValues() = runTest {
        val ds = PreferenceDataStoreFactory.create(scope = backgroundScope) {
            File(tempFolder.newFolder(), "defaults.preferences_pb")
        }
        val repo = SettingsRepository(ds)
        val settings = repo.settingsFlow.first()

        assertEquals("double_pinyin_flypy", settings.schemaId)
        assertEquals(9, settings.quickSelectCount)
        assertFalse(settings.useEnglishPunctuationInZh)
        assertEquals(ToggleShortcut.SHIFT_SPACE, settings.toggleShortcut)
        assertEquals(300, settings.altDoubleTapThresholdMs)
        assertTrue(settings.longPressLetterSelect)
        assertTrue(settings.longPressShiftToggleLanguage)
        assertTrue(settings.customAltKeyMap.isEmpty())
        assertEquals(44, settings.barHeightDp)
        assertEquals(20, settings.candidateFontSizeSp)
        assertEquals(ThemeMode.SYSTEM, settings.themeMode)
        assertFalse(settings.debugKeyEvent)
    }

    @Test
    fun updatesPersistAndEmitThroughFlow() = runTest {
        val ds = PreferenceDataStoreFactory.create(scope = backgroundScope) {
            File(tempFolder.newFolder(), "updates.preferences_pb")
        }
        val repo = SettingsRepository(ds)

        repo.setSchemaId("rime_ice")
        repo.setQuickSelectCount(9)
        repo.setUseEnglishPunctuationInZh(true)
        repo.setToggleShortcut(ToggleShortcut.CTRL_SPACE)
        repo.setAltDoubleTapThresholdMs(450)
        repo.setLongPressLetterSelect(false)
        repo.setLongPressShiftToggleLanguage(false)
        repo.setCustomAltKeyMap(mapOf(KeyCodes.KEYCODE_W to "0"))
        repo.setBarHeightDp(44)
        repo.setCandidateFontSizeSp(18)
        repo.setThemeMode(ThemeMode.DARK)
        repo.setDebugKeyEvent(true)

        val updated = repo.settingsFlow.first()
        assertEquals("rime_ice", updated.schemaId)
        assertEquals(9, updated.quickSelectCount)
        assertTrue(updated.useEnglishPunctuationInZh)
        assertEquals(ToggleShortcut.CTRL_SPACE, updated.toggleShortcut)
        assertEquals(450, updated.altDoubleTapThresholdMs)
        assertFalse(updated.longPressLetterSelect)
        assertFalse(updated.longPressShiftToggleLanguage)
        assertEquals(mapOf(KeyCodes.KEYCODE_W to "0"), updated.customAltKeyMap)
        assertEquals(44, updated.barHeightDp)
        assertEquals(18, updated.candidateFontSizeSp)
        assertEquals(ThemeMode.DARK, updated.themeMode)
        assertTrue(updated.debugKeyEvent)

        repo.resetAltKeyMap()
        assertTrue(repo.settingsFlow.first().customAltKeyMap.isEmpty())
    }

    @Test
    fun outOfRangeAndCorruptPersistedValuesAreClampedSafely() = runTest {
        val ds = PreferenceDataStoreFactory.create(scope = backgroundScope) {
            File(tempFolder.newFolder(), "corrupt.preferences_pb")
        }
        ds.edit { prefs ->
            prefs[intPreferencesKey("quick_select_count")] = 99
            prefs[intPreferencesKey("alt_double_tap_ms")] = 10
            prefs[intPreferencesKey("bar_height_dp")] = 0
            prefs[intPreferencesKey("candidate_font_size_sp")] = 50
            prefs[stringPreferencesKey("custom_alt_key_map")] = "{broken-json"
            prefs[stringPreferencesKey("theme_mode")] = "INVALID_THEME"
        }

        val repo = SettingsRepository(ds)
        val settings = repo.settingsFlow.first()
        assertEquals(9, settings.quickSelectCount)
        assertEquals(200, settings.altDoubleTapThresholdMs)
        assertEquals(36, settings.barHeightDp)
        assertEquals(26, settings.candidateFontSizeSp)
        assertTrue(settings.customAltKeyMap.isEmpty())
        assertEquals(ThemeMode.SYSTEM, settings.themeMode)
    }
}
