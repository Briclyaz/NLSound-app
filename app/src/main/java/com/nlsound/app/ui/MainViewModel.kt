package com.nlsound.app.ui

import android.app.Application
import android.app.LocaleManager
import android.os.LocaleList
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nlsound.app.AppContainer
import com.nlsound.app.NLSoundApplication
import com.nlsound.app.core.diagnostics.DiagnosticsSnapshot
import com.nlsound.app.core.engine.AcdbModeOption
import com.nlsound.app.core.engine.CuratedPresets
import com.nlsound.app.core.engine.PatchPlan
import com.nlsound.app.core.engine.PresetId
import com.nlsound.app.core.engine.TweakConfig
import com.nlsound.app.core.hardware.DeviceHardwareProfile
import com.nlsound.app.core.hardware.DeviceProfilesCatalog
import com.nlsound.app.core.migration.LegacySettingsImporter
import com.nlsound.app.core.migration.ProfileSerializer
import com.nlsound.app.core.patcher.AudioPatchFunctions
import com.nlsound.app.core.rollback.AuditMapper
import com.nlsound.app.core.rollback.AuditTransactionDetail
import com.nlsound.app.core.rollback.BaselineSnapshotMeta
import com.nlsound.app.core.rollback.PublicBackupStatus
import com.nlsound.app.core.rollback.TransactionTrigger
import com.nlsound.app.core.root.RootEnvironment
import com.nlsound.app.core.root.RootPaths
import com.nlsound.app.core.root.RootShell
import com.nlsound.app.ui.theme.RefreshRateMode
import com.nlsound.app.ui.theme.ThemeMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

enum class RootGateStatus {
    CHECKING,
    GRANTED,
    DENIED,
    DEMO_PREVIEW,
}

enum class SplashStage(val progress: Float) {
    CHECKING_ROOT(0.20f),
    CONNECTING_SERVICE(0.45f),
    SCANNING_HARDWARE(0.75f),
    LOADING_CONFIG(0.92f),
    READY(1.0f),
}

data class PendingBackupPrompt(
    val plan: PatchPlan,
    val filePaths: List<String>,
    val summary: String,
    val trigger: TransactionTrigger,
    val hotRestartAudio: Boolean,
    val isUsbMicAction: Boolean = false,
    val usbMicTargetValue: Boolean = false,
    val isRunningBackup: Boolean = false,
    val completedFiles: Int = 0,
    val totalFiles: Int = filePaths.size,
    val currentFilePath: String = "",
    val errorMessage: String? = null,
)

data class AppUiState(
    val rootGate: RootGateStatus = RootGateStatus.CHECKING,
    val splashStage: SplashStage = SplashStage.CHECKING_ROOT,
    val isBootstrapping: Boolean = true,
    val rootEnv: RootEnvironment = RootEnvironment(isRootGranted = false),
    val hardware: DeviceHardwareProfile = DeviceHardwareProfile(),
    val appliedConfig: TweakConfig = TweakConfig(),
    val draftConfig: TweakConfig = TweakConfig(),
    val livePlan: PatchPlan? = null,
    val isComputingLivePlan: Boolean = false,
    val pendingPlan: PatchPlan? = null,
    val backupPrompt: PendingBackupPrompt? = null,
    val backupStatus: PublicBackupStatus = PublicBackupStatus(),
    val isScanning: Boolean = false,
    val isBuildingPlan: Boolean = false,
    val isApplying: Boolean = false,
    val pendingTrigger: TransactionTrigger = TransactionTrigger.MANUAL,
    val pendingSummary: String = "",
    val needsRebootBanner: Boolean = false,
    val diagnostics: DiagnosticsSnapshot = DiagnosticsSnapshot(),
    val isRefreshingDiag: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val useDynamicColor: Boolean = false,
    val refreshRateMode: RefreshRateMode = RefreshRateMode.MAX_HIGH,
    val maxDisplayRefreshHz: Int = 60,
    val appLanguageTag: String = "", // "" = system, "en", "ru"
    val lastSupportArchive: File? = null,
    val snackbarMessage: String? = null,
) {
    val pendingChangesCount: Int
        get() = draftConfig.diffCountFrom(appliedConfig)
}

