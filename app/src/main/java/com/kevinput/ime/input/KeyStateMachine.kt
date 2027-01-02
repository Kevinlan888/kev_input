package com.kevinput.ime.input

/**
 * Pure-Kotlin physical keyboard state machine for BlackBerry / Zinwa Q25 IME.
 * Owns language mode, Alt 3-state lock, Shift 3-state lock (EN), hold-chords,
 * and field-scoped overrides. Never delegates modifier/language switching to Rime.
 */
class KeyStateMachine {

    private var language: LanguageMode = LanguageMode.ZH
    private var altState: ModifierLockState = ModifierLockState.OFF
    private var shiftState: ModifierLockState = ModifierLockState.OFF

    private var altDown: Boolean = false
    private var altUsedAsChord: Boolean = false
    private var lastAltTapUpTimeMs: Long = -1L

    private var shiftDown: Boolean = false
    private var shiftUsedAsChord: Boolean = false
    private var lastShiftTapUpTimeMs: Long = -1L

    private var lastPageTurnTimeMs: Long = -1L

    private var toggleShortcut: ToggleShortcut = ToggleShortcut.SHIFT_SPACE
    private var altDoubleTapThresholdMs: Long = 300L
    private var quickSelectCount: Int = 7
    private var useEnglishPunctuationInZh: Boolean = false
    private var englishCandidatesEnabled: Boolean = true
    private var altKeyMap: Map<Int, String> = KeyMapConfig.DEFAULT_ALT_MAP

    private var activeOverride: FieldOverrideType = FieldOverrideType.NONE
    private var savedLanguage: LanguageMode? = null
    private var savedAltState: ModifierLockState? = null
    private var savedShiftState: ModifierLockState? = null

    fun updateConfig(
        toggleShortcut: ToggleShortcut = this.toggleShortcut,
        altDoubleTapThresholdMs: Long = this.altDoubleTapThresholdMs,
        quickSelectCount: Int = this.quickSelectCount,
        useEnglishPunctuationInZh: Boolean = this.useEnglishPunctuationInZh,
        englishCandidatesEnabled: Boolean = this.englishCandidatesEnabled,
        altKeyMap: Map<Int, String> = this.altKeyMap
    ) {
        this.toggleShortcut = toggleShortcut
        this.altDoubleTapThresholdMs = altDoubleTapThresholdMs.coerceIn(200L, 500L)
        this.quickSelectCount = quickSelectCount.coerceIn(5, 9)
        this.useEnglishPunctuationInZh = useEnglishPunctuationInZh
        this.englishCandidatesEnabled = englishCandidatesEnabled
        this.altKeyMap = altKeyMap
    }

    fun isEnglishCandidateMode(): Boolean =
        language == LanguageMode.EN && englishCandidatesEnabled && activeOverride == FieldOverrideType.NONE

    /**
     * True while English Caps Lock (double-tap Shift, "ABC🔒") is engaged.
     * Rime's melt_eng schema only capitalizes the first letter of a word and
     * returns lowercase dictionary candidates even when every typed letter is
     * uppercase, so the service layer must uppercase preedit/candidates/commit
     * itself while this is true.
     */
    fun isEnglishCapsLock(): Boolean =
        language == LanguageMode.EN && shiftState == ModifierLockState.CAPS_LOCK

    fun toggleLanguageFromLongPressShift(): KeyAction {
        shiftUsedAsChord = true
        language = if (language == LanguageMode.ZH) LanguageMode.EN else LanguageMode.ZH
        altState = ModifierLockState.OFF
        shiftState = ModifierLockState.OFF
        return KeyAction.ToggleLanguage
    }

    fun applyFieldOverride(type: FieldOverrideType) {
        if (type == FieldOverrideType.NONE) {
            clearFieldOverride()
            return
        }
        if (activeOverride == FieldOverrideType.NONE) {
            savedLanguage = language
            savedAltState = altState
            savedShiftState = shiftState
        }
        activeOverride = type
        when (type) {
            FieldOverrideType.PASSWORD -> {
                language = LanguageMode.EN
                altState = ModifierLockState.OFF
                shiftState = ModifierLockState.OFF
            }
            FieldOverrideType.NUMERIC -> {
                language = LanguageMode.EN
                altState = ModifierLockState.CAPS_LOCK
                shiftState = ModifierLockState.OFF
            }
            FieldOverrideType.NONE -> Unit
        }
    }

