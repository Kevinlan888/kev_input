package com.kevinput.ime.rime

import android.content.Context
import android.content.res.AssetManager
import java.io.File

/**
 * Process-wide holder for [RimeEngine] so both BlackBerryImeService and
 * SettingsActivity share the same initialized librime session.
 */
object RimeEngineHolder {
    private const val ASSET_ROOT = "rime"
    private const val ASSET_VERSION = "rime-ice-v3"

    val engine: RimeEngine = RimeEngine()

    suspend fun ensureInitialized(context: Context, initialSchema: String): Boolean {
        if (engine.isReady) {
            engine.selectSchema(initialSchema)
            return true
        }
        val appContext = context.applicationContext
        val rimeDir = File(appContext.filesDir, ASSET_ROOT)
        return engine.initialize(
            assetCopier = { targetDir ->
                copyAssetDir(appContext.assets, ASSET_ROOT, targetDir)
            },
            rimeDir = rimeDir,
            assetVersion = ASSET_VERSION,
            initialSchema = initialSchema
        )
    }

    suspend fun deploy(context: Context, currentSchema: String): Boolean {
        if (!engine.isReady) {
            return ensureInitialized(context, currentSchema)
        }
        return engine.deploy()
    }

    suspend fun selectSchema(schemaId: String): Boolean {
        return engine.selectSchema(schemaId)
    }

    private fun copyAssetDir(assets: AssetManager, assetPath: String, targetDir: File) {
        if (!targetDir.exists()) {
            targetDir.mkdirs()
        }
        val entries = assets.list(assetPath) ?: return
        for (entry in entries) {
            val childAssetPath = "$assetPath/$entry"
            val childTarget = File(targetDir, entry)
            val subEntries = assets.list(childAssetPath)
            if (subEntries != null && subEntries.isNotEmpty()) {
                copyAssetDir(assets, childAssetPath, childTarget)
            } else {
                assets.open(childAssetPath).use { input ->
                    childTarget.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
            }
        }
    }
}
