package com.nlsound.core.root

import com.nlsound.core.audio.AlsaChangeRecord
import com.nlsound.core.audio.AuditTransactionDetail
import com.nlsound.core.audio.DeviceHardwareProfile
import com.nlsound.core.audio.PackageChangeRecord
import com.nlsound.core.audio.PatchPlanner
import com.nlsound.core.audio.PropChangeRecord
import com.nlsound.core.audio.SysfsChangeRecord
import com.nlsound.core.audio.TransactionTrigger
import com.nlsound.core.audio.TweakConfig
import kotlinx.serialization.json.Json

/**
 * Unified Rollback & Full Stock Restore coordinator handling BOTH System Audio tweaks
 * AND Dolby Atmos DAX3 overlays in a single consistent recovery flow.
 */
class RollbackCoordinator(
    private val auditRecorder: AuditTransactionRecorder? = null,
    private val planner: PatchPlanner = PatchPlanner(),
    private val executor: TransactionExecutor,
    private val baselineStore: BaselineStore = BaselineStore(),
    private val companionManager: UnifiedCompanionModuleManager = UnifiedCompanionModuleManager(),
    private val json: Json = Json { ignoreUnknownKeys = true; encodeDefaults = true },
) {

    suspend fun undoTransaction(
        backend: RootBackend,
        hw: DeviceHardwareProfile,
        transaction: AuditTransactionDetail,
        expertMode: Boolean = true,
        hotRestartAudio: Boolean = true,
    ): ExecutionResult {
        val targetConfig = runCatching {
            json.decodeFromString(TweakConfig.serializer(), transaction.previousConfigJson)
        }.getOrDefault(TweakConfig())

        return executeConfigTransition(
            backend = backend,
            hw = hw,
            targetConfig = targetConfig,
            expertMode = expertMode,
            summary = "Undo #${transaction.id}: ${transaction.summary}",
            hotRestartAudio = hotRestartAudio,
        )
    }

    suspend fun restoreToTransactionState(
        backend: RootBackend,
        hw: DeviceHardwareProfile,
        transaction: AuditTransactionDetail,
        expertMode: Boolean = true,
        hotRestartAudio: Boolean = true,
    ): ExecutionResult {
        val targetConfig = runCatching {
            json.decodeFromString(TweakConfig.serializer(), transaction.appliedConfigJson)
        }.getOrDefault(TweakConfig())

        return executeConfigTransition(
            backend = backend,
            hw = hw,
            targetConfig = targetConfig,
            expertMode = expertMode,
            summary = "Restore #${transaction.id}: ${transaction.summary}",
            hotRestartAudio = hotRestartAudio,
        )
    }

    private suspend fun executeConfigTransition(
        backend: RootBackend,
        hw: DeviceHardwareProfile,
        targetConfig: TweakConfig,
        expertMode: Boolean,
        summary: String,
        hotRestartAudio: Boolean,
    ): ExecutionResult {
        val currentConfig = executor.loadActiveConfig(backend)
        val meta = baselineStore.loadMeta(backend)
        val mountEnv = backend.detectMountEnvironment()
        val plan = planner.buildPlan(
            hw = hw,
            previousConfig = currentConfig,
            targetConfig = targetConfig,
            baselineMeta = meta,
            expertMode = expertMode,
            stockReader = { path -> baselineStore.readPristineOriginalBytes(backend, path, captureIfMissing = false) },
            sysfsReader = { path -> backend.readText(path) },
            mountEnv = mountEnv,
        )
        val effectiveHotRestart = hotRestartAudio &&
            (mountEnv.supportsHotApplyXml || mountEnv.allowsLiveBindMount || plan.fileChanges.isEmpty())
        return executor.execute(
            backend = backend,
            plan = plan,
            trigger = TransactionTrigger.ROLLBACK,
            summary = summary,
            hotRestartAudio = effectiveHotRestart,
        )
    }

    /**
     * Unified Full Stock Restore:
     * 1. Clears & disables `/data/adb/modules/nlsound_engine` (both System Audio AND Dolby Atmos overlays).
     * 2. Restores or deletes every tracked `persist.*` prop.
     * 3. Re-enables every audio effect package disabled by NLSound.
     * 4. Restores original sysfs and ALSA values from baseline.
     * 5. Restarts audio stack and logs a `FULL_STOCK_RESTORE` transaction.
     */
    suspend fun fullStockRestore(
        backend: RootBackend,
        hw: DeviceHardwareProfile,
        nowMillis: Long = System.currentTimeMillis(),
    ): ExecutionResult {
        val currentConfig = executor.loadActiveConfig(backend)
        val stockConfig = TweakConfig()
        val meta = baselineStore.loadMeta(backend)
        val mountEnv = backend.detectMountEnvironment()
        val plan = planner.buildPlan(
            hw = hw,
            previousConfig = currentConfig,
            targetConfig = stockConfig,
            baselineMeta = meta,
            expertMode = true,
            stockReader = { path -> baselineStore.readPristineOriginalBytes(backend, path, captureIfMissing = false) },
            sysfsReader = { path -> backend.readText(path) },
            mountEnv = mountEnv,
        )

        companionManager.clearAllOverlaysAndDisable(backend)

        val restoredProps = mutableListOf<PropChangeRecord>()
        for ((key, origVal) in meta.originalProps) {
            if (key.startsWith("persist.")) {
                val cur = backend.getProp(key).takeIf { it.isNotEmpty() }
                if (origVal == null) backend.deleteProp(key) else backend.setPersistProp(key, origVal)
                if (cur != origVal) {
                    restoredProps += PropChangeRecord(key, cur, origVal, isPersist = true, requiresReboot = false)
                }
            }
        }
        for (pc in plan.propChanges) {
            if (!pc.isPersist) restoredProps += pc
        }

        val restoredPkgs = mutableListOf<PackageChangeRecord>()
        for (pkg in meta.disabledByUsPackages.toList()) {
            if (pkg in meta.originallyEnabledPackages) {
                backend.exec("pm enable ${shellQuote(pkg)} >/dev/null 2>&1 || true")
                restoredPkgs += PackageChangeRecord(pkg, wasEnabledBefore = false, disabledAfter = false)
            }
        }
        meta.disabledByUsPackages.clear()

        val restoredSysfs = mutableListOf<SysfsChangeRecord>()
        for ((path, origVal) in meta.originalSysfs) {
            if (origVal != null) {
                backend.exec("[ -f ${shellQuote(path)} ] && echo ${shellQuote(origVal)} > ${shellQuote(path)} 2>/dev/null || true")
                restoredSysfs += SysfsChangeRecord(path, null, origVal)
            }
        }

        companionManager.restartAudioStack(backend)
        val restoredAlsa = mutableListOf<AlsaChangeRecord>()
        if (meta.originalAlsa.isNotEmpty()) {
            val tm = shellQuote(backend.tinymixPath)
            val cmds = meta.originalAlsa.entries.mapNotNull { (ctrl, origVal) ->
                if (origVal.isNullOrBlank()) return@mapNotNull null
                restoredAlsa += AlsaChangeRecord(ctrl, null, origVal)
                val valArgs = origVal.trim().split(Regex("\\s+")).joinToString(" ") { shellQuote(it) }
                "$tm set ${shellQuote(ctrl)} $valArgs 2>/dev/null || true"
            }
            if (cmds.isNotEmpty()) backend.execLines(cmds)
        }

        baselineStore.saveMeta(backend, meta)
        executor.saveActiveConfig(backend, stockConfig)
        backend.deleteRecursive(RootPaths.INTEGRITY_MANIFEST_FILE)
        backend.deleteRecursive(RootPaths.INTEGRITY_TSV_FILE)
        backend.deleteRecursive(RootPaths.INTEGRITY_FORCE_PRIORITY_FILE)
        backend.deleteRecursive(RootPaths.INTEGRITY_BOOT_ALERT_FILE)

        val detail = AuditTransactionDetail(
            id = 0L,
            timestampMillis = nowMillis,
            trigger = TransactionTrigger.FULL_STOCK_RESTORE,
            summary = "Full stock restore (System + Dolby)",
            previousConfigJson = json.encodeToString(TweakConfig.serializer(), currentConfig),
            appliedConfigJson = json.encodeToString(TweakConfig.serializer(), stockConfig),
            requiresReboot = plan.requiresReboot || restoredProps.any { it.requiresReboot },
            fileChanges = plan.fileChanges,
            propChanges = restoredProps,
            alsaChanges = restoredAlsa,
            sysfsChanges = restoredSysfs,
            packageChanges = restoredPkgs,
            warnings = emptyList(),
        )
        val insertedId = auditRecorder?.insert(detail) ?: 0L
        val saved = detail.copy(id = insertedId)
        baselineStore.appendJournalMirror(backend, saved)

        return ExecutionResult(success = true, transaction = saved)
    }

    /**
     * Complete clean wipe for fresh reinstalls, ROM updates, or metamodule migrations:
     * 1. Runs [fullStockRestore] to cleanly remove NoMount rules, bind-mounts, persist props,
     *    ALSA overrides, sysfs values, and re-enable any disabled packages.
     * 2. Permanently deletes `/data/adb/modules/nlsound_engine`, `/data/adb/modules_update/nlsound_engine`,
     *    and `/data/adb/nlsound_state` (baseline originals, caches, mount_mode.conf, manifests).
     *    User-exported JSON profiles in shared storage are never touched.
     */
    suspend fun fullCleanWipe(
        backend: RootBackend,
        hw: DeviceHardwareProfile,
        nowMillis: Long = System.currentTimeMillis(),
    ): ExecutionResult {
        val base = fullStockRestore(backend = backend, hw = hw, nowMillis = nowMillis)
        backend.deleteRecursive(RootPaths.COMPANION_DIR)
        backend.deleteRecursive("/data/adb/modules_update/${RootPaths.COMPANION_MODULE_ID}")
        backend.deleteRecursive(RootPaths.STATE_DIR)
        val tx = base.transaction?.copy(
            summary = "Full clean wipe (module + state cache)",
            requiresReboot = true,
        )
        return base.copy(transaction = tx)
    }
}
