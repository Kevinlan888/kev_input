package com.kevinput.ime.input

enum class LanguageMode {
    ZH,
    EN
}

enum class ModifierLockState {
    OFF,
    SINGLE_LOCK,
    CAPS_LOCK
}

enum class ToggleShortcut(val displayName: String) {
    SHIFT_SPACE("Shift + Space"),
    CTRL_SPACE("Ctrl + Space"),
    ALT_SPACE("Alt + Space")
}

enum class FieldOverrideType {
    NONE,
    PASSWORD,
    NUMERIC
}

data class KeyInput(
    val keyCode: Int,
    val isShiftPressed: Boolean = false,
    val isAltPressed: Boolean = false,
    val isCtrlPressed: Boolean = false,
    val eventTimeMs: Long = 0L,
    val repeatCount: Int = 0,
    val hasPreedit: Boolean = false
)

data class StatusBadgeState(
    val language: LanguageMode,
    val altState: ModifierLockState,
    val shiftState: ModifierLockState
)

sealed interface KeyAction {
    data class CommitText(val text: String) : KeyAction
    data class SendToRime(val keyCode: Int, val mask: Int = 0) : KeyAction
    data class SelectCandidate(val index: Int) : KeyAction
    data class MoveCandidateSelection(val delta: Int) : KeyAction
    data class PageCandidates(val deltaPages: Int) : KeyAction
    data object SelectHighlightedCandidate : KeyAction
    data class CommitFirstThenCommitText(val text: String) : KeyAction
    data class CommitRawInputAndClear(val trailingText: String = "") : KeyAction
    data object ClearComposition : KeyAction
    data object ToggleLanguage : KeyAction
    data object ConsumeOnly : KeyAction
    data object PassThrough : KeyAction
}