    fun clearFieldOverride() {
        if (activeOverride != FieldOverrideType.NONE) {
            savedLanguage?.let { language = it }
            savedAltState?.let { altState = it }
            savedShiftState?.let { shiftState = it }
            savedLanguage = null
            savedAltState = null
            savedShiftState = null
            activeOverride = FieldOverrideType.NONE
        }
    }

    fun resetTransientModifiers() {
        altDown = false
        altUsedAsChord = false
        shiftDown = false
        shiftUsedAsChord = false
        lastPageTurnTimeMs = -1L
    }

    fun currentBadgeState(): StatusBadgeState = StatusBadgeState(language, altState, shiftState)

    fun badgeLabel(): String = when {
        altState == ModifierLockState.CAPS_LOCK -> "123🔒"
        altState == ModifierLockState.SINGLE_LOCK -> "123"
        language == LanguageMode.EN && shiftState == ModifierLockState.CAPS_LOCK -> "ABC🔒"
        language == LanguageMode.EN && shiftState == ModifierLockState.SINGLE_LOCK -> "ABC"
        language == LanguageMode.ZH -> "中"
        else -> "En"
    }

    fun onKeyDown(input: KeyInput): KeyAction {
        // 1. Language toggle shortcut (default Shift + Space)
        if (isToggleShortcut(input)) {
            if (input.repeatCount > 0) return KeyAction.ConsumeOnly
            if (shiftDown) shiftUsedAsChord = true
            if (altDown) altUsedAsChord = true
            language = if (language == LanguageMode.ZH) LanguageMode.EN else LanguageMode.ZH
            altState = ModifierLockState.OFF
            shiftState = ModifierLockState.OFF
            return KeyAction.ToggleLanguage
        }

        // 2. Alt modifier key down
        if (KeyCodes.isAltKey(input.keyCode)) {
            if (input.repeatCount > 0) return KeyAction.ConsumeOnly
            altDown = true
            altUsedAsChord = false
            return KeyAction.ConsumeOnly
        }

        // 3. Shift modifier key down
        if (KeyCodes.isShiftKey(input.keyCode)) {
            if (input.repeatCount > 0) return KeyAction.ConsumeOnly
            shiftDown = true
            shiftUsedAsChord = false
            return KeyAction.ConsumeOnly
        }

        // Do not intercept Ctrl shortcuts (Ctrl+C/V/A/Z, etc.), but mark any held modifier as chord
        if (input.isCtrlPressed) {
            if (altDown) altUsedAsChord = true
            if (shiftDown) shiftUsedAsChord = true
            return KeyAction.PassThrough
        }

        // 4. Alt active (held or locked) + mapped key
        val altActive = altDown || input.isAltPressed || altState != ModifierLockState.OFF
        if (altActive) {
            val mapped = altKeyMap[input.keyCode]
            if (mapped != null) {
                if (altDown || input.isAltPressed) {
                    altUsedAsChord = true
                }
                val action = handleAltMappedOutput(mapped, input.hasPreedit)
                if (altState == ModifierLockState.SINGLE_LOCK) {
                    altState = ModifierLockState.OFF
                }
                return action
            } else if (altDown || input.isAltPressed) {
                // Unmapped chord (e.g. Alt+Enter, Alt+Tab) must not lock Alt on release
                altUsedAsChord = true
            }
        }

        if (shiftDown || input.isShiftPressed) {
            shiftUsedAsChord = true
        }

        // 5. Chinese mode
        if (language == LanguageMode.ZH) {
            return handleZhKeyDown(input)
        }

        // 6. English mode
        return handleEnKeyDown(input)
    }

