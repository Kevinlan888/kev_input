package com.kevinput.ime.symbol

import com.kevinput.ime.input.KeyCodes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SymbolPanelStateTest {

    private fun samplePages(): List<SymbolPage> = listOf(
        SymbolPage(
            category = "常用",
            items = listOf(
                SymbolItem("Q", KeyCodes.KEYCODE_Q, "，"),
                SymbolItem("W", KeyCodes.KEYCODE_W, "。"),
                SymbolItem("E", KeyCodes.KEYCODE_E, "、"),
                SymbolItem("R", KeyCodes.KEYCODE_R, "？"),
                SymbolItem("T", KeyCodes.KEYCODE_T, "！"),
                SymbolItem("A", KeyCodes.KEYCODE_A, "；"),
                SymbolItem("S", KeyCodes.KEYCODE_S, "："),
                SymbolItem("D", KeyCodes.KEYCODE_D, "“"),
                SymbolItem("F", KeyCodes.KEYCODE_F, "”"),
                SymbolItem("G", KeyCodes.KEYCODE_G, "……")
            )
        ),
        SymbolPage(
            category = "括号",
            items = listOf(
                SymbolItem("Q", KeyCodes.KEYCODE_Q, "（"),
                SymbolItem("W", KeyCodes.KEYCODE_W, "）")
            )
        ),
        SymbolPage(
            category = "数学",
            items = listOf(
                SymbolItem("Q", KeyCodes.KEYCODE_Q, "+"),
                SymbolItem("W", KeyCodes.KEYCODE_W, "−")
            )
        )
    )

    @Test
    fun altLeftAndSymRightKeysAreSeparated() {
        assertTrue(KeyCodes.isAltKey(KeyCodes.KEYCODE_ALT_LEFT))
        assertFalse(KeyCodes.isAltKey(KeyCodes.KEYCODE_ALT_RIGHT))
        assertTrue(KeyCodes.isSymKey(KeyCodes.KEYCODE_ALT_RIGHT))
        assertTrue(KeyCodes.isSymKey(KeyCodes.KEYCODE_SYM))
        assertFalse(KeyCodes.isSymKey(KeyCodes.KEYCODE_ALT_LEFT))
    }

    @Test
    fun letterKeyDirectSelectCommitsSymbolAndClosesPanel() {
        val state = SymbolPanelState()
        state.open(samplePages(), columns = 5)
        assertTrue(state.isVisible)

        val action = state.onKeyDown(KeyCodes.KEYCODE_E, isShiftPressed = false, repeatCount = 0)
        assertEquals(SymbolPanelAction.CommitAndClose("、"), action)
        assertFalse(state.isVisible)
    }

    @Test
    fun unrelatedKeyIsConsumedWithoutClosingOrPassingThrough() {
        val state = SymbolPanelState()
        state.open(samplePages(), columns = 5)

        // Y is not mapped on this page -> must be consumed (not leaked to Rime)
        val action = state.onKeyDown(KeyCodes.KEYCODE_Y, isShiftPressed = false, repeatCount = 0)
        assertEquals(SymbolPanelAction.Consumed, action)
        assertTrue(state.isVisible)
    }

    @Test
    fun dpadNavigationMoves2DFocusAndEnterOrSpaceCommitsHighlighted() {
        val state = SymbolPanelState()
        state.open(samplePages(), columns = 5)
        assertEquals(0, state.focusedIndex)

        // Right -> 1 ("。"), Down -> 6 ("："), Left -> 5 ("；"), Up -> 0 ("，")
        assertEquals(SymbolPanelAction.StateChanged, state.onKeyDown(KeyCodes.KEYCODE_DPAD_RIGHT, false, 0))
        assertEquals(1, state.focusedIndex)
        assertEquals(SymbolPanelAction.StateChanged, state.onKeyDown(KeyCodes.KEYCODE_DPAD_DOWN, false, 0))
        assertEquals(6, state.focusedIndex)
        assertEquals(SymbolPanelAction.StateChanged, state.onKeyDown(KeyCodes.KEYCODE_DPAD_LEFT, false, 0))
        assertEquals(5, state.focusedIndex)

        // Enter commits focused item ("；") and closes
        assertEquals(SymbolPanelAction.CommitAndClose("；"), state.onKeyDown(KeyCodes.KEYCODE_ENTER, false, 0))
        assertFalse(state.isVisible)

        // Space also commits focused item
        state.open(samplePages(), columns = 5)
        state.onKeyDown(KeyCodes.KEYCODE_DPAD_RIGHT, false, 0)
        assertEquals(SymbolPanelAction.CommitAndClose("。"), state.onKeyDown(KeyCodes.KEYCODE_SPACE, false, 0))
        assertFalse(state.isVisible)
    }

    @Test
    fun symCyclesNextPageShiftSymCyclesPrevPageAndRepeatIgnored() {
        val state = SymbolPanelState()
        state.open(samplePages(), columns = 5)
        assertEquals(0, state.pageIndex)

        // SYM -> page 1
        assertEquals(SymbolPanelAction.StateChanged, state.onKeyDown(KeyCodes.KEYCODE_ALT_RIGHT, false, 0))
        assertEquals(1, state.pageIndex)

        // SYM auto-repeat ignored
        assertEquals(SymbolPanelAction.Consumed, state.onKeyDown(KeyCodes.KEYCODE_ALT_RIGHT, false, 1))
        assertEquals(1, state.pageIndex)

        // SYM -> page 2 -> wrap to 0
        state.onKeyDown(KeyCodes.KEYCODE_ALT_RIGHT, false, 0)
        assertEquals(2, state.pageIndex)
        state.onKeyDown(KeyCodes.KEYCODE_ALT_RIGHT, false, 0)
        assertEquals(0, state.pageIndex)

        // Shift + SYM -> wrap back to page 2
        assertEquals(SymbolPanelAction.StateChanged, state.onKeyDown(KeyCodes.KEYCODE_ALT_RIGHT, true, 0))
        assertEquals(2, state.pageIndex)
    }

    @Test
    fun backspaceAndEscapeClosePanelWithoutDeletingText() {
        val state = SymbolPanelState()
        state.open(samplePages(), columns = 5)
        assertEquals(SymbolPanelAction.Closed, state.onKeyDown(KeyCodes.KEYCODE_DEL, false, 0))
        assertFalse(state.isVisible)

        state.open(samplePages(), columns = 5)
        assertEquals(SymbolPanelAction.Closed, state.onKeyDown(KeyCodes.KEYCODE_ESCAPE, false, 0))
        assertFalse(state.isVisible)
    }
}
