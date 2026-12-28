package com.nlsound.core.root

import com.nlsound.core.audio.AuditTransactionDetail
import com.nlsound.core.audio.BaselineSnapshotMeta
import com.nlsound.core.audio.sha256Hex
import kotlinx.serialization.json.Json

/**
 * Manages immutable stock originals and baseline snapshots in `/data/adb/nlsound_state/`
 * using direct UID-0 file I/O through [RootBackend].
 */
class BaselineStore(
    private val json: Json = Json { ignoreUnknownKeys = true; encodeDefaults = true },
) {
    private fun encodedBackupPath(systemPath: String): String {
        val safe = systemPath.trimStart('/').replace('/', '_')
        return "${RootPaths.ORIGINALS_DIR}/$safe"
    }

    suspend fun loadMeta(backend: RootBackend): BaselineSnapshotMeta {
        val raw = backend.readText(RootPaths.BASELINE_META_FILE) ?: return BaselineSnapshotMeta()
        return runCatching {
            json.decodeFromString(BaselineSnapshotMeta.serializer(), raw)
        }.getOrDefault(BaselineSnapshotMeta())
    }

    suspend fun saveMeta(backend: RootBackend, meta: BaselineSnapshotMeta) {
        backend.mkdirs(RootPaths.STATE_DIR)
        backend.writeText(
            RootPaths.BASELINE_META_FILE,
            json.encodeToString(BaselineSnapshotMeta.serializer(), meta),
            "0600",
        )
    }

    suspend fun readPristineOriginalBytes(
        backend: RootBackend,
        systemPath: String,
        captureIfMissing: Boolean,
        meta: BaselineSnapshotMeta? = null,
    ): ByteArray? {
        val isAcdb = systemPath.endsWith(".acdb", ignoreCase = true)
        val backupPath = encodedBackupPath(systemPath)
        if (backend.exists(backupPath)) {
            val saved = backend.readBytes(backupPath)
            if (saved != null && (!isAcdb || saved.isNotEmpty())) {
                return saved
            }
            // Self-heal if a 0-byte placeholder was ever captured while an external zeroed-ACDB module was active
            if (isAcdb) {
                val trueOem = backend.readTrueOemStockBytes(systemPath)?.takeIf { it.isNotEmpty() }
                if (trueOem != null) {
                    if (captureIfMissing) {
                        backend.mkdirs(RootPaths.ORIGINALS_DIR)
                        backend.writeBytes(backupPath, trueOem, "0600")
                        meta?.fileSha256?.put(systemPath, trueOem.sha256Hex())
                    }
                    return trueOem
                }
                if (saved != null) return saved
            }
        }
        // Always prefer the pristine underlying block/ro-mirror stock bytes if the live path is
        // shadowed by an active overlay/bind/tmpfs mount (prevents capturing a polluted mod file).
        val currentBytes = backend.readTrueOemStockBytes(systemPath)?.takeIf { it.isNotEmpty() }
            ?: backend.readBytes(systemPath)
            ?: return null
        if (captureIfMissing) {
            backend.mkdirs(RootPaths.ORIGINALS_DIR)
            backend.writeBytes(backupPath, currentBytes, "0600")
            meta?.fileSha256?.putIfAbsent(systemPath, currentBytes.sha256Hex())
        }
        return currentBytes
    }

    /**
     * Overwrites the saved stock original for [systemPath] (used exclusively during OTA rebase
     * when the underlying ROM partition changed).
     */
    suspend fun overwriteOriginalBytes(
        backend: RootBackend,
        systemPath: String,
        freshStockBytes: ByteArray,
        meta: BaselineSnapshotMeta? = null,
    ) {
        val backupPath = encodedBackupPath(systemPath)
        backend.mkdirs(RootPaths.ORIGINALS_DIR)
        backend.writeBytes(backupPath, freshStockBytes, "0600")
        meta?.fileSha256?.put(systemPath, freshStockBytes.sha256Hex())
    }

    suspend fun ensurePropBaseline(
        backend: RootBackend,
        key: String,
        meta: BaselineSnapshotMeta,
    ): String? {
        if (meta.originalProps.containsKey(key)) return meta.originalProps[key]
        val current = backend.getProp(key).takeIf { it.isNotEmpty() }
        meta.originalProps[key] = current
        return current
    }

    suspend fun ensureSysfsBaseline(
        backend: RootBackend,
        path: String,
        meta: BaselineSnapshotMeta,
    ): String? {
        if (meta.originalSysfs.containsKey(path)) return meta.originalSysfs[path]
        val current = backend.readText(path)?.trim()?.takeIf { it.isNotEmpty() }
        meta.originalSysfs[path] = current
        return current
    }

    /**
     * Persists the pristine stock ALSA value before the very first live or module edit
     * (strictly write-once per control name) so reboots never overwrite stock with a user tweak.
     */
    suspend fun ensureAlsaBaseline(
        backend: RootBackend,
        controlName: String,
        stockValue: String,
    ): String {
        val cleanName = controlName.trim()
        val cleanVal = stockValue.trim()
        if (cleanName.isEmpty() || cleanVal.isEmpty()) return cleanVal
        val meta = loadMeta(backend)
        val existing = meta.originalAlsa[cleanName]?.takeIf { it.isNotBlank() }
        if (existing != null) return existing
        meta.originalAlsa[cleanName] = cleanVal
        saveMeta(backend, meta)
        return cleanVal
    }

    suspend fun isPackageCurrentlyEnabled(backend: RootBackend, pkg: String): Boolean {
        val res = backend.exec("pm list packages -e ${shellQuote(pkg)} 2>/dev/null")
        return res.stdout.any { it.trim() == "package:$pkg" }
    }

    suspend fun appendJournalMirror(backend: RootBackend, detail: AuditTransactionDetail) {
        backend.mkdirs(RootPaths.STATE_DIR)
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
        val existing = backend.readText(RootPaths.JOURNAL_FILE).orEmpty()
        val updated = if (existing.isEmpty()) "$line\n" else "$existing$line\n"
        backend.writeText(RootPaths.JOURNAL_FILE, updated, "0600")
    }
}
