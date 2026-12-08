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
import com.nlsound.app.core.migration.LegacySettingsImporter
import com.nlsound.app.core.migration.ProfileSerializer
import com.nlsound.app.core.patcher.AudioPatchFunctions
import com.nlsound.app.core.rollback.AuditMapper
import com.nlsound.app.core.rollback.AuditTransactionDetail
import com.nlsound.app.core.rollback.TransactionTrigger
import com.nlsound.app.core.root.RootEnvironment
import com.nlsound.app.core.root.RootPaths
import com.nlsound.app.core.root.RootShell
import com.nlsound.app.ui.theme.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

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

data class AppUiState(
    val rootGate: RootGateStatus = RootGateStatus.CHECKING,
    val splashStage: SplashStage = SplashStage.CHECKING_ROOT,
    val isBootstrapping: Boolean = true,
    val rootEnv: RootEnvironment = RootEnvironment(isRootGranted = false),
    val hardware: DeviceHardwareProfile = DeviceHardwareProfile(),
    val appliedConfig: TweakConfig = TweakConfig(),
    val draftConfig: TweakConfig = TweakConfig(),
    val pendingPlan: PatchPlan? = null,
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
    val appLanguageTag: String = "", // "" = system, "en", "ru"
    val lastSupportArchive: File? = null,
    val snackbarMessage: String? = null,
) {
    val pendingChangesCount: Int
        get() = draftConfig.diffCountFrom(appliedConfig)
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

    init {
        checkRootAndBootstrap()
    }

    private fun loadInitialUiState(): AppUiState {
        val prefs = container.prefs
        val themeStr = prefs.getString("theme_mode", ThemeMode.SYSTEM.name) ?: ThemeMode.SYSTEM.name
        val themeMode = runCatching { ThemeMode.valueOf(themeStr) }.getOrDefault(ThemeMode.SYSTEM)
        val dynamic = prefs.getBoolean("dynamic_color", false)
        val localeMgr = getApplication<Application>().getSystemService(LocaleManager::class.java)
        val langTag = localeMgr?.applicationLocales?.takeIf { !it.isEmpty }?.get(0)?.language.orEmpty()
        return AppUiState(
            themeMode = themeMode,
            useDynamicColor = dynamic,
            appLanguageTag = langTag,
        )
    }

    fun checkRootAndBootstrap() {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    rootGate = RootGateStatus.CHECKING,
                    splashStage = SplashStage.CHECKING_ROOT,
                    isBootstrapping = true,
                    isScanning = true,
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

            _uiState.update { state ->
                state.copy(
                    rootEnv = env,
                    hardware = hw,
                    appliedConfig = activeCfg,
                    draftConfig = activeCfg,
                    splashStage = SplashStage.READY,
                    isBootstrapping = false,
                    isScanning = false,
                )
            }
        }
    }

    fun enterDemoPreview() {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    rootGate = RootGateStatus.DEMO_PREVIEW,
                    splashStage = SplashStage.READY,
                    isBootstrapping = false,
                )
            }
            refreshSystemState()
        }
    }

    fun refreshSystemState() {
        viewModelScope.launch {
            _uiState.update { it.copy(isScanning = true) }
            val shell = activeShell
            val env = container.rootDetector.inspect(shell)
            val hw = container.hardwareScanner.scan(shell)
            val activeCfg = container.transactionExecutor.loadActiveConfig(shell).sanitizedForHardware(hw)
            _uiState.update { state ->
                val keepDraft = state.pendingChangesCount > 0 && state.hardware.deviceCodename == hw.deviceCodename
                state.copy(
                    rootEnv = env,
                    hardware = hw,
                    appliedConfig = activeCfg,
                    draftConfig = if (keepDraft) state.draftConfig.sanitizedForHardware(hw) else activeCfg,
                    isScanning = false,
                )
            }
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
    }

    fun discardDraft() {
        _uiState.update {
            it.copy(
                draftConfig = it.appliedConfig,
                pendingPlan = null,
            )
        }
    }

    fun applyPresetToDraft(preset: PresetId, presetTitle: String) {
        _uiState.update { state ->
            val next = CuratedPresets.configFor(preset, state.hardware)
            state.copy(
                draftConfig = next,
                pendingTrigger = TransactionTrigger.PRESET,
                pendingSummary = "Preset: $presetTitle",
            )
        }
        openPlanPreview()
    }

    fun openPlanPreview() {
        viewModelScope.launch {
            val state = _uiState.value
            _uiState.update { it.copy(isBuildingPlan = true) }
            val shell = activeShell
            val catalog = container.profileRepository.loadProfiles()

            var acdbEntries: Map<String, ByteArray> = emptyMap()
            if (state.draftConfig.acdbMode == AcdbModeOption.PREPATCHED_GITHUB &&
                state.appliedConfig.acdbMode != AcdbModeOption.PREPATCHED_GITHUB
            ) {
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

            val plan = container.patchPlanner.buildPlan(
                shell = shell,
                hw = state.hardware,
                catalog = catalog,
                previousConfig = state.appliedConfig,
                targetConfig = state.draftConfig,
                prePatchedAcdbFiles = acdbEntries,
            )

            _uiState.update {
                it.copy(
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

        viewModelScope.launch {
            _uiState.update { it.copy(isApplying = true) }
            val summary = state.pendingSummary.ifBlank {
                "Updated settings (${plan.fileChanges.size} files, ${plan.propChanges.size} props, ${plan.alsaChanges.size} ALSA)"
            }
            val res = container.transactionExecutor.execute(
                shell = container.liveShell,
                plan = plan,
                trigger = state.pendingTrigger,
                summary = summary,
                hotRestartAudio = hotRestartAudio,
            )
            if (res.success) {
                val env = container.rootDetector.inspect(container.liveShell)
                _uiState.update {
                    it.copy(
                        isApplying = false,
                        pendingPlan = null,
                        rootEnv = env,
                        appliedConfig = plan.targetConfig,
                        draftConfig = plan.targetConfig,
                        needsRebootBanner = it.needsRebootBanner || plan.requiresReboot,
                        snackbarMessage = if (plan.requiresReboot) {
                            "Changes applied. Reboot recommended for full effect."
                        } else {
                            "Changes applied."
                        },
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
    }

    fun undoTransaction(tx: AuditTransactionDetail) {
        if (_uiState.value.rootGate != RootGateStatus.GRANTED) {
            _uiState.update { it.copy(snackbarMessage = "Preview mode: root access required.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isApplying = true) }
            val catalog = container.profileRepository.loadProfiles()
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
            val catalog = container.profileRepository.loadProfiles()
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
            val catalog = container.profileRepository.loadProfiles()
            val res = container.rollbackCoordinator.fullStockRestore(
                shell = container.liveShell,
                hw = _uiState.value.hardware,
                catalog = catalog,
            )
            finishRollback(res.success, res.errorMessage, res.transaction?.requiresReboot == true)
        }
    }

    private suspend fun finishRollback(success: Boolean, error: String?, needsReboot: Boolean) {
        val env = container.rootDetector.inspect(container.liveShell)
        val activeCfg = container.transactionExecutor.loadActiveConfig(container.liveShell)
        _uiState.update {
            it.copy(
                isApplying = false,
                rootEnv = env,
                appliedConfig = activeCfg,
                draftConfig = activeCfg,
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
            val catalog = container.profileRepository.loadProfiles()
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
            _uiState.update { it.copy(isApplying = true) }
            val state = _uiState.value
            val next = !state.appliedConfig.usbDacMicFix
            val target = state.appliedConfig.copy(usbDacMicFix = next)
            val catalog = container.profileRepository.loadProfiles()
            val plan = container.patchPlanner.buildPlan(
                container.liveShell,
                state.hardware,
                catalog,
                state.appliedConfig,
                target,
            )
            val res = container.transactionExecutor.execute(
                shell = container.liveShell,
                plan = plan,
                trigger = TransactionTrigger.MANUAL,
                summary = if (next) "USB DAC mic fix: ON" else "USB DAC mic fix: OFF",
                hotRestartAudio = true,
            )
            _uiState.update {
                it.copy(
                    isApplying = false,
                    appliedConfig = if (res.success) target else it.appliedConfig,
                    draftConfig = if (res.success) it.draftConfig.copy(usbDacMicFix = next) else it.draftConfig,
                    snackbarMessage = if (res.success) {
                        "USB DAC mic setting updated. Replug USB DAC."
                    } else {
                        res.errorMessage ?: "Failed to update USB mic fix"
                    },
                )
            }
            refreshDiagnostics()
        }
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