    fun onKeyUp(input: KeyInput): KeyAction {
        if (KeyCodes.isAltKey(input.keyCode)) {
            val wasChord = altUsedAsChord
            altDown = false
            altUsedAsChord = false
            if (wasChord) {
                // Chord release does not leave Alt locked
                if (altState == ModifierLockState.SINGLE_LOCK) {
                    altState = ModifierLockState.OFF
                }
                return KeyAction.ConsumeOnly
            }
            altState = advanceLockState(altState, lastAltTapUpTimeMs, input.eventTimeMs)
            lastAltTapUpTimeMs = if (altState == ModifierLockState.SINGLE_LOCK) input.eventTimeMs else -1L
            return KeyAction.ConsumeOnly
        }

        if (KeyCodes.isShiftKey(input.keyCode)) {
            val wasChord = shiftUsedAsChord
            shiftDown = false
            shiftUsedAsChord = false
            if (wasChord || language == LanguageMode.ZH) {
                if (shiftState == ModifierLockState.SINGLE_LOCK) {
                    shiftState = ModifierLockState.OFF
                }
                return KeyAction.ConsumeOnly
            }
            shiftState = advanceLockState(shiftState, lastShiftTapUpTimeMs, input.eventTimeMs)
            lastShiftTapUpTimeMs = if (shiftState == ModifierLockState.SINGLE_LOCK) input.eventTimeMs else -1L
            return KeyAction.ConsumeOnly
        }

        return KeyAction.PassThrough
    }

    private fun isToggleShortcut(input: KeyInput): Boolean {
        if (input.keyCode != KeyCodes.KEYCODE_SPACE) return false
        return when (toggleShortcut) {
            ToggleShortcut.SHIFT_SPACE -> input.isShiftPressed || shiftDown
            ToggleShortcut.CTRL_SPACE -> input.isCtrlPressed
            ToggleShortcut.ALT_SPACE -> input.isAltPressed || altDown
        }
    }

    private fun advanceLockState(
        current: ModifierLockState,
        lastSingleTapUpMs: Long,
        nowMs: Long
    ): ModifierLockState = when (current) {
        ModifierLockState.OFF -> ModifierLockState.SINGLE_LOCK
        ModifierLockState.SINGLE_LOCK -> {
            if (lastSingleTapUpMs >= 0L && (nowMs - lastSingleTapUpMs) < altDoubleTapThresholdMs) {
                ModifierLockState.CAPS_LOCK
            } else {
                ModifierLockState.OFF
            }
        }
        ModifierLockState.CAPS_LOCK -> ModifierLockState.OFF
    }

    private fun handleAltMappedOutput(mapped: String, hasPreedit: Boolean): KeyAction {
        val composingCandidateMode = language == LanguageMode.ZH || isEnglishCandidateMode()
        val isSingleDigit = mapped.length == 1 && mapped[0] in '1'..'9'
        if (composingCandidateMode && hasPreedit && isSingleDigit) {
            val digit = mapped[0] - '0'
            return if (digit <= quickSelectCount) {
                KeyAction.SelectCandidate(digit - 1)
            } else {
                KeyAction.ConsumeOnly
            }
        }

        val isDigitOrZero = mapped.length == 1 && mapped[0] in '0'..'9'
        if (language == LanguageMode.ZH && !isDigitOrZero) {
            val isAsciiPrintable = mapped.length == 1 && mapped[0].code in 0x20..0x7E
            return if (useEnglishPunctuationInZh || !isAsciiPrintable) {
                if (hasPreedit) KeyAction.CommitFirstThenCommitText(mapped)
                else KeyAction.CommitText(mapped)
            } else {
                KeyAction.SendToRime(mapped[0].code, 0)
            }
        }

        if (isEnglishCandidateMode() && hasPreedit && !isDigitOrZero) {
            return KeyAction.CommitFirstThenCommitText(mapped)
        }

        return KeyAction.CommitText(mapped)
    }

