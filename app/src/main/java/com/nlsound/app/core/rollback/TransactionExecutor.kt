package com.nlsound.app.core.rollback

import com.nlsound.app.core.engine.CompanionModuleManager
import com.nlsound.app.core.engine.PatchPlan
import com.nlsound.app.core.engine.TweakConfig
import com.nlsound.app.core.root.RootPaths
import com.nlsound.app.core.root.RootShell
import com.nlsound.app.core.root.shellQuote
import kotlinx.serialization.json.Json

data class ExecutionResult(
    val success: Boolean,
    val transaction: AuditTransactionDetail? = null,
    val errorMessage: String? = null,
)

class TransactionExecutor(
    private val auditDao: AuditDao?,
    private val baselineStore: BaselineStore = BaselineStore(),
    private val companionManager: CompanionModuleManager = CompanionModuleManager(),
    private val json: Json = AuditMapper.json,
) {

    suspend fun loadActiveConfig(shell: RootShell): TweakConfig {
        if (shell.isReadOnlyDemo) return TweakConfig()
        val raw = shell.readText(RootPaths.ACTIVE_CONFIG_FILE) ?: return TweakConfig()
        return runCatching {
            json.decodeFromString(TweakConfig.serializer(), raw)
        }.getOrDefault(TweakConfig())
    }

    suspend fun saveActiveConfig(shell: RootShell, config: TweakConfig) {
        if (shell.isReadOnlyDemo) return
        shell.mkdirs(RootPaths.STATE_DIR)
        shell.writeText(
            RootPaths.ACTIVE_CONFIG_FILE,
            json.encodeToString(TweakConfig.serializer(), config),
            "0600",
        )
    }

    suspend fun execute(
        shell: RootShell,
        plan: PatchPlan,
        trigger: TransactionTrigger,
        summary: String,
        hotRestartAudio: Boolean = false,
        nowMillis: Long = System.currentTimeMillis(),
    ): ExecutionResult {
        if (shell.isReadOnlyDemo) {
            return ExecutionResult(false, errorMessage = "Preview mode: root access required to apply changes.")
        }

        val meta = baselineStore.loadMeta(shell)

        // 1. Capture pristine stock originals BEFORE mutating anything
        for (fc in plan.fileChanges) {
            if (fc.action != "REMOVED_OVERLAY") {
                baselineStore.readPristineOriginalBytes(
                    shell = shell,
                    systemPath = fc.originalPath,
                    captureIfMissing = true,
                    meta = meta,
                )
            }
        }

        val resolvedPropChanges = mutableListOf<PropChangeRecord>()
        for (pc in plan.propChanges) {
            val stockVal = baselineStore.ensurePropBaseline(shell, pc.key, meta)
            resolvedPropChanges += pc.copy(beforeValue = pc.beforeValue ?: stockVal)
        }

        val resolvedSysfsChanges = mutableListOf<SysfsChangeRecord>()
        for (sc in plan.sysfsChanges) {
            val stockVal = baselineStore.ensureSysfsBaseline(shell, sc.path, meta)
            resolvedSysfsChanges += sc.copy(beforeValue = sc.beforeValue ?: stockVal)
        }

        // Capture live ALSA values before first modification
        val liveAlsaSnapshot = if (plan.alsaChanges.isNotEmpty()) {
            readCurrentAlsaMap(shell)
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

        val resolvedPkgChanges = mutableListOf<PackageChangeRecord>()
        for (pk in plan.packageChanges) {
            val currentlyEnabled = baselineStore.isPackageCurrentlyEnabled(shell, pk.packageName)
            if (pk.disabledAfter) {
                if (currentlyEnabled) {
                    meta.originallyEnabledPackages.add(pk.packageName)
                    meta.disabledByUsPackages.add(pk.packageName)
                    resolvedPkgChanges += PackageChangeRecord(
                        packageName = pk.packageName,
                        wasEnabledBefore = true,
                        disabledAfter = true,
                    )
                }
            } else {
                val shouldReEnable = pk.packageName in meta.disabledByUsPackages &&
                    pk.packageName in meta.originallyEnabledPackages
                if (shouldReEnable) {
                    meta.disabledByUsPackages.remove(pk.packageName)
                    resolvedPkgChanges += PackageChangeRecord(
                        packageName = pk.packageName,
                        wasEnabledBefore = false,
                        disabledAfter = false,
                    )
                }
            }
        }

        baselineStore.saveMeta(shell, meta)

        // 2. Stage companion module overlays and scripts
        val deployed = companionManager.deploySynthesizedState(
            shell = shell,
            state = plan.targetState,
            removedOverlayPaths = plan.removedOverlayPaths,
            hotBindMountXml = hotRestartAudio,
        )
        if (!deployed) {
            return ExecutionResult(false, errorMessage = "Failed to stage companion module files.")
        }

        // 3. Reconcile persist.* props immediately so removals take effect cleanly
        for (pc in resolvedPropChanges) {
            if (pc.isPersist) {
                if (pc.afterValue != null) {
                    shell.setPersistProp(pc.key, pc.afterValue)
                } else {
                    val stockVal = meta.originalProps[pc.key]
                    if (stockVal == null) {
                        shell.deleteProp(pc.key)
                    } else {
                        shell.setPersistProp(pc.key, stockVal)
                    }
                }
            }
        }

        // 4. Apply live sysfs writes (or restore stock sysfs on removal)
        for (sc in resolvedSysfsChanges) {
            val targetVal = sc.afterValue ?: meta.originalSysfs[sc.path]
            if (targetVal != null) {
                shell.exec("[ -f ${shellQuote(sc.path)} ] && echo ${shellQuote(targetVal)} > ${shellQuote(sc.path)} 2>/dev/null || true")
            }
        }

        // 5. Apply package disable/enable strictly for tracked packages
        for (pk in resolvedPkgChanges) {
            if (pk.disabledAfter) {
                shell.exec("pm disable ${shellQuote(pk.packageName)} >/dev/null 2>&1 || true")
            } else {
                shell.exec("pm enable ${shellQuote(pk.packageName)} >/dev/null 2>&1 || true")
            }
        }

        // 6. Optional audio stack hot restart
        if (hotRestartAudio) {
            companionManager.restartAudioStack(shell)
        }

        // 7. Apply live ALSA tinymix controls (after audio restart so values persist in HAL)
        if (resolvedAlsaChanges.isNotEmpty()) {
            val tm = shellQuote(shell.tinymixPath)
            val cmds = resolvedAlsaChanges.mapNotNull { ac ->
                val targetVal = ac.afterValue ?: meta.originalAlsa[ac.control] ?: return@mapNotNull null
                val valArgs = targetVal.trim().split(Regex("\\s+")).joinToString(" ") { shellQuote(it) }
                "$tm set ${shellQuote(ac.control)} $valArgs 2>/dev/null || true"
            }
            if (cmds.isNotEmpty()) {
                shell.execLines(cmds)
            }
        }

        // 8. Persist active config & audit record (Room + JSONL mirror)
        saveActiveConfig(shell, plan.targetConfig)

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

        val insertedId = auditDao?.insert(AuditMapper.toEntity(detail)) ?: 0L
        val savedDetail = detail.copy(id = insertedId)
        baselineStore.appendJournalMirror(shell, savedDetail)

        return ExecutionResult(success = true, transaction = savedDetail)
    }

    private suspend fun readCurrentAlsaMap(shell: RootShell): Map<String, String> {
        val tm = shellQuote(shell.tinymixPath)
        val res = shell.exec("$tm -t contents 2>/dev/null || $tm contents 2>/dev/null")
        if (!res.isSuccess || res.stdout.isEmpty()) return emptyMap()
        val result = mutableMapOf<String, String>()
        for (line in res.stdout) {
            val parts = line.split('\t')
            if (parts.size >= 5) {
                val ctrl = parts[3].trim()
                val rawVal = if (parts.size >= 6 && parts[4].trim().all { it.isDigit() }) {
                    parts[5]
                } else {
                    parts[4]
                }
                val clean = rawVal.substringBefore('(').trim()
                if (ctrl.isNotEmpty() && clean.isNotEmpty()) {
                    // For ENUM controls pick active '>' token
                    val active = if (clean.contains('>')) {
                        clean.substringAfterLast('>').trim().split(',', ' ').firstOrNull().orEmpty()
                    } else {
                        clean
                    }
                    result[ctrl] = active
                }
            }
        }
        return result
    }
}
