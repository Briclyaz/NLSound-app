package com.nlsound.core.root

import com.nlsound.core.audio.AlsaChangeRecord
import com.nlsound.core.audio.AuditTransactionDetail
import com.nlsound.core.audio.FilePatchAction
import com.nlsound.core.audio.MountStrategy
import com.nlsound.core.audio.PackageChangeRecord
import com.nlsound.core.audio.PatchPlan
import com.nlsound.core.audio.PropChangeRecord
import com.nlsound.core.audio.SysfsChangeRecord
import com.nlsound.core.audio.TransactionTrigger
import com.nlsound.core.audio.TweakConfig
import com.nlsound.core.smartpa.adapter.AmpEngineRegistry
import kotlinx.serialization.json.Json

fun interface AuditTransactionRecorder {
    suspend fun insert(detail: AuditTransactionDetail): Long
}

enum class TransactionStage {
    CAPTURING_BASELINE,
    DEPLOYING_OVERLAYS,
    APPLYING_RUNTIME,
    RESTARTING_AUDIO,
    FINALIZING,
}

data class ExecutionResult(
    val success: Boolean,
    val transaction: AuditTransactionDetail? = null,
    val errorMessage: String? = null,
)

class TransactionExecutor(
    private val auditRecorder: AuditTransactionRecorder? = null,
    private val baselineStore: BaselineStore = BaselineStore(),
    private val companionManager: UnifiedCompanionModuleManager = UnifiedCompanionModuleManager(),
    private val integrityGuard: IntegrityGuardEngine = IntegrityGuardEngine(),
    private val json: Json = Json { ignoreUnknownKeys = true; encodeDefaults = true },
) {

    suspend fun loadActiveConfig(backend: RootBackend): TweakConfig {
        val raw = backend.readText(RootPaths.ACTIVE_CONFIG_FILE) ?: return TweakConfig()
        return runCatching {
            json.decodeFromString(TweakConfig.serializer(), raw)
        }.getOrDefault(TweakConfig())
    }

    suspend fun saveActiveConfig(backend: RootBackend, config: TweakConfig) {
        backend.mkdirs(RootPaths.STATE_DIR)
        backend.writeText(
            RootPaths.ACTIVE_CONFIG_FILE,
            json.encodeToString(TweakConfig.serializer(), config),
            "0600",
        )
    }

    suspend fun execute(
        backend: RootBackend,
        plan: PatchPlan,
        trigger: TransactionTrigger,
        summary: String,
        hotRestartAudio: Boolean = false,
        cleanRebuild: Boolean = false,
        nowMillis: Long = System.currentTimeMillis(),
        onStage: (TransactionStage) -> Unit = {},
    ): ExecutionResult {
        onStage(TransactionStage.CAPTURING_BASELINE)
        val meta = baselineStore.loadMeta(backend)

        // 1. Capture pristine stock originals BEFORE mutating anything
        for (fc in plan.fileChanges) {
            if (fc.action != "REMOVED_OVERLAY") {
                baselineStore.readPristineOriginalBytes(
                    backend = backend,
                    systemPath = fc.originalPath,
                    captureIfMissing = true,
                    meta = meta,
                )
            }
        }

        val resolvedPropChanges = mutableListOf<PropChangeRecord>()
        for (pc in plan.propChanges) {
            val stockVal = baselineStore.ensurePropBaseline(backend, pc.key, meta)
            resolvedPropChanges += pc.copy(beforeValue = pc.beforeValue ?: stockVal)
        }
        if (cleanRebuild) {
            val plannedPropKeys = resolvedPropChanges.mapTo(HashSet()) { it.key }
            for ((key, origVal) in meta.originalProps) {
                if (key.startsWith("persist.") && key !in plan.targetState.systemProps && key !in plannedPropKeys) {
                    val cur = backend.getProp(key).takeIf { it.isNotEmpty() }
                    if (cur != origVal) {
                        resolvedPropChanges += PropChangeRecord(
                            key = key,
                            beforeValue = cur,
                            afterValue = null,
                            isPersist = true,
                            requiresReboot = false,
                        )
                    }
                }
            }
        }

        val resolvedSysfsChanges = mutableListOf<SysfsChangeRecord>()
        for (sc in plan.sysfsChanges) {
            val stockVal = baselineStore.ensureSysfsBaseline(backend, sc.path, meta)
            resolvedSysfsChanges += sc.copy(beforeValue = sc.beforeValue ?: stockVal)
        }
        if (cleanRebuild) {
            val plannedSysfs = resolvedSysfsChanges.mapTo(HashSet()) { it.path }
            for ((path, origVal) in meta.originalSysfs) {
                if (origVal != null && path !in plan.targetState.sysfsWrites && path !in plannedSysfs) {
                    resolvedSysfsChanges += SysfsChangeRecord(path = path, beforeValue = null, afterValue = null)
                }
            }
        }

        val liveAlsaSnapshot = if (plan.alsaChanges.isNotEmpty() || (cleanRebuild && meta.originalAlsa.isNotEmpty())) {
            backend.readLiveAlsaControls().associate { it.name to it.currentValue }
        } else {
            emptyMap()
        }
        val resolvedAlsaChanges = mutableListOf<AlsaChangeRecord>()
        for (ac in plan.alsaChanges) {
            if (!meta.originalAlsa.containsKey(ac.control)) {
                meta.originalAlsa[ac.control] = liveAlsaSnapshot[ac.control]
            }
            resolvedAlsaChanges += ac.copy(
                beforeValue = ac.beforeValue ?: liveAlsaSnapshot[ac.control] ?: meta.originalAlsa[ac.control],
            )
        }
        if (cleanRebuild) {
            val targetAlsaControls = plan.targetState.tinymixRules.mapTo(HashSet()) { it.control }
            val plannedAlsa = resolvedAlsaChanges.mapTo(HashSet()) { it.control }
            for ((ctrl, origVal) in meta.originalAlsa) {
                if (!origVal.isNullOrBlank() && ctrl !in targetAlsaControls && ctrl !in plannedAlsa) {
                    resolvedAlsaChanges += AlsaChangeRecord(
                        control = ctrl,
                        beforeValue = liveAlsaSnapshot[ctrl],
                        afterValue = null,
                    )
                }
            }
        }

        val resolvedPkgChanges = mutableListOf<PackageChangeRecord>()
        for (pk in plan.packageChanges) {
            val currentlyEnabled = baselineStore.isPackageCurrentlyEnabled(backend, pk.packageName)
            if (pk.disabledAfter) {
                if (currentlyEnabled) {
                    meta.originallyEnabledPackages.add(pk.packageName)
                    meta.disabledByUsPackages.add(pk.packageName)
                    resolvedPkgChanges += PackageChangeRecord(pk.packageName, wasEnabledBefore = true, disabledAfter = true)
                }
            } else {
                val shouldReEnable = pk.packageName in meta.disabledByUsPackages &&
                    pk.packageName in meta.originallyEnabledPackages
                if (shouldReEnable) {
                    meta.disabledByUsPackages.remove(pk.packageName)
                    resolvedPkgChanges += PackageChangeRecord(pk.packageName, wasEnabledBefore = false, disabledAfter = false)
                }
            }
        }
        if (cleanRebuild) {
            val plannedPkgs = resolvedPkgChanges.mapTo(HashSet()) { it.packageName }
            for (pkg in meta.disabledByUsPackages.toList()) {
                if (pkg !in plan.targetState.packagesToDisable &&
                    pkg in meta.originallyEnabledPackages &&
                    pkg !in plannedPkgs
                ) {
                    meta.disabledByUsPackages.remove(pkg)
                    resolvedPkgChanges += PackageChangeRecord(pkg, wasEnabledBefore = false, disabledAfter = false)
                }
            }
        }

        baselineStore.saveMeta(backend, meta)

        // 1b. Mandatory pre-flight ACDB / SmartPA verification BEFORE staging any rebuilt binary
        // into `/data/adb/modules/nlsound_engine`.
        for (sf in plan.targetState.files.values) {
            if (sf.action == FilePatchAction.DECLARATIVE_ACDB) {
                val report = backend.verifyAcdbBytes(
                    acdbBytes = sf.patchedBytes,
                    structuralOnly = false,
                    requireVendorLib = false,
                )
                if (!report.ok) {
                    val fileName = sf.originalPath.substringAfterLast('/')
                    val reason = report.error.ifBlank { report.vendorLoadNote.ifBlank { "Container rejected by verifier" } }
                    return ExecutionResult(
                        success = false,
                        errorMessage = "ACDB_VERIFY_FAILED ($fileName): $reason",
                    )
                }
            } else if (sf.action == FilePatchAction.DECLARATIVE_SMARTPA) {
                val report = AmpEngineRegistry.verifyFirmwareBytes(sf.originalPath, sf.patchedBytes)
                if (!report.ok) {
                    val fileName = sf.originalPath.substringAfterLast('/')
                    val reason = report.error.ifBlank { "SmartPA firmware rejected by verifier" }
                    return ExecutionResult(
                        success = false,
                        errorMessage = "SMARTPA_VERIFY_FAILED ($fileName): $reason",
                    )
                }
            }
        }

        // 2. Stage unified companion module overlays & scripts
        onStage(TransactionStage.DEPLOYING_OVERLAYS)
        val mountEnv = plan.mountEnv
        val deployed = companionManager.deploySynthesizedState(
            backend = backend,
            state = plan.targetState,
            removedOverlayPaths = plan.removedOverlayPaths,
            hotBindMountXml = hotRestartAudio,
            cleanStaleOverlays = cleanRebuild,
            obsoleteOverlayPaths = plan.obsoleteOverlayPaths,
            mountEnv = mountEnv,
        )
        if (!deployed) {
            return ExecutionResult(false, errorMessage = "STAGE_FAILED")
        }

        // 3. Reconcile persist.* props immediately
        if (resolvedPropChanges.isNotEmpty() || resolvedSysfsChanges.isNotEmpty() || resolvedPkgChanges.isNotEmpty() || resolvedAlsaChanges.isNotEmpty()) {
            onStage(TransactionStage.APPLYING_RUNTIME)
        }
        for (pc in resolvedPropChanges) {
            if (pc.isPersist) {
                val after = pc.afterValue
                if (after != null) {
                    backend.setPersistProp(pc.key, after)
                } else {
                    val stockVal = meta.originalProps[pc.key]
                    if (stockVal == null) backend.deleteProp(pc.key) else backend.setPersistProp(pc.key, stockVal)
                }
            }
        }

        // 4. Live sysfs writes
        for (sc in resolvedSysfsChanges) {
            val targetVal = sc.afterValue ?: meta.originalSysfs[sc.path]
            if (targetVal != null) {
                backend.exec("[ -f ${shellQuote(sc.path)} ] && echo ${shellQuote(targetVal)} > ${shellQuote(sc.path)} 2>/dev/null || true")
            }
        }

        // 5. Tracked package disable/enable
        for (pk in resolvedPkgChanges) {
            if (pk.disabledAfter) {
                backend.exec("pm disable ${shellQuote(pk.packageName)} >/dev/null 2>&1 || true")
            } else {
                backend.exec("pm enable ${shellQuote(pk.packageName)} >/dev/null 2>&1 || true")
            }
        }

        // 6. Optional audio stack hot restart
        if (hotRestartAudio) {
            onStage(TransactionStage.RESTARTING_AUDIO)
            companionManager.restartAudioStack(backend)
        }

        // 7. Live ALSA tinymix controls
        if (resolvedAlsaChanges.isNotEmpty()) {
            val rulesByName = plan.targetState.tinymixRules.associateBy { it.control }
            for (ac in resolvedAlsaChanges) {
                val targetVal = ac.afterValue ?: meta.originalAlsa[ac.control] ?: continue
                val cardId = rulesByName[ac.control]?.cardId ?: 0
                backend.writeLiveAlsaControl(
                    cardId = cardId,
                    controlId = -1,
                    controlName = ac.control,
                    value = targetVal,
                )
            }
        }

        // 8. Persist active config, Integrity Guard manifest & audit journal
        onStage(TransactionStage.FINALIZING)
        saveActiveConfig(backend, plan.targetConfig)

        val hotMountedPaths = if (hotRestartAudio) {
            when (mountEnv.strategy) {
                MountStrategy.NOMOUNT_VFS, MountStrategy.BIND_FALLBACK ->
                    plan.targetState.files.values.filter { !it.isBinary }.mapTo(HashSet()) { it.originalPath }
                MountStrategy.MAGISK_NATIVE ->
                    plan.targetState.files.values.filter { !it.isBinary && it.isExtraPartition }.mapTo(HashSet()) { it.originalPath }
                MountStrategy.METAMODULE ->
                    emptySet()
            }
        } else {
            emptySet()
        }
        val romFp = backend.getProp("ro.build.fingerprint").ifBlank { meta.romFingerprint }
        if (romFp.isNotBlank() && meta.romFingerprint.isBlank()) {
            meta.romFingerprint = romFp
            baselineStore.saveMeta(backend, meta)
        }
        integrityGuard.captureAndSaveManifest(
            backend = backend,
            activeConfig = plan.targetConfig,
            synthesizedState = plan.targetState,
            hotMountedPaths = hotMountedPaths,
            romFingerprint = romFp,
            nowMillis = nowMillis,
        )

        val detail = AuditTransactionDetail(
            id = 0L,
            timestampMillis = nowMillis,
            trigger = trigger,
            summary = summary,
            previousConfigJson = json.encodeToString(TweakConfig.serializer(), plan.previousConfig),
            appliedConfigJson = json.encodeToString(TweakConfig.serializer(), plan.targetConfig),
            requiresReboot = plan.requiresReboot,
            fileChanges = plan.fileChanges,
            propChanges = resolvedPropChanges,
            alsaChanges = resolvedAlsaChanges,
            sysfsChanges = resolvedSysfsChanges,
            packageChanges = resolvedPkgChanges,
            warnings = plan.warnings,
        )

        val insertedId = auditRecorder?.insert(detail) ?: 0L
        val savedDetail = detail.copy(id = insertedId)
        baselineStore.appendJournalMirror(backend, savedDetail)

        return ExecutionResult(success = true, transaction = savedDetail)
    }
}