private sealed class CachedStockFile {
    class Present(val bytes: ByteArray) : CachedStockFile()
    data object Missing : CachedStockFile()
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val container: AppContainer = (application as NLSoundApplication).container

    private val _uiState = MutableStateFlow(loadInitialUiState())
    val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()

    val history: StateFlow<List<AuditTransactionDetail>> = container.auditDao.observeAll()
        .map { list -> list.map(AuditMapper::toDetail) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val activeShell: RootShell
        get() = if (_uiState.value.rootGate == RootGateStatus.GRANTED) {
            container.liveShell
        } else {
            container.demoShell
        }

    // In-memory stock file cache powering instant real-time diff calculation while editing
    private val stockFileCache = ConcurrentHashMap<String, CachedStockFile>()

    @Volatile
    private var cachedBaselineMeta: BaselineSnapshotMeta? = null

    @Volatile
    private var cachedCatalog: DeviceProfilesCatalog? = null

    private var livePlanJob: Job? = null

    init {
        checkRootAndBootstrap()
    }

    private fun clearPreviewCaches() {
        stockFileCache.clear()
        cachedBaselineMeta = null
        cachedCatalog = null
    }

    private suspend fun getOrLoadCatalog(): DeviceProfilesCatalog {
        cachedCatalog?.let { return it }
        val loaded = withContext(Dispatchers.IO) { container.profileRepository.loadProfiles() }
        cachedCatalog = loaded
        return loaded
    }

    private suspend fun getOrLoadBaselineMeta(shell: RootShell): BaselineSnapshotMeta {
        cachedBaselineMeta?.let { return it }
        val loaded = withContext(Dispatchers.IO) { container.baselineStore.loadMeta(shell) }
        cachedBaselineMeta = loaded
        return loaded
    }

    private suspend fun readCachedStockBytes(
        shell: RootShell,
        meta: BaselineSnapshotMeta,
        path: String,
    ): ByteArray? {
        stockFileCache[path]?.let { entry ->
            return when (entry) {
                is CachedStockFile.Present -> entry.bytes
                CachedStockFile.Missing -> null
            }
        }
        val bytes = withContext(Dispatchers.IO) {
            container.baselineStore.readPristineOriginalBytes(
                shell = shell,
                systemPath = path,
                captureIfMissing = false,
                meta = meta,
            )
        }
        stockFileCache[path] = if (bytes != null) {
            CachedStockFile.Present(bytes)
        } else {
            CachedStockFile.Missing
        }
        return bytes
    }

    private fun scheduleLivePlanRecalc() {
        livePlanJob?.cancel()
        val snapshot = _uiState.value
        if (snapshot.draftConfig == snapshot.appliedConfig) {
            _uiState.update { it.copy(livePlan = null, isComputingLivePlan = false) }
            return
        }
        livePlanJob = viewModelScope.launch {
            _uiState.update { it.copy(isComputingLivePlan = true) }
            delay(45L)
            try {
                val plan = buildCachedPlan(
                    previousConfig = snapshot.appliedConfig,
                    targetConfig = snapshot.draftConfig,
                    hw = snapshot.hardware,
                    shell = activeShell,
                )
                _uiState.update { cur ->
                    if (cur.draftConfig == snapshot.draftConfig && cur.appliedConfig == snapshot.appliedConfig) {
                        cur.copy(livePlan = plan, isComputingLivePlan = false)
                    } else {
                        cur
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                _uiState.update { it.copy(isComputingLivePlan = false) }
            }
        }
    }

    private suspend fun buildCachedPlan(
        previousConfig: TweakConfig,
        targetConfig: TweakConfig,
        hw: DeviceHardwareProfile,
        shell: RootShell,
        prePatchedAcdbFiles: Map<String, ByteArray> = emptyMap(),
    ): PatchPlan = withContext(Dispatchers.Default) {
        val catalog = getOrLoadCatalog()
        val meta = getOrLoadBaselineMeta(shell)
        container.patchPlanner.buildPlan(
            shell = shell,
            hw = hw,
            catalog = catalog,
            previousConfig = previousConfig,
            targetConfig = targetConfig,
            prePatchedAcdbFiles = prePatchedAcdbFiles,
            stockReader = { path -> readCachedStockBytes(shell, meta, path) },
            cachedMeta = meta,
        )
    }

    /**
     * Computes a real-time isolated diff for a single tweak editor sheet using the warm cache.
     */
    suspend fun previewTweakDelta(
        previousConfig: TweakConfig,
        targetConfig: TweakConfig,
    ): PatchPlan {
        val state = _uiState.value
        return buildCachedPlan(
            previousConfig = previousConfig.sanitizedForHardware(state.hardware),
            targetConfig = targetConfig.sanitizedForHardware(state.hardware),
            hw = state.hardware,
            shell = activeShell,
        )
    }

    private fun loadInitialUiState(): AppUiState {
        val prefs = container.prefs
        val themeStr = prefs.getString("theme_mode", ThemeMode.SYSTEM.name) ?: ThemeMode.SYSTEM.name
        val themeMode = runCatching { ThemeMode.valueOf(themeStr) }.getOrDefault(ThemeMode.SYSTEM)
        val dynamic = prefs.getBoolean("dynamic_color", false)
        val rrStr = prefs.getString("refresh_rate_mode", RefreshRateMode.MAX_HIGH.name) ?: RefreshRateMode.MAX_HIGH.name
        val refreshRateMode = runCatching { RefreshRateMode.valueOf(rrStr) }.getOrDefault(RefreshRateMode.MAX_HIGH)
        val localeMgr = getApplication<Application>().getSystemService(LocaleManager::class.java)
        val langTag = localeMgr?.applicationLocales?.takeIf { !it.isEmpty }?.get(0)?.language.orEmpty()
        return AppUiState(
            themeMode = themeMode,
            useDynamicColor = dynamic,
            refreshRateMode = refreshRateMode,
            appLanguageTag = langTag,
        )
    }

    fun checkRootAndBootstrap() {
        clearPreviewCaches()
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    rootGate = RootGateStatus.CHECKING,
                    splashStage = SplashStage.CHECKING_ROOT,
                    isBootstrapping = true,
                    isScanning = true,
                    livePlan = null,
                    pendingPlan = null,
                )
            }
            val granted = container.rootDetector.checkRootGranted()
            if (!granted) {
                _uiState.update {
                    it.copy(
                        rootGate = RootGateStatus.DENIED,
                        splashStage = SplashStage.READY,
                        isBootstrapping = false,
                        isScanning = false,
                    )
                }
                return@launch
            }

            _uiState.update { it.copy(splashStage = SplashStage.CONNECTING_SERVICE) }
            container.liveShell.bindServiceIfAvailable()

            _uiState.update {
                it.copy(
                    rootGate = RootGateStatus.GRANTED,
                    splashStage = SplashStage.SCANNING_HARDWARE,
                )
            }

            val env = container.rootDetector.inspect(container.liveShell)
            val hw = container.hardwareScanner.scan(container.liveShell)

            _uiState.update { it.copy(splashStage = SplashStage.LOADING_CONFIG) }
            val activeCfg = container.transactionExecutor.loadActiveConfig(container.liveShell)
                .sanitizedForHardware(hw)
            val backupStatus = container.publicBackupManager.inspectStatus(container.liveShell)

            _uiState.update { state ->
                state.copy(
                    rootEnv = env,
                    hardware = hw,
                    appliedConfig = activeCfg,
                    draftConfig = activeCfg,
                    backupStatus = backupStatus,
                    splashStage = SplashStage.READY,
                    isBootstrapping = false,
                    isScanning = false,
                )
            }
        }
    }

