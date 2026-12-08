package com.nlsound.app.core.engine

import com.nlsound.app.core.hardware.DeviceHardwareProfile
import com.nlsound.app.core.hardware.DeviceProfilesCatalog
import com.nlsound.app.core.patcher.UnifiedDiffGenerator
import com.nlsound.app.core.patcher.sha256Hex
import com.nlsound.app.core.rollback.AlsaChangeRecord
import com.nlsound.app.core.rollback.BaselineSnapshotMeta
import com.nlsound.app.core.rollback.BaselineStore
import com.nlsound.app.core.rollback.FileChangeRecord
import com.nlsound.app.core.rollback.PackageChangeRecord
import com.nlsound.app.core.rollback.PropChangeRecord
import com.nlsound.app.core.rollback.SysfsChangeRecord
import com.nlsound.app.core.root.RootShell

data class PatchPlan(
    val previousConfig: TweakConfig,
    val targetConfig: TweakConfig,
    val targetState: SynthesizedState,
    val fileChanges: List<FileChangeRecord>,
    val removedOverlayPaths: List<String>,
    val propChanges: List<PropChangeRecord>,
    val alsaChanges: List<AlsaChangeRecord>,
    val sysfsChanges: List<SysfsChangeRecord>,
    val packageChanges: List<PackageChangeRecord>,
    val requiresReboot: Boolean,
    val warnings: List<String>,
) {
    val totalChanges: Int
        get() = fileChanges.size + propChanges.size + alsaChanges.size + sysfsChanges.size + packageChanges.size

    val isEmpty: Boolean get() = totalChanges == 0 && previousConfig == targetConfig
}

