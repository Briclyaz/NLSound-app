package com.nlsound.core.root

import com.nlsound.core.audio.AudioPatchFunctions
import com.nlsound.core.audio.DeviceHardwareProfile
import com.nlsound.core.audio.DolbyPropSafetyEvaluator
import com.nlsound.core.audio.MountEnvironment
import com.nlsound.core.audio.MountStrategy
import com.nlsound.core.audio.PatchPlanner
import com.nlsound.core.audio.PropTruthReport
import com.nlsound.core.audio.PropValueOrigin
import com.nlsound.core.audio.SynthesizedState
import com.nlsound.core.audio.TransactionTrigger
import com.nlsound.core.audio.TweakConfig
import com.nlsound.core.audio.UnifiedDiffGenerator
import com.nlsound.core.audio.sha256Hex
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * Unified Integrity Guard engine for NLSound 2.0 (System Audio + Dolby Atmos).
 *
 * Guarantees zero false positives via:
 * - Idle suppression when neither System tweaks nor Dolby overlay are active
 * - Pending-reboot suppression via `/proc/sys/kernel/random/boot_id`
 * - Watchdog self-disable awareness (`watchdog_triggered.txt`)
 * - OTA detection via `Build.FINGERPRINT` + OEM stock SHA-256 comparison
 * - Explicit AML (`Audio Modification Library`) recognition
 * - SHA-256-bound Ignore/Trust entries that automatically re-alert upon further mutations
 */