    fun enterDemoPreview() {
        clearPreviewCaches()
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    rootGate = RootGateStatus.DEMO_PREVIEW,
                    splashStage = SplashStage.READY,
                    isBootstrapping = false,
                    livePlan = null,
                    pendingPlan = null,
                )
            }
            refreshSystemState()
        }
    }

    fun refreshSystemState() {
        clearPreviewCaches()
        viewModelScope.launch {
            _uiState.update { it.copy(isScanning = true) }
            val shell = activeShell
            val env = container.rootDetector.inspect(shell)
            val hw = container.hardwareScanner.scan(shell)
            val activeCfg = container.transactionExecutor.loadActiveConfig(shell).sanitizedForHardware(hw)
            val backupStatus = container.publicBackupManager.inspectStatus(shell)
            _uiState.update { state ->
                val keepDraft = state.pendingChangesCount > 0 && state.hardware.deviceCodename == hw.deviceCodename
                state.copy(
                    rootEnv = env,
                    hardware = hw,
                    appliedConfig = activeCfg,
                    draftConfig = if (keepDraft) state.draftConfig.sanitizedForHardware(hw) else activeCfg,
                    backupStatus = backupStatus,
                    isScanning = false,
                )
            }
            scheduleLivePlanRecalc()
        }
    }

    fun updateDraft(transform: (TweakConfig) -> TweakConfig) {
        _uiState.update { state ->
            val updated = transform(state.draftConfig).sanitizedForHardware(state.hardware)
            state.copy(
                draftConfig = updated,
                pendingTrigger = TransactionTrigger.MANUAL,
                pendingSummary = "",
            )
        }
        scheduleLivePlanRecalc()
    }

    fun discardDraft() {
        livePlanJob?.cancel()
        _uiState.update {
            it.copy(
                draftConfig = it.appliedConfig,
                livePlan = null,
                isComputingLivePlan = false,
                pendingPlan = null,
            )
        }
    }

    fun applyPresetToDraft(preset: PresetId, presetTitle: String, openInspector: Boolean = false) {
        _uiState.update { state ->
            val next = CuratedPresets.configFor(preset, state.hardware)
            state.copy(
                draftConfig = next,
                pendingTrigger = TransactionTrigger.PRESET,
                pendingSummary = "Preset: $presetTitle",
            )
        }
        scheduleLivePlanRecalc()
        if (openInspector) {
            openPlanPreview()
        }
    }

    fun openPlanPreview() {
        viewModelScope.launch {
            val state = _uiState.value
            val needsAcdbDownload = state.draftConfig.acdbMode == AcdbModeOption.PREPATCHED_GITHUB &&
                state.appliedConfig.acdbMode != AcdbModeOption.PREPATCHED_GITHUB

            // Fast path: reuse warm livePlan immediately if it matches current draft and needs no network fetch
            val existingLive = state.livePlan
            if (!needsAcdbDownload &&
                existingLive != null &&
                existingLive.previousConfig == state.appliedConfig &&
                existingLive.targetConfig == state.draftConfig
            ) {
                _uiState.update { it.copy(pendingPlan = existingLive, isBuildingPlan = false) }
                return@launch
            }

            _uiState.update { it.copy(isBuildingPlan = true) }
            val shell = activeShell

            var acdbEntries: Map<String, ByteArray> = emptyMap()
            if (needsAcdbDownload) {
                val acdbCatalog = container.profileRepository.loadAcdbCatalog()
                val res = container.gitHubFetcher.downloadPrePatchedAcdb(
                    state.hardware.deviceCodename,
                    acdbCatalog,
                )
                res.onSuccess { acdbEntries = it }
                    .onFailure { err ->
                        _uiState.update {
                            it.copy(
                                isBuildingPlan = false,
                                snackbarMessage = "ACDB download failed: ${err.message}",
                            )
                        }
                        return@launch
                    }
            }

            val plan = buildCachedPlan(
                previousConfig = state.appliedConfig,
                targetConfig = state.draftConfig,
                hw = state.hardware,
                shell = shell,
                prePatchedAcdbFiles = acdbEntries,
            )

            _uiState.update {
                it.copy(
                    livePlan = plan,
                    pendingPlan = plan,
                    isBuildingPlan = false,
                )
            }
        }
    }

    fun dismissPlanPreview() {
        _uiState.update { it.copy(pendingPlan = null) }
    }

    fun commitPendingPlan(hotRestartAudio: Boolean) {
        val state = _uiState.value
        val plan = state.pendingPlan ?: return
        if (state.rootGate != RootGateStatus.GRANTED) {
            _uiState.update {
                it.copy(
                    pendingPlan = null,
                    snackbarMessage = "Preview mode: root access required to apply changes.",
                )
            }
            return
        }

        val summary = state.pendingSummary.ifBlank {
            "Updated settings (${plan.fileChanges.size} files, ${plan.propChanges.size} props, ${plan.alsaChanges.size} ALSA)"
        }
        val filesToBackup = plan.fileChanges
            .filter { it.action != "REMOVED_OVERLAY" }
            .map { it.originalPath }
            .distinct()

        if (filesToBackup.isEmpty()) {
            viewModelScope.launch {
                executePlanInternal(
                    plan = plan,
                    trigger = state.pendingTrigger,
                    summary = summary,
                    hotRestartAudio = hotRestartAudio,
                    backupCreatedNote = null,
                )
            }
        } else {
            viewModelScope.launch {
                val status = container.publicBackupManager.inspectStatus(container.liveShell)
                _uiState.update {
                    it.copy(
                        backupStatus = status,
                        backupPrompt = PendingBackupPrompt(
                            plan = plan,
                            filePaths = filesToBackup,
                            summary = summary,
                            trigger = state.pendingTrigger,
                            hotRestartAudio = hotRestartAudio,
                        ),
                    )
                }
            }
        }
    }

    fun dismissBackupPrompt() {
        val current = _uiState.value.backupPrompt ?: return
        if (current.isRunningBackup) return
        _uiState.update { it.copy(backupPrompt = null) }
    }

    fun confirmBackupAndExecute(createBackup: Boolean) {
        val state = _uiState.value
        val prompt = state.backupPrompt ?: return
        if (prompt.isRunningBackup) return

        viewModelScope.launch {
            var backupNote: String? = null
            if (createBackup) {
                _uiState.update {
                    it.copy(
                        backupPrompt = prompt.copy(
                            isRunningBackup = true,
                            completedFiles = 0,
                            totalFiles = prompt.filePaths.size,
                            currentFilePath = prompt.filePaths.firstOrNull().orEmpty(),
                            errorMessage = null,
                        ),
                    )
                }
                val backupRes = withContext(Dispatchers.IO) {
                    container.publicBackupManager.backupFilesBeforeApply(
                        shell = container.liveShell,
                        filePaths = prompt.filePaths,
                        deviceCodename = state.hardware.deviceCodename,
                        reason = prompt.summary,
                    ) { completed, total, currentPath ->
                        _uiState.update { cur ->
                            cur.copy(
                                backupPrompt = cur.backupPrompt?.copy(
                                    completedFiles = completed,
                                    totalFiles = total,
                                    currentFilePath = currentPath,
                                ),
                            )
                        }
                    }
                }

                if (!backupRes.success) {
                    // Safe abort: never mutate system files if requested backup failed
                    _uiState.update { cur ->
                        cur.copy(
                            backupPrompt = cur.backupPrompt?.copy(
                                isRunningBackup = false,
                                errorMessage = backupRes.errorMessage ?: "Backup failed.",
                            ),
                        )
                    }
                    return@launch
                }

                val updatedStatus = container.publicBackupManager.inspectStatus(container.liveShell)
                _uiState.update { it.copy(backupStatus = updatedStatus) }
                backupNote = "Backup saved (${backupRes.copiedSnapshotCount} files)."
            }

            _uiState.update { it.copy(backupPrompt = null) }

            if (prompt.isUsbMicAction) {
                executeUsbMicPlanInternal(
                    plan = prompt.plan,
                    targetValue = prompt.usbMicTargetValue,
                    backupCreatedNote = backupNote,
                )
            } else {
                executePlanInternal(
                    plan = prompt.plan,
                    trigger = prompt.trigger,
                    summary = prompt.summary,
                    hotRestartAudio = prompt.hotRestartAudio,
                    backupCreatedNote = backupNote,
                )
            }
        }
    }

    private suspend fun executePlanInternal(
        plan: PatchPlan,
        trigger: TransactionTrigger,
        summary: String,
        hotRestartAudio: Boolean,
        backupCreatedNote: String?,
    ) {
        _uiState.update { it.copy(isApplying = true) }
        val res = container.transactionExecutor.execute(
            shell = container.liveShell,
            plan = plan,
            trigger = trigger,
            summary = summary,
            hotRestartAudio = hotRestartAudio,
        )
        if (res.success) {
            clearPreviewCaches()
            val env = container.rootDetector.inspect(container.liveShell)
            val baseMsg = if (plan.requiresReboot) {
                "Changes applied. Reboot recommended for full effect."
            } else {
                "Changes applied."
            }
            val msg = if (backupCreatedNote != null) "$backupCreatedNote $baseMsg" else baseMsg
            _uiState.update {
                it.copy(
                    isApplying = false,
                    pendingPlan = null,
                    livePlan = null,
                    isComputingLivePlan = false,
                    rootEnv = env,
                    appliedConfig = plan.targetConfig,
                    draftConfig = plan.targetConfig,
                    needsRebootBanner = it.needsRebootBanner || plan.requiresReboot,
                    snackbarMessage = msg,
                )
            }
        } else {
            _uiState.update {
                it.copy(
                    isApplying = false,
                    snackbarMessage = res.errorMessage ?: "Apply failed",
                )
            }
        }
    }

    fun undoTransaction(tx: AuditTransactionDetail) {
        if (_uiState.value.rootGate != RootGateStatus.GRANTED) {
            _uiState.update { it.copy(snackbarMessage = "Preview mode: root access required.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isApplying = true) }
            val catalog = getOrLoadCatalog()
            val res = container.rollbackCoordinator.undoTransaction(
                shell = container.liveShell,
                hw = _uiState.value.hardware,
                catalog = catalog,
                transaction = tx,
            )
            finishRollback(res.success, res.errorMessage, res.transaction?.requiresReboot == true)
        }
    }

    fun restoreToTransaction(tx: AuditTransactionDetail) {
        if (_uiState.value.rootGate != RootGateStatus.GRANTED) {
            _uiState.update { it.copy(snackbarMessage = "Preview mode: root access required.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isApplying = true) }
            val catalog = getOrLoadCatalog()
            val res = container.rollbackCoordinator.restoreToTransactionState(
                shell = container.liveShell,
                hw = _uiState.value.hardware,
                catalog = catalog,
                transaction = tx,
            )
            finishRollback(res.success, res.errorMessage, res.transaction?.requiresReboot == true)
        }
    }

    fun restoreFullStock() {
        if (_uiState.value.rootGate != RootGateStatus.GRANTED) {
            _uiState.update { it.copy(snackbarMessage = "Preview mode: root access required.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isApplying = true) }
            val catalog = getOrLoadCatalog()
            val res = container.rollbackCoordinator.fullStockRestore(
                shell = container.liveShell,
                hw = _uiState.value.hardware,
                catalog = catalog,
            )
            finishRollback(res.success, res.errorMessage, res.transaction?.requiresReboot == true)
        }
    }

    private suspend fun finishRollback(success: Boolean, error: String?, needsReboot: Boolean) {
        clearPreviewCaches()
        val env = container.rootDetector.inspect(container.liveShell)
        val activeCfg = container.transactionExecutor.loadActiveConfig(container.liveShell)
        _uiState.update {
            it.copy(
                isApplying = false,
                rootEnv = env,
                appliedConfig = activeCfg,
                draftConfig = activeCfg,
                livePlan = null,
                isComputingLivePlan = false,
                pendingPlan = null,
                needsRebootBanner = it.needsRebootBanner || needsReboot,
                snackbarMessage = if (success) "State restored." else (error ?: "Restore failed"),
            )
        }
    }

    fun importLegacyAndDisable() {
        if (_uiState.value.rootGate != RootGateStatus.GRANTED) return
        viewModelScope.launch {
            val settingsPath = _uiState.value.rootEnv.legacySettingsPath
            val raw = settingsPath?.let { container.liveShell.readText(it) }
            LegacySettingsImporter.disableLegacyModule(container.liveShell)
            val env = container.rootDetector.inspect(container.liveShell)
            if (raw != null) {
                val imported = LegacySettingsImporter.parseSettingsNls(raw)
                    .sanitizedForHardware(_uiState.value.hardware)
                _uiState.update {
                    it.copy(
                        rootEnv = env,
                        draftConfig = imported,
                        pendingTrigger = TransactionTrigger.LEGACY_MIGRATION,
                        pendingSummary = "Imported from legacy /data/adb/modules/NLSound/settings.nls",
                    )
                }
                scheduleLivePlanRecalc()
                openPlanPreview()
            } else {
                _uiState.update {
                    it.copy(
                        rootEnv = env,
                        snackbarMessage = "Old NLSound module disabled.",
                    )
                }
            }
        }
    }

    fun disableLegacyOnly() {
        if (_uiState.value.rootGate != RootGateStatus.GRANTED) return
        viewModelScope.launch {
            LegacySettingsImporter.disableLegacyModule(container.liveShell)
            val env = container.rootDetector.inspect(container.liveShell)
            _uiState.update {
                it.copy(
                    rootEnv = env,
                    needsRebootBanner = true,
                    snackbarMessage = "Old NLSound module disabled.",
                )
            }
        }
    }

    fun dismissWatchdogReport() {
        if (_uiState.value.rootGate != RootGateStatus.GRANTED) return
        viewModelScope.launch {
            container.liveShell.deleteRecursive(RootPaths.WATCHDOG_REPORT_FILE)
            val env = container.rootDetector.inspect(container.liveShell)
            _uiState.update { it.copy(rootEnv = env) }
        }
    }

    fun refreshDiagnostics() {
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshingDiag = true) }
            val state = _uiState.value
            val catalog = getOrLoadCatalog()
            val expectedRules = AudioPatchFunctions.resolveTinymixRules(
                state.appliedConfig,
                state.hardware,
                catalog,
            )
            val snapshot = container.diagnosticsCollector.collect(activeShell, expectedRules)
            _uiState.update {
                it.copy(
                    diagnostics = snapshot,
                    isRefreshingDiag = false,
                )
            }
        }
    }

    fun toggleUsbMicLive() {
        if (_uiState.value.rootGate != RootGateStatus.GRANTED) {
            _uiState.update { it.copy(snackbarMessage = "Preview mode: root access required.") }
            return
        }
        viewModelScope.launch {
            val state = _uiState.value
            val next = !state.appliedConfig.usbDacMicFix
            val target = state.appliedConfig.copy(usbDacMicFix = next)
            val catalog = getOrLoadCatalog()
            val plan = container.patchPlanner.buildPlan(
                container.liveShell,
                state.hardware,
                catalog,
                state.appliedConfig,
                target,
            )
            val filesToBackup = plan.fileChanges
                .filter { it.action != "REMOVED_OVERLAY" }
                .map { it.originalPath }
                .distinct()

            if (filesToBackup.isNotEmpty()) {
                val status = container.publicBackupManager.inspectStatus(container.liveShell)
                _uiState.update {
                    it.copy(
                        backupStatus = status,
                        backupPrompt = PendingBackupPrompt(
                            plan = plan,
                            filePaths = filesToBackup,
                            summary = if (next) "USB DAC mic fix: ON" else "USB DAC mic fix: OFF",
                            trigger = TransactionTrigger.MANUAL,
                            hotRestartAudio = true,
                            isUsbMicAction = true,
                            usbMicTargetValue = next,
                        ),
                    )
                }
            } else {
                executeUsbMicPlanInternal(plan, next, backupCreatedNote = null)
            }
        }
    }

    private suspend fun executeUsbMicPlanInternal(
        plan: PatchPlan,
        targetValue: Boolean,
        backupCreatedNote: String?,
    ) {
        _uiState.update { it.copy(isApplying = true) }
        val res = container.transactionExecutor.execute(
            shell = container.liveShell,
            plan = plan,
            trigger = TransactionTrigger.MANUAL,
            summary = if (targetValue) "USB DAC mic fix: ON" else "USB DAC mic fix: OFF",
            hotRestartAudio = true,
        )
        if (res.success) clearPreviewCaches()
        val okMsg = if (backupCreatedNote != null) {
            "$backupCreatedNote USB DAC mic updated. Replug USB DAC."
        } else {
            "USB DAC mic setting updated. Replug USB DAC."
        }
        _uiState.update {
            it.copy(
                isApplying = false,
                appliedConfig = if (res.success) plan.targetConfig else it.appliedConfig,
                draftConfig = if (res.success) it.draftConfig.copy(usbDacMicFix = targetValue) else it.draftConfig,
                snackbarMessage = if (res.success) okMsg else (res.errorMessage ?: "Failed to update USB mic fix"),
            )
        }
        scheduleLivePlanRecalc()
        refreshDiagnostics()
    }

    fun restartAudioStack() {
        if (_uiState.value.rootGate != RootGateStatus.GRANTED) {
            _uiState.update { it.copy(snackbarMessage = "Preview mode: root access required.") }
            return
        }
        viewModelScope.launch {
            container.companionManager.restartAudioStack(container.liveShell)
            _uiState.update { it.copy(snackbarMessage = "Audio stack restarted.") }
            refreshDiagnostics()
        }
    }

    fun createSupportPack(onReady: (File) -> Unit) {
        viewModelScope.launch {
            val res = container.supportPackBuilder.build(activeShell, _uiState.value.hardware)
            if (res.success && res.shareableFile != null) {
                _uiState.update {
                    it.copy(
                        lastSupportArchive = res.shareableFile,
                        snackbarMessage = "Saved: ${res.publicPath}",
                    )
                }
                onReady(res.shareableFile)
            } else {
                _uiState.update { it.copy(snackbarMessage = res.error ?: "Report creation failed") }
            }
        }
    }

    fun exportProfileJson(): String {
        val state = _uiState.value
        return ProfileSerializer.exportToJson(
            config = state.draftConfig,
            deviceCodename = state.hardware.deviceCodename,
        )
    }

    fun importProfileJson(rawJson: String) {
        ProfileSerializer.importFromJson(rawJson)
            .onSuccess { imported ->
                val sanitized = imported.config.sanitizedForHardware(_uiState.value.hardware)
                _uiState.update {
                    it.copy(
                        draftConfig = sanitized,
                        pendingTrigger = TransactionTrigger.PROFILE_IMPORT,
                        pendingSummary = "Imported profile: ${imported.name}",
                    )
                }
                scheduleLivePlanRecalc()
                openPlanPreview()
            }
            .onFailure { err ->
                _uiState.update { it.copy(snackbarMessage = "Invalid JSON profile: ${err.message}") }
            }
    }

    fun syncProfilesFromGitHub() {
        viewModelScope.launch {
            val res = container.gitHubFetcher.downloadDeviceProfilesJson()
            res.onSuccess { raw ->
                container.profileRepository.saveUpdatedProfiles(raw)
                    .onSuccess { catalog ->
                        clearPreviewCaches()
                        _uiState.update {
                            it.copy(snackbarMessage = "Profiles updated (${catalog.profiles.size} device profiles).")
                        }
                        refreshSystemState()
                    }
                    .onFailure { e ->
                        _uiState.update { it.copy(snackbarMessage = "Invalid profile catalog: ${e.message}") }
                    }
            }.onFailure { e ->
                _uiState.update { it.copy(snackbarMessage = "Download failed: ${e.message}") }
            }
        }
    }

    fun rebootDevice() {
        viewModelScope.launch {
            container.companionManager.rebootDevice(activeShell)
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        container.prefs.edit().putString("theme_mode", mode.name).apply()
        _uiState.update { it.copy(themeMode = mode) }
    }

    fun setDynamicColor(enabled: Boolean) {
        container.prefs.edit().putBoolean("dynamic_color", enabled).apply()
        _uiState.update { it.copy(useDynamicColor = enabled) }
    }

    fun setRefreshRateMode(mode: RefreshRateMode) {
        container.prefs.edit().putString("refresh_rate_mode", mode.name).apply()
        _uiState.update { it.copy(refreshRateMode = mode) }
    }

    fun updateMaxDisplayRefreshHz(hz: Int) {
        _uiState.update { it.copy(maxDisplayRefreshHz = hz.coerceAtLeast(60)) }
    }

    fun setAppLanguage(tag: String) {
        val localeMgr = getApplication<Application>().getSystemService(LocaleManager::class.java)
        localeMgr?.applicationLocales = if (tag.isBlank()) {
            LocaleList.getEmptyLocaleList()
        } else {
            LocaleList.forLanguageTags(tag)
        }
        _uiState.update { it.copy(appLanguageTag = tag) }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }
}
