package com.kevinput.ime.symbol

import android.content.Context
import com.kevinput.ime.input.KeyCodes

/**
 * Pure-Kotlin loader/parser for assets/symbols.json with safe fallback to
 * built-in defaults so the IME never crashes on missing or malformed JSON.
 */
object SymbolConfigLoader {

    fun loadFromAssets(context: Context): SymbolConfig {
        return try {
            val raw = context.assets.open("symbols.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
            parse(raw)
        } catch (_: Throwable) {
            defaultConfig()
        }
    }

    fun parse(json: String): SymbolConfig {
        return try {
            val root = SimpleJsonParser(json).parseValue() as? Map<*, *> ?: return defaultConfig()
            val columns = (root["columns"] as? Number)?.toInt()?.coerceIn(5, 10) ?: 5
            val zhPages = parsePages(root["zh"])
            val enPages = parsePages(root["en"])
            if (zhPages.isEmpty() || enPages.isEmpty()) {
                defaultConfig()
            } else {
                SymbolConfig(columns = columns, zhPages = zhPages, enPages = enPages)
            }
        } catch (_: Throwable) {
            defaultConfig()
        }
    }

    private fun parsePages(raw: Any?): List<SymbolPage> {
        val list = raw as? List<*> ?: return emptyList()
        return list.mapNotNull { entry ->
            val obj = entry as? Map<*, *> ?: return@mapNotNull null
            val category = obj["category"] as? String ?: return@mapNotNull null
            val rawItems = obj["items"] as? List<*> ?: return@mapNotNull null
            val items = rawItems.mapNotNull { itemEntry ->
                val itemObj = itemEntry as? Map<*, *> ?: return@mapNotNull null
                val key = itemObj["key"] as? String ?: ""
                val keyCode = (itemObj["keyCode"] as? Number)?.toInt() ?: return@mapNotNull null
                val symbol = itemObj["symbol"] as? String ?: return@mapNotNull null
                if (symbol.isEmpty()) return@mapNotNull null
                SymbolItem(keyLabel = key, keyCode = keyCode, symbol = symbol)
            }
            if (items.isEmpty()) null else SymbolPage(category = category, items = items)
        }
    }

    fun defaultConfig(): SymbolConfig = SymbolConfig(
        columns = 5,
        zhPages = listOf(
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
            )
        ),
        enPages = listOf(
            SymbolPage(
                category = "Common",
                items = listOf(
                    SymbolItem("Q", KeyCodes.KEYCODE_Q, ","),
                    SymbolItem("W", KeyCodes.KEYCODE_W, "."),
                    SymbolItem("E", KeyCodes.KEYCODE_E, "?"),
                    SymbolItem("R", KeyCodes.KEYCODE_R, "!"),
                    SymbolItem("T", KeyCodes.KEYCODE_T, ":"),
                    SymbolItem("A", KeyCodes.KEYCODE_A, ";"),
                    SymbolItem("S", KeyCodes.KEYCODE_S, "'"),
                    SymbolItem("D", KeyCodes.KEYCODE_D, "\""),
                    SymbolItem("F", KeyCodes.KEYCODE_F, "-"),
                    SymbolItem("G", KeyCodes.KEYCODE_G, "_")
                )
            )
        )
    )

    private class SimpleJsonParser(private val s: String) {
        private var pos = 0

        fun parseValue(): Any? {
            skipWs()
            if (pos >= s.length) throw IllegalArgumentException("Unexpected EOF")
            return when (s[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't', 'f' -> parseBoolean()
                'n' -> parseNull()
                else -> parseNumber()
            }
        }

        private fun parseObject(): Map<String, Any?> {
            pos++ // '{'
            val map = LinkedHashMap<String, Any?>()
            skipWs()
            if (pos < s.length && s[pos] == '}') {
                pos++
                return map
            }
            while (pos < s.length) {
                skipWs()
                val key = parseString()
                skipWs()
                if (pos >= s.length || s[pos] != ':') throw IllegalArgumentException("Expected ':'")
                pos++
                map[key] = parseValue()
                skipWs()
                if (pos < s.length && s[pos] == ',') {
                    pos++
                } else if (pos < s.length && s[pos] == '}') {
                    pos++
                    return map
                } else {
                    throw IllegalArgumentException("Expected ',' or '}'")
                }
            }
            throw IllegalArgumentException("Unterminated object")
        }

        private fun parseArray(): List<Any?> {
            pos++ // '['
            val list = ArrayList<Any?>()
            skipWs()
            if (pos < s.length && s[pos] == ']') {
                pos++
                return list
            }
            while (pos < s.length) {
                list.add(parseValue())
                skipWs()
                if (pos < s.length && s[pos] == ',') {
                    pos++
                } else if (pos < s.length && s[pos] == ']') {
                    pos++
                    return list
                } else {
                    throw IllegalArgumentException("Expected ',' or ']'")
                }
            }
            throw IllegalArgumentException("Unterminated array")
        }

        private fun parseString(): String {
            if (s[pos] != '"') throw IllegalArgumentException("Expected '\"'")
            pos++
            val sb = StringBuilder()
            while (pos < s.length) {
                val ch = s[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= s.length) throw IllegalArgumentException("Bad escape")
                        when (val esc = s[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                val hex = s.substring(pos, pos + 4)
                                sb.append(hex.toInt(16).toChar())
                                pos += 4
                            }
                            else -> sb.append(esc)
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            throw IllegalArgumentException("Unterminated string")
        }

        private fun parseNumber(): Number {
            val start = pos
            if (s[pos] == '-') pos++
            while (pos < s.length && (s[pos].isDigit() || s[pos] == '.')) pos++
            val token = s.substring(start, pos)
            return token.toIntOrNull() ?: token.toDouble()
        }

        private fun parseBoolean(): Boolean {
            return if (s.startsWith("true", pos)) {
                pos += 4
                true
            } else if (s.startsWith("false", pos)) {
                pos += 5
                false
            } else {
                throw IllegalArgumentException("Invalid boolean")
            }
        }

        private fun parseNull(): Any? {
            if (s.startsWith("null", pos)) {
                pos += 4
                return null
            }
            throw IllegalArgumentException("Invalid null")
        }

        private fun skipWs() {
            while (pos < s.length && s[pos].isWhitespace()) pos++
        }
    }
}
