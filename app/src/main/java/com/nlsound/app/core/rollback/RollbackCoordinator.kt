package com.nlsound.app.core.rollback

import com.nlsound.app.core.engine.CompanionModuleManager
import com.nlsound.app.core.engine.PatchPlanner
import com.nlsound.app.core.engine.TweakConfig
import com.nlsound.app.core.hardware.DeviceHardwareProfile
import com.nlsound.app.core.hardware.DeviceProfilesCatalog
import com.nlsound.app.core.root.RootShell
import com.nlsound.app.core.root.shellQuote
import kotlinx.serialization.json.Json

class RollbackCoordinator(
    private val auditDao: AuditDao?,
    private val planner: PatchPlanner = PatchPlanner(),
    private val executor: TransactionExecutor,
    private val baselineStore: BaselineStore = BaselineStore(),
    private val companionManager: CompanionModuleManager = CompanionModuleManager(),
    private val json: Json = AuditMapper.json,
) {

    /**
     * Reverts the system to the exact configuration active BEFORE [transaction] was applied.
     */
    suspend fun undoTransaction(
        shell: RootShell,
        hw: DeviceHardwareProfile,
        catalog: DeviceProfilesCatalog,
        transaction: AuditTransactionDetail,
        hotRestartAudio: Boolean = true,
    ): ExecutionResult {
        val targetConfig = runCatching {
            json.decodeFromString(TweakConfig.serializer(), transaction.previousConfigJson)
        }.getOrDefault(TweakConfig())

        val currentConfig = executor.loadActiveConfig(shell)
        val plan = planner.buildPlan(shell, hw, catalog, currentConfig, targetConfig)
        return executor.execute(
            shell = shell,
            plan = plan,
            trigger = TransactionTrigger.ROLLBACK,
            summary = "Undo #${transaction.id}: ${transaction.summary}",
            hotRestartAudio = hotRestartAudio,
        )
    }

    /**
     * Restores the system to the exact configuration state recorded IN [transaction].
     */
    suspend fun restoreToTransactionState(
        shell: RootShell,
        hw: DeviceHardwareProfile,
        catalog: DeviceProfilesCatalog,
        transaction: AuditTransactionDetail,
        hotRestartAudio: Boolean = true,
    ): ExecutionResult {
        val targetConfig = runCatching {
            json.decodeFromString(TweakConfig.serializer(), transaction.appliedConfigJson)
        }.getOrDefault(TweakConfig())

        val currentConfig = executor.loadActiveConfig(shell)
        val plan = planner.buildPlan(shell, hw, catalog, currentConfig, targetConfig)
        return executor.execute(
            shell = shell,
            plan = plan,
            trigger = TransactionTrigger.ROLLBACK,
            summary = "Restore state #${transaction.id}: ${transaction.summary}",
            hotRestartAudio = hotRestartAudio,
        )
    }

    /**
     * Full Stock Restore:
     * 1. Unmounts all active NLSound overlays and clears/disables companion module.
     * 2. Restores or deletes every persist.* property recorded in BaselineStore.
     * 3. Re-enables every package originally enabled before NLSound disabled it.
     * 4. Restores original sysfs and ALSA values from baseline.
     * 5. Restarts audio stack and logs a FULL_STOCK_RESTORE transaction.
     */
    suspend fun fullStockRestore(
        shell: RootShell,
        hw: DeviceHardwareProfile,
        catalog: DeviceProfilesCatalog,
        nowMillis: Long = System.currentTimeMillis(),
    ): ExecutionResult {
        if (shell.isReadOnlyDemo) {
            return ExecutionResult(false, errorMessage = "Preview mode: root access required.")
        }

        val currentConfig = executor.loadActiveConfig(shell)
        val stockConfig = TweakConfig()
        val plan = planner.buildPlan(shell, hw, catalog, currentConfig, stockConfig)
        val meta = baselineStore.loadMeta(shell)

        // 1. Clear companion module overlays & mounts
        companionManager.clearAllOverlaysAndDisable(shell)

        // 2. Restore every persist.* prop tracked in baseline
        val restoredProps = mutableListOf<PropChangeRecord>()
        for ((key, origVal) in meta.originalProps) {
            if (key.startsWith("persist.")) {
                val cur = shell.getProp(key).takeIf { it.isNotEmpty() }
                if (origVal == null) {
                    shell.deleteProp(key)
                } else {
                    shell.setPersistProp(key, origVal)
                }
                if (cur != origVal) {
                    restoredProps += PropChangeRecord(
                        key = key,
                        beforeValue = cur,
                        afterValue = origVal,
                        isPersist = true,
                        requiresReboot = false,
                    )
                }
            }
        }
        // Also record non-persist props removed from system.prop
        for (pc in plan.propChanges) {
            if (!pc.isPersist) {
                restoredProps += pc
            }
        }

        // 3. Re-enable packages disabled by us
        val restoredPkgs = mutableListOf<PackageChangeRecord>()
        for (pkg in meta.disabledByUsPackages.toList()) {
            if (pkg in meta.originallyEnabledPackages) {
                shell.exec("pm enable ${shellQuote(pkg)} >/dev/null 2>&1 || true")
                restoredPkgs += PackageChangeRecord(
                    packageName = pkg,
                    wasEnabledBefore = false,
                    disabledAfter = false,
                )
            }
        }
        meta.disabledByUsPackages.clear()

        // 4. Restore sysfs baseline
        val restoredSysfs = mutableListOf<SysfsChangeRecord>()
        for ((path, origVal) in meta.originalSysfs) {
            if (origVal != null) {
                shell.exec("[ -f ${shellQuote(path)} ] && echo ${shellQuote(origVal)} > ${shellQuote(path)} 2>/dev/null || true")
                restoredSysfs += SysfsChangeRecord(path = path, beforeValue = null, afterValue = origVal)
            }
        }

        // 5. Restart audio stack then restore ALSA baseline controls
        companionManager.restartAudioStack(shell)
        val restoredAlsa = mutableListOf<AlsaChangeRecord>()
        if (meta.originalAlsa.isNotEmpty()) {
            val tm = shellQuote(shell.tinymixPath)
            val cmds = meta.originalAlsa.entries.mapNotNull { (ctrl, origVal) ->
                if (origVal.isNullOrBlank()) return@mapNotNull null
                restoredAlsa += AlsaChangeRecord(control = ctrl, beforeValue = null, afterValue = origVal)
                val valArgs = origVal.trim().split(Regex("\\s+")).joinToString(" ") { shellQuote(it) }
                "$tm set ${shellQuote(ctrl)} $valArgs 2>/dev/null || true"
            }
            if (cmds.isNotEmpty()) shell.execLines(cmds)
        }

        baselineStore.saveMeta(shell, meta)
        executor.saveActiveConfig(shell, stockConfig)

        val detail = AuditTransactionDetail(
            id = 0L,
            timestampMillis = nowMillis,
            trigger = TransactionTrigger.FULL_STOCK_RESTORE,
            summary = "Full stock restore",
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
        val insertedId = auditDao?.insert(AuditMapper.toEntity(detail)) ?: 0L
        val saved = detail.copy(id = insertedId)
        baselineStore.appendJournalMirror(shell, saved)

        return ExecutionResult(success = true, transaction = saved)
    }
}
