package com.kevinput.ime.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LongPressQuickSelectControllerTest {

    @Test
    fun shortTapFlushesLetterOnKeyUp() {
        val flushed = mutableListOf<Char>()
        val selected = mutableListOf<Int>()
        val ctrl = LongPressQuickSelectController(
            onFlushLetter = { flushed.add(it) },
            onSelectCandidate = { selected.add(it) }
        )

        assertTrue(ctrl.tryStartPending(KeyCodes.KEYCODE_S, 's', candidateIndex = 3))
        // Auto-repeat while pending is absorbed
        assertTrue(ctrl.onRepeatWhilePending(KeyCodes.KEYCODE_S))
        // Short release before timeout -> flushes 's'
        assertTrue(ctrl.onKeyUp(KeyCodes.KEYCODE_S))

        assertEquals(listOf('s'), flushed)
        assertTrue(selected.isEmpty())
    }

    @Test
    fun timeoutSelectsCandidateAndAbsorbsSubsequentRepeatsAndKeyUp() {
        val flushed = mutableListOf<Char>()
        val selected = mutableListOf<Int>()
        val ctrl = LongPressQuickSelectController(
            onFlushLetter = { flushed.add(it) },
            onSelectCandidate = { selected.add(it) }
        )

        assertTrue(ctrl.tryStartPending(KeyCodes.KEYCODE_S, 's', candidateIndex = 3))
        assertTrue(ctrl.onLongPressTimeout(KeyCodes.KEYCODE_S))
        // Subsequent repeats and keyUp must be consumed without flushing 's'
        assertTrue(ctrl.isConsumedAfterLongPress(KeyCodes.KEYCODE_S))
        assertTrue(ctrl.onKeyUp(KeyCodes.KEYCODE_S))
        assertFalse(ctrl.isConsumedAfterLongPress(KeyCodes.KEYCODE_S))

        assertTrue(flushed.isEmpty())
        assertEquals(listOf(3), selected)
    }

    @Test
    fun rolloverOtherKeyImmediatelyFlushesPendingLetterBeforeNewKey() {
        val flushed = mutableListOf<Char>()
        val selected = mutableListOf<Int>()
        val ctrl = LongPressQuickSelectController(
            onFlushLetter = { flushed.add(it) },
            onSelectCandidate = { selected.add(it) }
        )

        assertTrue(ctrl.tryStartPending(KeyCodes.KEYCODE_S, 's', candidateIndex = 3))
        // User presses 'h' while still holding 's' -> 's' flushes immediately
        ctrl.flushPendingForRollover(incomingKeyCode = KeyCodes.KEYCODE_H)
        assertEquals(listOf('s'), flushed)
        assertTrue(selected.isEmpty())

        // Timeout firing late for 's' does nothing; 's' keyUp is no longer pending
        assertFalse(ctrl.onLongPressTimeout(KeyCodes.KEYCODE_S))
        assertFalse(ctrl.onKeyUp(KeyCodes.KEYCODE_S))
    }

    @Test
    fun resetClearsPendingAndConsumedState() {
        val flushed = mutableListOf<Char>()
        val selected = mutableListOf<Int>()
        val ctrl = LongPressQuickSelectController(
            onFlushLetter = { flushed.add(it) },
            onSelectCandidate = { selected.add(it) }
        )

        ctrl.tryStartPending(KeyCodes.KEYCODE_W, 'w', candidateIndex = 0)
        ctrl.reset()
        assertFalse(ctrl.onLongPressTimeout(KeyCodes.KEYCODE_W))
        assertFalse(ctrl.onKeyUp(KeyCodes.KEYCODE_W))
        assertTrue(flushed.isEmpty())
        assertTrue(selected.isEmpty())
    }
}