class PatchPlanner(
    private val synthesizer: OverlaySynthesizer = OverlaySynthesizer(),
    private val baselineStore: BaselineStore = BaselineStore(),
) {

    suspend fun buildPlan(
        shell: RootShell,
        hw: DeviceHardwareProfile,
        catalog: DeviceProfilesCatalog,
        previousConfig: TweakConfig,
        targetConfig: TweakConfig,
        prePatchedAcdbFiles: Map<String, ByteArray> = emptyMap(),
        stockReader: (suspend (String) -> ByteArray?)? = null,
        cachedMeta: BaselineSnapshotMeta? = null,
    ): PatchPlan {
        val meta: BaselineSnapshotMeta = cachedMeta ?: baselineStore.loadMeta(shell)

        val readStock: suspend (String) -> ByteArray? = stockReader ?: { path ->
            baselineStore.readPristineOriginalBytes(
                shell = shell,
                systemPath = path,
                captureIfMissing = false,
                meta = meta,
            )
        }

        val prevState = synthesizer.synthesize(previousConfig, hw, catalog, readStock)
        val nextState = synthesizer.synthesize(targetConfig, hw, catalog, readStock, prePatchedAcdbFiles)

        val fileRecords = mutableListOf<FileChangeRecord>()
        val removedOverlays = mutableListOf<String>()

        // Added or changed files
        for ((origPath, nextFile) in nextState.files) {
            val prevFile = prevState.files[origPath]
            if (prevFile != null && prevFile.newSha256 == nextFile.newSha256) continue

            val diff = if (!nextFile.isBinary) {
                val baseText = (prevFile?.patchedBytes ?: nextFile.originalBytes).toString(Charsets.UTF_8)
                val newText = nextFile.patchedBytes.toString(Charsets.UTF_8)
                UnifiedDiffGenerator.generate(baseText, newText, origPath)
            } else {
                when (nextFile.action) {
                    "ZEROED_ACDB" -> "[Binary ACDB zeroed: ${nextFile.originalBytes.size} B -> 0 B]"
                    "PREPATCHED_ACDB" -> "[Pre-patched ACDB installed: ${nextFile.patchedBytes.size} B]"
                    "BINARY_TFA" -> "[TFA98xx PM3 container patched + CRC32 updated (${nextFile.patchedBytes.size} B)]"
                    else -> "[Binary file updated]"
                }
            }

            fileRecords += FileChangeRecord(
                originalPath = origPath,
                overlayPath = nextFile.overlayRelPath,
                isExtraPartition = nextFile.isExtraPartition,
                action = nextFile.action,
                stockSha256 = nextFile.stockSha256,
                newSha256 = nextFile.newSha256,
                unifiedDiff = diff,
                xmlValidated = nextFile.xmlValidated,
                warning = nextFile.warning,
            )
        }

        // Overlays removed when reverting tweaks
        for ((origPath, prevFile) in prevState.files) {
            if (!nextState.files.containsKey(origPath)) {
                removedOverlays += origPath
                val diff = if (!prevFile.isBinary) {
                    UnifiedDiffGenerator.generate(
                        prevFile.patchedBytes.toString(Charsets.UTF_8),
                        prevFile.originalBytes.toString(Charsets.UTF_8),
                        origPath,
                    )
                } else {
                    "[Overlay removed — restored to stock]"
                }
                fileRecords += FileChangeRecord(
                    originalPath = origPath,
                    overlayPath = prevFile.overlayRelPath,
                    isExtraPartition = prevFile.isExtraPartition,
                    action = "REMOVED_OVERLAY",
                    stockSha256 = prevFile.stockSha256,
                    newSha256 = prevFile.originalBytes.sha256Hex(),
                    unifiedDiff = diff,
                    xmlValidated = true,
                )
            }
        }

        // Property changes
        val allPropKeys = (prevState.systemProps.keys + nextState.systemProps.keys).toCollection(LinkedHashSet())
        val propRecords = mutableListOf<PropChangeRecord>()
        for (key in allPropKeys) {
            val before = prevState.systemProps[key] ?: meta.originalProps[key]
            val after = nextState.systemProps[key]
            if (before == after) continue
            val isPersist = key.startsWith("persist.")
            val requiresReboot = key.startsWith("ro.") || key.startsWith("aaudio.") || key.startsWith("audio.")
            propRecords += PropChangeRecord(
                key = key,
                beforeValue = before,
                afterValue = after,
                isPersist = isPersist,
                requiresReboot = requiresReboot,
            )
        }

        // ALSA tinymix changes
        val prevAlsa = prevState.tinymixRules.associate { it.control to it.value }
        val nextAlsa = nextState.tinymixRules.associate { it.control to it.value }
        val allAlsaKeys = (prevAlsa.keys + nextAlsa.keys).toCollection(LinkedHashSet())
        val alsaRecords = mutableListOf<AlsaChangeRecord>()
        for (ctrl in allAlsaKeys) {
            val before = prevAlsa[ctrl] ?: meta.originalAlsa[ctrl]
            val after = nextAlsa[ctrl]
            if (before == after) continue
            alsaRecords += AlsaChangeRecord(
                control = ctrl,
                beforeValue = before,
                afterValue = after,
            )
        }

        // Sysfs changes
        val allSysfsKeys = (prevState.sysfsWrites.keys + nextState.sysfsWrites.keys).toCollection(LinkedHashSet())
        val sysfsRecords = mutableListOf<SysfsChangeRecord>()
        for (path in allSysfsKeys) {
            val before = prevState.sysfsWrites[path] ?: meta.originalSysfs[path]
            val after = nextState.sysfsWrites[path]
            if (before == after) continue
            sysfsRecords += SysfsChangeRecord(
                path = path,
                beforeValue = before,
                afterValue = after,
            )
        }

        // Package disable/enable changes
        val allPkgs = (prevState.packagesToDisable + nextState.packagesToDisable).toCollection(LinkedHashSet())
        val pkgRecords = mutableListOf<PackageChangeRecord>()
        for (pkg in allPkgs) {
            val wasDisabled = pkg in prevState.packagesToDisable
            val willDisable = pkg in nextState.packagesToDisable
            if (wasDisabled == willDisable) continue
            pkgRecords += PackageChangeRecord(
                packageName = pkg,
                wasEnabledBefore = !wasDisabled,
                disabledAfter = willDisable,
            )
        }

        val requiresReboot = propRecords.any { it.requiresReboot } ||
            fileRecords.any {
                it.originalPath.contains("permissions/") ||
                    it.originalPath.contains("DeviceFeatures") ||
                    it.originalPath.endsWith(".acdb") ||
                    it.originalPath.endsWith(".cnt") ||
                    it.originalPath.contains("volume_tables") ||
                    it.originalPath.contains("audio_policy_volumes") ||
                    it.isExtraPartition
            }

        return PatchPlan(
            previousConfig = previousConfig,
            targetConfig = nextState.config,
            targetState = nextState,
            fileChanges = fileRecords,
            removedOverlayPaths = removedOverlays,
            propChanges = propRecords,
            alsaChanges = alsaRecords,
            sysfsChanges = sysfsRecords,
            packageChanges = pkgRecords,
            requiresReboot = requiresReboot,
            warnings = nextState.warnings,
        )
    }
}
