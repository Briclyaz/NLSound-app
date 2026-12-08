package com.nlsound.app.core.rollback

import com.nlsound.app.core.patcher.sha256Hex
import com.nlsound.app.core.root.RootShell
import com.nlsound.app.core.root.shellQuote
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Serializable
data class PublicBackupFileEntry(
    val systemPath: String,
    val relativePath: String,
    val sha256: String,
    val sizeBytes: Long,
    val capturedAtMillis: Long,
)

@Serializable
data class PublicBackupManifest(
    val formatVersion: Int = 1,
    val deviceCodename: String = "",
    val createdAtIso: String = "",
    val reason: String = "",
    val files: List<PublicBackupFileEntry> = emptyList(),
)

data class PublicBackupStatus(
    val displayRootPath: String = PublicBackupManager.DISPLAY_ROOT_PATH,
    val stockFileCount: Int = 0,
    val snapshotCount: Int = 0,
    val backedUpStockPaths: Set<String> = emptySet(),
)

data class PublicBackupResult(
    val success: Boolean,
    val resolvedRootPath: String = PublicBackupManager.DISPLAY_ROOT_PATH,
    val snapshotDirPath: String? = null,
    val copiedStockCount: Int = 0,
    val copiedSnapshotCount: Int = 0,
    val failedPath: String? = null,
    val errorMessage: String? = null,
)

/**
 * Fault-tolerant, SHA-256 verified backup manager writing pristine system audio originals
 * and pre-change snapshots to `internal storage/NLSound/backups/`:
 * - `<root>/stock/<system_rel_path>` — immutable pristine stock originals (never overwritten by patched files)
 * - `<root>/snapshots/<yyyy-MM-dd_HH-mm-ss>/<system_rel_path>` — pre-apply snapshot for each transaction
 */
