package com.kevinput.ime.rime

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Thread-safe manager over [RimeBackend] handling versioned asset extraction,
 * schema selection, deployment, and continuous candidate fetching.
 */
class RimeEngine(
    private val backend: RimeBackend = NativeRimeWrapper
) {
    private val lock = Any()
    @Volatile
    private var ready: Boolean = false
    @Volatile
    private var activeSchemaId: String = DEFAULT_SCHEMA

    val isReady: Boolean
        get() = ready

    suspend fun initialize(
        assetCopier: (File) -> Unit,
        rimeDir: File,
        assetVersion: String,
        initialSchema: String = DEFAULT_SCHEMA
    ): Boolean = withContext(Dispatchers.IO) {
        synchronized(lock) {
            try {
                if (!rimeDir.exists()) {
                    rimeDir.mkdirs()
                }
                val stampFile = File(rimeDir, ASSET_VERSION_FILE)
                val existingVersion = if (stampFile.exists()) stampFile.readText().trim() else null
                if (existingVersion != assetVersion) {
                    assetCopier(rimeDir)
                    stampFile.writeText(assetVersion)
                }
                val dirPath = rimeDir.absolutePath
                val started = backend.startup(dirPath, dirPath)
                ready = started
                if (started) {
                    activeSchemaId = initialSchema
                    backend.selectSchema(initialSchema)
                }
                started
            } catch (_: Throwable) {
                ready = false
                false
            }
        }
    }

    suspend fun deploy(): Boolean = withContext(Dispatchers.IO) {
        synchronized(lock) {
            if (!ready) return@withContext false
            try {
                val ok = backend.deploy()
                if (ok) {
                    backend.selectSchema(activeSchemaId)
                }
                ok
            } catch (_: Throwable) {
                false
            }
        }
    }

    suspend fun selectSchema(schemaId: String): Boolean = withContext(Dispatchers.IO) {
        synchronized(lock) {
            activeSchemaId = schemaId
            if (!ready) return@withContext false
            try {
                backend.selectSchema(schemaId)
            } catch (_: Throwable) {
                false
            }
        }
    }

    fun processKey(keyCode: Int, mask: Int = 0, candidateLimit: Int = DEFAULT_CANDIDATE_LIMIT): RimeState {
        synchronized(lock) {
            if (!ready) return RimeState()
            return try {
                backend.processKey(keyCode, mask)
                snapshotLocked(candidateLimit)
            } catch (_: Throwable) {
                RimeState()
            }
        }
    }

    fun loadCandidates(limit: Int): List<String> {
        synchronized(lock) {
            if (!ready || limit <= 0) return emptyList()
            return try {
                backend.getCandidates(limit).toList()
            } catch (_: Throwable) {
                emptyList()
            }
        }
    }

    fun selectCandidate(index: Int, candidateLimit: Int = DEFAULT_CANDIDATE_LIMIT): RimeState {
        synchronized(lock) {
            if (!ready || index < 0) return RimeState()
            return try {
                backend.selectCandidate(index)
                snapshotLocked(candidateLimit)
            } catch (_: Throwable) {
                RimeState()
            }
        }
    }

    fun clearComposition(): RimeState {
        synchronized(lock) {
            if (!ready) return RimeState()
            return try {
                backend.clearComposition()
                RimeState()
            } catch (_: Throwable) {
                RimeState()
            }
        }
    }

    fun getRawInput(): String {
        synchronized(lock) {
            if (!ready) return ""
            return try {
                backend.getRawInput()
            } catch (_: Throwable) {
                ""
            }
        }
    }

    fun hasPreedit(): Boolean {
        synchronized(lock) {
            if (!ready) return false
            return try {
                backend.getPreedit().isNotEmpty() || backend.getRawInput().isNotEmpty()
            } catch (_: Throwable) {
                false
            }
        }
    }

    fun shutdown() {
        synchronized(lock) {
            if (!ready) return
            try {
                backend.shutdown()
            } catch (_: Throwable) {
                // Ignore shutdown failures
            } finally {
                ready = false
            }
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
