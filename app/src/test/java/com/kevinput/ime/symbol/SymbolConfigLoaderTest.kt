package com.kevinput.ime.symbol

import com.kevinput.ime.input.KeyCodes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SymbolConfigLoaderTest {

    @Test
    fun parsesActualAssetsSymbolsJsonSuccessfully() {
        val jsonFile = File("src/main/assets/symbols.json")
        assertTrue("Expected assets/symbols.json to exist", jsonFile.exists())

        val config = SymbolConfigLoader.parse(jsonFile.readText())
        assertEquals(5, config.columns)
        assertTrue("Expected at least 3 zh pages", config.zhPages.size >= 3)
        assertTrue("Expected at least 3 en pages", config.enPages.size >= 3)
        assertEquals("常用", config.zhPages.first().category)
        assertEquals(KeyCodes.KEYCODE_Q, config.zhPages.first().items.first().keyCode)
    }

    @Test
    fun corruptJsonFallsBackToBuiltInDefaultConfig() {
        val config = SymbolConfigLoader.parse("{not-valid-json")
        assertEquals(5, config.columns)
        assertTrue(config.zhPages.isNotEmpty())
        assertTrue(config.enPages.isNotEmpty())
    }
}