class PublicBackupManager(
    private val baselineStore: BaselineStore = BaselineStore(),
    private val json: Json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true },
) {
    companion object {
        const val DISPLAY_ROOT_PATH = "/storage/emulated/0/NLSound/backups"
        private const val PRIMARY_ROOT = "/storage/emulated/0/NLSound/backups"
        private const val FALLBACK_ROOT = "/data/media/0/NLSound/backups"
    }

    suspend fun inspectStatus(shell: RootShell): PublicBackupStatus {
        if (shell.isReadOnlyDemo) {
            return PublicBackupStatus(
                displayRootPath = DISPLAY_ROOT_PATH,
                stockFileCount = 0,
                snapshotCount = 0,
                backedUpStockPaths = emptySet(),
            )
        }
        val root = resolveExistingRoot(shell) ?: return PublicBackupStatus()
        val stockManifest = readManifest(shell, "$root/stock/manifest.json")
        val stockPaths = stockManifest?.files?.map { it.systemPath }?.toSet().orEmpty()
        val snapRes = shell.exec(
            "[ -d ${shellQuote("$root/snapshots")} ] && ls -1 ${shellQuote("$root/snapshots")} 2>/dev/null | wc -l || echo 0"
        )
        val snapCount = snapRes.stdout.firstOrNull()?.trim()?.toIntOrNull() ?: 0
        return PublicBackupStatus(
            displayRootPath = DISPLAY_ROOT_PATH,
            stockFileCount = stockPaths.size,
            snapshotCount = snapCount,
            backedUpStockPaths = stockPaths,
        )
    }

    suspend fun backupFilesBeforeApply(
        shell: RootShell,
        filePaths: List<String>,
        deviceCodename: String,
        reason: String,
        nowMillis: Long = System.currentTimeMillis(),
        onProgress: (completed: Int, total: Int, currentPath: String) -> Unit = { _, _, _ -> },
    ): PublicBackupResult {
        val uniquePaths = filePaths.map { it.trim() }.filter { it.startsWith("/") }.distinct()
        if (uniquePaths.isEmpty()) {
            return PublicBackupResult(success = true)
        }
        if (shell.isReadOnlyDemo) {
            return PublicBackupResult(
                success = false,
                errorMessage = "Preview mode: root access required to back up files.",
            )
        }

        val root = resolveWritableRoot(shell)
            ?: return PublicBackupResult(
                success = false,
                errorMessage = "Cannot create backup directory at $DISPLAY_ROOT_PATH (storage unavailable or read-only).",
            )

        val stockRoot = "$root/stock"
        val tsFolder = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date(nowMillis))
        val isoTime = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).format(Date(nowMillis))
        val snapshotRoot = "$root/snapshots/$tsFolder"

        if (!shell.mkdirs(stockRoot) || !shell.mkdirs(snapshotRoot)) {
            return PublicBackupResult(
                success = false,
                resolvedRootPath = root,
                errorMessage = "Failed to initialize backup folders in $DISPLAY_ROOT_PATH.",
            )
        }

        val meta = baselineStore.loadMeta(shell)
        val existingStockManifest = readManifest(shell, "$stockRoot/manifest.json")
        val stockEntriesByPath = LinkedHashMap<String, PublicBackupFileEntry>().apply {
            existingStockManifest?.files?.forEach { put(it.systemPath, it) }
        }
        val snapshotEntries = mutableListOf<PublicBackupFileEntry>()

        var newStockCopied = 0
        var snapshotCopied = 0
        val total = uniquePaths.size

        for ((index, sysPath) in uniquePaths.withIndex()) {
            onProgress(index, total, sysPath)
            val relPath = sysPath.trimStart('/')

            // Always read the true untouched stock bytes (captured in BaselineStore if missing)
            val pristineBytes = baselineStore.readPristineOriginalBytes(
                shell = shell,
                systemPath = sysPath,
                captureIfMissing = true,
                meta = meta,
            ) ?: return PublicBackupResult(
                success = false,
                resolvedRootPath = root,
                failedPath = sysPath,
                errorMessage = "Cannot read original file: $sysPath",
            )

            val pristineSha = pristineBytes.sha256Hex()
            val stockTarget = "$stockRoot/$relPath"

            // 1. Immutable stock copy (written only if absent or previously incomplete)
            val stockAlreadyValid = shell.exists(stockTarget) &&
                verifyWrittenFile(shell, stockTarget, pristineSha, pristineBytes.size)

            if (!stockAlreadyValid) {
                val ok = writeAndVerify(shell, stockTarget, pristineBytes, pristineSha)
                if (!ok) {
                    return PublicBackupResult(
                        success = false,
                        resolvedRootPath = root,
                        failedPath = sysPath,
                        errorMessage = "Backup verification (SHA-256) failed for $sysPath",
                    )
                }
                newStockCopied++
            }
            stockEntriesByPath[sysPath] = PublicBackupFileEntry(
                systemPath = sysPath,
                relativePath = relPath,
                sha256 = pristineSha,
                sizeBytes = pristineBytes.size.toLong(),
                capturedAtMillis = stockEntriesByPath[sysPath]?.capturedAtMillis ?: nowMillis,
            )

            // 2. Per-transaction timestamped snapshot (current pre-apply file bytes)
            val currentLiveBytes = shell.readBytes(sysPath) ?: pristineBytes
            val liveSha = currentLiveBytes.sha256Hex()
            val snapshotTarget = "$snapshotRoot/$relPath"
            val snapOk = writeAndVerify(shell, snapshotTarget, currentLiveBytes, liveSha)
            if (!snapOk) {
                return PublicBackupResult(
                    success = false,
                    resolvedRootPath = root,
                    failedPath = sysPath,
                    errorMessage = "Snapshot verification (SHA-256) failed for $sysPath",
                )
            }
            snapshotCopied++
            snapshotEntries += PublicBackupFileEntry(
                systemPath = sysPath,
                relativePath = relPath,
                sha256 = liveSha,
                sizeBytes = currentLiveBytes.size.toLong(),
                capturedAtMillis = nowMillis,
            )

            onProgress(index + 1, total, sysPath)
        }

        // Persist baseline meta & both manifests
        baselineStore.saveMeta(shell, meta)

        val updatedStockManifest = PublicBackupManifest(
            deviceCodename = deviceCodename,
            createdAtIso = existingStockManifest?.createdAtIso?.ifBlank { isoTime } ?: isoTime,
            reason = "Pristine stock originals",
            files = stockEntriesByPath.values.toList(),
        )
        val snapshotManifest = PublicBackupManifest(
            deviceCodename = deviceCodename,
            createdAtIso = isoTime,
            reason = reason.ifBlank { "Pre-apply backup" },
            files = snapshotEntries,
        )

        shell.writeText(
            "$stockRoot/manifest.json",
            json.encodeToString(PublicBackupManifest.serializer(), updatedStockManifest),
            "0664",
        )
        shell.writeText(
            "$snapshotRoot/manifest.json",
            json.encodeToString(PublicBackupManifest.serializer(), snapshotManifest),
            "0664",
        )

        // Normalize ownership for Android shared storage so user file managers can browse freely
        shell.exec("chmod -R a+rX ${shellQuote(root)} 2>/dev/null || true")

        return PublicBackupResult(
            success = true,
            resolvedRootPath = DISPLAY_ROOT_PATH,
            snapshotDirPath = "$DISPLAY_ROOT_PATH/snapshots/$tsFolder",
            copiedStockCount = newStockCopied,
            copiedSnapshotCount = snapshotCopied,
        )
    }

    private suspend fun writeAndVerify(
        shell: RootShell,
        targetPath: String,
        bytes: ByteArray,
        expectedSha256: String,
    ): Boolean {
        val parent = targetPath.substringBeforeLast('/', "")
        if (parent.isNotEmpty()) {
            shell.mkdirs(parent)
        }
        if (!shell.writeBytes(targetPath, bytes, "0664")) {
            return false
        }
        return verifyWrittenFile(shell, targetPath, expectedSha256, bytes.size)
    }

    private suspend fun verifyWrittenFile(
        shell: RootShell,
        targetPath: String,
        expectedSha256: String,
        expectedSize: Int,
    ): Boolean {
        val readBack = shell.readBytes(targetPath) ?: return false
        return readBack.size == expectedSize && readBack.sha256Hex() == expectedSha256
    }

    private suspend fun resolveExistingRoot(shell: RootShell): String? {
        return when {
            shell.isDirectory(PRIMARY_ROOT) -> PRIMARY_ROOT
            shell.isDirectory(FALLBACK_ROOT) -> FALLBACK_ROOT
            else -> null
        }
    }

    private suspend fun resolveWritableRoot(shell: RootShell): String? {
        for (candidate in listOf(PRIMARY_ROOT, FALLBACK_ROOT)) {
            if (!shell.mkdirs(candidate)) continue
            val probePath = "$candidate/.nlsound_probe"
            val probeBytes = "ok".toByteArray(Charsets.UTF_8)
            val ok = shell.writeBytes(probePath, probeBytes, "0664") &&
                shell.readBytes(probePath)?.contentEquals(probeBytes) == true
            shell.deleteRecursive(probePath)
            if (ok) return candidate
        }
        return null
    }

    private suspend fun readManifest(shell: RootShell, path: String): PublicBackupManifest? {
        val text = shell.readText(path) ?: return null
        return runCatching {
            json.decodeFromString(PublicBackupManifest.serializer(), text)
        }.getOrNull()
    }
}