    private fun handleZhKeyDown(input: KeyInput): KeyAction {
        val letter = KeyCodes.toLowerAsciiLetter(input.keyCode)
        if (letter != null) {
            if (shiftDown || input.isShiftPressed) {
                shiftUsedAsChord = true
                val upper = letter.uppercaseChar().toString()
                return if (input.hasPreedit) {
                    KeyAction.CommitRawInputAndClear(upper)
                } else {
                    KeyAction.CommitText(upper)
                }
            }
            return KeyAction.SendToRime(letter.code, 0)
        }

        if (input.hasPreedit) {
            return when (input.keyCode) {
                KeyCodes.KEYCODE_SPACE, KeyCodes.KEYCODE_DPAD_CENTER -> KeyAction.SelectHighlightedCandidate
                KeyCodes.KEYCODE_DPAD_RIGHT -> KeyAction.MoveCandidateSelection(1)
                KeyCodes.KEYCODE_DPAD_LEFT -> KeyAction.MoveCandidateSelection(-1)
                KeyCodes.KEYCODE_DPAD_DOWN -> handlePageTurn(1, input)
                KeyCodes.KEYCODE_DPAD_UP -> handlePageTurn(-1, input)
                KeyCodes.KEYCODE_ENTER -> KeyAction.CommitRawInputAndClear()
                KeyCodes.KEYCODE_DEL -> KeyAction.SendToRime(KeyCodes.XK_BACKSPACE, 0)
                KeyCodes.KEYCODE_ESCAPE -> KeyAction.ClearComposition
                else -> {
                    val digit = KeyCodes.toPhysicalDigit(input.keyCode)
                    if (digit != null && digit in 1..9) {
                        if (digit <= quickSelectCount) KeyAction.SelectCandidate(digit - 1)
                        else KeyAction.ConsumeOnly
                    } else {
                        KeyAction.PassThrough
                    }
                }
            }
        }

        return KeyAction.PassThrough
    }

    private fun handleEnKeyDown(input: KeyInput): KeyAction {
        val letter = KeyCodes.toLowerAsciiLetter(input.keyCode)
        if (letter != null) {
            val shiftHeld = shiftDown || input.isShiftPressed
            if (shiftHeld) {
                shiftUsedAsChord = true
            }
            val uppercase = shiftHeld || shiftState != ModifierLockState.OFF
            if (shiftState == ModifierLockState.SINGLE_LOCK) {
                shiftState = ModifierLockState.OFF
            }
            val ch = if (uppercase) letter.uppercaseChar() else letter
            return if (isEnglishCandidateMode()) {
                KeyAction.SendToRime(ch.code, 0)
            } else {
                KeyAction.CommitText(ch.toString())
            }
        }

        if (isEnglishCandidateMode() && input.hasPreedit) {
            return when (input.keyCode) {
                KeyCodes.KEYCODE_SPACE, KeyCodes.KEYCODE_DPAD_CENTER -> KeyAction.SelectHighlightedCandidate
                KeyCodes.KEYCODE_DPAD_RIGHT -> KeyAction.MoveCandidateSelection(1)
                KeyCodes.KEYCODE_DPAD_LEFT -> KeyAction.MoveCandidateSelection(-1)
                KeyCodes.KEYCODE_DPAD_DOWN -> handlePageTurn(1, input)
                KeyCodes.KEYCODE_DPAD_UP -> handlePageTurn(-1, input)
                KeyCodes.KEYCODE_ENTER -> KeyAction.CommitRawInputAndClear()
                KeyCodes.KEYCODE_DEL -> KeyAction.SendToRime(KeyCodes.XK_BACKSPACE, 0)
                KeyCodes.KEYCODE_ESCAPE -> KeyAction.ClearComposition
                else -> {
                    val digit = KeyCodes.toPhysicalDigit(input.keyCode)
                    if (digit != null && digit in 1..9) {
                        if (digit <= quickSelectCount) KeyAction.SelectCandidate(digit - 1)
                        else KeyAction.ConsumeOnly
                    } else {
                        KeyAction.PassThrough
                    }
                }
            }
        }

        return KeyAction.PassThrough
    }

    private fun handlePageTurn(deltaPages: Int, input: KeyInput): KeyAction {
        if (input.repeatCount > 0) return KeyAction.ConsumeOnly
        val now = input.eventTimeMs
        if (lastPageTurnTimeMs >= 0L && (now - lastPageTurnTimeMs) < PAGE_TURN_COOLDOWN_MS) {
            return KeyAction.ConsumeOnly
        }
        lastPageTurnTimeMs = now
        return KeyAction.PageCandidates(deltaPages)
    }

    companion object {
        const val PAGE_TURN_COOLDOWN_MS = 180L
    }
}
