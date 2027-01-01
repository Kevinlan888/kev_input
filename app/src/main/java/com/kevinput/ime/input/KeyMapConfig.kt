package com.kevinput.ime.input

/**
 * Pure-Kotlin mirror of Android KeyEvent.KEYCODE_* constants so the input
 * state machine and keymap config can run and be tested on plain JVM.
 */
object KeyCodes {
    const val KEYCODE_0 = 7
    const val KEYCODE_1 = 8
    const val KEYCODE_2 = 9
    const val KEYCODE_3 = 10
    const val KEYCODE_4 = 11
    const val KEYCODE_5 = 12
    const val KEYCODE_6 = 13
    const val KEYCODE_7 = 14
    const val KEYCODE_8 = 15
    const val KEYCODE_9 = 16

    const val KEYCODE_DPAD_UP = 19
    const val KEYCODE_DPAD_DOWN = 20
    const val KEYCODE_DPAD_LEFT = 21
    const val KEYCODE_DPAD_RIGHT = 22
    const val KEYCODE_DPAD_CENTER = 23

    const val KEYCODE_A = 29
    const val KEYCODE_B = 30
    const val KEYCODE_C = 31
    const val KEYCODE_D = 32
    const val KEYCODE_E = 33
    const val KEYCODE_F = 34
    const val KEYCODE_G = 35
    const val KEYCODE_H = 36
    const val KEYCODE_I = 37
    const val KEYCODE_J = 38
    const val KEYCODE_K = 39
    const val KEYCODE_L = 40
    const val KEYCODE_M = 41
    const val KEYCODE_N = 42
    const val KEYCODE_O = 43
    const val KEYCODE_P = 44
    const val KEYCODE_Q = 45
    const val KEYCODE_R = 46
    const val KEYCODE_S = 47
    const val KEYCODE_T = 48
    const val KEYCODE_U = 49
    const val KEYCODE_V = 50
    const val KEYCODE_W = 51
    const val KEYCODE_X = 52
    const val KEYCODE_Y = 53
    const val KEYCODE_Z = 54

    const val KEYCODE_ALT_LEFT = 57
    const val KEYCODE_ALT_RIGHT = 58
    const val KEYCODE_SHIFT_LEFT = 59
    const val KEYCODE_SHIFT_RIGHT = 60
    const val KEYCODE_SPACE = 62
    const val KEYCODE_SYM = 63
    const val KEYCODE_ENTER = 66
    const val KEYCODE_DEL = 67
    const val KEYCODE_ESCAPE = 111
    const val KEYCODE_CTRL_LEFT = 113
    const val KEYCODE_CTRL_RIGHT = 114

    // X11 KeySym used by librime
    const val XK_BACKSPACE = 0xff08

    fun isAltKey(keyCode: Int): Boolean =
        keyCode == KEYCODE_ALT_LEFT

    fun isSymKey(keyCode: Int): Boolean =
        keyCode == KEYCODE_ALT_RIGHT || keyCode == KEYCODE_SYM

    fun isShiftKey(keyCode: Int): Boolean =
        keyCode == KEYCODE_SHIFT_LEFT || keyCode == KEYCODE_SHIFT_RIGHT

    fun toLowerAsciiLetter(keyCode: Int): Char? =
        if (keyCode in KEYCODE_A..KEYCODE_Z) ('a'.code + (keyCode - KEYCODE_A)).toChar() else null

    fun toPhysicalDigit(keyCode: Int): Int? =
        if (keyCode in KEYCODE_0..KEYCODE_9) keyCode - KEYCODE_0 else null

    fun displayLabel(keyCode: Int): String = when (keyCode) {
        in KEYCODE_A..KEYCODE_Z -> ('A'.code + (keyCode - KEYCODE_A)).toChar().toString()
        in KEYCODE_0..KEYCODE_9 -> (keyCode - KEYCODE_0).toString()
        else -> "KEY_$keyCode"
    }
}

/**
 * Default BlackBerry Q20 / Zinwa Q25 35-key Alt mapping table and safe JSON persistence.
 */
object KeyMapConfig {

