package com.kevinput.ime.rime

interface RimeBackend {
    fun startup(sharedDir: String, userDir: String): Boolean
    fun deploy(): Boolean
    fun selectSchema(schemaId: String): Boolean
    fun processKey(keyCode: Int, mask: Int): Boolean
    fun getPreedit(): String
    fun getRawInput(): String
    fun getCandidates(limit: Int): Array<String>
    fun selectCandidate(index: Int): Boolean
    fun clearComposition()
    fun getCommitText(): String
    fun shutdown()
}

object NativeRimeWrapper : RimeBackend {

    val isNativeAvailable: Boolean = try {
        System.loadLibrary("kev_rime_jni")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    }

    private external fun nativeStartup(sharedDir: String, userDir: String): Boolean
    private external fun nativeDeploy(): Boolean
    private external fun nativeSelectSchema(schemaId: String): Boolean
    private external fun nativeProcessKey(keyCode: Int, mask: Int): Boolean
    private external fun nativeGetPreedit(): String
    private external fun nativeGetRawInput(): String
    private external fun nativeGetCandidates(limit: Int): Array<String>
    private external fun nativeSelectCandidate(index: Int): Boolean
    private external fun nativeClearComposition()
    private external fun nativeGetCommitText(): String
    private external fun nativeShutdown()

    override fun startup(sharedDir: String, userDir: String): Boolean =
        if (isNativeAvailable) nativeStartup(sharedDir, userDir) else false

    override fun deploy(): Boolean =
        if (isNativeAvailable) nativeDeploy() else false

    override fun selectSchema(schemaId: String): Boolean =
        if (isNativeAvailable) nativeSelectSchema(schemaId) else false

    override fun processKey(keyCode: Int, mask: Int): Boolean =
        if (isNativeAvailable) nativeProcessKey(keyCode, mask) else false

    override fun getPreedit(): String =
        if (isNativeAvailable) nativeGetPreedit() else ""

    override fun getRawInput(): String =
        if (isNativeAvailable) nativeGetRawInput() else ""

    override fun getCandidates(limit: Int): Array<String> =
        if (isNativeAvailable) nativeGetCandidates(limit) else emptyArray()

    override fun selectCandidate(index: Int): Boolean =
        if (isNativeAvailable) nativeSelectCandidate(index) else false

    override fun clearComposition() {
        if (isNativeAvailable) nativeClearComposition()
    }

    override fun getCommitText(): String =
        if (isNativeAvailable) nativeGetCommitText() else ""

    override fun shutdown() {
        if (isNativeAvailable) nativeShutdown()
    }
}
