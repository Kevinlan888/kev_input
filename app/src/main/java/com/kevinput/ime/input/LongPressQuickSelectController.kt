package com.kevinput.ime.input

/**
 * Coordinates short-tap letter input vs. long-press quick candidate selection
 * during Chinese composition on digit-mapped QWERTY keys (e.g. W/E/R/S/D/F/Z/X/C).
 *
 * - Short tap (released before timeout): flushes the letter to Rime.
 * - Rollover (another key pressed while held): immediately flushes the pending
 *   letter before the incoming key is processed so fast typing never reorders.
 * - Long press (timeout fires while still held): selects the mapped candidate
 *   immediately and absorbs subsequent repeats + key-up for that key.
 */
class LongPressQuickSelectController(
    private val onFlushLetter: (Char) -> Unit,
    private val onSelectCandidate: (Int) -> Unit,
    private val onNextPage: () -> Unit = {}
) {
    private var pendingKeyCode: Int? = null
    private var pendingLetter: Char? = null
    private var pendingCandidateIndex: Int = -1
    private var pendingIsNextPage: Boolean = false
    private var consumedAfterLongPressKeyCode: Int? = null

    fun hasPending(): Boolean = pendingKeyCode != null

    fun isPendingKey(keyCode: Int): Boolean = pendingKeyCode == keyCode

    fun isConsumedAfterLongPress(keyCode: Int): Boolean =
        consumedAfterLongPressKeyCode == keyCode

    fun tryStartPending(keyCode: Int, letter: Char, candidateIndex: Int): Boolean {
        if (candidateIndex < 0) return false
        pendingKeyCode = keyCode
        pendingLetter = letter
        pendingCandidateIndex = candidateIndex
        pendingIsNextPage = false
        consumedAfterLongPressKeyCode = null
        return true
    }

    fun tryStartPendingNextPage(keyCode: Int, letter: Char): Boolean {
        pendingKeyCode = keyCode
        pendingLetter = letter
        pendingCandidateIndex = -1
        pendingIsNextPage = true
        consumedAfterLongPressKeyCode = null
        return true
    }

    fun onRepeatWhilePending(keyCode: Int): Boolean = pendingKeyCode == keyCode

    fun onLongPressTimeout(keyCode: Int): Boolean {
        if (pendingKeyCode != keyCode) return false
        val index = pendingCandidateIndex
        val isNextPage = pendingIsNextPage
        pendingKeyCode = null
        pendingLetter = null
        pendingCandidateIndex = -1
        pendingIsNextPage = false
        consumedAfterLongPressKeyCode = keyCode
        if (isNextPage) {
            onNextPage()
        } else {
            onSelectCandidate(index)
        }
        return true
    }

    fun flushPendingForRollover(incomingKeyCode: Int) {
        val pending = pendingKeyCode ?: return
        if (pending == incomingKeyCode) return
        val letter = pendingLetter
        pendingKeyCode = null
        pendingLetter = null
        pendingCandidateIndex = -1
        if (letter != null) {
            onFlushLetter(letter)
        }
    }

    fun onKeyUp(keyCode: Int): Boolean {
        if (consumedAfterLongPressKeyCode == keyCode) {
            consumedAfterLongPressKeyCode = null
            return true
        }
        if (pendingKeyCode == keyCode) {
            val letter = pendingLetter
            pendingKeyCode = null
            pendingLetter = null
            pendingCandidateIndex = -1
            if (letter != null) {
                onFlushLetter(letter)
            }
            return true
        }
        return false
    }

    fun reset() {
        pendingKeyCode = null
        pendingLetter = null
        pendingCandidateIndex = -1
        pendingIsNextPage = false
        consumedAfterLongPressKeyCode = null
    }
}
