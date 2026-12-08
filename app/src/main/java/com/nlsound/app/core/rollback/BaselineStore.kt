package com.nlsound.app.core.rollback

import com.nlsound.app.core.patcher.sha256Hex
import com.nlsound.app.core.root.RootPaths
import com.nlsound.app.core.root.RootShell
import com.nlsound.app.core.root.shellQuote
import kotlinx.serialization.json.Json

/**
 * Manages immutable stock originals and baseline snapshots in /data/adb/nlsound_state/
 * so rollback and declarative re-synthesis always start from pristine unmodified system data.
 */
class BaselineStore(
    private val json: Json = Json { ignoreUnknownKeys = true; encodeDefaults = true },
) {
    private fun encodedBackupPath(systemPath: String): String {
        val safe = systemPath.trimStart('/').replace('/', '_')
        return "${RootPaths.ORIGINALS_DIR}/$safe"
    }

    suspend fun loadMeta(shell: RootShell): BaselineSnapshotMeta {
        if (shell.isReadOnlyDemo) return BaselineSnapshotMeta()
        val raw = shell.readText(RootPaths.BASELINE_META_FILE) ?: return BaselineSnapshotMeta()
        return runCatching {
            json.decodeFromString(BaselineSnapshotMeta.serializer(), raw)
        }.getOrDefault(BaselineSnapshotMeta())
    }

    suspend fun saveMeta(shell: RootShell, meta: BaselineSnapshotMeta) {
        if (shell.isReadOnlyDemo) return
        shell.mkdirs(RootPaths.STATE_DIR)
        val raw = json.encodeToString(BaselineSnapshotMeta.serializer(), meta)
        shell.writeText(RootPaths.BASELINE_META_FILE, raw, "0600")
    }

    /**
     * Reads untouched stock bytes for [systemPath].
     * If a backup already exists in ORIGINALS_DIR, always returns the backup (even if
     * the live system path currently has a companion overlay mounted on top of it).
     */
    suspend fun readPristineOriginalBytes(
        shell: RootShell,
        systemPath: String,
        captureIfMissing: Boolean,
        meta: BaselineSnapshotMeta? = null,
    ): ByteArray? {
        val backupPath = encodedBackupPath(systemPath)
        if (!shell.isReadOnlyDemo && shell.exists(backupPath)) {
            return shell.readBytes(backupPath)
        }

        val currentBytes = shell.readBytes(systemPath) ?: return null
        if (captureIfMissing && !shell.isReadOnlyDemo) {
            shell.mkdirs(RootPaths.ORIGINALS_DIR)
            shell.writeBytes(backupPath, currentBytes, "0600")
            meta?.fileSha256?.putIfAbsent(systemPath, currentBytes.sha256Hex())
        }
        return currentBytes
    }

    suspend fun ensurePropBaseline(
        shell: RootShell,
        key: String,
        meta: BaselineSnapshotMeta,
    ): String? {
        if (meta.originalProps.containsKey(key)) {
            return meta.originalProps[key]
        }
        val current = shell.getProp(key).takeIf { it.isNotEmpty() }
        meta.originalProps[key] = current
        return current
    }

    suspend fun ensureSysfsBaseline(
        shell: RootShell,
        path: String,
        meta: BaselineSnapshotMeta,
    ): String? {
        if (meta.originalSysfs.containsKey(path)) {
            return meta.originalSysfs[path]
        }
        val current = shell.readText(path)?.trim()?.takeIf { it.isNotEmpty() }
        meta.originalSysfs[path] = current
        return current
    }

    suspend fun isPackageCurrentlyEnabled(shell: RootShell, pkg: String): Boolean {
        val res = shell.exec("pm list packages -e ${shellQuote(pkg)} 2>/dev/null")
        return res.stdout.any { it.trim() == "package:$pkg" }
    }

    suspend fun appendJournalMirror(shell: RootShell, detail: AuditTransactionDetail) {
        if (shell.isReadOnlyDemo) return
        shell.mkdirs(RootPaths.STATE_DIR)
        // Compact JSONL entry (omit bulky full diff bodies from journal line if > 8KB to keep file fast)
        val compact = detail.copy(
            fileChanges = detail.fileChanges.map { fc ->
                if (fc.unifiedDiff.length > 8192) {
                    fc.copy(unifiedDiff = fc.unifiedDiff.take(8192) + "\n... (truncated in mirror)")
                } else {
                    fc
                }
            },
        )
        val line = json.encodeToString(AuditTransactionDetail.serializer(), compact)
        val existing = shell.readText(RootPaths.JOURNAL_FILE).orEmpty()
        val updated = if (existing.isEmpty()) "$line\n" else "$existing$line\n"
        shell.writeText(RootPaths.JOURNAL_FILE, updated, "0600")
    }
}
