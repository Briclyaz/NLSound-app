package com.nlsound.core.root

import com.nlsound.core.audio.sha256Hex
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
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
    val dolbyGoldenExists: Boolean = false,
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
 * SHA-256 verified backup manager for both System Audio stock originals/snapshots
 * (`/storage/emulated/0/NLSound/backups`) and Dolby Atmos Golden Stock inspection.
 */
class PublicBackupManager(
    private val baselineStore: BaselineStore = BaselineStore(),
    private val json: Json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true },
) {
    companion object {
        const val DISPLAY_ROOT_PATH = RootPaths.PUBLIC_BACKUP_PRIMARY_ROOT
        private const val PRIMARY_ROOT = RootPaths.PUBLIC_BACKUP_PRIMARY_ROOT
        private const val FALLBACK_ROOT = RootPaths.PUBLIC_BACKUP_FALLBACK_ROOT
        private val FOLDER_TS_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss", Locale.US)
        private val ISO_TS_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
    }

    /**
     * Product-relative backup layout under the public root. The concrete root (including the
     * device's real emulated-storage user path) is resolved per device by [resolveRoot]; no user
     * id is hardcoded anywhere in this class.
     */
    private val backupRelativePath = "NLSound/backups"

    /**
     * Resolves the concrete public backup root once per device: discovered from `/proc/mounts`
     * when emulated storage is mounted, otherwise the private fallback root.
     */
    private suspend fun resolveRoot(backend: RootBackend): String {
        val discovered = PublicStoragePaths.discoverEmulatedStorageRoot(backend)
        if (discovered != null) return PublicStoragePaths.underRoot(discovered, backupRelativePath)
        return if (PublicStoragePaths.isEmulatedStorageMounted(backend)) PRIMARY_ROOT else FALLBACK_ROOT
    }

    suspend fun inspectStatus(backend: RootBackend): PublicBackupStatus {
        val dolbyGolden = backend.exists(RootPaths.DOLBY_GOLDEN_META_FILE)
        val root = resolveExistingRoot(backend) ?: resolveRoot(backend)
        return PublicBackupStatus(displayRootPath = root).let { status ->
            val stockManifest = readManifest(backend, "$root/stock/manifest.json")
            val stockPaths = stockManifest?.files?.map { it.systemPath }?.toSet().orEmpty()
            val snapCount = if (backend.isDirectory("$root/snapshots")) backend.listDir("$root/snapshots").size else 0
            status.copy(
                stockFileCount = stockPaths.size,
                snapshotCount = snapCount,
                backedUpStockPaths = stockPaths,
                dolbyGoldenExists = dolbyGolden,
            )
        }
    }

    /**
     * Returns the subset of [filePaths] that do NOT yet have a valid, SHA-256-verified stock
     * original stored under `<backupRoot>/stock` and recorded in `stock/manifest.json`.
     */
    suspend fun findUnbackedStockFiles(
        backend: RootBackend,
        filePaths: List<String>,
    ): List<String> {
        val uniquePaths = filePaths.map { it.trim() }.filter { it.startsWith("/") }.distinct()
        if (uniquePaths.isEmpty()) return emptyList()

        val root = resolveExistingRoot(backend) ?: return uniquePaths
        val stockRoot = "$root/stock"
        val stockManifest = readManifest(backend, "$stockRoot/manifest.json") ?: return uniquePaths
        val entriesByPath = stockManifest.files.associateBy { it.systemPath }

        return uniquePaths.filter { sysPath ->
            val entry = entriesByPath[sysPath] ?: return@filter true
            if (entry.sha256.isBlank() || entry.sizeBytes < 0L) return@filter true
            val relPath = entry.relativePath.ifBlank { sysPath.trimStart('/') }
            val stockTarget = "$stockRoot/$relPath"
            !backend.exists(stockTarget) || !verifyWrittenFile(backend, stockTarget, entry.sha256, entry.sizeBytes.toInt())
        }
    }

    suspend fun areStockFilesBackedUp(
        backend: RootBackend,
        filePaths: List<String>,
    ): Boolean = findUnbackedStockFiles(backend, filePaths).isEmpty()

    suspend fun backupFilesBeforeApply(
        backend: RootBackend,
        filePaths: List<String>,
        deviceCodename: String,
        reason: String,
        nowMillis: Long = System.currentTimeMillis(),
        onProgress: (completed: Int, total: Int, currentPath: String) -> Unit = { _, _, _ -> },
    ): PublicBackupResult {
        val uniquePaths = filePaths.map { it.trim() }.filter { it.startsWith("/") }.distinct()
        if (uniquePaths.isEmpty()) return PublicBackupResult(success = true)

        val root = resolveWritableRoot(backend)
            ?: return PublicBackupResult(
                success = false,
                errorMessage = "STORAGE_UNAVAILABLE",
            )

        val stockRoot = "$root/stock"
        val zonedNow = Instant.ofEpochMilli(nowMillis).atZone(ZoneId.systemDefault())
        val tsFolder = FOLDER_TS_FORMATTER.format(zonedNow)
        val isoTime = ISO_TS_FORMATTER.format(zonedNow)
        val snapshotRoot = "$root/snapshots/$tsFolder"

        if (!backend.mkdirs(stockRoot) || !backend.mkdirs(snapshotRoot)) {
            return PublicBackupResult(success = false, resolvedRootPath = root, errorMessage = "MKDIR_FAILED")
        }

        val meta = baselineStore.loadMeta(backend)
        val existingStockManifest = readManifest(backend, "$stockRoot/manifest.json")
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

            val pristineBytes = baselineStore.readPristineOriginalBytes(
                backend = backend,
                systemPath = sysPath,
                captureIfMissing = true,
                meta = meta,
            ) ?: return PublicBackupResult(
                success = false,
                resolvedRootPath = root,
                failedPath = sysPath,
                errorMessage = "READ_FAILED:$sysPath",
            )

            val pristineSha = pristineBytes.sha256Hex()
            val stockTarget = "$stockRoot/$relPath"

            val stockAlreadyValid = backend.exists(stockTarget) &&
                verifyWrittenFile(backend, stockTarget, pristineSha, pristineBytes.size)

            if (!stockAlreadyValid) {
                val ok = writeAndVerify(backend, stockTarget, pristineBytes, pristineSha)
                if (!ok) {
                    return PublicBackupResult(
                        success = false,
                        resolvedRootPath = root,
                        failedPath = sysPath,
                        errorMessage = "SHA256_MISMATCH:$sysPath",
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

            val currentLiveBytes = backend.readBytes(sysPath) ?: pristineBytes
            val liveSha = currentLiveBytes.sha256Hex()
            val snapshotTarget = "$snapshotRoot/$relPath"
            if (!writeAndVerify(backend, snapshotTarget, currentLiveBytes, liveSha)) {
                return PublicBackupResult(
                    success = false,
                    resolvedRootPath = root,
                    failedPath = sysPath,
                    errorMessage = "SNAPSHOT_SHA256_MISMATCH:$sysPath",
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

        baselineStore.saveMeta(backend, meta)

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

        backend.writeText("$stockRoot/manifest.json", json.encodeToString(PublicBackupManifest.serializer(), updatedStockManifest), "0664")
        backend.writeText("$snapshotRoot/manifest.json", json.encodeToString(PublicBackupManifest.serializer(), snapshotManifest), "0664")
        backend.exec("chmod -R a+rX ${shellQuote(root)} 2>/dev/null || true")

        return PublicBackupResult(
            success = true,
            resolvedRootPath = root,
            snapshotDirPath = "$root/snapshots/$tsFolder",
            copiedStockCount = newStockCopied,
            copiedSnapshotCount = snapshotCopied,
        )
    }

    private suspend fun writeAndVerify(
        backend: RootBackend,
        targetPath: String,
        bytes: ByteArray,
        expectedSha256: String,
    ): Boolean {
        val parent = targetPath.substringBeforeLast('/', "")
        if (parent.isNotEmpty()) backend.mkdirs(parent)
        if (!backend.writeBytes(targetPath, bytes, "0664")) return false
        return verifyWrittenFile(backend, targetPath, expectedSha256, bytes.size)
    }

    private suspend fun verifyWrittenFile(
        backend: RootBackend,
        targetPath: String,
        expectedSha256: String,
        expectedSize: Int,
    ): Boolean {
        val readBack = backend.readBytes(targetPath) ?: return false
        return readBack.size == expectedSize && readBack.sha256Hex() == expectedSha256
    }

    private suspend fun resolveExistingRoot(backend: RootBackend): String? = when {
        backend.isDirectory(PRIMARY_ROOT) -> PRIMARY_ROOT
        backend.isDirectory(FALLBACK_ROOT) -> FALLBACK_ROOT
        else -> null
    }

    /**
     * Probes candidate roots with a write/read round-trip; the first writable candidate wins.
     * Candidates are derived from the live emulated-storage mount (never a hardcoded user id);
     * the private fallback is used only when emulated storage cannot be proven on this device.
     */
    private suspend fun resolveWritableRoot(backend: RootBackend): String? {
        val discoveredRoot = PublicStoragePaths.discoverEmulatedStorageRoot(backend)
        val candidates = buildList {
            if (discoveredRoot != null) add(PublicStoragePaths.underRoot(discoveredRoot, backupRelativePath))
            if (PublicStoragePaths.isEmulatedStorageMounted(backend)) add(PRIMARY_ROOT)
            add(FALLBACK_ROOT)
        }
        for (candidate in candidates.distinct()) {
            if (!backend.mkdirs(candidate)) continue
            val probePath = "$candidate/.nlsound_probe"
            val probeBytes = "ok".toByteArray(Charsets.UTF_8)
            val ok = backend.writeBytes(probePath, probeBytes, "0664") &&
                backend.readBytes(probePath)?.contentEquals(probeBytes) == true
            backend.deleteRecursive(probePath)
            if (ok) return candidate
        }
        return null
    }

    private suspend fun readManifest(backend: RootBackend, path: String): PublicBackupManifest? {
        val text = backend.readText(path) ?: return null
        return runCatching { json.decodeFromString(PublicBackupManifest.serializer(), text) }.getOrNull()
    }
}
