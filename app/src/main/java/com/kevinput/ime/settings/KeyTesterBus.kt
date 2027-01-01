package com.kevinput.ime.settings

import android.view.KeyEvent
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * In-process bridge so physical key events intercepted by BlackBerryImeService
 * are forwarded directly to KeyTesterScreen while the tester is open.
 */
object KeyTesterBus {
    @Volatile
    var isTesterActive: Boolean = false

    private val _events = MutableSharedFlow<KeyTestRecord>(extraBufferCapacity = 64)
    val events: SharedFlow<KeyTestRecord> = _events.asSharedFlow()

    fun emit(action: String, keyCode: Int, event: KeyEvent) {
        _events.tryEmit(
            KeyTestRecord(
                action = action,
                keyCodeName = KeyEvent.keyCodeToString(keyCode),
                keyCode = keyCode,
                scanCode = event.scanCode,
                metaState = event.metaState,
                isAltPressed = event.isAltPressed,
                isShiftPressed = event.isShiftPressed,
                isCtrlPressed = event.isCtrlPressed,
                timestampMs = event.eventTime
            )
        )
    }
}
