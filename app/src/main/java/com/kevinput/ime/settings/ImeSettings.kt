package com.kevinput.ime.settings

import com.kevinput.ime.input.ToggleShortcut

enum class ThemeMode(val displayName: String) {
    SYSTEM("跟随系统"),
    DARK("深色"),
    LIGHT("浅色")
}

data class SchemaOption(
    val id: String,
    val displayName: String
)

data class ImeSettings(
    val schemaId: String = DEFAULT_SCHEMA_ID,
    val quickSelectCount: Int = DEFAULT_QUICK_SELECT_COUNT,
    val useEnglishPunctuationInZh: Boolean = false,
    val englishCandidatesEnabled: Boolean = true,
    val toggleShortcut: ToggleShortcut = ToggleShortcut.SHIFT_SPACE,
    val altDoubleTapThresholdMs: Int = DEFAULT_ALT_DOUBLE_TAP_MS,
    val longPressLetterSelect: Boolean = true,
    val longPressShiftToggleLanguage: Boolean = true,
    val customAltKeyMap: Map<Int, String> = emptyMap(),
    val barHeightDp: Int = DEFAULT_BAR_HEIGHT_DP,
    val candidateFontSizeSp: Int = DEFAULT_CANDIDATE_FONT_SIZE_SP,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val debugKeyEvent: Boolean = false
) {
    companion object {
        const val SCHEMA_FLYPY = "double_pinyin_flypy"
        const val SCHEMA_ZIRANMA = "double_pinyin"
        const val SCHEMA_MSPY = "double_pinyin_mspy"
        const val SCHEMA_SOGOU = "double_pinyin_sogou"
        const val SCHEMA_ABC = "double_pinyin_abc"
        const val SCHEMA_JIAJIA = "double_pinyin_jiajia"
        const val SCHEMA_ZIGUANG = "double_pinyin_ziguang"
        const val SCHEMA_RIME_ICE = "rime_ice"
        const val SCHEMA_MELT_ENG = "melt_eng"
        const val DEFAULT_SCHEMA_ID = SCHEMA_FLYPY

        val SUPPORTED_SCHEMAS: List<SchemaOption> = listOf(
            SchemaOption(SCHEMA_FLYPY, "小鹤双拼（默认）"),
            SchemaOption(SCHEMA_ZIRANMA, "自然码双拼"),
            SchemaOption(SCHEMA_MSPY, "微软双拼"),
            SchemaOption(SCHEMA_SOGOU, "搜狗双拼"),
            SchemaOption(SCHEMA_ABC, "智能 ABC 双拼"),
            SchemaOption(SCHEMA_JIAJIA, "拼音加加双拼"),
            SchemaOption(SCHEMA_ZIGUANG, "紫光双拼"),
            SchemaOption(SCHEMA_RIME_ICE, "雾凇全拼")
        )

        fun isSupportedSchema(id: String): Boolean = SUPPORTED_SCHEMAS.any { it.id == id }

        const val MIN_QUICK_SELECT_COUNT = 5
        const val MAX_QUICK_SELECT_COUNT = 9
        const val DEFAULT_QUICK_SELECT_COUNT = 9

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
