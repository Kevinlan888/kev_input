package com.kevinput.ime.util

import android.util.Log
import android.view.KeyEvent

object KeyEventLogger {
    private const val TAG = "KevInputKeyEvent"

    fun formatEvent(
        action: String,
        keyCodeName: String,
        keyCode: Int,
        scanCode: Int,
        metaState: Int,
        isAlt: Boolean,
        isShift: Boolean,
        isCtrl: Boolean
    ): String {
        val hexMeta = "0x" + metaState.toString(16)
        return "[$action] key=$keyCodeName($keyCode) scan=$scanCode meta=$hexMeta alt=$isAlt shift=$isShift ctrl=$isCtrl"
    }

    fun logIfEnabled(enabled: Boolean, action: String, keyCode: Int, event: KeyEvent?) {
        if (!enabled) return
        val msg = formatEvent(
            action = action,
            keyCodeName = KeyEvent.keyCodeToString(keyCode),
            keyCode = keyCode,
            scanCode = event?.scanCode ?: -1,
            metaState = event?.metaState ?: 0,
            isAlt = event?.isAltPressed ?: false,
            isShift = event?.isShiftPressed ?: false,
            isCtrl = event?.isCtrlPressed ?: false
        )
        Log.d(TAG, msg)
    }
}