class IntegrityGuardEngine(
    private val json: Json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true },
) {
    private val ignoredListSerializer = ListSerializer(IgnoredIntegrityEntry.serializer())
    private val propMapSerializer = MapSerializer(String.serializer(), String.serializer())

    // --- Manifest Capture & Persistence ---

    suspend fun captureAndSaveManifest(
        backend: RootBackend,
        activeConfig: TweakConfig,
        synthesizedState: SynthesizedState? = null,
        hotMountedPaths: Set<String> = emptySet(),
        romFingerprint: String = "",
        bootId: String = "",
        nowMillis: Long = System.currentTimeMillis(),
    ): IntegrityManifest {
        val manifest = buildManifestFromDisk(
            backend = backend,
            activeConfig = activeConfig,
            synthesizedState = synthesizedState,
            hotMountedPaths = hotMountedPaths,
            romFingerprint = romFingerprint,
            bootId = bootId,
            nowMillis = nowMillis,
        )
        saveManifest(backend, manifest)
        return manifest
    }

    suspend fun buildManifestFromDisk(
        backend: RootBackend,
        activeConfig: TweakConfig,
        synthesizedState: SynthesizedState? = null,
        hotMountedPaths: Set<String> = emptySet(),
        romFingerprint: String = "",
        bootId: String = "",
        nowMillis: Long = System.currentTimeMillis(),
    ): IntegrityManifest {
        val modDir = RootPaths.COMPANION_DIR
        val moduleFiles = LinkedHashMap<String, String>()

        // Core companion scripts & metadata
        val coreRelPaths = listOf(
            "module.prop",
            "system.prop",
            "post-fs-data.sh",
            "service.sh",
            "sepolicy.rule",
        )
        for (rel in coreRelPaths) {
            val bytes = backend.readBytes("$modDir/$rel")
            if (bytes != null) {
                moduleFiles[rel] = bytes.sha256Hex()
            }
        }

        // Managed System Audio targets
        val targets = mutableListOf<IntegrityManifestFileEntry>()
        val seenTargets = HashSet<String>()

        if (synthesizedState != null) {
            for ((origPath, sf) in synthesizedState.files) {
                val overlayRel = sf.overlayRelPath.trimStart('/')
                val sha = sf.newSha256
                moduleFiles[overlayRel] = sha
                targets += IntegrityManifestFileEntry(
                    targetPath = origPath,
                    overlayRelPath = overlayRel,
                    expectedSha256 = sha,
                    stockSha256 = sf.stockSha256,
                    isDolby = false,
                    isBinary = sf.isBinary,
                    hotMountedInBoot = origPath in hotMountedPaths,
                )
                seenTargets += origPath
            }
        } else {
            // Preserve existing non-Dolby targets from prior manifest if invoked from a Dolby-only commit
            val prev = loadManifest(backend)
            for (entry in prev.managedTargets) {
                if (entry.isDolby) continue
                val overlayBytes = backend.readBytes("$modDir/${entry.overlayRelPath}")
                if (overlayBytes != null) {
                    val sha = overlayBytes.sha256Hex()
                    moduleFiles[entry.overlayRelPath] = sha
                    targets += entry.copy(expectedSha256 = sha)
                    seenTargets += entry.targetPath
                }
            }
        }

        // Managed Dolby DAX3 XML target
        val mountEnv = readPersistedMountEnv(backend)
        val dolbyTarget = backend.readText(RootPaths.DOLBY_TARGET_PATH_FILE)?.trim().orEmpty()
        val dolbyPayloadBytes = backend.readBytes(RootPaths.DOLBY_PAYLOAD_FILE)
        val hasDolbyOverlay = dolbyTarget.isNotEmpty() && dolbyPayloadBytes != null && dolbyPayloadBytes.isNotEmpty()
        if (hasDolbyOverlay) {
            val dolbySha = dolbyPayloadBytes.sha256Hex()
            val normalizedRel = AudioPatchFunctions.normalizeOverlayPath(dolbyTarget, mountEnv).first.removePrefix("/")
            moduleFiles[RootPaths.DOLBY_PAYLOAD_BASENAME] = dolbySha
            if (backend.exists("$modDir/$normalizedRel")) {
                moduleFiles[normalizedRel] = dolbySha
            }
            if (dolbyTarget !in seenTargets) {
                val prevDolbyStock = loadManifest(backend).managedTargets
                    .firstOrNull { it.targetPath == dolbyTarget }?.stockSha256.orEmpty()
                targets += IntegrityManifestFileEntry(
                    targetPath = dolbyTarget,
                    overlayRelPath = normalizedRel,
                    expectedSha256 = dolbySha,
                    stockSha256 = prevDolbyStock,
                    isDolby = true,
                    isBinary = false,
                    hotMountedInBoot = dolbyTarget in hotMountedPaths,
                )
            }
        }

        // Merged managed props (system_props.json + dolby_props.json)
        val sysProps = readPropStore(backend, RootPaths.SYSTEM_PROPS_STORE_FILE)
        val dolbyProps = readPropStore(backend, RootPaths.DOLBY_PROPS_STORE_FILE)
        val mergedProps = LinkedHashMap<String, String>()
        mergedProps.putAll(sysProps)
        mergedProps.putAll(dolbyProps)
        val livePropsSet = mergedProps.keys.filter { it.startsWith("persist.") }.toSet()

        val resolvedBootId = bootId.ifBlank { readBootId(backend) }
        val resolvedRomFp = romFingerprint.ifBlank { loadManifest(backend).romFingerprint }

        return IntegrityManifest(
            version = 1,
            updatedAtMillis = nowMillis,
            commitBootId = resolvedBootId,
            romFingerprint = resolvedRomFp,
            hasActiveSystemTweaks = activeConfig.activeCount > 0 || targets.any { !it.isDolby } || sysProps.isNotEmpty(),
            hasActiveDolbyOverlay = hasDolbyOverlay || dolbyProps.isNotEmpty(),
            moduleFiles = moduleFiles,
            managedTargets = targets,
            managedProps = mergedProps,
            managedLiveProps = livePropsSet,
        )
    }

    suspend fun saveManifest(backend: RootBackend, manifest: IntegrityManifest) {
        backend.mkdirs(RootPaths.STATE_DIR)
        backend.writeText(
            RootPaths.INTEGRITY_MANIFEST_FILE,
            json.encodeToString(IntegrityManifest.serializer(), manifest),
            "0600",
        )
        backend.writeText(
            RootPaths.INTEGRITY_TSV_FILE,
            buildShellTsv(manifest),
            "0644",
        )
    }

    suspend fun loadManifest(backend: RootBackend): IntegrityManifest {
        val raw = backend.readText(RootPaths.INTEGRITY_MANIFEST_FILE) ?: return IntegrityManifest()
        return runCatching {
            json.decodeFromString(IntegrityManifest.serializer(), raw)
        }.getOrDefault(IntegrityManifest())
    }

    fun buildShellTsv(manifest: IntegrityManifest): String = buildString {
        appendLine("META\tboot_id\t${manifest.commitBootId}")
        appendLine("META\trom_fp\t${manifest.romFingerprint}")
        appendLine("META\tactive\t${if (manifest.hasActiveSystemTweaks || manifest.hasActiveDolbyOverlay) "1" else "0"}")
        for (entry in manifest.managedTargets) {
            val overlayFull = "${RootPaths.COMPANION_DIR}/${entry.overlayRelPath}"
            val hot = if (entry.hotMountedInBoot) "1" else "0"
            appendLine("FILE\t${entry.targetPath}\t$overlayFull\t${entry.expectedSha256}\t$hot")
        }
        for ((key, value) in manifest.managedProps) {
            val isLive = if (key in manifest.managedLiveProps || key.startsWith("persist.")) "1" else "0"
            appendLine("PROP\t$key\t$value\t$isLive")
        }
    }

    // --- Ignore / Trust Store (SHA-256 bound) ---

    suspend fun loadIgnoredEntries(backend: RootBackend): List<IgnoredIntegrityEntry> {
        val raw = backend.readText(RootPaths.INTEGRITY_IGNORED_FILE) ?: return emptyList()
        return runCatching {
            json.decodeFromString(ignoredListSerializer, raw)
        }.getOrDefault(emptyList())
    }

    suspend fun ignoreIssues(
        backend: RootBackend,
        issues: List<IntegrityIssue>,
        nowMillis: Long = System.currentTimeMillis(),
    ) {
        if (issues.isEmpty()) return
        val existing = loadIgnoredEntries(backend).associateBy { it.fingerprint }.toMutableMap()
        for (issue in issues) {
            val fp = issue.fingerprint.ifBlank { issue.withComputedFingerprint().fingerprint }
            existing[fp] = IgnoredIntegrityEntry(
                fingerprint = fp,
                kind = issue.kind,
                pathOrKey = issue.pathOrKey,
                culpritModuleId = issue.culpritModuleId,
                ignoredAtMillis = nowMillis,
            )
        }
        saveIgnoredEntries(backend, existing.values.toList())
        backend.deleteRecursive(RootPaths.INTEGRITY_BOOT_ALERT_FILE)
    }

    suspend fun removeIgnoredEntry(backend: RootBackend, fingerprint: String) {
        val updated = loadIgnoredEntries(backend).filterNot { it.fingerprint == fingerprint }
        saveIgnoredEntries(backend, updated)
    }

    suspend fun clearIgnoredEntries(backend: RootBackend) {
        backend.deleteRecursive(RootPaths.INTEGRITY_IGNORED_FILE)
    }

    private suspend fun saveIgnoredEntries(backend: RootBackend, entries: List<IgnoredIntegrityEntry>) {
        backend.mkdirs(RootPaths.STATE_DIR)
        backend.writeText(
            RootPaths.INTEGRITY_IGNORED_FILE,
            json.encodeToString(ignoredListSerializer, entries),
            "0600",
        )
    }

    // --- Boot Priority Enforcement Flag ---

    suspend fun isForcePriorityOnBoot(backend: RootBackend): Boolean {
        return backend.readText(RootPaths.INTEGRITY_FORCE_PRIORITY_FILE)?.trim() == "1"
    }

    suspend fun setForcePriorityOnBoot(backend: RootBackend, enabled: Boolean) {
        if (enabled) {
            backend.mkdirs(RootPaths.STATE_DIR)
            backend.writeText(RootPaths.INTEGRITY_FORCE_PRIORITY_FILE, "1\n", "0644")
        } else {
            backend.deleteRecursive(RootPaths.INTEGRITY_FORCE_PRIORITY_FILE)
        }
    }

    // --- Main Integrity Verification ---

    suspend fun verify(
        backend: RootBackend,
        activeConfig: TweakConfig,
        probe: IntegrityProbeSnapshot,
        nowMillis: Long = System.currentTimeMillis(),
        propTruth: PropTruthReport? = null,
        dolbyPresentOnDevice: Boolean = false,
        dolbyEffectAttached: Boolean = true,
    ): IntegrityReport {
        val manifest = loadManifest(backend)
        val ignoredEntries = loadIgnoredEntries(backend)
        val ignoredFingerprints = ignoredEntries.mapTo(HashSet()) { it.fingerprint }
        val forcePriority = isForcePriorityOnBoot(backend)
        val watchdogReason = backend.readText(RootPaths.WATCHDOG_REPORT_FILE)?.trim().orEmpty()
        val bootAlertPending = probe.bootAlertSummary.isNotBlank() ||
            backend.exists(RootPaths.INTEGRITY_BOOT_ALERT_FILE)

        val moduleById = probe.activeModules.associateBy { it.moduleId }
        val legacyModules = probe.activeModules.filter { it.isLegacyNlsound || it.isStandaloneDaxTune }
        val amlModule = probe.activeModules.firstOrNull { it.isAml }
        val isActive = manifest.hasActiveSystemTweaks || manifest.hasActiveDolbyOverlay || activeConfig.activeCount > 0

        val rawIssues = mutableListOf<IntegrityIssue>()

        // 1. Legacy NLSound / standalone DaxTune modules always conflict by design
        for (legacy in legacyModules) {
            rawIssues += IntegrityIssue(
                kind = IntegrityIssueKind.LEGACY_MODULE_ACTIVE,
                pathOrKey = legacy.moduleId,
                culpritModuleId = legacy.moduleId,
                culpritModuleName = legacy.name,
            ).withComputedFingerprint()
        }

        // 2. If NLSound is completely idle (no active tweaks & no Dolby overlay), stop here (zero false positives)
        if (!isActive) {
            val (active, ignored) = partitionIgnored(rawIssues, ignoredFingerprints)
            val passive = probe.activeModules
                .filter { !it.isLegacyNlsound && !it.isStandaloneDaxTune && it.touchesAudioFiles }
                .map { PassiveAudioModuleInfo(it.moduleId, it.name, it.isAml) }
            val status = if (active.isNotEmpty()) IntegrityStatus.LEGACY_CONFLICT else IntegrityStatus.IDLE
            return IntegrityReport(
                status = status,
                checkedAtMillis = nowMillis,
                currentBootId = probe.currentBootId,
                currentRomFingerprint = probe.currentRomFingerprint,
                manifestRomFingerprint = manifest.romFingerprint,
                activeIssues = active,
                ignoredIssues = ignored,
                ignoredEntries = ignoredEntries,
                culpritModules = emptyList(),
                legacyModules = legacyModules,
                passiveAudioModules = passive,
                forcePriorityOnBoot = forcePriority,
                bootAlertPending = false,
                amlDetected = amlModule != null,
            )
        }

        // 3. Watchdog self-disable is NOT external tampering
        if (watchdogReason.isNotBlank()) {
            val passive = probe.activeModules
                .filter { !it.isLegacyNlsound && !it.isStandaloneDaxTune && it.touchesAudioFiles }
                .map { PassiveAudioModuleInfo(it.moduleId, it.name, it.isAml) }
            return IntegrityReport(
                status = IntegrityStatus.WATCHDOG_DISABLED,
                checkedAtMillis = nowMillis,
                currentBootId = probe.currentBootId,
                currentRomFingerprint = probe.currentRomFingerprint,
                manifestRomFingerprint = manifest.romFingerprint,
                ignoredEntries = ignoredEntries,
                legacyModules = legacyModules,
                passiveAudioModules = passive,
                forcePriorityOnBoot = forcePriority,
                bootAlertPending = false,
                amlDetected = amlModule != null,
            )
        }

        val modDir = RootPaths.COMPANION_DIR

        // 4. OTA detection: ROM fingerprint changed vs manifest
        val otaDetected = manifest.romFingerprint.isNotBlank() &&
            probe.currentRomFingerprint.isNotBlank() &&
            manifest.romFingerprint != probe.currentRomFingerprint
        if (otaDetected) {
            val stockChangedPaths = manifest.managedTargets.filter { entry ->
                val oemSha = probe.targetAttributions[entry.targetPath]?.oemStockSha256.orEmpty()
                entry.stockSha256.isNotEmpty() && oemSha.isNotEmpty() && entry.stockSha256 != oemSha
            }
            val details = if (stockChangedPaths.isNotEmpty()) {
                "${probe.currentRomFingerprint} (${stockChangedPaths.size} OEM files changed)"
            } else {
                probe.currentRomFingerprint
            }
            rawIssues += IntegrityIssue(
                kind = IntegrityIssueKind.OTA_ROM_CHANGED,
                pathOrKey = "ro.build.fingerprint",
                expectedValue = manifest.romFingerprint,
                actualValue = details,
            ).withComputedFingerprint()
        }

        val mountEnv = readPersistedMountEnv(backend)

        // 5. Companion module directory & control flags (ALWAYS checked, even before reboot!)
        val hasDisable = backend.exists("$modDir/disable")
        val hasRemove = backend.exists("$modDir/remove")
        val hasSkipMount = backend.exists("$modDir/skip_mount")

        if (hasRemove || !backend.exists("$modDir/module.prop")) {
            rawIssues += IntegrityIssue(
                kind = IntegrityIssueKind.MODULE_REMOVED,
                pathOrKey = "$modDir/module.prop",
                expectedValue = "installed",
                actualValue = if (hasRemove) "marked_for_removal" else "missing",
            ).withComputedFingerprint()
        } else if (hasDisable) {
            rawIssues += IntegrityIssue(
                kind = IntegrityIssueKind.MODULE_DISABLED_EXTERNALLY,
                pathOrKey = "$modDir/disable",
                expectedValue = "enabled",
                actualValue = "disabled",
            ).withComputedFingerprint()
        }

        var amlAffected = false
        if (hasSkipMount) {
            if (amlModule != null) {
                amlAffected = true
                rawIssues += IntegrityIssue(
                    kind = IntegrityIssueKind.AML_ACTIVE,
                    pathOrKey = "$modDir/skip_mount",
                    expectedValue = "mounted",
                    actualValue = "skip_mount (AML)",
                    culpritModuleId = amlModule.moduleId,
                    culpritModuleName = amlModule.name,
                ).withComputedFingerprint()
            } else if (mountEnv.strategy != MountStrategy.NOMOUNT_VFS) {
                // On NOMOUNT_VFS, `$modDir/skip_mount` is intentionally created by NLSound so Magisk/KSU
                // does not touch the module while NoMount VFS handles path redirections.
                rawIssues += IntegrityIssue(
                    kind = IntegrityIssueKind.MODULE_SKIP_MOUNT,
                    pathOrKey = "$modDir/skip_mount",
                    expectedValue = "mounted",
                    actualValue = "skip_mount",
                ).withComputedFingerprint()
            }
        }

        // 6. Companion module internal files SHA-256 verification
        for ((relPath, expectedSha) in manifest.moduleFiles) {
            val fullPath = "$modDir/$relPath"
            val bytes = backend.readBytes(fullPath)
            if (bytes == null) {
                rawIssues += IntegrityIssue(
                    kind = IntegrityIssueKind.MODULE_FILE_MISSING,
                    pathOrKey = fullPath,
                    expectedValue = expectedSha.take(12),
                    actualValue = "missing",
                    isDolby = relPath.contains("dolby", ignoreCase = true) || relPath.contains("dax", ignoreCase = true),
                ).withComputedFingerprint()
            } else {
                val actualSha = bytes.sha256Hex()
                if (actualSha != expectedSha) {
                    rawIssues += IntegrityIssue(
                        kind = IntegrityIssueKind.MODULE_FILE_MODIFIED,
                        pathOrKey = fullPath,
                        expectedValue = expectedSha.take(12),
                        actualValue = actualSha.take(12),
                        isDolby = relPath.contains("dolby", ignoreCase = true) || relPath.contains("dax", ignoreCase = true),
                    ).withComputedFingerprint()
                }
            }
        }

        // 7. Live mounted target config files (with pending-reboot protection!)
        val isPendingReboot = manifest.commitBootId.isNotEmpty() &&
            probe.currentBootId.isNotEmpty() &&
            manifest.commitBootId == probe.currentBootId
        var pendingRebootCount = 0

        val culpritIds = LinkedHashSet<String>()
        if (amlAffected && amlModule != null) culpritIds += amlModule.moduleId

        for (entry in manifest.managedTargets) {
            if (isPendingReboot && !entry.hotMountedInBoot) {
                pendingRebootCount++
                continue
            }
            val attr = probe.targetAttributions[entry.targetPath]
            val liveBytes = if (attr == null || attr.liveSha256.isEmpty() || !entry.isBinary) {
                backend.readBytes(entry.targetPath)
            } else {
                null
            }
            val liveSha = attr?.liveSha256?.ifBlank { liveBytes?.sha256Hex().orEmpty() }
                ?: liveBytes?.sha256Hex().orEmpty()

            if (liveSha.isNotEmpty() && liveSha != entry.expectedSha256) {
                val modId = attr?.culpritModuleId.orEmpty()
                val modName = attr?.culpritModuleName?.ifBlank { moduleById[modId]?.name.orEmpty() }.orEmpty()
                if (modId.isNotEmpty() && modId != RootPaths.COMPANION_MODULE_ID) {
                    culpritIds += modId
                    if (modId.equals(RootPaths.AML_MODULE_ID, ignoreCase = true)) amlAffected = true
                }

                // Compute readable unified diff for text configs (XML/conf)
                val diff = if (!entry.isBinary && liveBytes != null) {
                    val expectedBytes = backend.readBytes("$modDir/${entry.overlayRelPath}")
                    if (expectedBytes != null && expectedBytes.size <= 512 * 1024 && liveBytes.size <= 512 * 1024) {
                        UnifiedDiffGenerator.generate(
                            expectedBytes.toString(Charsets.UTF_8),
                            liveBytes.toString(Charsets.UTF_8),
                            entry.targetPath,
                        ).take(6000)
                    } else {
                        ""
                    }
                } else {
                    ""
                }

                val attrSource = attr?.sourceType.orEmpty()
                val resolvedSourceType = if (
                    mountEnv.strategy == MountStrategy.METAMODULE &&
                    modId.isEmpty() &&
                    (attrSource.isEmpty() || attrSource == "OEM_STOCK")
                ) {
                    val metaLabel = mountEnv.metamoduleName ?: mountEnv.metamoduleId ?: "metamodule"
                    "METAMODULE_UNMOUNTED:$metaLabel"
                } else {
                    attrSource
                }

                rawIssues += IntegrityIssue(
                    kind = IntegrityIssueKind.TARGET_FILE_SHADOWED,
                    pathOrKey = entry.targetPath,
                    expectedValue = entry.expectedSha256.take(12),
                    actualValue = liveSha.take(12),
                    culpritModuleId = modId,
                    culpritModuleName = modName,
                    sourceType = resolvedSourceType,
                    unifiedDiff = diff,
                    isDolby = entry.isDolby,
                ).withComputedFingerprint()
            }
        }

        // 8. Managed system.prop keys (with pending-reboot protection for non-live props!)
        for ((key, expectedVal) in manifest.managedProps) {
            val appliedLive = key.startsWith("persist.") || key in manifest.managedLiveProps
            if (isPendingReboot && !appliedLive) {
                pendingRebootCount++
                continue
            }
            val liveVal = (probe.liveProps[key] ?: backend.getProp(key)).trim()
            if (!liveVal.equals(expectedVal.trim(), ignoreCase = true)) {
                val culprit = probe.activeModules.firstOrNull { mod ->
                    mod.overriddenPropKeys.containsKey(key) &&
                        !mod.overriddenPropKeys[key].equals(expectedVal, ignoreCase = true)
                }
                if (culprit != null) {
                    culpritIds += culprit.moduleId
                }
                rawIssues += IntegrityIssue(
                    kind = IntegrityIssueKind.PROP_OVERRIDDEN,
                    pathOrKey = key,
                    expectedValue = expectedVal,
                    actualValue = liveVal.ifEmpty { "∅" },
                    culpritModuleId = culprit?.moduleId.orEmpty(),
                    culpritModuleName = culprit?.name.orEmpty(),
                    isDolby = key.contains("dolby", ignoreCase = true) || key.contains("dax", ignoreCase = true),
                ).withComputedFingerprint()
            }
        }

        // 8b. External conflicting props detected via Overridify Ground-Truth binary scan
        if (propTruth != null && propTruth.isComplete) {
            val safetyVerdict = DolbyPropSafetyEvaluator.evaluate(
                propTruth = propTruth,
                effectAttached = dolbyEffectAttached,
                dolbyPresentOnDevice = dolbyPresentOnDevice,
            )
            for (finding in safetyVerdict.findings) {
                if (finding.key in manifest.managedProps) continue
                val culpritModId = if (finding.valueOrigin == PropValueOrigin.EXTERNAL_MODULE && finding.originDetail.isNotBlank()) {
                    finding.originDetail
                } else {
                    probe.activeModules.firstOrNull { mod ->
                        mod.moduleId != RootPaths.COMPANION_MODULE_ID &&
                            mod.overriddenPropKeys[finding.key]?.equals(finding.liveValue, ignoreCase = true) == true
                    }?.moduleId.orEmpty()
                }
                if (culpritModId.isBlank() || culpritModId == RootPaths.COMPANION_MODULE_ID) continue
                culpritIds += culpritModId
                val expectedHint = when (finding.key) {
                    DolbyPropSafetyEvaluator.PROP_MMAP_POLICY,
                    DolbyPropSafetyEvaluator.PROP_MMAP_EXCLUSIVE_POLICY,
                    -> "<=2 (AUTO)"
                    DolbyPropSafetyEvaluator.PROP_IGNORE_EFFECTS -> "false"
                    DolbyPropSafetyEvaluator.PROP_OPLUS_EFFECT_TYPE -> "dolby"
                    DolbyPropSafetyEvaluator.PROP_VENDOR_DAX_VERSION -> "!=none"
                    else -> "safe"
                }
                rawIssues += IntegrityIssue(
                    kind = IntegrityIssueKind.EXTERNAL_CONFLICTING_PROP,
                    pathOrKey = finding.key,
                    expectedValue = expectedHint,
                    actualValue = finding.liveValue,
                    culpritModuleId = culpritModId,
                    culpritModuleName = moduleById[culpritModId]?.name.orEmpty(),
                    sourceType = "OVERRIDIFY_PROP_TRUTH",
                    isDolby = true,
                ).withComputedFingerprint()
            }
        }

        // 9. Partition active vs ignored issues
        val (activeIssues, ignoredIssues) = partitionIgnored(rawIssues, ignoredFingerprints)

        val activeCulpritIds = activeIssues.mapNotNull { it.culpritModuleId.takeIf(String::isNotBlank) }.toSet()
        val culpritModules = activeCulpritIds.mapNotNull { id ->
            moduleById[id] ?: IntegrityModuleSummary(moduleId = id, name = id)
        }.filter { !it.isLegacyNlsound && !it.isStandaloneDaxTune }

        val passiveAudioModules = probe.activeModules
            .filter {
                !it.isLegacyNlsound &&
                    !it.isStandaloneDaxTune &&
                    it.touchesAudioFiles &&
                    it.moduleId !in activeCulpritIds
            }
            .map { PassiveAudioModuleInfo(it.moduleId, it.name, it.isAml) }

        val status = when {
            activeIssues.any { it.kind == IntegrityIssueKind.OTA_ROM_CHANGED } -> IntegrityStatus.OTA_DETECTED
            activeIssues.any { it.kind == IntegrityIssueKind.AML_ACTIVE } ||
                (amlAffected && activeIssues.isNotEmpty() && activeCulpritIds.all { it.equals(RootPaths.AML_MODULE_ID, ignoreCase = true) }) ->
                IntegrityStatus.AML_MERGED
            activeIssues.any { it.kind != IntegrityIssueKind.LEGACY_MODULE_ACTIVE } -> IntegrityStatus.TAMPERED
            activeIssues.any { it.kind == IntegrityIssueKind.LEGACY_MODULE_ACTIVE } -> IntegrityStatus.LEGACY_CONFLICT
            pendingRebootCount > 0 -> IntegrityStatus.PENDING_REBOOT
            else -> IntegrityStatus.HEALTHY
        }

        return IntegrityReport(
            status = status,
            checkedAtMillis = nowMillis,
            currentBootId = probe.currentBootId,
            currentRomFingerprint = probe.currentRomFingerprint,
            manifestRomFingerprint = manifest.romFingerprint,
            activeIssues = activeIssues,
            ignoredIssues = ignoredIssues,
            ignoredEntries = ignoredEntries,
            culpritModules = culpritModules,
            legacyModules = legacyModules,
            passiveAudioModules = passiveAudioModules,
            forcePriorityOnBoot = forcePriority,
            bootAlertPending = bootAlertPending && activeIssues.isNotEmpty(),
            amlDetected = amlModule != null,
            pendingRebootCount = pendingRebootCount,
        )
    }

    // --- Hybrid Repair ---

    suspend fun repairIntegrity(
        backend: RootBackend,
        hw: DeviceHardwareProfile,
        activeConfig: TweakConfig,
        report: IntegrityReport,
        strategy: RepairCulpritStrategy,
        expertMode: Boolean,
        currentRomFingerprint: String,
        currentBootId: String,
        baselineStore: BaselineStore,
        planner: PatchPlanner,
        executor: TransactionExecutor,
        companionManager: UnifiedCompanionModuleManager,
    ): IntegrityRepairResult {
        val modDir = RootPaths.COMPANION_DIR
        val disabledModules = mutableListOf<String>()

        // 1. Handle culprit & legacy modules according to user's chosen strategy
        for (legacy in report.legacyModules) {
            if (backend.disableConflictingModule(legacy.moduleId)) {
                disabledModules += legacy.moduleId
            }
        }

        val enableForcePriority = when (strategy) {
            RepairCulpritStrategy.DISABLE_CULPRITS -> {
                for (culprit in report.culpritModules) {
                    if (backend.disableConflictingModule(culprit.moduleId)) {
                        disabledModules += culprit.moduleId
                    }
                }
                setForcePriorityOnBoot(backend, false)
                false
            }
            RepairCulpritStrategy.KEEP_AND_FORCE_PRIORITY -> {
                val hasCulprits = report.culpritModules.isNotEmpty() || report.amlDetected
                setForcePriorityOnBoot(backend, hasCulprits)
                hasCulprits
            }
        }

        val mountEnv = backend.detectMountEnvironment()
        val canHotApply = mountEnv.strategy == MountStrategy.NOMOUNT_VFS ||
            mountEnv.strategy == MountStrategy.BIND_FALLBACK

        // 2. Clean external tamper flags on nlsound_engine (preserve skip_mount on NOMOUNT_VFS)
        if (mountEnv.strategy != MountStrategy.NOMOUNT_VFS) {
            backend.deleteRecursive("$modDir/skip_mount")
        }
        backend.deleteRecursive("$modDir/disable")
        backend.deleteRecursive("$modDir/remove")
        backend.deleteRecursive(RootPaths.INTEGRITY_BOOT_ALERT_FILE)

        // 3. Re-synthesize & re-deploy all System Audio tweaks from pristine stock originals
        val meta = baselineStore.loadMeta(backend)
        if (currentRomFingerprint.isNotBlank() && meta.romFingerprint.isBlank()) {
            meta.romFingerprint = currentRomFingerprint
            baselineStore.saveMeta(backend, meta)
        }

        val plan = planner.buildPlan(
            hw = hw,
            previousConfig = TweakConfig(),
            targetConfig = activeConfig,
            baselineMeta = meta,
            expertMode = expertMode,
            stockReader = { path -> baselineStore.readPristineOriginalBytes(backend, path, captureIfMissing = false) },
            sysfsReader = { path -> backend.readText(path) },
            mountEnv = mountEnv,
        )

        val execRes = executor.execute(
            backend = backend,
            plan = plan,
            trigger = TransactionTrigger.INTEGRITY_REPAIR,
            summary = buildString {
                append("Integrity repair")
                if (disabledModules.isNotEmpty()) append(" · disabled ${disabledModules.joinToString(", ")}")
                if (enableForcePriority) append(" · boot priority enforced")
            },
            hotRestartAudio = canHotApply,
        )
        if (!execRes.success) {
            return IntegrityRepairResult(success = false, errorMessage = execRes.errorMessage ?: "REPAIR_FAILED")
        }

        // 4. Restore Dolby XML overlay & Dolby props if Dolby overlay was active
        var repairedFiles = plan.targetState.files.size
        var dolbyHotApplied = false
        val dolbyTarget = backend.readText(RootPaths.DOLBY_TARGET_PATH_FILE)?.trim().orEmpty()
        val dolbyPayload = backend.readBytes(RootPaths.DOLBY_PAYLOAD_FILE)
        if (dolbyTarget.isNotEmpty() && dolbyPayload != null && dolbyPayload.isNotEmpty()) {
            val (rawRel, dolbyIsExtra) = AudioPatchFunctions.normalizeOverlayPath(dolbyTarget, mountEnv)
            val normalizedRel = rawRel.removePrefix("/")
            val overlayPath = "$modDir/$normalizedRel"
            backend.writeBytes(overlayPath, dolbyPayload, "0644")
            when (mountEnv.strategy) {
                MountStrategy.NOMOUNT_VFS -> {
                    backend.cloneSelinuxContext(dolbyTarget, overlayPath)
                    dolbyHotApplied = companionManager.applyNoMountRule(
                        backend,
                        mountEnv,
                        AudioPatchFunctions.canonicalTargetPath(dolbyTarget),
                        overlayPath,
                    )
                }
                MountStrategy.METAMODULE -> {
                    // 0% bind mount: metamodule will mount `$modDir/system/...` on reboot
                    backend.cloneSelinuxContext(dolbyTarget, overlayPath)
                }
                MountStrategy.MAGISK_NATIVE -> {
                    backend.cloneSelinuxContext(dolbyTarget, overlayPath)
                    if (dolbyIsExtra && canHotApply) {
                        companionManager.unmountTarget(backend, dolbyTarget)
                        dolbyHotApplied = companionManager.bindMount(backend, overlayPath, dolbyTarget, mountEnv.susfsBinaryPath)
                    }
                }
                MountStrategy.BIND_FALLBACK -> {
                    companionManager.unmountTarget(backend, dolbyTarget)
                    backend.cloneSelinuxContext(dolbyTarget, overlayPath)
                    dolbyHotApplied = companionManager.bindMount(backend, overlayPath, dolbyTarget, mountEnv.susfsBinaryPath)
                }
            }
            repairedFiles++
        }

        // 5. Re-apply all managed props live via resetprop/setprop
        val sysProps = readPropStore(backend, RootPaths.SYSTEM_PROPS_STORE_FILE)
        val dolbyProps = readPropStore(backend, RootPaths.DOLBY_PROPS_STORE_FILE)
        val allProps = LinkedHashMap<String, String>().apply {
            putAll(sysProps)
            putAll(dolbyProps)
        }
        var repairedProps = 0
        for ((k, v) in allProps) {
            if (backend.setPersistProp(k, v)) repairedProps++
        }

        // 6. Refresh manifest so verification immediately reflects the repaired state
        val hotMounted = if (canHotApply) {
            plan.targetState.files.values
                .filter { !it.isBinary }
                .mapTo(HashSet()) { it.originalPath }
                .apply { if (dolbyTarget.isNotEmpty() && dolbyHotApplied) add(dolbyTarget) }
        } else {
            emptySet()
        }

        captureAndSaveManifest(
            backend = backend,
            activeConfig = activeConfig,
            synthesizedState = plan.targetState,
            hotMountedPaths = hotMounted,
            romFingerprint = currentRomFingerprint,
            bootId = currentBootId,
        )

        val needsReboot = plan.requiresReboot ||
            (!canHotApply && repairedFiles > 0) ||
            disabledModules.isNotEmpty() ||
            allProps.keys.any { it.startsWith("ro.") || it.startsWith("aaudio.") }

        return IntegrityRepairResult(
            success = true,
            repairedFiles = repairedFiles,
            repairedProps = repairedProps,
            disabledModules = disabledModules,
            forcedPriorityEnabled = enableForcePriority,
            requiresReboot = needsReboot,
        )
    }

    // --- OTA Rebase ---

    suspend fun rebaseAfterOta(
        backend: RootBackend,
        hw: DeviceHardwareProfile,
        activeConfig: TweakConfig,
        expertMode: Boolean,
        currentRomFingerprint: String,
        currentBootId: String,
        baselineStore: BaselineStore,
        planner: PatchPlanner,
        executor: TransactionExecutor,
        companionManager: UnifiedCompanionModuleManager,
        trueOemStockReader: suspend (String) -> ByteArray?,
    ): IntegrityRepairResult {
        val meta = baselineStore.loadMeta(backend)
        val manifest = loadManifest(backend)

        val mountEnv = backend.detectMountEnvironment()
        val canHotApply = mountEnv.strategy == MountStrategy.NOMOUNT_VFS ||
            mountEnv.strategy == MountStrategy.BIND_FALLBACK

        // 1. Capture fresh OEM stock originals for all previously backed-up paths
        val pathsToRefresh = (meta.fileSha256.keys + manifest.managedTargets.filter { !it.isDolby }.map { it.targetPath }).distinct()
        for (path in pathsToRefresh) {
            if (mountEnv.strategy == MountStrategy.NOMOUNT_VFS) {
                companionManager.removeNoMountRule(backend, mountEnv, AudioPatchFunctions.canonicalTargetPath(path))
            } else if (!mountEnv.usesZeroBindMounts) {
                companionManager.unmountTarget(backend, path)
            }
            val freshOem = trueOemStockReader(path) ?: backend.readBytes(path) ?: continue
            baselineStore.overwriteOriginalBytes(backend, path, freshOem, meta)
        }
        meta.romFingerprint = currentRomFingerprint
        baselineStore.saveMeta(backend, meta)
        backend.deleteRecursive(RootPaths.INTEGRITY_BOOT_ALERT_FILE)

        // 2. Re-synthesize & deploy all active tweaks on top of the new ROM's stock files
        val plan = planner.buildPlan(
            hw = hw,
            previousConfig = TweakConfig(),
            targetConfig = activeConfig,
            baselineMeta = meta,
            expertMode = expertMode,
            stockReader = { path -> baselineStore.readPristineOriginalBytes(backend, path, captureIfMissing = true, meta = meta) },
            sysfsReader = { path -> backend.readText(path) },
            mountEnv = mountEnv,
        )

        val execRes = executor.execute(
            backend = backend,
            plan = plan,
            trigger = TransactionTrigger.OTA_REBASE,
            summary = "OTA rebase (${currentRomFingerprint.take(32)})",
            hotRestartAudio = canHotApply,
        )
        if (!execRes.success) {
            return IntegrityRepairResult(success = false, errorMessage = execRes.errorMessage ?: "OTA_REBASE_FAILED")
        }

        val hotMounted = if (canHotApply) {
            plan.targetState.files.values
                .filter { !it.isBinary }
                .mapTo(HashSet()) { it.originalPath }
        } else {
            emptySet()
        }

        captureAndSaveManifest(
            backend = backend,
            activeConfig = activeConfig,
            synthesizedState = plan.targetState,
            hotMountedPaths = hotMounted,
            romFingerprint = currentRomFingerprint,
            bootId = currentBootId,
        )

        return IntegrityRepairResult(
            success = true,
            repairedFiles = plan.targetState.files.size,
            repairedProps = plan.targetState.systemProps.size,
            requiresReboot = true,
        )
    }

    // --- Helpers ---

    private fun partitionIgnored(
        issues: List<IntegrityIssue>,
        ignoredFingerprints: Set<String>,
    ): Pair<List<IntegrityIssue>, List<IntegrityIssue>> {
        val active = mutableListOf<IntegrityIssue>()
        val ignored = mutableListOf<IntegrityIssue>()
        for (issue in issues) {
            if (issue.fingerprint in ignoredFingerprints) ignored += issue else active += issue
        }
        return active to ignored
    }

    private suspend fun readPropStore(backend: RootBackend, path: String): LinkedHashMap<String, String> {
        val raw = backend.readText(path) ?: return LinkedHashMap()
        return runCatching {
            LinkedHashMap(json.decodeFromString(propMapSerializer, raw))
        }.getOrDefault(LinkedHashMap())
    }

    private suspend fun readBootId(backend: RootBackend): String =
        backend.readText("/proc/sys/kernel/random/boot_id")?.trim().orEmpty()

    private suspend fun readPersistedMountEnv(backend: RootBackend): MountEnvironment {
        val raw = backend.readText(RootPaths.MOUNT_MODE_CONF_FILE)
        return raw?.let { MountEnvironment.parseShellConfig(it) }
            ?: MountEnvironment(strategy = MountStrategy.BIND_FALLBACK)
    }
}
