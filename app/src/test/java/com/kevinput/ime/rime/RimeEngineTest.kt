package com.kevinput.ime.rime

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RimeEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class FakeRimeBackend(
        var startupResult: Boolean = true,
        var deployResult: Boolean = true
    ) : RimeBackend {
        var started = false
        var selectedSchema: String? = null
        var preeditText = ""
        var rawInputText = ""
        var candidateList: List<String> = emptyList()
        var pendingCommit = ""

        override fun startup(sharedDir: String, userDir: String): Boolean {
            started = startupResult
            return startupResult
        }

        override fun deploy(): Boolean = deployResult

        override fun selectSchema(schemaId: String): Boolean {
            selectedSchema = schemaId
            return true
        }

        override fun processKey(keyCode: Int, mask: Int): Boolean {
            if (!started) return false
            val ch = keyCode.toChar()
            rawInputText += ch
            preeditText = rawInputText
            candidateList = listOf("你好", "拟好", "泥嚎")
            return true
        }

        override fun getPreedit(): String = preeditText
        override fun getRawInput(): String = rawInputText
        override fun getCandidates(limit: Int): Array<String> = candidateList.take(limit).toTypedArray()

        override fun selectCandidate(index: Int): Boolean {
            if (index !in candidateList.indices) return false
            pendingCommit = candidateList[index]
            preeditText = ""
            rawInputText = ""
            candidateList = emptyList()
            return true
        }

        override fun clearComposition() {
            preeditText = ""
            rawInputText = ""
            candidateList = emptyList()
        }

        override fun getCommitText(): String {
            val out = pendingCommit
            pendingCommit = ""
            return out
        }

        override fun shutdown() {
            started = false
        }
    }

    @Test
    fun initializeCopiesAssetsOnceWhenVersionMatchesAndReCopiesOnVersionBump() = runTest {
        val backend = FakeRimeBackend()
        val engine = RimeEngine(backend)
        val dir = tempFolder.newFolder("rime")
        var copyCount = 0
        val copier: (File) -> Unit = { target ->
            copyCount++
            File(target, "default.custom.yaml").writeText("patch: {}")
        }

        assertTrue(engine.initialize(copier, dir, "v1", "double_pinyin_flypy"))
        assertEquals(1, copyCount)
        assertEquals("double_pinyin_flypy", backend.selectedSchema)

        // Same version should not re-copy
        val engine2 = RimeEngine(FakeRimeBackend())
        assertTrue(engine2.initialize(copier, dir, "v1", "rime_ice"))
        assertEquals(1, copyCount)

        // Bumped version triggers re-copy
        val engine3 = RimeEngine(FakeRimeBackend())
        assertTrue(engine3.initialize(copier, dir, "v2", "double_pinyin_flypy"))
        assertEquals(2, copyCount)
    }

    @Test
    fun processKeyAndSelectCandidateReturnExpectedState() = runTest {
        val backend = FakeRimeBackend()
        val engine = RimeEngine(backend)
        val dir = tempFolder.newFolder("rime_state")
        engine.initialize({}, dir, "v1", "double_pinyin_flypy")

        val state1 = engine.processKey('n'.code, 0, candidateLimit = 2)
        assertEquals("n", state1.preedit)
        assertEquals("n", state1.rawInput)
        assertEquals(listOf("你好", "拟好"), state1.candidates)
        assertTrue(engine.hasPreedit())

        val state2 = engine.selectCandidate(1)
        assertEquals("拟好", state2.commitText)
        assertEquals("", state2.preedit)
        assertFalse(engine.hasPreedit())
    }

    @Test
    fun deployReturnsFalseSafelyWithoutThrowingWhenBackendFails() = runTest {
        val backend = FakeRimeBackend(deployResult = false)
        val engine = RimeEngine(backend)
        val dir = tempFolder.newFolder("rime_fail")
        engine.initialize({}, dir, "v1", "double_pinyin_flypy")

        assertFalse(engine.deploy())
    }

    @Test
    fun uninitializedEngineDoesNotThrowOnProcessKeyOrClear() = runTest {
        val backend = FakeRimeBackend(startupResult = false)
        val engine = RimeEngine(backend)
        val dir = tempFolder.newFolder("rime_uninit")
        assertFalse(engine.initialize({}, dir, "v1", "double_pinyin_flypy"))

        val state = engine.processKey('a'.code)
        assertEquals("", state.preedit)
        assertTrue(state.candidates.isEmpty())
        assertFalse(engine.hasPreedit())
        engine.clearComposition()
    }

    @Test
    fun selectSchemaBeforeInitializeIsPreservedAfterStartup() = runTest {
        val backend = FakeRimeBackend()
        val engine = RimeEngine(backend)
        val dir = tempFolder.newFolder("rime_schema_race")

        // Settings flow updates schema before initialize completes
        engine.selectSchema("rime_ice")
        assertTrue(engine.initialize({}, dir, "v1", "double_pinyin_flypy"))
        assertEquals("rime_ice", backend.selectedSchema)
    }

    @Test
    fun mainThreadCallsFailFastWhileDeployIsRunningWithoutBlocking() = runTest {
        val deployEntered = java.util.concurrent.CountDownLatch(1)
        val releaseDeploy = java.util.concurrent.CountDownLatch(1)
        val blockingBackend = object : RimeBackend by FakeRimeBackend() {
            override fun startup(sharedDir: String, userDir: String): Boolean = true
            override fun selectSchema(schemaId: String): Boolean = true
            override fun deploy(): Boolean {
                deployEntered.countDown()
                releaseDeploy.await()
                return true
            }
        }
        val engine = RimeEngine(blockingBackend)
        val dir = tempFolder.newFolder("rime_nonblock")
        assertTrue(engine.initialize({}, dir, "v1", "double_pinyin_flypy"))

        val deployThread = Thread {
            kotlinx.coroutines.runBlocking { engine.deploy() }
        }.apply { start() }

        assertTrue(deployEntered.await(2, java.util.concurrent.TimeUnit.SECONDS))
        // Must return immediately (fail-fast) instead of blocking until releaseDeploy
        val startMs = System.currentTimeMillis()
        assertFalse(engine.hasPreedit())
        assertEquals("", engine.processKey('a'.code).preedit)
        val elapsedMs = System.currentTimeMillis() - startMs
        assertTrue("Expected non-blocking call (<200ms), took ${elapsedMs}ms", elapsedMs < 200)

        releaseDeploy.countDown()
        deployThread.join(2000)
    }
}
