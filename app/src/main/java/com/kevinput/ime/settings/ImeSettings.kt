package com.kevinput.ime.settings

import com.kevinput.ime.input.ToggleShortcut

enum class ThemeMode(val displayName: String) {
    SYSTEM("跟随系统"),
    DARK("深色"),
    LIGHT("浅色")
}

data class ImeSettings(
    val schemaId: String = DEFAULT_SCHEMA_ID,
    val quickSelectCount: Int = DEFAULT_QUICK_SELECT_COUNT,
    val useEnglishPunctuationInZh: Boolean = false,
    val toggleShortcut: ToggleShortcut = ToggleShortcut.SHIFT_SPACE,
    val altDoubleTapThresholdMs: Int = DEFAULT_ALT_DOUBLE_TAP_MS,
    val longPressLetterSelect: Boolean = true,
    val customAltKeyMap: Map<Int, String> = emptyMap(),
    val barHeightDp: Int = DEFAULT_BAR_HEIGHT_DP,
    val candidateFontSizeSp: Int = DEFAULT_CANDIDATE_FONT_SIZE_SP,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val debugKeyEvent: Boolean = false
) {
    companion object {
        const val SCHEMA_FLYPY = "double_pinyin_flypy"
        const val SCHEMA_RIME_ICE = "rime_ice"
        const val DEFAULT_SCHEMA_ID = SCHEMA_FLYPY

        const val MIN_QUICK_SELECT_COUNT = 5
        const val MAX_QUICK_SELECT_COUNT = 9
        const val DEFAULT_QUICK_SELECT_COUNT = 7

        const val MIN_ALT_DOUBLE_TAP_MS = 200
        const val MAX_ALT_DOUBLE_TAP_MS = 500
        const val DEFAULT_ALT_DOUBLE_TAP_MS = 300

        const val MIN_BAR_HEIGHT_DP = 36
        const val MAX_BAR_HEIGHT_DP = 56
        const val DEFAULT_BAR_HEIGHT_DP = 44

        const val MIN_FONT_SIZE_SP = 16
        const val MAX_FONT_SIZE_SP = 26
        const val DEFAULT_CANDIDATE_FONT_SIZE_SP = 20
    }
}
