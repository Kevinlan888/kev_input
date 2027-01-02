package com.kevinput.ime.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyStateMachineTest {

    private fun newMachine(
        toggleShortcut: ToggleShortcut = ToggleShortcut.SHIFT_SPACE,
        altDoubleTapThresholdMs: Long = 300L,
        quickSelectCount: Int = 7,
        useEnglishPunctuationInZh: Boolean = false,
        englishCandidatesEnabled: Boolean = false
    ): KeyStateMachine {
        return KeyStateMachine().apply {
            updateConfig(
                toggleShortcut = toggleShortcut,
                altDoubleTapThresholdMs = altDoubleTapThresholdMs,
                quickSelectCount = quickSelectCount,
                useEnglishPunctuationInZh = useEnglishPunctuationInZh,
                englishCandidatesEnabled = englishCandidatesEnabled,
                altKeyMap = KeyMapConfig.DEFAULT_ALT_MAP
            )
        }
    }

    private fun key(
        code: Int,
        shift: Boolean = false,
        alt: Boolean = false,
        ctrl: Boolean = false,
        time: Long = 1000L,
        repeat: Int = 0,
        hasPreedit: Boolean = false
    ) = KeyInput(
        keyCode = code,
        isShiftPressed = shift,
        isAltPressed = alt,
        isCtrlPressed = ctrl,
        eventTimeMs = time,
        repeatCount = repeat,
        hasPreedit = hasPreedit
    )

    @Test
    fun shiftSpaceTogglesZhToEnClearsShiftAltAndComposition() {
        val sm = newMachine()
        // Engage Alt single lock first
        assertEquals(KeyAction.ConsumeOnly, sm.onKeyDown(key(KeyCodes.KEYCODE_ALT_LEFT, alt = true, time = 100)))
        assertEquals(KeyAction.ConsumeOnly, sm.onKeyUp(key(KeyCodes.KEYCODE_ALT_LEFT, time = 150)))
        assertEquals("123", sm.badgeLabel())

        // Shift + Space toggles ZH -> EN and clears Alt & composition
        assertEquals(
            KeyAction.ToggleLanguage,
            sm.onKeyDown(key(KeyCodes.KEYCODE_SPACE, shift = true, time = 200, hasPreedit = true))
        )
        assertEquals(LanguageMode.EN, sm.currentBadgeState().language)
        assertEquals(ModifierLockState.OFF, sm.currentBadgeState().altState)
        assertEquals(ModifierLockState.OFF, sm.currentBadgeState().shiftState)
        assertEquals("En", sm.badgeLabel())
    }

    @Test
    fun shiftSpaceRepeatDoesNotDoubleToggle() {
        val sm = newMachine()
        assertEquals(
            KeyAction.ToggleLanguage,
            sm.onKeyDown(key(KeyCodes.KEYCODE_SPACE, shift = true, time = 100, repeat = 0))
        )
        assertEquals(LanguageMode.EN, sm.currentBadgeState().language)
        assertEquals(
            KeyAction.ConsumeOnly,
            sm.onKeyDown(key(KeyCodes.KEYCODE_SPACE, shift = true, time = 150, repeat = 1))
        )
        assertEquals(LanguageMode.EN, sm.currentBadgeState().language)
    }

    @Test
    fun altSingleTapEntersSingleLockAndResetsAfterMappedKey() {
        val sm = newMachine()
        sm.onKeyDown(key(KeyCodes.KEYCODE_ALT_LEFT, alt = true, time = 100))
        sm.onKeyUp(key(KeyCodes.KEYCODE_ALT_LEFT, time = 140))
        assertEquals(ModifierLockState.SINGLE_LOCK, sm.currentBadgeState().altState)
        assertEquals("123", sm.badgeLabel())

        // Press W -> outputs "1" and resets Alt to OFF
        assertEquals(KeyAction.CommitText("1"), sm.onKeyDown(key(KeyCodes.KEYCODE_W, time = 200)))
        assertEquals(ModifierLockState.OFF, sm.currentBadgeState().altState)
        assertEquals("中", sm.badgeLabel())
    }

    @Test
    fun altDoubleTapWithinThresholdEntersCapsLockAndThirdTapUnlocks() {
        val sm = newMachine(altDoubleTapThresholdMs = 300L)
        sm.onKeyDown(key(KeyCodes.KEYCODE_ALT_LEFT, alt = true, time = 100))
        sm.onKeyUp(key(KeyCodes.KEYCODE_ALT_LEFT, time = 130))
        assertEquals("123", sm.badgeLabel())

        // Second tap within 300ms -> CAPS_LOCK
        sm.onKeyDown(key(KeyCodes.KEYCODE_ALT_LEFT, alt = true, time = 250))
        sm.onKeyUp(key(KeyCodes.KEYCODE_ALT_LEFT, time = 280))
        assertEquals(ModifierLockState.CAPS_LOCK, sm.currentBadgeState().altState)
        assertEquals("123🔒", sm.badgeLabel())

        // Multiple digits stay locked
        assertEquals(KeyAction.CommitText("1"), sm.onKeyDown(key(KeyCodes.KEYCODE_W, time = 400)))
        assertEquals(KeyAction.CommitText("2"), sm.onKeyDown(key(KeyCodes.KEYCODE_E, time = 500)))
        assertEquals(ModifierLockState.CAPS_LOCK, sm.currentBadgeState().altState)

        // Third tap unlocks
        sm.onKeyDown(key(KeyCodes.KEYCODE_ALT_LEFT, alt = true, time = 600))
        sm.onKeyUp(key(KeyCodes.KEYCODE_ALT_LEFT, time = 640))
        assertEquals(ModifierLockState.OFF, sm.currentBadgeState().altState)
    }

    @Test
    fun altKeyAutoRepeatDoesNotTriggerCapsLock() {
        val sm = newMachine(altDoubleTapThresholdMs = 300L)
        sm.onKeyDown(key(KeyCodes.KEYCODE_ALT_LEFT, alt = true, time = 100, repeat = 0))
        sm.onKeyDown(key(KeyCodes.KEYCODE_ALT_LEFT, alt = true, time = 150, repeat = 1))
        sm.onKeyDown(key(KeyCodes.KEYCODE_ALT_LEFT, alt = true, time = 200, repeat = 2))
        sm.onKeyUp(key(KeyCodes.KEYCODE_ALT_LEFT, time = 250))
        assertEquals(ModifierLockState.SINGLE_LOCK, sm.currentBadgeState().altState)
    }

    @Test
    fun altHoldChordOutputsDigitAndReleasesToOffWithoutLocking() {
        val sm = newMachine()
        sm.onKeyDown(key(KeyCodes.KEYCODE_ALT_LEFT, alt = true, time = 100))
        assertEquals(
            KeyAction.CommitText("3"),
            sm.onKeyDown(key(KeyCodes.KEYCODE_R, alt = true, time = 150))
        )
        sm.onKeyUp(key(KeyCodes.KEYCODE_ALT_LEFT, time = 200))
        assertEquals(ModifierLockState.OFF, sm.currentBadgeState().altState)
    }

    @Test
    fun altDigitInZhWithPreeditSelectsCandidateWithinQuickSelectCount() {
        val sm = newMachine(quickSelectCount = 7)
        sm.onKeyDown(key(KeyCodes.KEYCODE_ALT_LEFT, alt = true, time = 100))
        sm.onKeyUp(key(KeyCodes.KEYCODE_ALT_LEFT, time = 130))

        // E -> 2 => SelectCandidate(1), and SINGLE_LOCK resets to OFF
        assertEquals(
            KeyAction.SelectCandidate(1),
            sm.onKeyDown(key(KeyCodes.KEYCODE_E, time = 200, hasPreedit = true))
        )
        assertEquals(ModifierLockState.OFF, sm.currentBadgeState().altState)
    }

    @Test
    fun altDigitInZhWithPreeditAboveQuickSelectCountConsumesWithoutCommittingDigit() {
        val sm = newMachine(quickSelectCount = 5)
        sm.onKeyDown(key(KeyCodes.KEYCODE_ALT_LEFT, alt = true, time = 100))
        sm.onKeyUp(key(KeyCodes.KEYCODE_ALT_LEFT, time = 130))

        // F -> 6, which exceeds quickSelectCount = 5
        assertEquals(
            KeyAction.ConsumeOnly,
            sm.onKeyDown(key(KeyCodes.KEYCODE_F, time = 200, hasPreedit = true))
        )
        assertEquals(ModifierLockState.OFF, sm.currentBadgeState().altState)
    }

    @Test
    fun altPunctuationInZhRoutesToRimeByDefaultAndCommitsAsciiWhenEnabled() {
        val smChinesePunct = newMachine(useEnglishPunctuationInZh = false)
        smChinesePunct.onKeyDown(key(KeyCodes.KEYCODE_ALT_LEFT, alt = true, time = 100))
        smChinesePunct.onKeyUp(key(KeyCodes.KEYCODE_ALT_LEFT, time = 130))
        assertEquals(
            KeyAction.SendToRime(','.code, 0),
            smChinesePunct.onKeyDown(key(KeyCodes.KEYCODE_N, time = 200, hasPreedit = false))
        )

        val smEnglishPunct = newMachine(useEnglishPunctuationInZh = true)
        smEnglishPunct.onKeyDown(key(KeyCodes.KEYCODE_ALT_LEFT, alt = true, time = 100))
        smEnglishPunct.onKeyUp(key(KeyCodes.KEYCODE_ALT_LEFT, time = 130))
        assertEquals(
            KeyAction.CommitText(","),
            smEnglishPunct.onKeyDown(key(KeyCodes.KEYCODE_N, time = 200, hasPreedit = false))
        )
    }

    @Test
    fun altPunctuationInZhWithPreeditAndEnglishPunctuationCommitsFirstThenAscii() {
        val sm = newMachine(useEnglishPunctuationInZh = true)
        sm.onKeyDown(key(KeyCodes.KEYCODE_ALT_LEFT, alt = true, time = 100))
        sm.onKeyUp(key(KeyCodes.KEYCODE_ALT_LEFT, time = 130))
        assertEquals(
            KeyAction.CommitFirstThenCommitText("."),
            sm.onKeyDown(key(KeyCodes.KEYCODE_M, time = 200, hasPreedit = true))
        )
    }

    @Test
    fun shiftThreeStateInEnglishModeAndHoldChordInZhMode() {
        val sm = newMachine()
        // In ZH mode, Shift hold + letter commits uppercase directly (or raw + uppercase when composing)
        sm.onKeyDown(key(KeyCodes.KEYCODE_SHIFT_LEFT, shift = true, time = 100))
        assertEquals(
            KeyAction.CommitText("A"),
            sm.onKeyDown(key(KeyCodes.KEYCODE_A, shift = true, time = 120, hasPreedit = false))
        )
        assertEquals(
            KeyAction.CommitRawInputAndClear("B"),
            sm.onKeyDown(key(KeyCodes.KEYCODE_B, shift = true, time = 140, hasPreedit = true))
        )
        sm.onKeyUp(key(KeyCodes.KEYCODE_SHIFT_LEFT, time = 160))

        // Switch to EN
        sm.onKeyDown(key(KeyCodes.KEYCODE_SPACE, shift = true, time = 200))
        // Single Shift tap -> ABC
        sm.onKeyDown(key(KeyCodes.KEYCODE_SHIFT_LEFT, shift = true, time = 300))
        sm.onKeyUp(key(KeyCodes.KEYCODE_SHIFT_LEFT, time = 330))
        assertEquals("ABC", sm.badgeLabel())
        assertEquals(KeyAction.CommitText("K"), sm.onKeyDown(key(KeyCodes.KEYCODE_K, time = 360)))
        assertEquals(KeyAction.CommitText("e"), sm.onKeyDown(key(KeyCodes.KEYCODE_E, time = 390)))
        assertEquals("En", sm.badgeLabel())

        // Double Shift tap -> ABC🔒
        sm.onKeyDown(key(KeyCodes.KEYCODE_SHIFT_LEFT, shift = true, time = 500))
        sm.onKeyUp(key(KeyCodes.KEYCODE_SHIFT_LEFT, time = 530))
        sm.onKeyDown(key(KeyCodes.KEYCODE_SHIFT_LEFT, shift = true, time = 620))
        sm.onKeyUp(key(KeyCodes.KEYCODE_SHIFT_LEFT, time = 650))
        assertEquals("ABC🔒", sm.badgeLabel())
        assertEquals(KeyAction.CommitText("Q"), sm.onKeyDown(key(KeyCodes.KEYCODE_Q, time = 700)))
        assertEquals(KeyAction.CommitText("W"), sm.onKeyDown(key(KeyCodes.KEYCODE_W, time = 720)))
    }

    @Test
    fun zhComposingSpaceEnterBackspaceEscapeAndLetters() {
        val sm = newMachine()
        assertEquals(
            KeyAction.SendToRime('n'.code, 0),
            sm.onKeyDown(key(KeyCodes.KEYCODE_N, hasPreedit = false))
        )
        assertEquals(
            KeyAction.SelectHighlightedCandidate,
            sm.onKeyDown(key(KeyCodes.KEYCODE_SPACE, hasPreedit = true))
        )
        assertEquals(
            KeyAction.CommitRawInputAndClear(),
            sm.onKeyDown(key(KeyCodes.KEYCODE_ENTER, hasPreedit = true))
        )
        assertEquals(
            KeyAction.SendToRime(KeyCodes.XK_BACKSPACE, 0),
            sm.onKeyDown(key(KeyCodes.KEYCODE_DEL, hasPreedit = true))
        )
        assertEquals(
            KeyAction.ClearComposition,
            sm.onKeyDown(key(KeyCodes.KEYCODE_ESCAPE, hasPreedit = true))
        )
    }

    @Test
    fun nonComposingSpaceEnterBackspacePassThrough() {
        val sm = newMachine()
        assertEquals(KeyAction.PassThrough, sm.onKeyDown(key(KeyCodes.KEYCODE_SPACE, hasPreedit = false)))
        assertEquals(KeyAction.PassThrough, sm.onKeyDown(key(KeyCodes.KEYCODE_ENTER, hasPreedit = false)))
        assertEquals(KeyAction.PassThrough, sm.onKeyDown(key(KeyCodes.KEYCODE_DEL, hasPreedit = false)))
    }

    @Test
    fun passwordAndNumericFieldOverridesSaveOnceAndRestoreOnExit() {
        val sm = newMachine()
        assertEquals(LanguageMode.ZH, sm.currentBadgeState().language)

        // Password field switches to EN; repeated apply does not overwrite saved ZH state
        sm.applyFieldOverride(FieldOverrideType.PASSWORD)
        sm.applyFieldOverride(FieldOverrideType.PASSWORD)
        assertEquals(LanguageMode.EN, sm.currentBadgeState().language)
        assertEquals(ModifierLockState.OFF, sm.currentBadgeState().altState)

        sm.clearFieldOverride()
        assertEquals(LanguageMode.ZH, sm.currentBadgeState().language)

        // Numeric field switches to EN + Alt CAPS_LOCK
        sm.applyFieldOverride(FieldOverrideType.NUMERIC)
        assertEquals(LanguageMode.EN, sm.currentBadgeState().language)
        assertEquals(ModifierLockState.CAPS_LOCK, sm.currentBadgeState().altState)
        assertEquals("123🔒", sm.badgeLabel())

        sm.clearFieldOverride()
        assertEquals(LanguageMode.ZH, sm.currentBadgeState().language)
        assertEquals(ModifierLockState.OFF, sm.currentBadgeState().altState)
    }

    @Test
    fun resetTransientModifiersClearsStuckAltAndShiftWithoutLosingLockState() {
        val sm = newMachine()
        // Hold Alt down, then focus is lost without receiving ACTION_UP
        sm.onKeyDown(key(KeyCodes.KEYCODE_ALT_LEFT, alt = true, time = 100))
        sm.resetTransientModifiers()

        // Pressing W should now go to Rime as 'w', not commit "1"
        assertEquals(
            KeyAction.SendToRime('w'.code, 0),
            sm.onKeyDown(key(KeyCodes.KEYCODE_W, time = 200))
        )
    }

    @Test
    fun unmappedKeyWhileAltHeldMarksChordAndDoesNotLockOnRelease() {
        val sm = newMachine()
        sm.onKeyDown(key(KeyCodes.KEYCODE_ALT_LEFT, alt = true, time = 100))
        // Press Enter (unmapped) while holding Alt -> PassThrough, marks chord used
        assertEquals(
            KeyAction.PassThrough,
            sm.onKeyDown(key(KeyCodes.KEYCODE_ENTER, alt = true, time = 150))
        )
        sm.onKeyUp(key(KeyCodes.KEYCODE_ALT_LEFT, time = 200))
        assertEquals(ModifierLockState.OFF, sm.currentBadgeState().altState)
    }

    @Test
    fun nonAsciiCustomAltMappingInZhCommitsDirectlyInsteadOfSendingInvalidKeysymToRime() {
        val sm = KeyStateMachine().apply {
            updateConfig(
                useEnglishPunctuationInZh = false,
                altKeyMap = KeyMapConfig.mergedMap(mapOf(KeyCodes.KEYCODE_Q to "￥"))
            )
        }
        sm.onKeyDown(key(KeyCodes.KEYCODE_ALT_LEFT, alt = true, time = 100))
        sm.onKeyUp(key(KeyCodes.KEYCODE_ALT_LEFT, time = 130))

        // Must NOT send 0xFFE5 (XK_Caps_Lock) to Rime
        assertEquals(
            KeyAction.CommitText("￥"),
            sm.onKeyDown(key(KeyCodes.KEYCODE_Q, time = 200, hasPreedit = false))
        )

        // When composing, commits first candidate then "￥"
        sm.onKeyDown(key(KeyCodes.KEYCODE_ALT_LEFT, alt = true, time = 300))
        sm.onKeyUp(key(KeyCodes.KEYCODE_ALT_LEFT, time = 330))
        assertEquals(
            KeyAction.CommitFirstThenCommitText("￥"),
            sm.onKeyDown(key(KeyCodes.KEYCODE_Q, time = 400, hasPreedit = true))
        )
    }

    @Test
    fun dpadLeftRightMoveSelectionAndUpDownPageWith180msCooldown() {
        val sm = newMachine()
        // Left/Right move single candidate highlight; center selects highlighted
        assertEquals(
            KeyAction.MoveCandidateSelection(1),
            sm.onKeyDown(key(KeyCodes.KEYCODE_DPAD_RIGHT, time = 1000, hasPreedit = true))
        )
        assertEquals(
            KeyAction.MoveCandidateSelection(-1),
            sm.onKeyDown(key(KeyCodes.KEYCODE_DPAD_LEFT, time = 1020, hasPreedit = true))
        )
        assertEquals(
            KeyAction.SelectHighlightedCandidate,
            sm.onKeyDown(key(KeyCodes.KEYCODE_DPAD_CENTER, time = 1040, hasPreedit = true))
        )

        // Down flips next page immediately; burst within 180ms is consumed (anti-overshoot)
        assertEquals(
            KeyAction.PageCandidates(1),
            sm.onKeyDown(key(KeyCodes.KEYCODE_DPAD_DOWN, time = 1100, hasPreedit = true))
        )
        assertEquals(
            KeyAction.ConsumeOnly,
            sm.onKeyDown(key(KeyCodes.KEYCODE_DPAD_DOWN, time = 1150, hasPreedit = true))
        )
        assertEquals(
            KeyAction.ConsumeOnly,
            sm.onKeyDown(key(KeyCodes.KEYCODE_DPAD_DOWN, time = 1240, hasPreedit = true))
        )
        // Deliberate swipe >= 180ms later flips again
        assertEquals(
            KeyAction.PageCandidates(1),
            sm.onKeyDown(key(KeyCodes.KEYCODE_DPAD_DOWN, time = 1300, hasPreedit = true))
        )
        // Repeat event ignored even after cooldown
        assertEquals(
            KeyAction.ConsumeOnly,
            sm.onKeyDown(key(KeyCodes.KEYCODE_DPAD_DOWN, time = 1600, repeat = 1, hasPreedit = true))
        )
        // Up flips previous page after cooldown
        assertEquals(
            KeyAction.PageCandidates(-1),
            sm.onKeyDown(key(KeyCodes.KEYCODE_DPAD_UP, time = 1650, hasPreedit = true))
        )

        // When NOT composing, D-pad keys pass through to move text cursor normally
        assertEquals(KeyAction.PassThrough, sm.onKeyDown(key(KeyCodes.KEYCODE_DPAD_LEFT, hasPreedit = false)))
        assertEquals(KeyAction.PassThrough, sm.onKeyDown(key(KeyCodes.KEYCODE_DPAD_RIGHT, hasPreedit = false)))
        assertEquals(KeyAction.PassThrough, sm.onKeyDown(key(KeyCodes.KEYCODE_DPAD_UP, hasPreedit = false)))
        assertEquals(KeyAction.PassThrough, sm.onKeyDown(key(KeyCodes.KEYCODE_DPAD_DOWN, hasPreedit = false)))
        assertEquals(KeyAction.PassThrough, sm.onKeyDown(key(KeyCodes.KEYCODE_DPAD_CENTER, hasPreedit = false)))
    }

    @Test
    fun englishCandidateModeRoutesLettersToRimeAndBypassedInPasswordField() {
        val sm = newMachine(englishCandidatesEnabled = true)
        // Switch ZH -> EN
        sm.onKeyDown(key(KeyCodes.KEYCODE_SPACE, shift = true, time = 100))
        assertEquals(LanguageMode.EN, sm.currentBadgeState().language)

        // Letters go to Rime (melt_eng) with Shift case preserved
        assertEquals(
            KeyAction.SendToRime('h'.code, 0),
            sm.onKeyDown(key(KeyCodes.KEYCODE_H, time = 120, hasPreedit = false))
        )
        assertEquals(
            KeyAction.SendToRime('E'.code, 0),
            sm.onKeyDown(key(KeyCodes.KEYCODE_E, shift = true, time = 140, hasPreedit = true))
        )
        // Composing Space / Enter / Backspace / D-pad work in EN candidate mode
        assertEquals(
            KeyAction.SelectHighlightedCandidate,
            sm.onKeyDown(key(KeyCodes.KEYCODE_SPACE, time = 160, hasPreedit = true))
        )
        assertEquals(
            KeyAction.CommitRawInputAndClear(),
            sm.onKeyDown(key(KeyCodes.KEYCODE_ENTER, time = 180, hasPreedit = true))
        )
        assertEquals(
            KeyAction.SendToRime(KeyCodes.XK_BACKSPACE, 0),
            sm.onKeyDown(key(KeyCodes.KEYCODE_DEL, time = 200, hasPreedit = true))
        )
        // Alt+punctuation while composing commits word first then punctuation
        sm.onKeyDown(key(KeyCodes.KEYCODE_ALT_LEFT, alt = true, time = 220))
        assertEquals(
            KeyAction.CommitFirstThenCommitText("."),
            sm.onKeyDown(key(KeyCodes.KEYCODE_M, alt = true, time = 240, hasPreedit = true))
        )
        sm.onKeyUp(key(KeyCodes.KEYCODE_ALT_LEFT, time = 260))

        // Password field MUST bypass Rime and commit letters directly
        sm.applyFieldOverride(FieldOverrideType.PASSWORD)
        assertEquals(
            KeyAction.CommitText("p"),
            sm.onKeyDown(key(KeyCodes.KEYCODE_P, time = 300, hasPreedit = false))
        )
    }

    @Test
    fun englishCapsLockStaysEngagedForEveryLetterInCandidateMode() {
        val sm = newMachine(englishCandidatesEnabled = true)
        // Switch ZH -> EN
        sm.onKeyDown(key(KeyCodes.KEYCODE_SPACE, shift = true, time = 100))
        assertFalse(sm.isEnglishCapsLock())

        // Double-tap Shift -> ABC🔒
        sm.onKeyDown(key(KeyCodes.KEYCODE_SHIFT_LEFT, shift = true, time = 200))
        sm.onKeyUp(key(KeyCodes.KEYCODE_SHIFT_LEFT, time = 230))
        assertFalse(sm.isEnglishCapsLock())
        sm.onKeyDown(key(KeyCodes.KEYCODE_SHIFT_LEFT, shift = true, time = 320))
        sm.onKeyUp(key(KeyCodes.KEYCODE_SHIFT_LEFT, time = 350))
        assertTrue(sm.isEnglishCapsLock())

        // Every letter goes to Rime uppercase and Caps Lock must not
        // degrade to single-lock after the first letter (regression:
        // only the first letter was uppercase, candidates stayed lowercase).
        assertEquals(
            KeyAction.SendToRime('H'.code, 0),
            sm.onKeyDown(key(KeyCodes.KEYCODE_H, time = 400, hasPreedit = false))
        )
        assertTrue(sm.isEnglishCapsLock())
        assertEquals(
            KeyAction.SendToRime('E'.code, 0),
            sm.onKeyDown(key(KeyCodes.KEYCODE_E, time = 420, hasPreedit = true))
        )
        assertEquals(
            KeyAction.SendToRime('L'.code, 0),
            sm.onKeyDown(key(KeyCodes.KEYCODE_L, time = 440, hasPreedit = true))
        )
        assertTrue(sm.isEnglishCapsLock())

        // Tap Shift again -> Caps Lock off, letters lowercase again
        sm.onKeyDown(key(KeyCodes.KEYCODE_SHIFT_LEFT, shift = true, time = 600))
        sm.onKeyUp(key(KeyCodes.KEYCODE_SHIFT_LEFT, time = 630))
        assertFalse(sm.isEnglishCapsLock())
        assertEquals(
            KeyAction.SendToRime('o'.code, 0),
            sm.onKeyDown(key(KeyCodes.KEYCODE_O, time = 660, hasPreedit = true))
        )
    }

    @Test
    fun toggleLanguageFromLongPressShiftSwitchesModeAndSuppressesReleaseLock() {
        val sm = newMachine()
        // Shift down -> long-press fires -> ZH becomes EN
        sm.onKeyDown(key(KeyCodes.KEYCODE_SHIFT_LEFT, shift = true, time = 100))
        assertEquals(KeyAction.ToggleLanguage, sm.toggleLanguageFromLongPressShift())
        assertEquals(LanguageMode.EN, sm.currentBadgeState().language)
        assertEquals(ModifierLockState.OFF, sm.currentBadgeState().shiftState)

        // Lifting Shift afterwards must NOT enter single-lock ABC
        sm.onKeyUp(key(KeyCodes.KEYCODE_SHIFT_LEFT, time = 550))
        assertEquals(ModifierLockState.OFF, sm.currentBadgeState().shiftState)
        assertEquals("En", sm.badgeLabel())
    }
}