    val DEFAULT_ALT_MAP: Map<Int, String> = linkedMapOf(
        // Row 1
        KeyCodes.KEYCODE_Q to "#",
        KeyCodes.KEYCODE_W to "1",
        KeyCodes.KEYCODE_E to "2",
        KeyCodes.KEYCODE_R to "3",
        KeyCodes.KEYCODE_T to "(",
        KeyCodes.KEYCODE_Y to ")",
        KeyCodes.KEYCODE_U to "_",
        KeyCodes.KEYCODE_I to "-",
        KeyCodes.KEYCODE_O to "+",
        KeyCodes.KEYCODE_P to "@",
        // Row 2
        KeyCodes.KEYCODE_A to "*",
        KeyCodes.KEYCODE_S to "4",
        KeyCodes.KEYCODE_D to "5",
        KeyCodes.KEYCODE_F to "6",
        KeyCodes.KEYCODE_G to "/",
        KeyCodes.KEYCODE_H to ":",
        KeyCodes.KEYCODE_J to ";",
        KeyCodes.KEYCODE_K to "'",
        KeyCodes.KEYCODE_L to "\"",
        // Row 3
        KeyCodes.KEYCODE_Z to "7",
        KeyCodes.KEYCODE_X to "8",
        KeyCodes.KEYCODE_C to "9",
        KeyCodes.KEYCODE_V to "?",
        KeyCodes.KEYCODE_B to "!",
        KeyCodes.KEYCODE_N to ",",
        KeyCodes.KEYCODE_M to ".",
        KeyCodes.KEYCODE_0 to "0"
    )

    fun mergedMap(overrides: Map<Int, String>): Map<Int, String> {
        if (overrides.isEmpty()) return DEFAULT_ALT_MAP
        val merged = LinkedHashMap(DEFAULT_ALT_MAP)
        overrides.forEach { (k, v) ->
            if (v.isNotEmpty()) merged[k] = v
        }
        return merged
    }

    fun serializeOverrides(overrides: Map<Int, String>): String {
        if (overrides.isEmpty()) return "{}"
        val sb = StringBuilder("{")
        var first = true
        for ((k, v) in overrides) {
            if (!first) sb.append(',')
            first = false
            sb.append('"').append(k).append("\":\"")
            sb.append(escapeJson(v))
            sb.append('"')
        }
        sb.append('}')
        return sb.toString()
    }

    fun deserializeOverrides(json: String): Map<Int, String> {
        val trimmed = json.trim()
        if (trimmed.length < 2 || trimmed.first() != '{' || trimmed.last() != '}') {
            return emptyMap()
        }
        val body = trimmed.substring(1, trimmed.length - 1).trim()
        if (body.isEmpty()) return emptyMap()

        val result = LinkedHashMap<Int, String>()
        var i = 0
        while (i < body.length) {
            while (i < body.length && body[i].isWhitespace()) i++
            val (keyStr, nextAfterKey) = parseJsonString(body, i) ?: return emptyMap()
            val keyInt = keyStr.toIntOrNull() ?: return emptyMap()
            i = nextAfterKey
            while (i < body.length && body[i].isWhitespace()) i++
            if (i >= body.length || body[i] != ':') return emptyMap()
            i++
            while (i < body.length && body[i].isWhitespace()) i++
            val (valStr, nextAfterVal) = parseJsonString(body, i) ?: return emptyMap()
            if (valStr.isNotEmpty()) {
                result[keyInt] = valStr
            }
            i = nextAfterVal
            while (i < body.length && body[i].isWhitespace()) i++
            if (i < body.length) {
                if (body[i] != ',') return emptyMap()
                i++
            }
        }
        return result
    }

    private fun escapeJson(value: String): String {
        val sb = StringBuilder(value.length)
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun parseJsonString(s: String, start: Int): Pair<String, Int>? {
        if (start >= s.length || s[start] != '"') return null
        val sb = StringBuilder()
        var i = start + 1
        while (i < s.length) {
            val ch = s[i]
            if (ch == '\\') {
                if (i + 1 >= s.length) return null
                when (val esc = s[i + 1]) {
                    '"' -> sb.append('"')
                    '\\' -> sb.append('\\')
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    else -> sb.append(esc)
                }
                i += 2
            } else if (ch == '"') {
                return sb.toString() to (i + 1)
            } else {
                sb.append(ch)
                i++
            }
        }
        return null
    }
}
