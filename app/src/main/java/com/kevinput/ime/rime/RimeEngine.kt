package com.kevinput.ime.rime

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.locks.ReentrantLock

/**
 * Thread-safe manager over [RimeBackend] handling versioned asset extraction,
 * schema selection, deployment, and continuous candidate fetching.
 *
 * Main-thread input calls fail fast via [ReentrantLock.tryLock] while background
 * initialization or deployment is running, preventing IME main-thread ANRs.
 */
class RimeEngine(
    private val backend: RimeBackend = NativeRimeWrapper
) {
    private val lock = ReentrantLock()
    @Volatile
    private var ready: Boolean = false
    @Volatile
    private var busy: Boolean = false
    @Volatile
    private var activeSchemaId: String? = null

    val isReady: Boolean
        get() = ready

    suspend fun initialize(
        assetCopier: (File) -> Unit,
        rimeDir: File,
        assetVersion: String,
        initialSchema: String = DEFAULT_SCHEMA
    ): Boolean = withContext(Dispatchers.IO) {
        busy = true
        try {
            // Extract assets outside the native lock so UI calls never block on disk I/O
            if (!rimeDir.exists()) {
                rimeDir.mkdirs()
            }
            val stampFile = File(rimeDir, ASSET_VERSION_FILE)
            val existingVersion = if (stampFile.exists()) stampFile.readText().trim() else null
            if (existingVersion != assetVersion) {
                assetCopier(rimeDir)
                stampFile.writeText(assetVersion)
            }

            lock.lock()
            try {
                val dirPath = rimeDir.absolutePath
                val started = backend.startup(dirPath, dirPath)
                ready = started
                if (started) {
                    val targetSchema = activeSchemaId ?: initialSchema
                    activeSchemaId = targetSchema
                    backend.selectSchema(targetSchema)
                }
                started
            } finally {
                lock.unlock()
            }
        } catch (_: Throwable) {
            ready = false
            false
        } finally {
            busy = false
        }
    }

    suspend fun deploy(): Boolean = withContext(Dispatchers.IO) {
        if (!ready) return@withContext false
        busy = true
        lock.lock()
        try {
            val ok = backend.deploy()
            if (ok) {
                backend.selectSchema(activeSchemaId ?: DEFAULT_SCHEMA)
            }
            ok
        } catch (_: Throwable) {
            false
        } finally {
            lock.unlock()
            busy = false
        }
    }

    suspend fun selectSchema(schemaId: String): Boolean = withContext(Dispatchers.IO) {
        activeSchemaId = schemaId
        if (!ready || busy) return@withContext false
        lock.lock()
        try {
            backend.selectSchema(schemaId)
        } catch (_: Throwable) {
            false
        } finally {
            lock.unlock()
        }
    }

    fun processKey(keyCode: Int, mask: Int = 0, candidateLimit: Int = DEFAULT_CANDIDATE_LIMIT): RimeState {
        if (!ready || busy || !lock.tryLock()) return RimeState()
        return try {
            backend.processKey(keyCode, mask)
            snapshotLocked(candidateLimit)
        } catch (_: Throwable) {
            RimeState()
        } finally {
            lock.unlock()
        }
    }

    fun loadCandidates(limit: Int): List<String> {
        if (!ready || busy || limit <= 0 || !lock.tryLock()) return emptyList()
        return try {
            backend.getCandidates(limit).toList()
        } catch (_: Throwable) {
            emptyList()
        } finally {
            lock.unlock()
        }
    }

    fun selectCandidate(index: Int, candidateLimit: Int = DEFAULT_CANDIDATE_LIMIT): RimeState {
        if (!ready || busy || index < 0 || !lock.tryLock()) return RimeState()
        return try {
            backend.selectCandidate(index)
            snapshotLocked(candidateLimit)
        } catch (_: Throwable) {
            RimeState()
        } finally {
            lock.unlock()
        }
    }

    fun clearComposition(): RimeState {
        if (!ready || busy || !lock.tryLock()) return RimeState()
        return try {
            backend.clearComposition()
            RimeState()
        } catch (_: Throwable) {
            RimeState()
        } finally {
            lock.unlock()
        }
    }

    fun getRawInput(): String {
        if (!ready || busy || !lock.tryLock()) return ""
        return try {
            backend.getRawInput()
        } catch (_: Throwable) {
            ""
        } finally {
            lock.unlock()
        }
    }

    fun hasPreedit(): Boolean {
        if (!ready || busy || !lock.tryLock()) return false
        return try {
            backend.getPreedit().isNotEmpty() || backend.getRawInput().isNotEmpty()
        } catch (_: Throwable) {
            false
        } finally {
            lock.unlock()
        }
    }

    fun shutdown() {
        lock.lock()
        try {
            if (!ready) return
            backend.shutdown()
        } catch (_: Throwable) {
            // Ignore shutdown failures
        } finally {
            ready = false
            lock.unlock()
        }
    }

    private fun snapshotLocked(candidateLimit: Int): RimeState {
        val commitText = backend.getCommitText()
        val preedit = backend.getPreedit()
        val rawInput = backend.getRawInput()
        val fetched = if (preedit.isNotEmpty() || rawInput.isNotEmpty()) {
            backend.getCandidates(candidateLimit + 1).toList()
        } else {
            emptyList()
        }
        val hasMore = fetched.size > candidateLimit
        val candidates = if (hasMore) fetched.take(candidateLimit) else fetched
        return RimeState(
            preedit = preedit,
            rawInput = rawInput,
            candidates = candidates,
            commitText = commitText,
            hasMoreCandidates = hasMore
        )
    }

    companion object {
        const val DEFAULT_SCHEMA = "double_pinyin_flypy"
        const val DEFAULT_CANDIDATE_LIMIT = 30
        private const val ASSET_VERSION_FILE = ".asset_version"
    }
}
