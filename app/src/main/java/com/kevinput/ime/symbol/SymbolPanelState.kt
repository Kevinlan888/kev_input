package com.kevinput.ime.symbol

import com.kevinput.ime.input.KeyCodes

/**
 * Pure-Kotlin state machine for the embedded SYM symbol drawer.
 * Owns visibility, active page, 2D grid focus index, and highest-priority key handling.
 */
class SymbolPanelState {

    var isVisible: Boolean = false
        private set

    var columns: Int = 5
        private set

    var pages: List<SymbolPage> = emptyList()
        private set

    var pageIndex: Int = 0
        private set

    var focusedIndex: Int = 0
        private set

    fun currentPage(): SymbolPage? = pages.getOrNull(pageIndex)

    fun open(pages: List<SymbolPage>, columns: Int = 5) {
        if (pages.isEmpty()) return
        this.pages = pages
        this.columns = columns.coerceIn(5, 10)
        this.pageIndex = 0
        this.focusedIndex = 0
        this.isVisible = true
    }

    fun close() {
        isVisible = false
        focusedIndex = 0
    }

    fun selectPage(index: Int) {
        if (!isVisible || index !in pages.indices) return
        pageIndex = index
        focusedIndex = 0
    }

    fun onKeyDown(keyCode: Int, isShiftPressed: Boolean, repeatCount: Int): SymbolPanelAction {
        if (!isVisible) return SymbolPanelAction.NotHandled

        // SYM / Shift+SYM cycles pages
        if (KeyCodes.isSymKey(keyCode)) {
            if (repeatCount > 0) return SymbolPanelAction.Consumed
            if (pages.size > 1) {
                pageIndex = if (isShiftPressed) {
                    (pageIndex - 1 + pages.size) % pages.size
                } else {
                    (pageIndex + 1) % pages.size
                }
                focusedIndex = 0
            }
            return SymbolPanelAction.StateChanged
        }

        // Backspace / Escape closes panel without deleting text in the editor
        if (keyCode == KeyCodes.KEYCODE_DEL || keyCode == KeyCodes.KEYCODE_ESCAPE) {
            close()
            return SymbolPanelAction.Closed
        }

        // Shift modifier held for Shift+SYM must be consumed silently
        if (KeyCodes.isShiftKey(keyCode)) {
            return SymbolPanelAction.Consumed
        }

        val items = currentPage()?.items ?: return SymbolPanelAction.Consumed
        if (items.isEmpty()) return SymbolPanelAction.Consumed

        // D-pad 2D navigation
        when (keyCode) {
            KeyCodes.KEYCODE_DPAD_LEFT -> {
                focusedIndex = (focusedIndex - 1).coerceAtLeast(0)
                return SymbolPanelAction.StateChanged
            }
            KeyCodes.KEYCODE_DPAD_RIGHT -> {
                focusedIndex = (focusedIndex + 1).coerceAtMost(items.lastIndex)
                return SymbolPanelAction.StateChanged
            }
            KeyCodes.KEYCODE_DPAD_UP -> {
                if (focusedIndex - columns >= 0) {
                    focusedIndex -= columns
                }
                return SymbolPanelAction.StateChanged
            }
            KeyCodes.KEYCODE_DPAD_DOWN -> {
                if (focusedIndex + columns <= items.lastIndex) {
                    focusedIndex += columns
                }
                return SymbolPanelAction.StateChanged
            }
            KeyCodes.KEYCODE_ENTER, KeyCodes.KEYCODE_SPACE, KeyCodes.KEYCODE_DPAD_CENTER -> {
                val chosen = items[focusedIndex.coerceIn(0, items.lastIndex)].symbol
                close()
                return SymbolPanelAction.CommitAndClose(chosen)
            }
        }

        // Direct letter key selection (primary fast path)
        if (repeatCount == 0) {
            val matched = items.firstOrNull { it.keyCode == keyCode }
            if (matched != null) {
                close()
                return SymbolPanelAction.CommitAndClose(matched.symbol)
            }
        }

        // Consume all other keys so nothing leaks to librime or editor
        return SymbolPanelAction.Consumed
    }
}
