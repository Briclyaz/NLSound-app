package com.nlsound.core.audio

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class PatchPlan(
    val previousConfig: TweakConfig,
    val targetConfig: TweakConfig,
    val targetState: SynthesizedState,
    val fileChanges: List<FileChangeRecord>,
    val removedOverlayPaths: List<String>,
    val obsoleteOverlayPaths: List<String> = emptyList(),
    val propChanges: List<PropChangeRecord>,
    val alsaChanges: List<AlsaChangeRecord>,
    val sysfsChanges: List<SysfsChangeRecord>,
    val packageChanges: List<PackageChangeRecord>,
    val requiresReboot: Boolean,
    val warnings: List<String>,
    val mountEnv: MountEnvironment = MountEnvironment(),
) {
    val totalChanges: Int
        get() = fileChanges.size + propChanges.size + alsaChanges.size + sysfsChanges.size + packageChanges.size

    val isEmpty: Boolean get() = totalChanges == 0 && previousConfig == targetConfig

    val hasExtraPartitionBindMounts: Boolean
        get() = fileChanges.any { it.isExtraPartition && it.action != FilePatchAction.REMOVED_OVERLAY } ||
            targetState.files.values.any { it.isExtraPartition }
}

class PatchPlanner(
    private val synthesizer: OverlaySynthesizer = OverlaySynthesizer(),
) {

    suspend fun buildPlan(
        hw: DeviceHardwareProfile,
        previousConfig: TweakConfig,
        targetConfig: TweakConfig,
        baselineMeta: BaselineSnapshotMeta,
        expertMode: Boolean = true,
        prePatchedAcdbFiles: Map<String, ByteArray> = emptyMap(),
        stockReader: suspend (String) -> ByteArray?,
        sysfsReader: suspend (String) -> String? = { null },
        mountEnv: MountEnvironment = MountEnvironment(),
    ): PatchPlan = withContext(Dispatchers.Default) {
        val prevState = synthesizer.synthesize(
            rawConfig = previousConfig,
            hw = hw,
            expertMode = expertMode,
            readStockBytes = stockReader,
            mountEnv = mountEnv,
        )
        val nextState = synthesizer.synthesize(
            rawConfig = targetConfig,
            hw = hw,
            expertMode = expertMode,
            readStockBytes = stockReader,
            prePatchedAcdbFiles = prePatchedAcdbFiles,
            readSysfsValue = sysfsReader,
            mountEnv = mountEnv,
        )

        val fileRecords = mutableListOf<FileChangeRecord>()
        val removedOverlays = mutableListOf<String>()

        for ((origPath, nextFile) in nextState.files) {
            val prevFile = prevState.files[origPath]
            if (prevFile != null && prevFile.newSha256 == nextFile.newSha256) continue

            val diff = if (!nextFile.isBinary) {
                val baseText = (prevFile?.patchedBytes ?: nextFile.originalBytes).toString(Charsets.UTF_8)
                val newText = nextFile.patchedBytes.toString(Charsets.UTF_8)
                UnifiedDiffGenerator.generate(baseText, newText, origPath)
            } else {
                nextFile.binarySummaryDiff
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
                    ""
                }
                fileRecords += FileChangeRecord(
                    originalPath = origPath,
                    overlayPath = prevFile.overlayRelPath,
                    isExtraPartition = prevFile.isExtraPartition,
                    action = FilePatchAction.REMOVED_OVERLAY,
                    stockSha256 = prevFile.stockSha256,
                    newSha256 = prevFile.originalBytes.sha256Hex(),
                    unifiedDiff = diff,
                    xmlValidated = true,
                )
            }
        }

        val allPropKeys = (prevState.systemProps.keys + nextState.systemProps.keys).toCollection(LinkedHashSet())
        val decisionsByKey = nextState.propDecisions.associateBy { it.key }
        val propRecords = mutableListOf<PropChangeRecord>()
        for (key in allPropKeys) {
            val dec = decisionsByKey[key]
            val truthEntry = hw.propTruth?.lookup(key)
            val explicitBefore = prevState.systemProps[key]
                ?: truthEntry?.liveValue?.takeIf { it.isNotBlank() }
                ?: baselineMeta.originalProps[key]?.takeIf { it.isNotBlank() }
            val after = nextState.systemProps[key]
            val inferredDefault = if (explicitBefore == null) {
                truthEntry?.effectiveCurrentValue()
            } else {
                null
            }
            val before = explicitBefore ?: inferredDefault
            val equivalentAlreadyInSystem = prevState.systemProps[key] == null &&
                explicitBefore != null && after != null &&
                SystemPropCatalog.isPropValueEquivalent(explicitBefore, after)
            if (prevState.systemProps[key] == after && explicitBefore == after) continue
            if (explicitBefore != null && explicitBefore == after) continue
            if (equivalentAlreadyInSystem) continue
            val isPersist = key.startsWith("persist.")
            val requiresReboot = key.startsWith("ro.") || key.startsWith("aaudio.") || key.startsWith("audio.") || key.startsWith("af.")
            propRecords += PropChangeRecord(
                key = key,
                beforeValue = before,
                afterValue = after,
                isPersist = isPersist,
                requiresReboot = requiresReboot,
                group = dec?.group ?: SystemPropCatalog.groupForKey(key),
                beforeIsDefault = explicitBefore == null && inferredDefault != null,
                verifiedBinaries = (dec?.hits ?: truthEntry?.hits.orEmpty()).map { it.binaryName }.distinct(),
                compiledDefault = dec?.compiledDefault ?: truthEntry?.compiledDefault,
                valueOrigin = dec?.valueOrigin ?: truthEntry?.valueOrigin ?: PropValueOrigin.UNKNOWN,
                originDetail = dec?.originDetail ?: truthEntry?.originDetail.orEmpty(),
            )
        }

        val prevAlsa = prevState.tinymixRules.associate { it.control to it.value }
        val nextAlsa = nextState.tinymixRules.associate { it.control to it.value }
        val liveAlsaByName = hw.alsaControls.associateBy { it.name }
        val allAlsaKeys = (prevAlsa.keys + nextAlsa.keys).toCollection(LinkedHashSet())
        val alsaRecords = mutableListOf<AlsaChangeRecord>()
        for (ctrl in allAlsaKeys) {
            val liveCtrl = liveAlsaByName[ctrl]
            val before = prevAlsa[ctrl]
                ?: liveCtrl?.currentValue?.takeIf { it.isNotBlank() }
                ?: baselineMeta.originalAlsa[ctrl]
            val after = nextAlsa[ctrl]
            if (before == after) continue
            if (before != null && after != null && liveCtrl?.type == AlsaControlType.BOOL) {
                val bBool = TinymixParser.parseBool(before)
                val aBool = TinymixParser.parseBool(after)
                if (bBool != -1 && bBool == aBool) continue
            }
            alsaRecords += AlsaChangeRecord(control = ctrl, beforeValue = before, afterValue = after)
        }

        val allSysfsKeys = (prevState.sysfsWrites.keys + nextState.sysfsWrites.keys).toCollection(LinkedHashSet())
        val sysfsRecords = mutableListOf<SysfsChangeRecord>()
        for (path in allSysfsKeys) {
            val before = prevState.sysfsWrites[path] ?: baselineMeta.originalSysfs[path]
            val after = nextState.sysfsWrites[path]
            if (before == after) continue
            sysfsRecords += SysfsChangeRecord(path = path, beforeValue = before, afterValue = after)
        }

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

        val hasBootOnlyFile = fileRecords.any {
            it.originalPath.contains("permissions/") ||
                it.originalPath.contains("DeviceFeatures") ||
                it.originalPath.endsWith(".acdb") ||
                it.originalPath.endsWith(".cnt") ||
                it.originalPath.endsWith(".wmfw") ||
                it.originalPath.endsWith(".bin") ||
                it.action == FilePatchAction.DECLARATIVE_SMARTPA ||
                it.originalPath.contains("volume_tables") ||
                it.originalPath.contains("audio_policy_volumes")
        }

        val fileRequiresReboot = when (mountEnv.strategy) {
            // NoMount VFS applies/unloads XML files hot without bind mounts or reboot;
            // only binary firmware/ACDB/boot-only files still require a reboot.
            MountStrategy.NOMOUNT_VFS -> hasBootOnlyFile
            // Metamodules & native Magisk mount file trees at boot (0% live bind mount).
            MountStrategy.METAMODULE, MountStrategy.MAGISK_NATIVE -> fileRecords.isNotEmpty()
            // Bind fallback keeps legacy behavior (extra_partitions / boot-only files recommend reboot).
            MountStrategy.BIND_FALLBACK -> hasBootOnlyFile || fileRecords.any { it.isExtraPartition }
        }

        val requiresReboot = propRecords.any { it.requiresReboot } || fileRequiresReboot

        val obsoleteOverlays = hw.capabilities.configGraph.provenObsoletePaths
            .filterNot { it in nextState.files }
            .distinct()

        PatchPlan(
            previousConfig = previousConfig,
            targetConfig = nextState.config,
            targetState = nextState,
            fileChanges = fileRecords,
            removedOverlayPaths = removedOverlays,
            obsoleteOverlayPaths = obsoleteOverlays,
            propChanges = propRecords,
            alsaChanges = alsaRecords,
            sysfsChanges = sysfsRecords,
            packageChanges = pkgRecords,
            requiresReboot = requiresReboot,
            warnings = nextState.warnings,
            mountEnv = mountEnv,
        )
    }
}
