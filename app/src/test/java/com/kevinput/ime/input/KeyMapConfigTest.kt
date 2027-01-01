package com.kevinput.ime.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyMapConfigTest {

    @Test
    fun defaultMapContainsBlackBerryQ25DigitsAndSymbols() {
        val map = KeyMapConfig.DEFAULT_ALT_MAP
        assertEquals("1", map[KeyCodes.KEYCODE_W])
        assertEquals("2", map[KeyCodes.KEYCODE_E])
        assertEquals("3", map[KeyCodes.KEYCODE_R])
        assertEquals("4", map[KeyCodes.KEYCODE_S])
        assertEquals("5", map[KeyCodes.KEYCODE_D])
        assertEquals("6", map[KeyCodes.KEYCODE_F])
        assertEquals("7", map[KeyCodes.KEYCODE_Z])
        assertEquals("8", map[KeyCodes.KEYCODE_X])
        assertEquals("9", map[KeyCodes.KEYCODE_C])
        assertEquals("0", map[KeyCodes.KEYCODE_0])

        assertEquals("#", map[KeyCodes.KEYCODE_Q])
        assertEquals(",", map[KeyCodes.KEYCODE_N])
        assertEquals(".", map[KeyCodes.KEYCODE_M])
        assertEquals("?", map[KeyCodes.KEYCODE_V])
        assertEquals("!", map[KeyCodes.KEYCODE_B])
    }

    @Test
    fun serializeAndDeserializeRoundTrip() {
        val overrides = mapOf(
            KeyCodes.KEYCODE_W to "9",
            KeyCodes.KEYCODE_Q to "@",
            KeyCodes.KEYCODE_L to "\""
        )
        val json = KeyMapConfig.serializeOverrides(overrides)
        val restored = KeyMapConfig.deserializeOverrides(json)
        assertEquals(overrides, restored)
    }

    @Test
    fun mergedMapOverridesDefaultsAndKeepsUnchangedKeys() {
        val merged = KeyMapConfig.mergedMap(mapOf(KeyCodes.KEYCODE_W to "0"))
        assertEquals("0", merged[KeyCodes.KEYCODE_W])
        assertEquals("2", merged[KeyCodes.KEYCODE_E])
    }

    @Test
    fun deserializeCorruptJsonReturnsEmptyMap() {
        assertTrue(KeyMapConfig.deserializeOverrides("{not-valid-json").isEmpty())
        assertTrue(KeyMapConfig.deserializeOverrides("").isEmpty())
        assertTrue(KeyMapConfig.deserializeOverrides("{\"abc\":\"1\"}").isEmpty())
    }
}
